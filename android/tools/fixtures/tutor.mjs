// Ask tutor as the website works it: js/tutor.js with its checks and its data, on just enough of a page. What comes
// out is the chat, how its entries read, and what changed in the saved documents.
//
// tutor-answers.json has the messages, and what the app's model (Gemma 4 E2B, run by Google's engine on a computer)
// picked for each, mistakes included. A message without an answer stops this script with a list of what to ask it.
import { readFileSync } from 'node:fs';
import vm from 'node:vm';

const read = (name) => readFileSync(new URL(`../../../${name}`, import.meta.url), 'utf8');
const scripts = ['js/store.js', 'js/core.js', 'modules/meals/meals.js', 'js/modules/uni.js', 'modules/workouts/exercises.js', 'modules/workouts/workouts.js', 'modules/workouts/register.js', 'js/modules/meals.js',
  'modules/meals/food-names.js', 'modules/workouts/exercise-names.js', 'js/tutor-actions.js', 'js/tutor-data.js', 'js/tutor.js'].map((f) => new vm.Script(read(f), { filename: f }));
const { answers, sets } = JSON.parse(readFileSync(new URL('tutor-answers.json', import.meta.url), 'utf8'));
const plain = (v) => JSON.parse(JSON.stringify(v));
const same = (a, b) => JSON.stringify(a) === JSON.stringify(b);

class Element {
  constructor(tag) { Object.assign(this, { tag, children: [], attrs: {}, on: {}, className: '', text: '', value: '', style: {}, parentNode: null }); }
  get classList() { return { add: (c) => { this.className += ` ${c}`; }, toggle() {} }; }
  is(c) { return this.className.split(' ').includes(c); }
  get hidden() { return 'hidden' in this.attrs; }
  set hidden(on) { if (on) this.attrs.hidden = ''; else delete this.attrs.hidden; }
  setAttribute(name, value) { if (name === 'class') this.className = value; this.attrs[name] = String(value); }
  addEventListener(type, f) { (this.on[type] ??= []).push(f); }
  fire(type) { for (const f of this.on[type]) f({ preventDefault() {} }); }
  get firstChild() { return this.children[0]; }
  get lastChild() { return this.children.at(-1); }
  set textContent(text) { this.children = []; this.text = text; }
  set innerHTML(html) { this.children = [...html.matchAll(/<(svg|span)\b[^]*?<\/\1>/g)].map(([, tag]) => new Element(tag)); }
  appendChild(child) { this.children.push(child); child.parentNode = this; return child; }
  removeChild(child) { this.children = this.children.filter((c) => c !== child); }
  replaceWith(other) { const all = this.parentNode.children; all[all.indexOf(this)] = other; other.parentNode = this.parentNode; }
  all(test) { return this.children.flatMap((c) => [...(test(c) ? [c] : []), ...c.all(test)]); }
  querySelectorAll(what) { return this.all((e) => e.is(what.split('.').pop())); }
  querySelector(what) { return this.querySelectorAll(what)[0] ?? null; }
  contains() { return false; }
  focus() {}
}

/** The page at a time, with these documents. ask(text): what the model does with a message. */
function open(at, docs, ask) {
  const saved = new Map([['personal-dashboard.v1', JSON.stringify(docs.planner)], ['pd.meals.v1', JSON.stringify(docs.meals)]]);
  const page = {
    console, URL, clock: new Date(at).getTime(), CustomEvent: class {}, addEventListener() {}, dispatchEvent() {}, setTimeout: () => 0, clearTimeout() {}, matchMedia: () => ({ matches: true }), navigator: {},
    PDOnline: true, UNI_DATA: docs.uni,
    localStorage: { getItem: (k) => saved.get(k) ?? null, setItem: (k, v) => saved.set(k, String(v)), removeItem: (k) => saved.delete(k) }, sessionStorage: { getItem: () => null, setItem() {}, removeItem() {} },
    document: { currentScript: null, readyState: 'complete', body: new Element('body'), documentElement: new Element('html'), createElement: (tag) => new Element(tag), addEventListener() {} },
    Worker: class { postMessage(m) { if (m.do === 'ask') ask(m.text, (data) => this.onmessage({ data: { id: m.id, ms: 1200, ...data } })); } terminate() {} },
  };
  page.window = vm.createContext(page);
  vm.runInContext('{ const Real = Date; globalThis.Date = class extends Real { constructor(...a) { if (a.length) super(...a); else super(clock); } static now() { return clock; } }; }', page);
  for (const script of scripts.slice(0, -1)) script.runInContext(page);
  page.Store.load();
  scripts.at(-1).runInContext(page);
  const box = page.document.body;
  const part = (c) => box.querySelector(`.${c}`);
  const chat = () => JSON.parse(saved.get('pd.tutor.chat.v2') ?? '[]');
  return {
    page, chat, input: part('tt-composer').children[1], send: () => part('tt-composer').fire('submit'),
    /** The buttons of an entry, by the places of its message and of itself in it. */
    buttons(m, e) {
      const entries = chat()[m].entries;
      const count = (x) => (x.missing === 'food' ? x.options.length : 1);
      const order = [...entries.filter((x) => !x.hold), ...entries.filter((x) => x.hold)];
      const from = order.slice(0, order.indexOf(entries[e])).reduce((n, x) => n + (x.hold ? count(x) : 1), 0);
      return part('tt-list').children[m].all((x) => x.is('btn') && x.tag === 'button').slice(from);
    },
    number: (m) => part('tt-list').children[m].all((x) => x.is('tt-number'))[0],
    docs: () => ({ planner: JSON.parse(saved.get('personal-dashboard.v1')), meals: JSON.parse(saved.get('pd.meals.v1')) }),
    /** The chat with, for each message, how its entries read. */
    told: () => plain(chat().map((m) => ({ ...m, lines: m.entries?.map((e) => { const d = page.TutorData.describe(e); return [d.title, d.detail]; }) }))),
  };
}

/** What is different in [b]: the fields that changed and, of lists, what is new and what is gone. */
function changes(a, b) {
  if (Array.isArray(a) && Array.isArray(b)) return { new: b.filter((x) => !a.some((y) => same(x, y))), gone: a.filter((x) => !b.some((y) => same(x, y))) };
  if (!a || !b || typeof a !== 'object' || typeof b !== 'object') return b ?? null;
  return Object.fromEntries([...new Set([...Object.keys(a), ...Object.keys(b)])].filter((k) => !same(a[k], b[k])).map((k) => [k, changes(a[k], b[k])]));
}

/** New things get random ids: here they are called new1, new2… in the order they come up in the chat. */
function tidy(chat, ...rest) {
  const names = new Map();
  for (const e of chat.flatMap((m) => m.entries ?? [])) for (const id of [e.undo?.id, e.undo?.session, ...(e.undo?.ids ?? [])]) if (id && !names.has(id) && !/^[a-z]\d+$/.test(id)) names.set(id, `new${names.size + 1}`);
  return JSON.parse([...names].reduce((text, [id, name]) => text.replaceAll(`"${id}"`, `"${name}"`), JSON.stringify([chat.map(full), ...rest])));
}

/** Without the fields that say nothing. */
const full = (o) => Object.fromEntries(Object.entries(o).filter(([, v]) => v && !same(v, []) && !same(v, {})));

// ---------------------------------------------------------------- documents with a bit of everything

const ev = (id, title, date, start, end, more) => ({ id, title, date, start, end, category: 'uni', weekly: false, notes: '', ...more });
const task = (id, title, due, more) => ({ id, title, due, done: false, doneAt: null, category: 'personal', notes: '', created: '2026-12-01T10:00:00.000Z', ...more });
const eaten = (id, name, grams, kcal, protein, carbs, fat) => ({ id, name, grams, kcal, protein, carbs, fat });
const food = (id, name, kcal, protein, carbs, fat) => ({ id, name, kcal, protein, carbs, fat });
const docs = {
  planner: {
    schema: 1,
    events: [
      ev('e1', 'Redes de Computadores', '2026-09-15', '14:00', '16:00', { weekly: true }), ev('e2', 'Teste de Física', '2027-02-26', '09:00', '11:00'), ev('e3', 'Jantar de curso', '2027-02-17', '20:00', null, { category: 'meal' }),
      ev('e4', 'Aniversário da Rita', '2027-02-17', null, null, { category: 'personal' }), ev('e5', 'Entrega final', '2027-06-01', '09:00', '10:00', { notes: 'vale como exame' }),
    ],
    tasks: [
      task('t1', 'Entregar relatório de LBAW', '2027-02-18'), task('t2', 'Buy running shoes', null), task('t3', 'Pagar propinas', '2027-02-10'), task('t4', 'Calculus worksheet', '2027-02-16'),
      task('t5', 'Renovar o passe', '2027-03-01'), task('t6', 'Lavar o carro', '2027-02-15', { done: true, doneAt: '2027-02-15T18:00:00.000Z' }),
    ],
    notes: {},
    modules: { workout: {
      version: 1, unit: 'kg',
      sessions: [
        { id: 'w1', date: '2027-02-12', title: 'Push', notes: '', createdAt: 1000, exercises: [{ name: 'Bench press', sets: [{ reps: 8, weight: 60 }, { reps: 8, weight: 60 }, { reps: 6, weight: 62.5 }] }, { name: 'Prancha lateral', sets: [{ reps: 30, weight: 0 }] }] },
        { id: 'w2', date: '2027-02-15', title: '', notes: 'chuva', createdAt: 3000, exercises: [{ name: 'Running', sets: [{ km: 5.2, min: 27.5 }, { min: 10 }] }] },
        { id: 'w3', date: '2027-02-15', title: 'Pernas', notes: '', createdAt: 2000, exercises: [{ name: 'Squat', rest: 180, sets: [{ reps: 5, weight: 100 }] }] },
      ],
    } },
  },
  meals: {
    version: 1, goals: { kcal: 2500, protein: 150, carbs: 300, fat: 80, water: 2500 }, plan: { '2027-02-17': { lunch: [{ id: 'p1', kind: 'meal', mealId: 'm1' }] } }, shopping: {},
    customFoods: [food('c1', 'Barra caseira', 412.5, 20.25, 50, 12.04)],
    meals: [{ id: 'm1', name: 'Arroz com frango', items: [{ foodId: 'frango-assado', grams: 150 }, { foodId: 'rice-cooked', grams: 180.5 }] }, { id: 'm2', name: 'Papas de aveia', items: [{ foodId: 'oats', grams: 60 }, { foodId: 'milk-semi', grams: 250 }] }],
    log: {
      '2027-02-15': { dinner: [eaten('l1', 'Francesinha', 0, 1250.4, 60, 80.5, 70.2)] },
      '2027-02-16': { breakfast: [eaten('l2', 'Flocos de aveia', 60, 233.4, 10.1, 39.8, 4.1), eaten('l3', 'Banana', 120.5, 107, 1.3, 27.5, 0.4)], snack: [] },
    },
    water: { '2027-02-16': 750 }, body: { '2027-01-20': { weight: 79.4 }, '2027-02-02': { weight: 78.6, waist: 84 }, '2027-02-14': { weight: 78.1 } },
    profile: { sex: '', birthYear: null, height: null, activity: 1.375, goal: 'maintain', rate: 0.5, glass: 250 },
  },
  uni: {
    schema: 'uni/1', generated_at: '2027-02-16T09:00+00:00', events: [], sources: {},
    classes: [{ id: 'c1', course: 'ES', type: 'TP', room: 'B208', start: '2027-02-17T08:30+00:00', end: '2027-02-17T10:30+00:00' }],
    exams: [{ id: 'x1', course: 'LBAW', course_name: 'Laboratório de BD', start: '2027-02-24T14:00+00:00', end: '2027-02-24T16:00+00:00', all_day: false, rooms: ['B001'] }, { id: 'x2', course: null, course_name: 'Física I', start: '2027-03-01T00:00+00:00', end: '2027-03-02T00:00+00:00', all_day: true, rooms: [] }],
    deadlines: [{ id: 'd1', title: 'Inquérito', course: 'ES', due: '2027-02-19T18:00+00:00' }, { id: 'd2', title: 'Projeto', course: null, due: '2027-02-25T23:59+00:00' }],
  },
};
const inPounds = structuredClone(docs);
inPounds.planner.modules.workout.unit = 'lb';

// ---------------------------------------------------------------- what the app is compared with

const unanswered = new Set();
const calls = (list) => list.map(([name, args]) => ({ name, arguments: args ?? {} }));

/** Every message on its own. */
const messages = () => sets.map(({ at, tasks, messages: texts }) => {
  const these = structuredClone(docs);
  these.planner.tasks = tasks.map((title, i) => task(`t${i}`, title, null));
  return { at, tasks: these.planner.tasks, messages: texts.map((text) => {
    const app = open(at, these, (asked, answer) => { const { calls: picked, wrote } = answers[asked] ?? (unanswered.add(asked), { calls: [] }); answer({ is: 'answer', calls: calls(picked), text: wrote }); });
    app.input.value = text;
    app.send();
    const [chat, planner, meals] = tidy(app.told(), app.docs().planner, app.docs().meals);
    return full({ text, answer: chat[1], planner: changes(these.planner, planner), meals: changes(these.meals, meals) });
  }) };
});

/** A conversation, with the messages that each step changed. A step is a message, or: wait (minutes), tap ([message, entry], with option or typed), fails (what the model's engine says), stop. */
function play(steps, all = docs, at = '2027-02-16T14:05') {
  let how = {};
  let asked = [];
  let before = [];
  const app = open(at, all, (text, answer) => {
    asked.push(text);
    if (how.fails) return answer({ is: 'problem', why: 'answer', detail: how.fails });
    if (how.stop) return;
    const { calls: picked, wrote } = answers[text] ?? (unanswered.add(text), { calls: [] });
    answer({ is: 'answer', calls: calls(picked), text: wrote });
  });
  return steps.map((step) => {
    how = typeof step === 'string' ? { say: step } : step;
    asked = [];
    app.input.value = '';
    if (how.wait) app.page.clock += how.wait * 60e3;
    if (how.say) { app.input.value = how.say; app.send(); }
    if (how.stop) app.send();
    if (how.tap && !unanswered.size) {
      const button = app.buttons(...how.tap)[how.option ?? 0];
      if (how.typed != null) app.number(how.tap[0]).value = how.typed;
      button.fire('click');
    }
    const [chat, planner, meals] = tidy(app.told(), app.docs().planner, app.docs().meals);
    const changed = chat.map((m, i) => [i, m]).filter(([i, m]) => !same(m, before[i]));
    before = chat;
    return full({ ...how, asked, box: app.input.value, changed, planner: changes(all.planner, planner), meals: changes(all.meals, meals) });
  });
}

const FIRST = {
  chicken: 'ontem almocei 200g de frango com 150g de massa', eggs: '2 eggs for breakfast', water: 'bebi 2 copos de água', bench: 'bench press 3x8 at 60 kg', run: 'corri 5 km em 27 minutos', dentist: 'dentista na sexta às 15h',
  task: 'lembra-me de entregar o relatório na sexta', coffee: 'bebi um café', weight: 'pesei 78 kg', today: 'o que tenho hoje?', held: 'bench press 3x8',
};
const THEN = {
  chicken: ['afinal eram 300 g de frango', 'afinal eram 300 g', 'era hoje', 'não, foi ao jantar', 'tira a massa', 'apaga isso', 'apaga o café', 'era peru, não frango', 'e também um café', 'comi uma maçã', 'muda o frango para 250g'],
  eggs: ['actually it was 3', 'sorry, it was yesterday', 'the same for dinner', 'and a banana', 'it was great', 'make it 100 g', 'uma maçã', 'thanks'],
  water: ['afinal foram 3', 'mais um copo', 'não, foi meio litro', 'tira a água'], bench: ['it was 65 kg', 'afinal foram 4x8', 'delete the bench press', 'and squats 5x5 at 100 kg'], run: ['foram 6 km', 'foi ontem', 'e depois pesei 77,8 kg'],
  dentist: ['muda para as 16h', 'é no sábado', 'cancela o dentista', 'e no sábado jantar com a Ana às 20h'], task: ['afinal é para quinta', 'não, amanhã', 'e de ligar à avó'], coffee: ['another one', 'o mesmo de ontem'], weight: ['era 77,5'],
  today: ['e amanhã?', 'and on friday?', 'e a água?'], held: ['65 kg', 'it was 65 kg'],
};
const plays = () => [
  ...Object.entries(THEN).flatMap(([k, list]) => list.map((then) => play([FIRST[k], then]))),
  // taps on what is in the chat, and Undo in words
  play([FIRST.chicken, { tap: [1, 1] }, { tap: [1, 1] }, { tap: [1, 0] }, 'desfaz', 'undo that', 'Undo.']),
  play([FIRST.held, { tap: [1, 0], typed: 'x' }, { tap: [1, 0], typed: '62,5' }, { tap: [1, 0] }, { tap: [1, 0] }]),
  play([FIRST.eggs, FIRST.water, FIRST.run, FIRST.bench, FIRST.dentist, FIRST.task, 'desfaz', 'desfaz', { tap: [9, 0] }, 'desfaz', 'desfaz', 'desfaz', 'desfaz', 'desfaz', 'desfaz']),
  play(['comi uma francesinha com molho', 'had a yerba mate', { tap: [1, 1], option: 1 }, { tap: [1, 1] }]),
  play(['comi arroz com frango ao almoço', { tap: [1, 0] }, 'comi 100 g de papas de aveia', 'uma barra caseira']),
  play(['paguei as propinas', { tap: [1, 0] }, { tap: [1, 0] }, 'done with the calculus worksheet']),
  // a weight that was corrected since stays
  play([FIRST.weight, 'hoje pesei 77,2 kg', { tap: [1, 0] }, { tap: [3, 0] }]),
  // questions of the tutor, and answers to them
  play(['log my workout', FIRST.bench]), play(['log my workout', 'what do I have tomorrow?']),
  // too late to go on from, or to correct
  play([FIRST.eggs, { wait: 40, say: 'and a banana' }, { wait: 13 * 60, say: 'actually it was 3' }]),
  // the model's trouble
  play([FIRST.eggs, { say: FIRST.water, fails: 'CANCELLED: out of memory' }, FIRST.water, { say: FIRST.run, stop: true }, FIRST.run]),
  // what is on the pages already, to another day or meal
  play(['Aquilo que esta na pagina de comida muda para ontem', { tap: [1, 0] }, { tap: [1, 0] }, 'não, para anteontem', 'desfaz']),
  play([FIRST.eggs, FIRST.water, 'move everything on the food page to yesterday', { tap: [1, 0] }, { tap: [5, 0] }]),
  play(['passa o pequeno-almoço de hoje para o jantar de ontem', 'muda a banana para o lanche', 'muda a banana de ontem para hoje', 'desfaz', 'desfaz']),
  play(['muda o treino de ontem para hoje', 'apaga isso', 'muda o treino de hoje para ontem', 'muda o almoço para ontem', 'muda a água para ontem']),
  play(['muda a comida para amanhã', { tap: [1, 0] }, { tap: [1, 0] }]), play(['muda tudo para ontem', 'a comida', FIRST.coffee]),
  // pounds and miles
  play([FIRST.bench, FIRST.run, 'ran 3 miles in 25 min', 'foram 30 minutos', { tap: [1, 0] }], inPounds),
];

/** Every look-up, on a day of its own or without one. */
const lookUps = () => ['2027-02-16T14:05', '2027-02-21T23:30'].flatMap((at) => {
  const { page } = open(at, docs);
  const what = ['schedule', 'tasks', 'deadlines', 'exams', 'food', 'water', 'weight', 'workouts'];
  const asked = [null, '2027-02-15', '2027-02-16', '2027-02-17', '2027-02-26', '2025-12-31'].flatMap((date) => what.map((w) => ({ what: w, date, week: false, next: false })))
    .concat([{ what: 'schedule', date: null, week: true, next: false }, { what: 'schedule', date: null, week: true, next: true }, { what: 'deadlines', date: null, week: true, next: true }]);
  return asked.map((q) => ({ at, asked: q, found: plain(page.TutorData.answer(q)) }));
});

/** Called once the time zone is set. */
export default function tutorPages() {
  const all = { docs, inPounds: inPounds.planner, answers, messages: messages(), plays: plays(), lookUps: lookUps() };
  if (unanswered.size) throw new Error(`No answer from the model yet for:\n${[...unanswered].map((t) => JSON.stringify(t)).join('\n')}`);
  return all;
}
