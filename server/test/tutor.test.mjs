// Ask tutor, without the model. The website's own files run here in Node; the answers given to them
// are what Gemma 4 E2B really returned for these messages, mistakes included, so this checks what the
// app makes of them, that it saves them in the right place and that Undo takes all of it back.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import vm from 'node:vm';

const FILES = ['js/store.js', 'js/core.js', 'modules/meals/meals.js', 'modules/workouts/exercises.js', 'modules/workouts/workouts.js',
  'modules/meals/food-names.js', 'modules/workouts/exercise-names.js', 'js/tutor-actions.js', 'js/tutor-data.js']
  .map((f) => new vm.Script(readFileSync(new URL('../../' + f, import.meta.url), 'utf8'), { filename: f }));
const plain = (v) => JSON.parse(JSON.stringify(v));

/** The app at a time (local), with these tasks open. */
function open(at, tasks = []) {
  const saved = new Map();
  const app = { console, URL, CustomEvent: class {}, addEventListener() {}, dispatchEvent() {}, document: { currentScript: null }, clock: new Date(at).getTime(),
    localStorage: { getItem: (k) => saved.get(k) ?? null, setItem: (k, v) => saved.set(k, String(v)), removeItem: (k) => saved.delete(k) } };
  app.window = vm.createContext(app);
  vm.runInContext('{ const Real = Date; globalThis.Date = class extends Real { constructor(...a) { if (a.length) super(...a); else super(clock); } static now() { return clock; } }; }', app);
  FILES.forEach((s) => s.runInContext(app));
  app.Store.load();
  app.Store.update((d) => tasks.forEach((title, i) => d.tasks.push({ id: 't' + i, title, due: null, done: false, doneAt: null, category: 'personal', notes: '' })));
  app.saved = () => plain([...saved]);
  app.told = (text, calls, said = '') => app.TutorActions.plan(calls.map(([name, args]) => ({ name, arguments: args || {} })), text, app.TutorData.context(), said);
  return app;
}
/** A plan as the chat would show it: "title · detail", with why it waits for a tap in front. */
function shown(app, p) {
  const rows = p.entries.map((e) => {
    const d = app.TutorData.describe(e);
    return (e.hold ? `[${e.hold}] ` : '') + `${d.title} · ${d.detail}`;
  });
  return plain(rows).concat(p.show ? [`look up ${p.show.what} ${p.show.date || ''}`.trim()] : [], p.ask || [], p.say || [], p.nothing ? ['nothing'] : []);
}
const food = (meal, items, day) => ['log_food', { meal, items: items.map(([f, quantity, unit]) => ({ food: f, quantity, unit })), ...(day && { day }) }];
const event = (title, day, start, more) => ['add_event', { title, day, start, ...more }];

const TASKS = ['Entregar relatório de LBAW', 'Buy running shoes', 'Pagar propinas', 'Calculus worksheet'];
const TUESDAY = '2027-02-16T14:05';

test('what he wrote wins over the model’s mistakes', () => {
  const app = open(TUESDAY, TASKS);
  for (const [text, calls, want] of [
    // days, times, distances and amounts it left out or got wrong
    ['ran 5k in 27 min', [['log_cardio', { activity: 'run', minutes: 27 }]], ['Running · 5 km in 27 min']],
    ['corri 8 km em 45 minutos ontem', [['log_cardio', { activity: 'correr', day: 'yesterday', minutes: 45 }]], ['Running · 8 km in 45 min · yesterday']],
    ['had 2 bottles of water', [['log_water', { ml: 500 }]], ['Water · 1000 ml']],
    ['gym every monday 18h to 19h30', [event('gym', 'monday', '18:00')], ['Gym · Every Monday from Mon 22 Feb · 18:00 to 19:30']],
    ['exam on the 24th at 9am', [event('exam', '2024-05-24', '09:00')], ['Exam · Wed 24 Feb · 09:00 to 10:00']],
    ['treino de futsal todas as quartas às 19h30', [event('treino de futsal', 'every_week', '19:30', { weekly: true })], ['Treino de futsal · Every Wednesday from tomorrow · 19:30 to 20:30']],
    ['lembra-me de pagar a renda no dia 1', [['add_task', { title: 'pagar a renda', due: '1' }]], ['Pagar a renda · Task · due Mon 1 Mar']],
    ['need to hand in the databases project by march 2nd', [['add_task', { title: 'hand in the databases project', due: '2025-03-02' }]], ['Hand in the databases project · Task · due Tue 2 Mar']],
    ['vou correr mais logo', [['add_task', { title: 'correr mais logo' }]], ['Correr · Task · due today']],
    ['lanche: um iogurte grego e 30 g de nozes', [food('lunch', [['iogurte grego', 1, 'piece'], ['nozes', 30, 'g']])], ['Iogurte grego natural 0% · 150 g · 89 kcal · Snack', 'Nozes · 30 g · 196 kcal · Snack']],
    // the 150 g are the pasta's
    ['almocei 200g de frango com 150g de massa e brócolos', [food('lunch', [['frango', 200, 'g'], ['massa', 150, 'g'], ['brócolos', 150, 'g']])],
      ['Peito de frango, grelhado · 200 g · 330 kcal · Lunch', 'Massa, cozida · 150 g · 237 kcal · Lunch', 'Brócolos · 100 g · 34 kcal · Lunch']],
    // one event for each weekday, and not one for the start and one for the end
    ['aulas de condução às segundas e quartas às 18h', [event('aulas de condução', 'monday', '18:00')], ['Aulas de condução · Every Wednesday from tomorrow · 18:00 to 19:00', 'Aulas de condução · Every Monday from Mon 22 Feb · 18:00 to 19:00']],
    ['math class every tuesday and thursday from 9 to 11', ['tuesday', 'thursday'].flatMap((d) => [event('math class', d, '09:00'), event('math class', d, '11:00')]),
      ['Math class · Every Tuesday from Tue 23 Feb · 09:00 to 11:00', 'Math class · Every Thursday from Thu 18 Feb · 09:00 to 11:00']],
    // the wrong action
    ['fiz 20 minutos de passadeira', [['log_sets', { exercise: 'passadeira', reps: 20, sets: 1 }]], ['Running · 20 min']],
    ['walked 3.5km with the dog', [['log_cardio', { activity: 'walk with the dog', km: 3.5 }]], ['Walking · 3.5 km']],
    ['bought the running shoes', [['not_possible']], ['Buy running shoes · Ticked off']],
    ['entreguei o relatório de LBAW', [['complete_task', { title: 'entreguei o relatório de LBAW' }]], ['Entregar relatório de LBAW · Ticked off']],
    ['add a task: book flights', [['add_task', { title: 'book flights' }]], ['Book flights · Task · no date']],
    ['marca reunião de grupo na segunda às 14h30', [event('marca reunião de grupo', 'Monday', '14:30')], ['Reunião de grupo · Mon 22 Feb · 14:30 to 15:30']],
    ['tenho de ligar à avó amanhã', [['add_task', { title: 'comprar leite', due: 'tomorrow' }]], ['Ligar à avó · Task · due tomorrow']],
  ]) assert.deepEqual(shown(app, app.told(text, calls)), want, text);
});

test('what is not sure waits for a tap, or is asked', () => {
  const app = open(TUESDAY, TASKS);
  for (const [text, calls, want] of [
    ['bench press 3x8', [['log_sets', { exercise: 'bench press', sets: 3, reps: 8 }]], ['[What weight?] Bench press · 3 × 8']],
    ['bench press 3x8', [['log_sets', { exercise: 'bench press', sets: 3, reps: 8, weight_kg: 60 }]], ['[Check these numbers before I add them.] Bench press · 3 × 8 at 60 kg']],
    ['comi moamba', [food('lunch', [['moamba', 1, 'piece']])], ['[“Moamba” is not in your food list.] Moamba · Lunch']],
    ['2 eggs for breakfast tomorrow', [food('breakfast', [['eggs', 2, 'piece']], 'tomorrow')], ['[That day is still to come. Add it anyway?] Ovo (1 grande ≈ 50 g) · 100 g · 143 kcal · Breakfast · tomorrow']],
    ['pay the propinas', [['add_task', { title: 'pagar propinas' }]], ['[This is already on your list.] Pagar propinas · Task · no date']],
    ['já fiz a ficha de cálculo', [['look_up', { what: 'food' }]], ['[Did you finish this?] Calculus worksheet · Ticked off']],
    ['buy milk', [], ['[Add this as a task?] Buy milk · Task · no date']],
    ['bench press 3x8 at 60 kg', [food('dinner', [['eggs', 1, 'piece']])], ['[Is this what you meant?] Ovo (1 grande ≈ 50 g) · 50 g · 72 kcal · Lunch']],
    ['drank 500 ml', [['log_water', { ml: 500 }]], ['[Was this water?] Water · 500 ml']],
    ['log my lunch', [['ask_detail']], ['What did you eat, and how much?']],
    ['regista o meu treino', [['look_up', { what: 'workouts' }]], ['Which exercise did you do, and how many sets and reps?']],
  ]) assert.deepEqual(shown(app, app.told(text, calls)), want, text);
});

test('nothing is deleted, made up or saved for a question', () => {
  const app = open(TUESDAY, TASKS), refused = 'I can’t delete or change what is already there, so nothing changed. Undo works for everything I added.';
  for (const [text, calls, want] of [
    ['apaga a tarefa das propinas', [['complete_task', { title: 'propinas' }]], refused],
    ['apaga o último treino', [['look_up', { what: 'workouts' }]], refused],
    ['cancel my dentist appointment', [['not_possible']], refused],
    ['i didn\'t go to the gym today', [['log_sets', { exercise: 'gym', sets: 0, reps: 0, weight_kg: 0 }]], 'Then there is nothing to add.'],
    ['não bebi água hoje', [['log_water', { ml: 0 }]], 'Then there is nothing to add.'],
    ['how many calories are in a banana?', [], 'nothing'],
    ['write me a poem about winter', [], 'nothing'],
    ['quantas proteínas comi hoje?', [], 'look up food 2027-02-16'],
    ['que entregas tenho esta semana?', [['look_up', { what: 'schedule' }]], 'look up deadlines'],
    ['what did i do at the gym on monday?', [['look_up', { what: 'workouts', day: 'monday' }]], 'look up workouts 2027-02-15'],
  ]) assert.deepEqual(shown(app, app.told(text, calls)), [want], text);
});

test('days and times, in English and Portuguese', () => {
  const { TutorActions: A } = open(TUESDAY);
  const at = (text, past) => { const r = A.read(text); return [...r.dates.map((d) => A.resolve(d, '2026-12-30', past)), ...r.times.map((t) => t.start + (t.end ? '-' + t.end : ''))].join(' '); }; // 30 December is a Wednesday
  for (const [text, ahead, logged = ahead] of [
    ['na sexta', '2027-01-01', '2026-12-25'], ['next friday', '2027-01-01'], ['sexta passada', '2026-12-25'], ['quarta', '2026-12-30'],
    ['dia 2', '2027-01-02', '2026-12-02'], ['on the 28th', '2027-01-28', '2026-12-28'], ['3 de janeiro', '2027-01-03', '2026-01-03'], ['15/03/2027', '2027-03-15'],
    ['depois de amanhã', '2027-01-01'], ['há 2 dias', '2026-12-28'], ['in 3 days', '2027-01-02'], ['last night', '2026-12-29'],
    ['das 18h às 19h30', '18:00-19:30'], ['from 2 to 4', '14:00-16:00'], ['9 to 11', ''], ['from 9 to 11', '09:00-11:00'], ['6-7pm', '18:00-19:00'], ['às 8 da noite', '20:00'], ['at 3', '15:00'], ['ao meio-dia', '12:00'],
    // no day or time, whatever it looks like
    ['a segunda série', ''], ['ate 1/2 pizza', ''], ['3 sets of 12', ''], ['ran 2h', ''], ['may i eat an apple', ''], ['sat down for 7.30 km', ''], ['pages 10-20', ''],
  ]) assert.deepEqual([at(text, false), at(text, true)], [ahead, logged], text);
});

test('every name for a food or an exercise leads to that one', () => {
  const app = open(TUESDAY), wrong = [], { find, names: foods } = app.MealFoodNames;
  let list;
  app.MealFoodNames.findAll = (text, all) => { list = all; };
  app.PDModules.meals.findFoods('');
  for (const [id, [, names]] of Object.entries(foods)) for (const n of names.split('|')) {
    const hit = find(n.split('*')[0], list);
    if (hit.food?.id !== id) wrong.push(`${n}: ${hit.food?.id}, not ${id}`);
  }
  for (const [name, names] of Object.entries(app.WorkoutExerciseNames.names)) for (const n of [name, ...names.split('|')]) {
    const hit = app.WorkoutExerciseNames.find(n, [], app.WorkoutExercises.list);
    if (hit.name !== name) wrong.push(`${n}: ${hit.name}, not ${name}`);
  }
  assert.deepEqual(wrong, []);
});

test('everything it saves shows up in the app, and Undo puts back what was there', () => {
  const app = open(TUESDAY, TASKS), m = app.PDModules.meals;
  // A day with something on it already.
  m.addWater(500, '2027-02-16'); m.setWeight(78, '2027-02-16'); m.logFood('2027-02-16', 'lunch', 'banana', 120);
  const session = { id: 's1', date: '2027-02-16', title: 'Push', notes: '', exercises: [{ name: 'Bench press', sets: [{ reps: 8, weight: 60 }] }], createdAt: 1 };
  app.Store.update((d) => { d.modules.workout = { version: 1, unit: 'kg', sessions: [session] }; });
  const before = app.saved();

  const said = [
    ['mais um copo de água', [['log_water', { ml: 250 }]]],
    ['hoje pesei 77,6', [['log_weight', { kg: 77.6 }]]],
    ['2 bananas ao almoço', [food('lunch', [['bananas', 2, 'piece']])]],
    ['supino 1x8 com 60 e agachamento 5x5 a 90', [['log_sets', { exercise: 'supino', sets: 1, reps: 8, weight_kg: 60 }], ['log_sets', { exercise: 'agachamento', sets: 5, reps: 5, weight_kg: 90 }]]],
    ['ran 5 km yesterday', [['log_cardio', { activity: 'run', km: 5, day: 'yesterday' }]]],
    ['tenho de comprar leite', [['add_task', { title: 'comprar leite' }]]],
    ['paid', [['complete_task', { title: 'Pagar propinas' }]]],
    ['aula de condução todas as quintas às 15h', [event('aula de condução', 'quinta', '15:00', { weekly: true })]],
  ].flatMap(([text, calls]) => {
    const p = app.told(text, calls);
    assert.ok(p.entries.length && p.entries.every((e) => !e.hold), text);
    return p.entries.map((e) => app.TutorData.apply(e));
  });
  const now = m.summary('2027-02-16'), doc = app.Store.get();
  assert.deepEqual([now.water, now.body.weight, now.kcal], [750, 77.6, 320]);
  assert.deepEqual(plain(doc.modules.workout.sessions.map((s) => [s.date, s.exercises.map((x) => [x.name, x.sets.length])])), [['2027-02-16', [['Bench press', 2], ['Squat', 5]]], ['2027-02-15', [['Running', 1]]]]);
  assert.deepEqual([doc.tasks.length, doc.tasks[2].done, app.Dashboard.eventsFor('2027-03-04').map((e) => e.title).join()], [5, true, 'Aula de condução']);

  // As after a reload: the chat only keeps plain data.
  plain(said).reverse().forEach((e) => app.TutorData.undo(e));
  assert.deepEqual(app.saved(), before);
});

test('questions are answered from what is saved', () => {
  const app = open(TUESDAY, TASKS), ask = (text, what, day) => plain(app.TutorData.answer(app.told(text, [['look_up', { what, ...(day && { day }) }]]).show));
  for (const [text, calls] of [
    ['exame de ES no dia 22 às 9h', [event('exame de ES', '2024-05-22', '09:00')]],
    ['entregar o projeto até quinta', [['add_task', { title: 'entregar o projeto', due: 'thursday' }]]],
    ['ate a banana yesterday', [food('snack', [['banana', 1, 'piece']], 'yesterday')]],
    ['deadlift 5x3 at 140', [['log_sets', { exercise: 'deadlift', sets: 5, reps: 3, weight_kg: 140 }]]],
  ]) app.told(text, calls).entries.forEach((e) => app.TutorData.apply(e));
  const rows = (a) => a.rows.map((r) => `${r.title} · ${r.detail}`);
  assert.deepEqual(rows(ask('quando é o próximo exame?', 'exams')), ['Exame de ES · Mon 22 Feb · 09:00']);
  assert.deepEqual(rows(ask('o que tenho na quinta?', 'schedule', 'thursday')), ['Entregar o projeto · Due Thu 18 Feb']);
  assert.deepEqual(rows(ask('what did i do last time at the gym?', 'workouts')), ['Deadlift · 5 × 3 at 140 kg']);
  assert.equal(rows(ask('o que comi ontem?', 'food', 'yesterday'))[1], 'Banana · Snack · 107 kcal · 120 g');
  assert.equal(ask('what did i eat today?', 'food', 'today').empty, 'Nothing logged today.');
  assert.equal(ask('what\'s left on my to do list?', 'tasks').rows.length, 5);
});

test('nonsense from the model breaks nothing', () => {
  const app = open(TUESDAY, TASKS), tools = app.TutorActions.TOOLS;
  const odd = [null, undefined, '', -1, 0, 3, 80, NaN, [], {}, [null], [{ food: 'eggs' }], [{ food: 'pizza', quantity: -3, unit: 'ml' }], ['oats'], { food: 'eggs', quantity: 2 }, true, 'today', '99:99', '2027-13-45', 'friday', 'lunch', 'bench press', 'água', 'constructor', '__proto__'];
  const texts = ['2 eggs and 80 g of oats for breakfast', 'bench press 3x8 at 60 kg', 'corri 5 km em 27 minutos', 'bebi 1/0 litros de água', '', '🙂', 'dia 31', 'every friday 25:99', '((((', 'às às às', 'constructor', 'add a task'];
  app.Store.update((d) => { d.modules.workout = { version: 1, unit: 'kg', sessions: [] }; });
  let seed = 1; // the same choices every time
  const pick = (list) => { seed = (seed + 0x6d2b79f5) | 0; let t = Math.imul(seed ^ (seed >>> 15), 1 | seed); t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t; return list[((t ^ (t >>> 14)) >>> 0) % list.length]; };
  for (let i = 0; i < 300; i++) {
    const text = pick(texts), before = app.Store.exportJSON().replace(/"exported".*/, '');
    const calls = [1, 2].map(() => { const t = pick(tools); return [t.name, pick([0, 1, 2, 3, 4]) ? Object.fromEntries(Object.keys(t.parameters.properties).map((k) => [k, pick(odd)])) : pick(odd)]; });
    const p = app.told(text, calls, pick(odd)), at = `${text} ${JSON.stringify(calls)}`;
    for (const row of shown(app, p)) assert.doesNotMatch(row, /undefined|NaN|null|\[object/, at);
    if (p.show) app.TutorData.answer(p.show);
    p.entries.filter((e) => !e.hold).map((e) => app.TutorData.apply(e)).reverse().forEach((e) => app.TutorData.undo(e));
    assert.equal(app.Store.exportJSON().replace(/"exported".*/, ''), before, at);
  }
});
