// The steps around the tutor's model (js/tutor-assistant.js), without the model: what it is shown, and what is made of what it picks.
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import vm from 'node:vm';

const context = vm.createContext({});
for (const file of ['modules/meals/food-names.js', 'js/tutor-actions.js', 'js/tutor-assistant.js']) vm.runInContext(readFileSync(new URL(`../../${file}`, import.meta.url), 'utf8'), context, { filename: file });
const { TutorAssistant: S, MealFoodNames: names } = context;
const plain = (value) => JSON.parse(JSON.stringify(value));

const foods = [['arroz-branco', 'Arroz branco, cozido', 130], ['massa', 'Massa, cozida', 158], ['pao', 'Carcaça / papo-seco', 275], ['fiambre', 'Fiambre', 145], ['cafe', 'Café expresso', 9]].map(([id, name, kcal]) => ({ id, name, kcal, builtin: id in names.names }));
// The food list of the app, as far as this test needs it.
const env = { findFood: (text, unit) => names.findAll(text, foods, unit), gramsFor: names.gramsFor };
const food = (key, name, date, slot, grams) => ({ key, name, date, slot, grams, kcal: grams });
const board = {
  today: '2026-12-31', now: 1422, recent: [],
  food: [food('k1', 'Pudim Proteico', '2026-12-31', 'breakfast', 100), food('k2', 'Fiambre', '2026-12-31', 'dinner', 40), food('k3', 'Arroz branco, cozido', '2026-12-31', 'dinner', 150),
    food('k4', 'Massa, cozida', '2026-12-31', 'dinner', 180), food('k5', 'Arroz branco, cozido', '2026-12-31', 'dinner', 150), food('k6', 'Banana', '2026-12-30', 'breakfast', 120)],
  eaten: [{ date: '2026-12-31', kcal: 1230, protein: 87, carbs: 129, fat: 38 }, { date: '2026-12-30', kcal: 540, protein: 28, carbs: 80, fat: 12 }],
  goals: { kcal: 2200, protein: 150, carbs: 250, fat: 70 }, water: [{ date: '2026-12-31', ml: 750 }], waterGoal: 2500, weight: [{ date: '2026-12-28', kg: 78.1 }],
  tasks: [{ key: 't-rent', title: 'Pagar propinas', due: '2026-12-20' }, { key: 't-report', title: 'Entregar relatório de LBAW', due: '2027-01-04' }],
  events: [{ key: 'e-lunch', title: 'Almoço de família', date: '2027-01-01', start: '13:00', end: '15:00' }, { key: 'e-class', title: 'Redes de Computadores', date: '2027-01-04', start: '14:00', end: '16:00', weekly: true },
    { key: null, title: 'LBAW TP · B208', date: '2027-01-05', start: '10:00', end: '12:00' }],
  workouts: [{ key: 'w1', date: '2026-12-30', title: 'Push', sets: 'Bench press 2 × 8 at 60 kg' }]
};
/* What he wrote, and what the model picked for it. */
const edits = (text, calls, more = {}) => plain(S.edits([calls].flat(), text, { ...board, recent: more.recent || [] }, env, more.chat || [])).entries;
const call = (name, args) => ({ name, arguments: args });

test('everything he ate goes to another day, however the model and he name it', () => {
  const all = ['k1', 'k2', 'k3', 'k4', 'k5'];
  for (const [text, args] of [
    ['What i eat today transfer to day 30', { what: 'f1,f2,f3,f4,f5', from: 'today', to: '30' }],
    ['Aquilo que esta na pagina de comida muda para ontem', { what: 'f1', from: 'today', to: 'yesterday' }],
    ['isto foi tudo ontem', { what: 'food', from: 'today', to: 'yesterday' }],
    ['isto foi tudo ontem', { what: 'f6', from: 'yesterday', to: 'today' }]
  ]) {
    const [entry, more] = edits(text, call('move', args));
    assert.equal(more, undefined, text);
    assert.deepEqual([entry.type, entry.data.from, entry.data.date, entry.data.foods, entry.hold], ['move', '2026-12-31', '2026-12-30', all, undefined], text);
  }
  // "Not today" is no second move, back again.
  assert.equal(edits('isto tudo foi ontem nao hoje', [call('move', { what: 'f1', to: 'yesterday' }), call('move', { what: 'f6', to: 'today' })]).length, 1);
});

test('"passa" moves, and only "passas" are raisins', () => {
  const raisins = [{ id: 'passas', name: 'Uvas-passas', kcal: 299, builtin: true }];
  assert.deepEqual(plain(names.mentioned('passa o almoço para ontem', raisins)), []);
  assert.equal(names.mentioned('comi 20 g de passas', raisins).length, 1);
});

test('one thing is changed, moved or deleted by its name', () => {
  assert.deepEqual(edits('a massa foram 250g', call('change', { id: 'f4', amount: 250 }))[0].data, { kind: 'food', id: 'k4', title: 'Massa, cozida', date: '2026-12-31', set: { grams: 250 }, slot: 'dinner', was: { grams: 180 } });
  assert.deepEqual(edits('corta o fiambre para metade', call('change', { id: 'f2', amount: 1 }))[0].data.set, { grams: 20 });
  // The model picked the wrong one; he named it.
  assert.equal(edits('tira o fiambre', call('delete', { what: 'f4' }))[0].data.id, 'k2');
  assert.deepEqual(edits('o almoço de familia começa as 13h30', call('change', { id: 'e1', start: '13:30' }))[0].data.set, { start: '13:30', end: '15:30' });
  assert.deepEqual(edits('já paguei as propinas', call('complete_task', { id: 't1' })), [{ type: 'done', data: { id: 't-rent', title: 'Pagar propinas' } }]);
  assert.deepEqual(edits('adia as propinas para segunda', call('move', { what: 't1', to: '2026-12-29' }))[0].data.set, { due: '2027-01-04' }); // his day, not the model's
  assert.deepEqual(edits('põe as propinas para amanhã', call('complete_task', { id: 't1' }))[0].data.set, { due: '2027-01-01' });        // not finished at all
});

test('what was just said tells which one, and the newest of two is meant', () => {
  const chat = [{ who: 'user', text: 'comi arroz' }, { who: 'you', text: 'Registei o arroz. Added: Arroz branco, cozido · 150 g' }];
  assert.equal(edits('200g', call('change', { id: 'f3', amount: 200 }), { chat, recent: ['k5'] })[0].data.id, 'k5');
  assert.deepEqual(edits('Undo that and register that on yesterday', call('move', { what: 'f4', to: 'yesterday' }), { chat, recent: ['k5'] })[0].data.foods, ['k5']);
  assert.deepEqual(edits('muda para 400g', call('move', { what: 'f3' }), { chat, recent: ['k5'] })[0].data.set, { grams: 400 });
});

test('"delete that" is what was just said, never the whole day', () => {
  const chat = [{ who: 'user', text: 'põe o almoço de família às 14h' }, { who: 'you', text: 'Changed: Almoço de família' }], all = call('delete', { what: 'f1', day: 'today' });
  assert.deepEqual(edits('apaga isso', all, { chat, recent: ['e-lunch'] }).map((e) => e.data.id), ['e-lunch']);
  assert.ok(edits('apaga isso', all).every((e) => e.hold));
  assert.equal(edits('apaga tudo o que comi hoje', all).filter((e) => !e.hold).length, 5);
  assert.deepEqual(edits('remove everything I ate yesterday', call('move', { what: 'f6', from: 'yesterday', to: 'today' })).map((e) => [e.type, e.data.id]), [['delete', 'k6']]);
});

test('"also" copies, and the first ones stay', () => {
  const [entry] = edits('copia o pequeno almoço de ontem para hoje', call('move', { what: 'f6', from: 'yesterday', to: 'today', to_meal: 'breakfast' }));
  assert.deepEqual([entry.type, entry.data.foods, entry.data.date, entry.hold], ['copy', ['k6'], '2026-12-31', undefined]);
});

test('what is doubtful waits for a tap, and what is not there is left alone', () => {
  assert.equal(edits('mete a carne no almoço', call('move', { what: 'f2', to_meal: 'lunch' }))[0].hold, 'Is this the right one?');
  assert.equal(edits('o fiambre estava bom', call('delete', { what: 'f2' }))[0].hold, 'Delete this?');
  assert.equal(edits('apaga redes de computadores', call('delete', { what: 'e2' }))[0].hold, 'This repeats every week. Delete all of them?');
  assert.deepEqual(edits('apaga o teste de quimica', call('delete', { what: 'e9' })), []);
  assert.deepEqual(edits('volta atras', ['f1', 'f2', 'f3', 'f4'].map((what) => call('move', { what, to: 'yesterday' }))), []); // pointing at everything is understanding nothing
  assert.deepEqual(edits('muda o fiambre', [call('change', {}), call('delete', null), call('fly', { to: 'the moon' }), call('move', { what: 7 })]), []);
});

test('what a message wants: the model’s word, unless his words say otherwise', () => {
  const sorted = (word, text, chat = []) => S.sorted(word, text, board, env, chat);
  assert.equal(sorted('NEW', 'comi uma banana'), 'new');
  assert.equal(sorted(' chat\n', 'obrigado'), 'chat');
  assert.equal(sorted('no idea', 'comi uma banana'), 'new');
  assert.equal(sorted('NEW', 'can i eat a pizza tonight'), 'ask');
  assert.equal(sorted('EDIT', 'tenho comida repetida hoje?'), 'ask');
  assert.equal(sorted('EDIT', 'podes apagar o café?'), 'edit');
  assert.equal(sorted('UNDO', 'Undo that and register that on yesterday'), 'edit');
  assert.equal(sorted('NEW', 'o almoço de familia começa as 13h30'), 'edit');
  assert.equal(sorted('NEW', '200g', [{ who: 'user', text: 'comi arroz' }]), 'edit');
});

test('the model sees his data, and the language to answer in', () => {
  const ask = (text, kind = 'ask', ...more) => S.talkText(kind, text, [], board, ...more);
  const told = ask('quanta proteina me falta');
  for (const part of ['Thursday 31 December 2026, 23:42', '1230 kcal of the 2200 kcal goal, so 970 kcal left', '87 g of the 150 g goal, so 63 g left', 'Pagar propinas (overdue, was due Sun 20 Dec)', 'Tomorrow, Fri 1 Jan: 13:00-15:00 Almoço de família', 'LBAW TP', 'Answer in European Portuguese']) assert.ok(told.includes(part), part);
  assert.ok(ask('how much protein is left').includes('Answer in English'));
  assert.ok(!ask('bom dia', 'chat').includes('Pagar propinas'));
  assert.ok(ask('quanto é 15% de 80').includes('15% de 80 = 12'));
  assert.ok(ask('apaga o fiambre', 'done', ['Deleted: Fiambre · From dinner today'], [], '').includes('"Apaguei"'));
  assert.ok(!S.editText('apaga isso', [], board).includes('LBAW TP')); // a class from SIGARRA can't be changed
  // However much there is, it has to fit in what the model can read.
  const full = { ...board, food: Array.from({ length: 200 }, (_, i) => food('x' + i, 'Uma comida com um nome mesmo muito comprido ' + i, '2026-12-31', 'dinner', 100)), tasks: Array.from({ length: 200 }, (_, i) => ({ key: 'y' + i, title: 'Uma tarefa com um nome mesmo muito comprido ' + i, due: null })) };
  assert.ok(S.talkText('ask', 'o que tenho hoje', [], full).length < 3600);
  assert.ok(S.editText('apaga isso', [], full).length < 3600);
});

test('it can’t say that it did something when nothing was done', () => {
  assert.equal(S.spoken('Já apaguei o arroz. Queres mais alguma coisa?', false), 'Queres mais alguma coisa?');
  assert.equal(S.spoken("I've logged your pizza.", false), '');
  assert.equal(S.spoken('Apaguei o arroz.', true), 'Apaguei o arroz.');
  assert.equal(S.spoken('**Corriste** 5.2 km em 27.5 min.', false), 'Corriste 5.2 km em 27.5 min.');
});

test('the food list knows Portuguese dishes, also misspelled, and the words that the model misspells', () => {
  const run = vm.createContext({});
  for (const file of ['modules/meals/food-names.js', 'js/tutor-actions.js', 'js/tutor-assistant.js']) vm.runInContext(readFileSync(new URL(`../../${file}`, import.meta.url), 'utf8'), run);
  const rows = [...readFileSync(new URL('../../modules/meals/meals.js', import.meta.url), 'utf8').matchAll(/^ {6}\['([a-z0-9-]+)', '(.*?)', ([\d.]+), ([\d.]+), ([\d.]+), ([\d.]+)\]/gm)];
  const list = rows.map(([, id, name, kcal, protein, carbs, fat]) => ({ id, name, kcal: +kcal, protein: +protein, carbs: +carbs, fat: +fat, builtin: true }));
  const N = run.MealFoodNames, T = run.TutorAssistant;
  const real = { ...env, today: '2026-12-31', now: 1422, tasks: [], glass: 250, used: [], unit: 'kg', findExercise: () => null, findFood: (text, unit) => N.findAll(text, list, unit), mentioned: (text) => N.mentioned(text, list), gramsFor: N.gramsFor };
  for (const [said, id] of [['leitao', 'leitao'], ['Leitão', 'leitao'], ['porco bebé', 'leitao'], ['francesina', 'francesinha'], ['rojões', 'porco-rojoes'], ['arroz de cabidela', 'cabidela'], ['pataniscas', 'pataniscas'], ['bolo rei', 'bolo-rei']]) {
    assert.equal(N.find(said, list).food?.id, id, said);
  }
  const [logged] = run.TutorActions.plan([{ name: 'log_food', arguments: { day: 'today', meal: 'dinner', items: [{ food: 'Leiteo', quantity: 1, unit: 'piece' }] } }], 'jantei leitão', real, '').entries;
  assert.deepEqual([logged.data.food, logged.hold], ['leitao', undefined]);

  // What only makes sense after what was said before.
  const chat = [{ who: 'user', text: 'quantas calorias tem uma francesinha?' }, { who: 'you', text: 'Tem 1380 kcal.' }];
  assert.equal(T.whole('comi uma', chat, real), 'comi uma Francesinha');
  assert.equal(T.whole('comi uma maçã', chat, real), 'comi uma maçã');
  assert.equal(T.whole('Leitão', [], real), 'comi Leitão');
  for (const no of ['leitão?', 'comprar leite', 'não quero arroz', 'obrigado', 'estou com sono']) assert.equal(T.bareFood(no, real), false, no);
  const waiting = { type: 'food', data: { date: '2026-12-30', slot: 'dinner', count: 1, unit: 'piece', name: 'Bacorinho' } };
  assert.deepEqual(plain(T.meant('é porco bebé', waiting, real)).data, { date: '2026-12-30', slot: 'dinner', count: 1, unit: 'piece', name: 'Leitão assado', food: 'leitao', grams: 200, kcal: 600 });
  assert.equal(T.meant('e 200 g de arroz', waiting, real), null);

  // Numbers come from the list and the day, not from the model.
  const ask = (text, more = {}) => T.talkText('ask', text, more.chat || [], { ...board, ...more }, [], [], '', real);
  assert.match(ask('quantas calorias tem uma francesinha?'), /Francesinha: one portion \(600 g\) has 1380 kcal/);
  assert.match(ask('e um pastel de nata?', { chat }), /Pastel de nata.*180 kcal/);
  assert.match(ask('quantas calorias me faltam?'), /Calories today: 1230 kcal eaten, the goal is 2200 kcal\. 970 kcal left/);
  assert.match(ask('posso comer uma francesinha?'), /970 kcal are left, so one portion goes 410 kcal over/);
  assert.match(ask('quantas calorias tem isso?', { recent: ['k2'] }), /\[They mean this, and not the whole day\]\nFiambre 40 g: 40 kcal/);

  assert.match(ask('quantos dias faltam para o relatório de LBAW?'), /LBAW is Mon 4 Jan, in 4 days/);

  // "Apaga a sopa" never means everything he ate, whatever the model picks.
  const all = { what: 'food', day: 'today' }, change = (text, name = 'delete', args = all) => plain(T.edits([call(name, args)], text, board, real, []).entries);
  assert.deepEqual(change('apaga a sopa'), []);
  assert.deepEqual(change('passa a sopa para ontem', 'move', { what: 'food', to: 'yesterday' }), []);
  assert.deepEqual(change('apaga o fiambre').map((e) => e.data.id), ['k2']);
  assert.equal(change('apaga a comida de hoje').length, 5);
  assert.ok(change('apaga a comida de hoje').every((e) => !e.hold));
  assert.deepEqual(change('apaga o pequeno-almoço').map((e) => e.data.id), ['k1']);
  assert.deepEqual(change('apaga a pizza', 'delete', { what: 'f1' }), []);
  assert.ok(change('apaga aquilo').every((e) => e.hold));
  assert.equal(T.sorted('EDIT', 'comi sopa', board, real, []), 'new');
  assert.equal(T.sorted('EDIT', 'comi 200g de massa, não 180', board, real, []), 'edit');

  // An estimate has to add up, and only ever is something to tap.
  assert.deepEqual(plain(T.guessed('kcal=250 protein=15 carbs=30 fat=15 portion=100', { data: { name: 'Maranhos', count: 200, unit: 'g' } })), { name: 'Maranhos', grams: 200, kcal: 630, estimate: { kcal: 315, protein: 15, carbs: 30, fat: 15 } });
  assert.equal(T.guessed('none', { data: { name: 'Carro' } }), null);
});
