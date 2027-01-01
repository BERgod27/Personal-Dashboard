// What the tutor should do with a message: examples for every step that the model takes, in the exact words that the app
// gives it. What can be checked is checked with the app's own rules, and a wrong example stops the script.
//   node examples.mjs > /tmp/examples.json     then render.py
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { A, S, N, FOODS, TASKS, food, env, dashboard, dice, eat, line, plain, setups } from './app.mjs';

const d = dice(20270101), train = [], user = (text) => ({ who: 'user', text }), you = (text) => ({ who: 'you', text });
const add = (step, text, answer, more = {}) => train.push({ step, text, ...(Array.isArray(answer) ? { calls: answer } : { answer }), ...more });
const call = (name, args = {}) => ({ name, arguments: args });
const flat = A.flat;
const problems = [], right = (text, test) => { try { test(); } catch (e) { problems.push(`"${text}": ${e.message.split('\n').slice(0, 9).join(' ').slice(0, 420)}`); } };

// How people name food: the words, one of it with its article, and the app's food.
const PT = [['francesinha', 'uma francesinha', 'francesinha'], ['bifana', 'uma bifana', 'bifana'], ['prego no pão', 'um prego no pão', 'prego'], ['bitoque', 'um bitoque', 'bitoque'], ['caldo verde', 'um caldo verde', 'caldo-verde'], ['canja', 'uma canja', 'canja'],
  ['sopa de legumes', 'uma sopa de legumes', 'soup-veg'], ['bacalhau à brás', 'um bacalhau à brás', 'bacalhau-bras'], ['bacalhau com natas', 'um bacalhau com natas', 'bacalhau-natas'], ['arroz de pato', 'um arroz de pato', 'arroz-pato'], ['arroz de marisco', 'um arroz de marisco', 'arroz-marisco'],
  ['feijoada', 'uma feijoada', 'feijoada'], ['cozido à portuguesa', 'um cozido à portuguesa', 'cozido'], ['leitão', 'leitão', 'leitao'], ['rojões', 'rojões', 'porco-rojoes'], ['alheira', 'uma alheira', 'alheira'], ['febras', 'febras', 'porco-febras'], ['entremeada', 'entremeada', 'porco-entremeada'],
  ['secretos', 'secretos', 'porco-secretos'], ['picanha', 'picanha', 'vaca-picanha'], ['moelas', 'moelas', 'moelas'], ['tripas', 'tripas', 'tripas'], ['dourada', 'uma dourada', 'dourada'], ['robalo', 'um robalo', 'robalo'], ['polvo', 'polvo', 'polvo'], ['lulas', 'lulas', 'lulas'], ['pescada', 'pescada', 'pescada'],
  ['pastel de nata', 'um pastel de nata', 'pastel-nata'], ['bola de berlim', 'uma bola de berlim', 'bola-berlim'], ['bolo de arroz', 'um bolo de arroz', 'bolo-arroz'], ['arroz doce', 'um arroz doce', 'arroz-doce'], ['papo-seco', 'um papo-seco', 'papo-seco'], ['broa', 'uma broa', 'broa'],
  ['requeijão', 'requeijão', 'requeijao'], ['queijo fresco', 'um queijo fresco', 'cheese-fresh'], ['presunto', 'presunto', 'presunto'], ['chouriço', 'chouriço', 'chourico'], ['grelos', 'grelos', 'grelos'], ['tremoços', 'tremoços', 'tremocos'], ['galão', 'um galão', 'coffee-milk'], ['meia de leite', 'uma meia de leite', 'meia-de-leite'],
  ['peito de frango', 'um peito de frango', 'chicken-breast'], ['arroz', 'arroz', 'rice-cooked'], ['massa', 'massa', 'pasta-cooked'], ['batata cozida', 'uma batata cozida', 'potato-boiled'], ['batata doce', 'uma batata doce', 'sweet-potato'], ['ovo', 'um ovo', 'egg'], ['banana', 'uma banana', 'banana'], ['maçã', 'uma maçã', 'apple'],
  ['iogurte grego', 'um iogurte grego', 'yogurt-greek'], ['aveia', 'aveia', 'oats'], ['skyr', 'um skyr', 'skyr'], ['atum', 'uma lata de atum', null], ['salmão', 'salmão', 'salmon'], ['peito de peru', 'peito de peru', 'turkey-breast'], ['cerveja', 'uma cerveja', 'cerveja'], ['pera', 'uma pera', 'pera'], ['laranja', 'uma laranja', 'orange'], ['grão', 'grão', 'chickpeas'],
].filter(([, , id]) => id && FOODS.some((f) => f.id === id));
const EN = [['chicken breast', 'a chicken breast', 'chicken-breast'], ['rice', 'some rice', 'rice-cooked'], ['pasta', 'some pasta', 'pasta-cooked'], ['salmon', 'some salmon', 'salmon'], ['oats', 'some oats', 'oats'], ['banana', 'a banana', 'banana'], ['apple', 'an apple', 'apple'], ['egg', 'an egg', 'egg'], ['greek yogurt', 'a greek yogurt', 'yogurt-greek'],
  ['sweet potato', 'a sweet potato', 'sweet-potato'], ['custard tart', 'a custard tart', 'pastel-nata'], ['orange', 'an orange', 'orange'], ['almonds', 'some almonds', 'almonds'], ['skyr', 'a skyr', 'skyr'], ['francesinha', 'a francesinha', 'francesinha']].filter(([, , id]) => FOODS.some((f) => f.id === id));
for (const [name, , id] of [...PT, ...EN]) assert.equal(N.find(name, FOODS, 'piece').food?.id, id, `the app knows ${name} as something else`);
const WEIGHED = PT.filter(([, one]) => !/galão|meia de leite|cerveja|sopa|caldo|canja|ovo/.test(one)), COUNTED = PT.filter(([name, one]) => one !== name);
// "O arroz", "a banana", "os brócolos": the article of a name, by its first word.
const HER = /^(banana|maçã|pera|laranja|alface|amêndoas|nozes|granola|manteiga|feijoada|sopa|massa|batata|batata-doce|bolacha|francesinha|omelete|dourada|febras|canja|consulta|reunião|entrevista|lasanha)$/i, MANY = /^(brócolos|amêndoas|nozes|febras|flocos)$/i;
const the = (name) => { const w = name.split(' ')[0].toLowerCase(); return `${HER.test(w) ? 'a' : 'o'}${MANY.test(w) ? 's' : ''} ${name}`; };
const MEALS_PT = { breakfast: ['ao pequeno-almoço', 'no pequeno almoço'], lunch: ['ao almoço', 'no almoço'], snack: ['ao lanche', 'no lanche'], dinner: ['ao jantar', 'no jantar'] };
const MEALS_EN = { breakfast: ['for breakfast'], lunch: ['for lunch'], snack: ['as a snack'], dinner: ['for dinner'] };
const SLOTS = Object.keys(MEALS_PT);
// A subject that is over: it may not colour the answer to what comes after it.
const EARLIER = [[user('comi uma maçã'), you('Registei a maçã no lanche.')], [user('quantas calorias tem uma bifana?'), you('Uma bifana tem cerca de 360 kcal.')], [user('bebi 2 copos de água'), you('Registei 500 ml de água.')], [user('estou cansado'), you('Percebo, descansa um bocado.')],
  [user('o que tenho amanhã?'), you('Amanhã não tens nada no calendário.')], [user('I ran 5 km'), you('Nice, I logged your 5 km run.')], [user('passa o almoço para ontem'), you('Mudei o almoço para ontem.')], [user('dá-me uma ideia para o lanche'), you('Um iogurte grego com uma banana.')],
  [user('corri 7 km'), you('Registei a corrida de 7 km.')], [user('thanks'), you('Anytime!')]];
const before = (p = 0.4) => (d.chance(p) ? d.one(EARLIER) : []);
// As it is typed on a phone: no capitals, and now and then no accents.
const typed = (s) => { let t = s; if (d.chance(0.45)) t = t.normalize('NFD').replace(/[\u0300-\u036f]/g, ''); if (d.chance(0.25)) t = t.charAt(0).toUpperCase() + t.slice(1); return t; };

/* ---------- log: something new ---------- */

function log(text, calls, check, b = dashboard(d)) {
  const t = typed(text), plan = plain(A.plan(calls, t, env(b), ''));
  if (check) right(t, () => { assert.ok(plan.entries.length && plan.entries.every((e) => !e.hold), `it gives ${JSON.stringify(plan)}`); check(plan.entries, b); });
  add('log', t, calls);
  return { b, t, entries: plan.entries };
}
const logged = [];
const keep = (x, lang) => { if (x.entries.length) logged.push({ ...x, lang }); };
const item = (name, quantity, unit) => ({ food: name, quantity, unit });
const dayIn = (pt) => d.one(pt ? [['', undefined], ['', undefined], ['', undefined], ['ontem ', 'yesterday'], ['hoje ', 'today']] : [['', undefined], ['', undefined], ['', undefined], [' yesterday', 'yesterday'], [' today', 'today']]);
const withDay = (args, day) => (day ? { ...args, day } : args);
const ids = (...want) => (entries) => assert.deepEqual(entries.map((e) => e.data.food).sort(), want.sort());

for (const [name, one, id] of COUNTED) {   // every Portuguese dish at least once
  const slot = d.one(SLOTS), [when, day] = dayIn(true), verb = when ? 'comi' : d.one(['comi', 'comi', 'acabei de comer']);
  keep(log(d.one([`${when}${verb} ${one} ${d.one(MEALS_PT[slot])}`, `${when}${d.one(MEALS_PT[slot])} comi ${one}`]), [call('log_food', withDay({ meal: slot, items: [item(name, 1, 'piece')] }, day))], ids(id)), 'pt');
}
for (const [name, , id] of WEIGHED) {
  const g = d.int(4, 35) * 10, slot = d.one(['lunch', 'dinner']), [when, day] = dayIn(true), v = slot === 'lunch' ? 'almocei' : 'jantei';
  keep(log(d.one([`${when}${v} ${g}g de ${name}`, `${when}${v} ${g} g de ${name}`, `${when}comi ${g} gramas de ${name} ${d.one(MEALS_PT[slot])}`]), [call('log_food', withDay({ meal: slot, items: [item(name, g, 'g')] }, day))], ids(id)), 'pt');
}
for (let i = 0; i < 16; i++) {   // more than one thing at once
  const [a, b, c] = d.some(WEIGHED, 3), g = d.int(8, 30) * 10, h = d.int(6, 25) * 10, slot = d.one(['lunch', 'dinner']);
  log(`${slot === 'lunch' ? 'almocei' : 'jantei'} ${g}g de ${a[0]}, ${h}g de ${b[0]} e ${c[1]}`, [call('log_food', { meal: slot, items: [item(a[0], g, 'g'), item(b[0], h, 'g'), item(c[0], 1, 'piece')] })], ids(a[2], b[2], c[2]));
}
for (const [name, one, id] of EN) {
  const slot = d.one(SLOTS), [when, day] = dayIn(false), g = d.int(6, 30) * 10, weigh = d.chance(0.5);
  keep(log(weigh ? `had ${g}g of ${name} ${MEALS_EN[slot][0]}${when}` : `${d.one(['had', 'I ate', 'just had'])} ${one} ${MEALS_EN[slot][0]}${when}`, [call('log_food', withDay({ meal: slot, items: [weigh ? item(name, g, 'g') : item(name, 1, 'piece')] }, day))], ids(id)), 'en');
}
for (const [text, ml] of [['bebi um copo de água', 250], ['bebi 3 copos de água', 750], ['bebi 1 litro e meio de água', 1500], ['já bebi 600 ml de água', 600], ['drank 400 ml of water', 400], ['had two glasses of water', 500], ['mais meio litro de água', 500], ['bebi 330 ml de água', 330]])
  keep(log(text, [call('log_water', { ml })], ([e]) => assert.equal(e.data.ml, ml)), /drank|had/.test(text) ? 'en' : 'pt');
const near = (kg) => { const b = dashboard(d); b.weight = [{ date: A.addDays(b.today, -3), kg: kg + 0.4 }]; return b; };
for (const [text, kg] of [['hoje peso 74,6', 74.6], ['pesei-me agora e deu 71.3 kg', 71.3], ['weighed 80.2 this morning', 80.2], ['estou com 76,8 kg', 76.8], ['my weight is 69.4 kg', 69.4]])
  keep(log(text, [call('log_weight', { kg, ...(/hoje|this morning/.test(text) ? { day: 'today' } : {}) })], ([e]) => assert.equal(e.data.kg, kg), near(kg)), /weigh/.test(text) ? 'en' : 'pt');
const LIFTS = [['supino', 'Bench press'], ['agachamento', 'Squat'], ['peso morto', 'Deadlift'], ['remada', null], ['prensa', null], ['bench press', 'Bench press'], ['squats', 'Squat'], ['lat pulldown', null], ['bicep curls', null], ['shoulder press', null], ['elevações laterais', null], ['hip thrust', null]];
for (const [name] of LIFTS) {
  const sets = d.int(3, 5), reps = d.one([5, 6, 8, 10, 12]), kg = d.int(4, 24) * 5, en = /s$|press|down/.test(name) && !/elev/.test(name);
  keep(log(en ? d.one([`did ${name} ${sets}x${reps} at ${kg}kg`, `${name} ${sets}x${reps} ${kg}kg`]) : d.one([`fiz ${name} ${sets}x${reps} com ${kg} kg`, `${name} ${sets} séries de ${reps} com ${kg}kg`]), [call('log_sets', { exercise: name, sets, reps, weight_kg: kg })], ([e]) => assert.deepEqual([e.data.sets, e.data.reps, e.data.weight], [sets, reps, kg])), en ? 'en' : 'pt');
}
for (const [text, args] of [['corri 9 km em 50 minutos', { activity: 'corrida', km: 9, minutes: 50 }], ['ontem andei de bicicleta 18 km', { activity: 'bicicleta', km: 18, day: 'yesterday' }], ['nadei 35 minutos', { activity: 'natação', minutes: 35 }], ['ran 7k in 38 min', { activity: 'run', km: 7, minutes: 38 }], ['caminhei 45 minutos', { activity: 'caminhada', minutes: 45 }], ['hoje de manhã corri 4 km', { activity: 'corrida', km: 4, day: 'today' }]])
  keep(log(text, [call('log_cardio', args)], ([e]) => assert.equal(e.type, 'cardio')), /ran/.test(text) ? 'en' : 'pt');
for (const [text, title, due] of [['tenho de comprar pilhas amanhã', 'Comprar pilhas', 'tomorrow'], ['lembra-me de pagar a luz na sexta', 'Pagar a luz', 'friday'], ['preciso de estudar para estatística até quinta', 'Estudar para estatística', 'thursday'], ['remind me to book the flights on monday', 'Book the flights', 'monday'], ['não me deixes esquecer de responder ao orientador', 'Responder ao orientador'],
  ['tenho de entregar o trabalho de SO na terça', 'Entregar o trabalho de SO', 'tuesday'], ['I need to print the ticket tomorrow', 'Print the ticket', 'tomorrow'], ['aponta aí: comprar creatina', 'Comprar creatina']])
  keep(log(text, [call('add_task', { title, ...(due ? { due } : {}) })], ([e]) => assert.equal(e.type, 'task')), /remind|need/.test(text) ? 'en' : 'pt');
for (const [text, args] of [['consulta no dermatologista sexta às 11h', { title: 'Consulta no dermatologista', day: 'friday', start: '11:00' }], ['amanhã tenho reunião às 15h30', { title: 'Reunião', day: 'tomorrow', start: '15:30' }], ['exame de álgebra dia 14 às 9h', { title: 'Exame de álgebra', day: '14', start: '09:00' }],
  ['treino de padel todas as quintas das 19h às 20h30', { title: 'Treino de padel', day: 'thursday', start: '19:00', end: '20:30', weekly: true }], ['haircut saturday at 10:30', { title: 'Haircut', day: 'saturday', start: '10:30' }], ['jantar com os meus pais domingo às 20h', { title: 'Jantar com os meus pais', day: 'sunday', start: '20:00' }], ['call with Joana tomorrow 17:00 to 17:30', { title: 'Call with Joana', day: 'tomorrow', start: '17:00', end: '17:30' }]])
  keep(log(text, [call('add_event', args)], ([e]) => { assert.equal(e.type, 'event'); assert.equal(e.data.start, args.start); }), /haircut|call/.test(text) ? 'en' : 'pt');
for (const text of ['regista o meu almoço', 'log my workout', 'acabei de treinar', 'comi agora', 'I had dinner', 'quero registar o jantar']) log(text, [call('ask_detail')]);

/* ---------- sort: what does he want ---------- */

const sort = (text, word, { board = dashboard(d), chat = before(0.35), keepText = false } = {}) => { const t = keepText ? text : typed(text); add('sort', S.sortText(t, chat, board, env(board)), word); };
const SORTED = {
  ASK: ['o que é que eu comi ontem ao almoço', 'quantas calorias ainda posso comer', 'tenho alguma entrega esta semana', 'qual foi o meu peso da semana passada', 'quantas proteínas tem o salmão', 'posso comer uma bola de berlim', 'devo correr amanhã', 'qual é a capital da Hungria', 'quanto é 12 vezes 15', 'o que é o ácido lático', 'como se faz arroz doce', 'quantas semanas tem um ano',
    'ideias para um pequeno-almoço rápido', 'sugere um treino de costas', 'o que janto hoje', 'when do I have class', 'what did I drink today', 'how much protein is in lentils', 'is a banana good before running', 'porque é que fico com sono depois de almoçar', 'quem pintou a Mona Lisa', 'dormi pouco, devo treinar na mesma', 'já bebi água suficiente', 'que treino fiz na segunda', 'leitão engorda', 'o que tem mais proteína, frango ou atum', 'explica o que é a mitose', 'how do I lower my cholesterol', 'quantas horas devo dormir', 'faltam quantos dias para o exame'],
  CHAT: ['boa noite', 'bom dia', 'hey', 'muito obrigada', 'valeu', 'estou stressado com os exames', 'hoje correu mal', 'não me apetece nada treinar', 'fixe', 'és o maior', 'não era nada disso', 'isto não funciona', 'you are useless', 'que dia horrível', 'tou com fome', 'estou orgulhoso de mim', 'I am so tired', 'ok', 'haha', 'quem és tu', 'what are you', 'estás aí'],
  UNDO: ['desfaz', 'desfaz o que fizeste', 'anula isso', 'volta atrás', 'undo that please', 'revert that', 'não, desfaz', 'cancela o que acabaste de fazer'],
  NEW: ['lanchei um pastel de nata', 'comi leitão', 'almocei bitoque', 'jantei alheira com grelos', 'bebi um galão', 'mais uma maçã', 'comi outra bifana', 'hoje corri 11 km', 'fiz pernas: agachamento 4x8 com 90', 'peso 73,2', 'tenho consulta na quarta às 10h', 'tenho de comprar pilhas', 'lembra-me de ligar ao canalizador', 'ate two eggs', 'had cozido for lunch', 'bebi 2 litros de água', 'yoga 30 min', 'entrevista dia 20 às 14h30', 'meia de leite e um croissant', '150g de febras', 'marca ginásio amanhã às 18h', 'preciso de estudar física até domingo', 'swam 1 km', 'uma francesinha e uma cerveja'],
};
for (const [word, list] of Object.entries(SORTED)) for (const text of list) sort(text, word);
// The same words mean something else when the thing is there already.
for (let i = 0; i < 26; i++) {
  const b = dashboard(d, { full: true }), f = d.one(b.food.filter((x) => x.date === b.today)), n = flat(f.name).split(/[,(/]/)[0].trim(), t = d.one(b.tasks).title, e = d.one(b.events).title.toLowerCase(), g = d.int(5, 30) * 10;
  const [text] = d.some([`apaga ${n}`, `tira ${n}`, `afinal foram ${g}g de ${n}`, `muda ${n} para ${g}g`, `${n} foi ao almoço`, `${n} foi ontem`, `passa ${n} para o jantar`, `já fiz: ${t.toLowerCase()}`, `adia "${t.toLowerCase()}" para sexta`, `${e} passou para as 17h`, `cancela ${e}`, `muda ${e} para amanhã`], 1);
  sort(text, 'EDIT', { board: b, keepText: true });
}
for (const text of ['passa o jantar de hoje para ontem', 'tudo o que registei hoje era de ontem', 'a comida de hoje foi comida ontem, muda', 'o que está no almoço foi ao jantar', 'apaga o que comi ao lanche', 'move my dinner to yesterday', 'I ate that yesterday, not today', 'troca o almoço para o dia 12', 'limpa o dia de hoje', 'a água de hoje foi 2 litros afinal', 'o meu peso está errado, é 75', 'apaga o último treino']) sort(text, 'EDIT', { board: dashboard(d, { full: true }) });
for (const [chat, text, word] of [
  [[user('comi arroz de pato'), you('Registei o arroz de pato no almoço.')], 'foi ontem', 'EDIT'], [[user('comi uma bifana'), you('Registei a bifana no lanche.')], 'e uma cerveja', 'NEW'], [[user('comi massa'), you('Registei 180 g de massa.')], 'eram 250g', 'EDIT'],
  [[user('apaga a maçã'), you('Apaguei a maçã do lanche.')], 'a pera também', 'EDIT'], [[user('muda a reunião para as 16h'), you('Mudei a reunião para as 16:00.')], 'e a que horas acaba?', 'ASK'], [[user('passa o almoço para ontem'), you('Mudei o almoço para ontem.')], 'não era isso', 'UNDO'],
  [[user('o que comi ontem?'), you('Ontem comeste dourada e arroz.')], 'obrigado', 'CHAT'], [[user('comi uma francesinha'), you('Registei a francesinha no jantar.')], 'quantas calorias tem?', 'ASK'], [[user('I had a banana'), you('Got it, a banana as a snack.')], 'it was two', 'EDIT'],
  [[user('bebi um copo de água'), you('Registei 250 ml de água.')], 'outro', 'NEW'], [[user('marca dentista amanhã às 9h'), you('Registei o dentista amanhã às 09:00.')], 'afinal é às 10h', 'EDIT'], [[user('dá-me uma ideia para o jantar'), you('Dourada grelhada com batata cozida.')], 'não gosto de peixe', 'ASK'],
]) sort(text, word, { chat });

/* ---------- edit: what is there already ---------- */

const edited = [];
/* make(b, things) returns [text, calls, what the app should then do as [type, {part of its data}] for each]; or null when it doesn't fit this dashboard. */
function edit(make, lang = 'pt', options = { full: true }) {
  for (let tries = 0; tries < 60; tries++) {
    const b = dashboard(d, options), all = plain(S.things(b)), made = make(b, all);
    if (!made) continue;
    const [text, calls, want, chat = []] = made, t = typed(text), got = plain(S.edits(calls, t, b, env(b), chat)).entries;
    const had = problems.length;
    right(t, () => { assert.equal(got.length, want.length, `it gives ${JSON.stringify(got)}`); want.forEach(([type, data], i) => { assert.equal(got[i].type, type); for (const k of Object.keys(data)) assert.deepEqual(got[i].data[k], data[k], `${k}: ${JSON.stringify(got[i])} and not ${JSON.stringify(data[k])}`); }); });
    if (problems.length > had) return;
    // Something for another day to come waits for a tap in the app, whatever the model says.
    if (got.some((e) => e.hold)) continue;
    add('edit', S.editText(t, chat, b), calls);
    edited.push({ b, t, entries: got, lang });
    return;
  }
  throw new Error(`no dashboard fits ${make}`);
}
const only = (b, all, test = () => true) => d.one(all.filter((x) => x.kind === 'food' && test(x) && all.filter((o) => o.kind === 'food' && flat(o.title).split(/[ ,]/)[0] === flat(x.title).split(/[ ,]/)[0]).length === 1 && N.mentioned(short(x), FOODS).length === 1 && N.mentioned(short(x), FOODS)[0].food.name === x.title)) ?? null;
const short = (x) => x.title.split(/[,(/]/)[0].trim().toLowerCase(), thing = (x) => (d.chance(0.75) ? the(short(x)) : short(x));
const event = (x) => (/^(Dentist|Football|Concerto|Sistemas|Programação)/.test(x.title) ? x.title.toLowerCase() : the(x.title.toLowerCase()));
const of = (b, all, date, slot) => all.filter((x) => x.kind === 'food' && x.date === date && (!slot || x.slot === slot));
const shift = (b, n) => A.addDays(b.today, n);
const MEAL = { breakfast: 'o pequeno-almoço', lunch: 'o almoço', snack: 'o lanche', dinner: 'o jantar' };
const ALL_BACK = ['passa o que comi hoje para ontem', 'a comida de hoje é toda de ontem', 'muda a comida de hoje para ontem', 'o que está registado hoje nas refeições foi ontem', 'mete tudo o que comi hoje no dia de ontem', 'enganei-me, a comida de hoje foi comida ontem', 'move everything I ate today to yesterday', 'all the food from today was yesterday'];
for (const text of ALL_BACK) edit((b, all) => of(b, all, b.today).length > 1 && [text, [call('move', { what: 'food', from: 'today', to: 'yesterday' })], [['move', { from: b.today, date: shift(b, -1) }]]], /move|all/.test(text) ? 'en' : 'pt');
for (const text of ['passa a comida de ontem para hoje', 'o que comi ontem afinal foi hoje', 'move the food from yesterday to today']) edit((b, all) => of(b, all, shift(b, -1)).length > 1 && [text, [call('move', { what: 'food', from: 'yesterday', to: 'today' })], [['move', { from: shift(b, -1), date: b.today }]]], /move/.test(text) ? 'en' : 'pt');
for (let i = 0; i < 6; i++) edit((b, all) => { const n = +shift(b, -d.int(2, 9)).slice(8); return of(b, all, b.today).length > 1 && [d.one([`passa o que comi hoje para o dia ${n}`, `a comida de hoje é do dia ${n}`, `muda a comida de hoje para dia ${n}`]), [call('move', { what: 'food', from: 'today', to: `${n}` })], [['move', { from: b.today }]]]; });
for (const slot of SLOTS) for (let i = 0; i < 2; i++) edit((b, all) => of(b, all, b.today, slot).length && [d.one([`${MEAL[slot]} de hoje foi ontem`, `passa ${MEAL[slot]} para ontem`, `muda ${MEAL[slot]} de hoje para ontem`]), [call('move', { what: slot, from: 'today', to: 'yesterday' })], [['move', { from: b.today, date: shift(b, -1), foods: of(b, all, b.today, slot).map((x) => x.key) }]]]);
for (const [from, to] of [['lunch', 'dinner'], ['dinner', 'lunch'], ['snack', 'breakfast'], ['breakfast', 'snack'], ['lunch', 'snack'], ['snack', 'dinner']])
  edit((b, all) => of(b, all, b.today, from).length && [d.one([`o que está ${MEALS_PT[from][1]} foi ${MEALS_PT[to][0]}`, `passa ${MEAL[from]} para ${MEAL[to]}`, `muda ${MEAL[from]} para ${MEAL[to]}`]), [call('move', { what: from, to_meal: to })], [['move', { toSlot: to, foods: of(b, all, b.today, from).map((x) => x.key) }]]]);
for (let i = 0; i < 12; i++) edit((b, all) => { const x = only(b, all, (f) => f.date === b.today), to = d.one(SLOTS); return x && x.slot !== to && [d.one([`${thing(x)} foi ${MEALS_PT[to][0]}`, `passa ${thing(x)} para ${MEAL[to]}`, `mete ${thing(x)} ${MEALS_PT[to][1]}`]), [call('move', { what: x.id, to_meal: to })], [['move', { toSlot: to, foods: [x.key] }]]]; });
for (let i = 0; i < 9; i++) edit((b, all) => { const x = only(b, all, (f) => f.date === b.today); return x && [d.one([`${thing(x)} foi ontem`, `passa ${thing(x)} para ontem`, `${thing(x)} era de ontem, não de hoje`]), [call('move', { what: x.id, to: 'yesterday' })], [['move', { date: shift(b, -1), foods: [x.key] }]]]; });
for (let i = 0; i < 14; i++) edit((b, all) => { const x = only(b, all, (f) => f.date === b.today), g = d.int(3, 40) * 10; return x && x.grams !== g && [d.one([`afinal foram ${g}g de ${short(x)}`, `muda ${thing(x)} para ${g}g`, `${thing(x)} foram só ${g} g`, `eram ${g} gramas de ${short(x)}`]), [call('change', { id: x.id, amount: g })], [['change', { id: x.key, set: { grams: g } }]]]; });
for (let i = 0; i < 12; i++) edit((b, all) => { const x = only(b, all, (f) => f.date === b.today); return x && [d.one([`apaga ${thing(x)}`, `tira ${thing(x)}`, `remove ${thing(x)}`, `não comi ${thing(x)}, apaga`, `apaga ${thing(x)} de hoje`]), [call('delete', { what: x.id })], [['delete', { id: x.key }]]]; });
for (const slot of SLOTS) edit((b, all) => of(b, all, b.today, slot).length && [d.one([`apaga ${MEAL[slot]} de hoje`, `limpa ${MEAL[slot]} de hoje`, `tira tudo ${MEALS_PT[slot][1]} de hoje`]), [call('delete', { what: slot, day: 'today' })], of(b, all, b.today, slot).map((x) => ['delete', { id: x.key }])]);
for (const text of ['apaga toda a comida de hoje', 'limpa tudo o que comi hoje', 'delete all the food from today']) edit((b, all) => of(b, all, b.today).length > 1 && [text, [call('delete', { what: 'food', day: 'today' })], of(b, all, b.today).map((x) => ['delete', { id: x.key }])], /delete/.test(text) ? 'en' : 'pt');
for (let i = 0; i < 14; i++) edit((b, all) => {
  const t = d.one(all.filter((x) => x.kind === 'task')), low = t.title.toLowerCase(), en = /^(fix|email|buy|clean|finish|call)/.test(low);
  return [en ? d.one([`I did this: ${low}`, `done: ${low}`]) : d.one([`já fiz isto: ${low}`, `já está feito: ${low}`, `acabei: ${low}`]), [call('complete_task', { id: t.id })], [['done', { id: t.key }]]];
});
for (let i = 0; i < 8; i++) edit((b, all) => { const t = d.one(all.filter((x) => x.kind === 'task')), [to, date] = d.one([['amanhã', shift(b, 1)], ['depois de amanhã', shift(b, 2)]]); return t.date !== date && !/^[A-Z][a-z]+ (the|protein)/.test(t.title) && [`adia "${t.title.toLowerCase()}" para ${to}`, [call('move', { what: t.id, to: to === 'amanhã' ? 'tomorrow' : date })], [['change', { id: t.key, set: { due: date } }]]]; });
for (let i = 0; i < 10; i++) edit((b, all) => { const e = d.one(all.filter((x) => x.kind === 'event' && !x.weekly)), h = d.int(9, 20), half = d.chance(0.4); return e && e.start !== `${String(h).padStart(2, '0')}:${half ? '30' : '00'}` && [d.one([`${event(e)} afinal é às ${h}h${half ? '30' : ''}`, `muda ${event(e)} para as ${h}h${half ? '30' : ''}`]), [call('change', { id: e.id, start: `${String(h).padStart(2, '0')}:${half ? '30' : '00'}` })], [['change', { id: e.key }]]]; });
for (let i = 0; i < 6; i++) edit((b, all) => { const e = d.one(all.filter((x) => x.kind === 'event' && !x.weekly)); return e && e.date !== shift(b, 1) && [d.one([`${event(e)} passou para amanhã`, `muda ${event(e)} para amanhã`]), [call('move', { what: e.id, to: 'tomorrow' })], [['change', { id: e.key, set: { date: shift(b, 1) } }]]]; });
for (let i = 0; i < 7; i++) edit((b, all) => { const e = d.one(all.filter((x) => (x.kind === 'event' && !x.weekly) || x.kind === 'task')); return e && [`${d.one(["apaga", "cancela"])} ${e.kind === "task" ? `a tarefa "${e.title.toLowerCase()}"` : event(e)}`, [call('delete', { what: e.id })], [['delete', { id: e.key }]]]; });
// "Isso", "era 300 g": what was just talked about.
for (let i = 0; i < 14; i++) edit((b, all) => {
  const x = only(b, all, (f) => f.date === b.today), g = d.int(4, 40) * 10; if (!x || x.grams === g) return null;
  b.recent = [x.key];
  const [text, calls, want] = d.one([[d.one([`muda para ${g}g`, `afinal foram ${g}g`, `eram ${g} g`]), [call('change', { id: x.id, amount: g })], [['change', { id: x.key }]]], [d.one(['isso foi ontem', 'afinal isso foi ontem']), [call('move', { what: x.id, to: 'yesterday' })], [['move', { foods: [x.key] }]]], [d.one(['apaga isso', 'tira isso']), [call('delete', { what: x.id })], [['delete', { id: x.key }]]]]);
  return [text, calls, want, [user(`comi ${short(x)}`), you(`Registei ${short(x)} ${MEALS_PT[x.slot][1]}. Added: ${x.title} · ${x.grams} g`)]];
});

/* ---------- guess: a dish that is in no list ---------- */

const portion = (f) => N.names[f.id]?.[0];
const plate = (f) => f.name.replace(/\(.*?\)/g, '').replace(/,.*$/, '').split('/')[0].trim().toLowerCase();
const DISHES = d.some(FOODS.filter((f, i, all) => /Pratos|Doces|Peixe|porco|vaca|Aves|Charcutaria/.test(f.group) && !/\bcr[ua]\b/.test(f.name) && f.kcal >= 20 && portion(f) >= 20 && all.findIndex((o) => plate(o) === plate(f)) === i), 74), KEPT = DISHES.splice(0, 14);   // those are for the test
const n1 = (v) => Math.round(v);
for (const f of DISHES) {
  const answer = `kcal=${n1(f.kcal)} protein=${n1(f.protein)} carbs=${n1(f.carbs)} fat=${n1(f.fat)} portion=${portion(f)}`;
  add('guess', plate(f), answer);
}
for (const text of ['cadeira', 'telemóvel', 'bicicleta', 'sapatos', 'keys']) add('guess', text, 'none');

/* ---------- talk: the answer ---------- */

const talk = (kind, text, answer, { b = dashboard(d), chat = [], done = [], waiting = [], note = '' } = {}) => {
  const t = kind === 'ask' || kind === 'chat' ? typed(text) : text;
  const shown = S.spoken(answer, kind === 'done' || kind === 'undone');
  right(answer, () => assert.equal(shown, answer, 'the app would cut it'));
  assert.ok(!/\bvocê\b|—/.test(answer), answer);
  add('talk', S.talkText(kind, t, chat, b, done, waiting, note, env(b)), answer);
};
const ptDate = (b, date) => { const n = Math.round((new Date(date) - new Date(b.today)) / 864e5); return n === 0 ? 'hoje' : n === 1 ? 'amanhã' : n === -1 ? 'ontem' : `${['segunda', 'terça', 'quarta', 'quinta', 'sexta', 'sábado', 'domingo'][A.weekday(date)]}, dia ${+date.slice(8)}`; };
const LIFT = { Running: 'corrida de', Swimming: 'natação,', Cycling: 'bicicleta,', Squat: 'agachamento', Deadlift: 'peso morto', 'Bench press': 'supino', 'Shoulder press': 'press de ombros', 'Barbell row': 'remada' };
const inPt = (sets) => sets.replace(/^[A-Z][a-z]+(?: (?:press|row))?/, (w) => LIFT[w]).replace(' at ', ' a ').replace(' in ', ' em ');
const names = (rows) => rows.map((x) => x.name.replace(/\(.*?\)/g, '').split(/[,/]/)[0].trim().toLowerCase()).filter((x, i, l) => l.indexOf(x) === i);
const and = (list, w = 'e') => (list.length > 1 ? `${list.slice(0, -1).join(', ')} ${w} ${list.at(-1)}` : list[0]);
const on = (b, date = b.today) => b.eaten.find((e) => e.date === date);

for (let i = 0; i < 7; i++) { const b = dashboard(d), t = Math.round(on(b).kcal), g = b.goals.kcal; talk('ask', d.one(['quantas calorias ainda tenho hoje', 'quantas calorias posso comer ainda hoje?', 'calorias que me restam hoje']), t <= g ? `Restam-te ${g - t} kcal hoje.` : `Já não te restam calorias: passaste ${t - g} kcal do objetivo.`, { b, chat: before() }); }
for (let i = 0; i < 6; i++) { const b = dashboard(d), t = Math.round(on(b).protein), g = b.goals.protein; talk('ask', d.one(['quanta proteína já comi hoje', 'como estou de proteína hoje?', 'proteína de hoje?']), t <= g ? `Comeste ${t} g de proteína e faltam-te ${g - t} g.` : `Comeste ${t} g de proteína, já passaste o objetivo de ${g} g.`, { b, chat: before() }); }
for (let i = 0; i < 5; i++) { const b = dashboard(d), w = b.water[0].ml; talk('ask', d.one(['quanta água bebi hoje', 'já bebi água que chegue?', 'falta-me beber muita água?']), w >= b.waterGoal ? `Sim, já chegaste ao objetivo: bebeste ${w} ml.` : w ? `Bebeste ${w} ml, faltam-te ${b.waterGoal - w} ml.` : `Ainda não registaste água hoje, faltam-te ${b.waterGoal} ml.`, { b, chat: before() }); }
for (let i = 0; i < 9; i++) {
  const b = dashboard(d), slot = d.one(SLOTS), [date, w] = d.one([[b.today, 'hoje'], [A.addDays(b.today, -1), 'ontem']]), rows = b.food.filter((x) => x.date === date && x.slot === slot), m = MEALS_PT[slot][0];
  talk('ask', d.one([`o que comi ${w} ${m}?`, `o que foi que eu comi ${m} ${w}`]), rows.length ? `${w === 'hoje' ? 'Hoje' : 'Ontem'} ${m} comeste ${and(names(rows))}.` : `Não tens nada registado ${w} ${m}.`, { b, chat: before() });
}
for (let i = 0; i < 5; i++) { const b = dashboard(d), y = A.addDays(b.today, -1), rows = b.food.filter((x) => x.date === y); talk('ask', d.one(['quantas calorias comi ontem ao todo', 'quantas calorias fiz ontem?', 'how many calories did I eat yesterday?']), ''); train.pop(); const en = i === 4; talk('ask', en ? 'how many calories did I eat yesterday' : 'quantas calorias comi ontem ao todo', rows.length ? (en ? `You ate ${Math.round(on(b, y).kcal)} kcal yesterday.` : `Ontem comeste ${Math.round(on(b, y).kcal)} kcal.`) : en ? 'You have nothing logged for yesterday.' : 'Não tens nada registado ontem.', { b, chat: before() }); }
for (let i = 0; i < 8; i++) {
  const b = dashboard(d), date = A.addDays(b.today, d.int(0, 2)), list = b.events.filter((e) => e.date === date), w = ['Hoje', 'Amanhã', 'Depois de amanhã'][Math.round((new Date(date) - new Date(b.today)) / 864e5)];
  talk('ask', `o que tenho marcado ${w.toLowerCase()}`, list.length ? `${w} tens ${and(list.map((e) => `${e.title} às ${e.start}`))}.` : `${w} não tens nada no calendário.`, { b, chat: before() });
}
for (let i = 0; i < 5; i++) { const b = dashboard(d), late = b.tasks.filter((t) => t.due && t.due < b.today); talk('ask', d.one(['tenho tarefas atrasadas', 'deixei alguma coisa passar do prazo?']), late.length ? `Sim, ${late.length > 1 ? 'estão atrasadas' : 'está atrasada'}: ${and(late.map((t) => t.title))}.` : 'Não, não tens nada atrasado.', { b, chat: before() }); }
for (let i = 0; i < 5; i++) { const b = dashboard(d), w = b.workouts[0]; talk('ask', d.one(['quando treinei pela última vez', 'qual foi o último treino que fiz']), `Foi ${ptDate(b, w.date)}: ${w.title ? `${w.title}, com ` : ''}${inPt(w.sets.split(',')[0])}.`, { b, chat: before() }); }
for (let i = 0; i < 4; i++) { const b = dashboard(d); talk('ask', d.one(['quanto peso neste momento', 'qual é o meu peso atual?']), b.weight.length ? `Pesas ${b.weight[0].kg.toString().replace('.', ',')} kg, pelo registo de ${ptDate(b, b.weight[0].date)}.` : 'Ainda não registaste o teu peso.', { b, chat: before() }); }
for (let i = 0; i < 6; i++) { const b = dashboard(d), e = d.one(b.events.filter((x) => x.date > b.today && !x.weekly)); if (!e) continue; const n = Math.round((new Date(e.date) - new Date(b.today)) / 864e5); talk('ask', `quantos dias faltam para ${e.title.toLowerCase()}`, n === 1 ? 'Falta 1 dia, é já amanhã.' : `Faltam ${n} dias, é ${ptDate(b, e.date)}.`, { b, chat: before() }); }
// What is in a food comes with the message, from the app's list.
for (const [, one, id] of d.some(COUNTED.filter(([, , id]) => id !== 'pastel-nata'), 12)) { const b = dashboard(d), f = food(id), g = N.gramsFor(f, 1, '', N.find(one.replace(/^uma? /, ''), FOODS).grams), k = Math.round(f.kcal * g / 100); talk('ask', `quantas calorias tem ${one}`, `${one.charAt(0).toUpperCase() + one.slice(1)} tem cerca de ${k} kcal (${Math.round(g)} g).`, { b, chat: before() }); }
for (const [, one, id] of d.some(COUNTED, 9)) {
  const b = dashboard(d), f = food(id), g = N.gramsFor(f, 1, '', N.find(one.replace(/^uma? /, ''), FOODS).grams), k = Math.round(f.kcal * g / 100), left = Math.round(b.goals.kcal - on(b).kcal);
  talk('ask', `posso comer ${one} hoje?`, k <= left ? `Podes: são cerca de ${k} kcal e ainda tens ${left}.` : `Passavas do objetivo: são cerca de ${k} kcal e só te restam ${Math.max(0, left)}. Se te apetecer muito, come metade.`, { b, chat: before() });
}
// Ideas that fit what is left.
const IDEAS = [[700, ['200 g de dourada grelhada com 250 g de batata cozida e grelos.', '180 g de peito de frango com 200 g de arroz e uma salada.', 'Uma posta de bacalhau cozido com grão, ovo e couve.']], [350, ['Uma omelete de 2 ovos com espinafres e uma fatia de pão integral.', '150 g de pescada cozida com 200 g de legumes.', 'Uma lata de atum ao natural com salada e tomate.']], [0, ['Uma sopa de legumes e um iogurte grego natural.', 'Um caldo verde pequeno, sem chouriço.', '200 g de skyr com morangos.']]];
for (let i = 0; i < 12; i++) { const b = dashboard(d), left = Math.round(b.goals.kcal - on(b).kcal), [, list] = IDEAS.find(([min]) => left >= min + 50) ?? IDEAS[2]; talk('ask', d.one(['o que posso jantar hoje', 'dá-me uma ideia para o jantar', 'sugere-me um jantar', 'tenho fome, o que como']), d.one(list), { b, chat: before() }); }

const FACTS = JSON.parse(readFileSync(new URL('questions.json', import.meta.url)));
for (const [text, answer] of FACTS.ask) talk('ask', text, answer, { chat: before(0.5) });
for (const [text, answer] of FACTS.chat) talk('chat', text, answer, { chat: before(0.5) });

// After something was done. The app says what, the model says it in a sentence.
const say = { pt: { slot: { breakfast: 'no pequeno-almoço', lunch: 'no almoço', snack: 'no lanche', dinner: 'no jantar' } }, en: { slot: { breakfast: 'for breakfast', lunch: 'for lunch', snack: 'as a snack', dinner: 'for dinner' } } };
for (const { b, t, entries, lang } of d.some(logged, 34)) {
  const e = entries[0], x = e.data, pt = lang === 'pt', y = x.date === A.addDays(b.today, -1) ? (pt ? ' de ontem' : ' yesterday') : '';
  const what = { food: () => (pt ? `Registei ${x.grams} g de ${names([x])[0]} ${say.pt.slot[x.slot]}${y}.` : `I logged ${x.grams} g of ${t.match(/(?:of|an?|some) (.+?) (?:for|as)/)?.[1] ?? 'that'} ${say.en.slot[x.slot]}${y}.`), water: () => (pt ? `Registei ${x.ml} ml de água.` : `I logged ${x.ml} ml of water.`), weight: () => (pt ? `Registei o teu peso: ${String(x.kg).replace('.', ',')} kg.` : `I logged your weight: ${x.kg} kg.`),
    sets: () => (pt ? `Registei ${x.sets} séries de ${x.reps} com ${x.weight} kg, bom treino!` : `I logged ${x.sets} sets of ${x.reps} at ${x.weight} kg, nice work!`), cardio: () => (pt ? `Registei ${[x.km && `${x.km} km`, x.min && `${x.min} minutos`].filter(Boolean).join(' em ')}, boa!` : `I logged ${x.km} km in ${x.min} minutes, nice!`),
    task: () => (pt ? `Registei a tarefa "${x.title}"${x.due ? ` para ${ptDate(b, x.due)}` : ''}.` : `I logged "${x.title}"${x.due ? ` for ${A.DAYS[A.weekday(x.due)]}` : ''}.`), event: () => (pt ? `Registei ${x.title} ${x.weekly ? 'todas as semanas' : ptDate(b, x.date)} às ${x.start}.` : `I logged ${x.title} for ${A.DAYS[A.weekday(x.date)]} at ${x.start}.`) }[e.type]();
  if (S.languageOf(t, []) !== lang) continue;
  talk('done', t, what, { b, done: entries.map((e1) => line(b, e1)) });
}
for (const { b, t, entries, lang } of d.some(edited, 46)) {
  const e = entries[0], x = e.data, pt = lang === 'pt', n = entries.length, name = x.title ?? names(b.food.filter((f) => f.key === x.foods?.[0]))[0], low = x.kind === 'food' || e.type === 'move' ? the(names([{ name }])[0]) : x.kind === 'event' && !/^(Dentist|Football|Sistemas|Programação)/.test(name) ? the(name.toLowerCase()) : x.kind === 'task' ? `a tarefa "${name}"` : name;
  if (S.languageOf(t, []) !== lang) continue;
  const to = x.set ?? {}, where = [x.toSlot && MEAL[x.toSlot], x.from !== x.date && x.date && ptDate(b, x.date)].filter(Boolean).join(' de ');
  const what = { move: () => (pt ? `Mudei ${x.foods.length > 1 ? `os ${x.foods.length} alimentos` : low} para ${where}.` : `I moved the ${x.foods.length} foods to ${x.date === b.today ? 'today' : 'yesterday'}.`), delete: () => (pt ? `Apaguei ${n > 1 ? `${n} alimentos` : low}.` : `I deleted ${n} foods.`), done: () => (pt ? `Risquei "${x.title}" da lista, boa!` : `I ticked off "${x.title}", well done!`),
    change: () => (to.grams ? `Mudei ${low} para ${to.grams} g.` : to.start ? `Mudei ${low} para as ${to.start}.` : `Mudei ${low} para ${ptDate(b, to.date ?? to.due)}.`) }[e.type]();
  talk('done', t, what, { b, done: entries.map((e1) => line(b, e1)) });
}
for (const [text, rows, answer] of [['desfaz', ['Taken back: Arroz de pato · 350 g · 665 kcal · Lunch'], 'Desfiz: o arroz de pato já não está no almoço.'], ['volta atrás', ['Taken back: 4 foods · From today to yesterday'], 'Desfiz a mudança, os 4 alimentos voltaram para hoje.'], ['undo that', ['Taken back: Water · 500 ml'], 'I undid it, the 500 ml of water are gone.'], ['anula isso', ['Taken back: Banana · From snack today'], 'Desfiz: a banana está outra vez no lanche.']]) talk('undone', text, answer, { done: rows });
const WHICH = 'You could not tell which thing on the dashboard they mean, or what should happen to it. Ask them that.';
for (const [text, answer] of [['apaga aquilo', 'O que queres que eu apague?'], ['muda isso', 'O que queres mudar, e para quê?'], ['passa para outro dia', 'O que queres passar, e para que dia?'], ['change it', 'What should I change, and to what?']]) talk('done', text, answer, { note: WHICH });
const MISSING = 'If they want something logged, a detail is missing: ask which food, exercise or task, and how much or when. If not, just answer them.';
for (const [text, answer] of [['regista o meu jantar', 'O que jantaste, e mais ou menos que quantidade?'], ['fui ao ginásio', 'Boa! Que exercícios fizeste, e com quantas séries e peso?'], ['log my run', 'Nice! How far did you run, and how long did it take?'], ['comi', 'O que comeste, e mais ou menos quanto?'], ['marca uma consulta', 'Para que dia e a que horas é a consulta?']]) talk('done', text, answer, { note: MISSING });

/* ---------- the test: messages that are in none of the examples ---------- */

const test = [], board = JSON.parse(readFileSync(new URL('test-board.json', import.meta.url))), T = JSON.parse(readFileSync(new URL('test.json', import.meta.url)));
const TE = env(board);
const split = (text) => { const p = text.split(' | '); return { text: p.pop(), chat: p.map((t, i) => (i % 2 ? you(t) : user(t))) }; };
for (const [message, word, calls] of T.messages) {
  const { text, chat } = split(message);
  test.push({ step: 'sort', text: S.sortText(text, chat, board, TE), want: `^\\W*(${word})\\b`, message });
  if (word === 'EDIT') test.push({ step: 'edit', text: S.editText(text, chat, board), want: calls, message });
  if (word === 'NEW') test.push({ step: 'log', text, want: calls, message });
}
for (const [message, want] of T.questions) { const { text, chat } = split(message); test.push({ step: 'talk', text: S.talkText('ask', text, chat, board, [], [], '', TE), want, message }); }
for (const f of KEPT) test.push({ step: 'guess', text: plate(f), kcal: f.kcal, message: plate(f) });

if (problems.length) { console.error(problems.join('\n')); process.exit(1); }
// Nothing of the test may be in the examples.
const said = (x) => flat(x).replace(/[^a-z0-9 ]/g, '').trim(), seen = new Set(train.map((x) => said(x.text.match(/(?:\[Message\]\n|Message: "?)([^\n]*?)"?(?:\n|$)/)?.[1] ?? x.text)));
const twice = test.filter((x) => seen.has(said(split(x.message).text)) && !/^(desfaz|undo|volta atras)$/.test(said(x.message)) && !x.message.includes(' | '));
assert.deepEqual(twice.map((x) => x.message), [], 'these are in the examples and in the test');
console.log(JSON.stringify({ setups: setups(), train: plain(train), test: plain(test) }));
const count = (list) => Object.entries(list.reduce((n, x) => ({ ...n, [x.step]: (n[x.step] ?? 0) + 1 }), {})).map(([k, v]) => `${k} ${v}`).join(', ');
console.error(`${train.length} examples (${count(train)}), ${test.length} to test with (${count(test)})`);
