#!/usr/bin/env node
// Runs the web app's own code and writes down what it answers, so the Kotlin port can be tested
// against it (core/src/test/resources/*.json), and exports the data that is written inside that
// code: the foods and the popular exercises (core/src/main/resources).
//
//   node android/tools/web-fixtures.mjs     (from the repo root; needs nothing installed)
//
// Run it again after changing js/core.js, js/tutor*.js, js/modules/*.js or a page in modules/, then
// run the Android tests.

import { readFileSync, writeFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import vm from 'node:vm';
import uniPages from './fixtures/uni.mjs';
import mealsPages, { foods } from './fixtures/meals.mjs';
import newsPages from './fixtures/news.mjs';
import tutorPages from './fixtures/tutor.mjs';
import workouts, { gym } from './fixtures/workouts.mjs';

process.env.TZ = 'Europe/Lisbon';
const repo = new URL('../../', import.meta.url);
const read = (path) => readFileSync(new URL(path, repo), 'utf8');

// ---------------------------------------------------------------- the data the app is shown

const ev = (id, title, date, start, end, category, extra = {}) => ({ id, title, date, start, end, category, weekly: false, notes: '', ...extra });
const task = (id, title, due, category, extra = {}) => ({ id, title, due, done: false, doneAt: null, category, notes: '', created: `2026-09-01T10:00:0${id.length % 10}.000Z`, ...extra });

const planner = {
  schema: 1,
  events: [
    ev('e1', 'Análise Matemática II · B013', '2026-09-28', '09:00', '11:00', 'uni', { weekly: true }),
    ev('e2', 'Gym · push day', '2026-09-21', '18:30', '19:45', 'workout', { weekly: true, skip: ['2026-10-05'], sample: true }),
    ev('e3', 'Choir', '2026-09-07', '21:00', '22:00', 'personal', { weekly: true, until: '2026-10-05' }),
    ev('e4', 'Lunch with family', '2026-10-05', '13:00', '14:00', 'meal'),
    ev('e5', 'No end', '2026-10-05', '13:30', '', 'personal'),
    ev('e6', 'Area that does not exist', '2026-10-06', '08:00', '08:10', 'other'),
    ev('e7', 'Later first', '2026-10-06', '10:00', '11:00', 'uni'),
    ev('e8', 'Same start, added second', '2026-10-06', '08:00', '09:00', 'uni'),
    ev('e9', 'Leap day', '2028-02-29', '08:00', '09:00', 'uni', { weekly: true }),
  ],
  tasks: [
    task('t1', 'Due today', '2026-10-05', 'uni'),
    task('t22', 'Overdue', '2026-10-01', 'personal'),
    task('t333', 'Overdue, done today', '2026-10-01', 'personal', { done: true, doneAt: '2026-10-05T09:00:00.000Z' }),
    task('t4444', 'Overdue, done yesterday', '2026-10-01', 'personal', { done: true, doneAt: '2026-10-04T09:00:00.000Z' }),
    task('t55555', 'Anytime', null, 'meal', { sample: true }),
    task('t666666', 'Anytime, done today', null, 'meal', { done: true, doneAt: '2026-10-05T08:00:00.000Z' }),
    task('t7777777', 'Anytime, done long ago', null, 'meal', { done: true, doneAt: '2026-09-05T08:00:00.000Z' }),
    task('t88888888', 'Tomorrow, done early', '2026-10-06', 'uni', { done: true, doneAt: '2026-10-05T08:00:00.000Z' }),
  ],
  notes: { '2026-10-05': 'Bring the calculator' },
  modules: {
    workout: {
      sessions: [
        { id: 's1', date: '2026-10-05', title: 'Push', exercises: [{}, {}, {}] },
        { id: 's2', date: '2026-10-05', title: '', exercises: [{}] },
      ],
    },
  },
};

const macros = (kcal, protein, carbs, fat) => ({ kcal, protein, carbs, fat });
const meals = {
  version: 1,
  goals: { kcal: 2500, protein: 150, carbs: 300, fat: 80 }, // no water goal: filled in on load
  customFoods: [{ id: 'my-bar', name: 'Barra caseira', kcal: 400, protein: 20, carbs: 50, fat: 12 }],
  meals: [{ id: 'm1', name: 'Arroz com frango', items: [{ foodId: 'frango-assado', grams: 150 }] }],
  plan: {
    '2026-10-05': {
      dinner: [{ id: 'p1', kind: 'meal', mealId: 'm1' }],
      breakfast: [{ id: 'p2', kind: 'food', foodId: 'my-bar', grams: 45.5 }, { id: 'p3', kind: 'note', text: 'café' }],
    },
    '2026-10-06': {
      lunch: [{ id: 'p4', kind: 'food', foodId: 'frango-assado', grams: 200 }, { id: 'p5', kind: 'food', foodId: 'gone', grams: 10 }, { id: 'p6', kind: 'meal', mealId: 'gone' }],
      snack: [],
    },
  },
  log: {
    '2026-10-05': {
      breakfast: [{ id: 'l1', name: 'Aveia', grams: 60, ...macros(233.4, 10.1, 39.8, 4.1) }],
      lunch: [{ id: 'l2', name: 'Bacalhau à Brás', grams: 300, ...macros(540.2, 33.3, 30.1, 31.5) }],
    },
  },
  water: { '2026-10-05': 750, '2026-10-06': '500' },
  body: {
    '2026-09-01': { weight: 74.2 },
    '2026-09-12': { weight: 73.8, waist: 82 },
    '2026-09-20': { waist: 81 },
    '2026-09-25': { weight: 73.1 },
    '2026-10-02': { weight: 73.4 },
    '2026-10-05': { weight: 72.6 },
  },
  profile: { glass: 300 },
};

const uni = {
  schema: 'uni/1',
  generated_at: '2026-10-05T09:00+01:00',
  classes: [
    { id: 'c1', course: 'ES', type: 'TP', room: 'B208', start: '2026-10-05T08:30+01:00', end: '2026-10-05T10:30+01:00' },
    { id: 'c2', course: 'AM', type: null, room: null, start: '2026-10-06T11:30+01:00', end: '2026-10-06T13:00+01:00' },
  ],
  exams: [
    { id: 'x1', course: 'LBAW', course_name: 'Laboratório de BD', start: '2026-10-06T14:00+01:00', end: '2026-10-06T16:00+01:00', all_day: false, rooms: ['B001', 'B002'] },
    { id: 'x2', course: null, course_name: 'Física I', start: '2026-10-07T00:00+01:00', end: '2026-10-08T00:00+01:00', all_day: true, rooms: [] },
  ],
  deadlines: [
    { id: 'd1', title: 'Relatório 1', course: 'ES', due: '2026-10-05T23:59+01:00' },
    { id: 'd2', title: 'Inquérito', course: null, due: '2026-10-06T18:00+01:00' },
  ],
  events: [],
  sources: {},
};

// ---------------------------------------------------------------- quick add lines

const lines = [
  'Calculus 9:00-10:30 #uni weekly', 'gym 18h tomorrow', 'buy oats', 'buy oats tomorrow', 'email professor tomorrow',
  'gym 18h', 'Jantar às 20h', 'Almoço 13h', 'Aula das 9h às 11h', 'Aula das 9h30 às 11h00 segunda', 'Treino amanhã às 18h30',
  'Treino AMANHÃ 18h30', 'Reunião hoje 15:00', 'Exame 12/01 9:00-11:00', 'Exame 12/01/2027 9:00', 'Pay rent 1/10', 'Nothing 31/02',
  'Leap 29/02', 'Leap 29/02/2028', 'Trip 00/10', 'Trip 32/10', 'every friday run 7am', 'Run every monday 7am-8am', 'on tuesday dentist 10h', 'à quinta corrida 19h',
  'às sextas jantar', 'sexta-feira cinema 21:30', 'terça ginásio', 'terca ginasio 18h', 'sáb mercado', 'sab mercado 9h', 'dom. almoço 13h',
  'Lab 9-10', 'Lab 9–10', 'Lab 9 to 10', 'Lab from 9 to 10', 'Lab 9 até 10', 'Lab 11pm-1am', 'Lab 9-5pm', 'Lab 9am-5', 'Lab 25:00', 'Lab 24h', 'Lab 9:75',
  'Late show 23:30', 'Late show 23h-24h', 'Midnight 12am', 'Noon 12pm', 'at 9 call mum', 'call mum at 9', 'call mum às 9', 'read 20 pages', 'buy 2 eggs',
  'room 9.30 meeting', 'Standup 9.30-9.45', 'Physics #aula 10h', 'Something #unknown', '#gym', '#uni #meal both 9h', 'Lunch #MEAL', 'tag#uni inside', 'Weekly review',
  'review weekly 9h', 'aulas todas as semanas 9h segunda', 'treino semanal 18h qua', 'every week cleaning', '  spaced   out   18h  ', 'today', 'hoje', '18h', 'tomorrow 18h',
  'mon tue wed', 'Monday meeting monday 9h', 'segunda', 'mercado', 'seg 9h', 'Sunday', 'dinner sunday 8pm', 'Jantar domingo 20h-22h30', 'corrida', 'estudo física', 'pequeno-almoço 8h',
  'home alone', 'me time', 'Café c/ Ana 16h', 'Submit hw 5/10', 'Submit hw 4/10', 'Sprint 1/2 review 10h', 'Flight TP123 6:05', 'v2.10 release', 'A 9:00-10:30 e 14:00-15:00',
  'às 9', 'as 9 correr', 'das 9 às 10 correr', 'Correr\u00a018h', 'Correr\t18h', 'emoji 🎉 18h', 'ÉPOCA normal 10/1 9h', 'until 5', 'x', 'próxima sexta', 'tomorrow monday', 'hoje sexta 9h',
  'every tues 10h', 'thurs 10h', 'wed. 10h', 'fri-feira 10h', 'sexta-feira', '9h', '9-10', '9:00 - 10:30 Calculus', '9:00-10:30', 'Lab 14:00-13:00', 'Lab 9h-9h',
];

// ---------------------------------------------------------------- run the web code at a given time

function load(now) {
  const store = new Map([['personal-dashboard.v1', JSON.stringify(planner)], ['pd.meals.v1', JSON.stringify(meals)]]);
  const window = {
    localStorage: { getItem: (k) => store.get(k) ?? null, setItem: (k, v) => store.set(k, String(v)) },
    addEventListener() {}, dispatchEvent() {}, UNI_DATA: uni,
    DashboardModules: { workouts: { normalize: (d) => d, localStorage: { load: () => ({ sessions: [] }) } } },
  };
  const context = vm.createContext({ window, localStorage: window.localStorage, document: { currentScript: null }, console, CustomEvent: class {}, URL });
  const run = (code) => vm.runInContext(code, context);
  run(`(() => { const Real = Date; const now = ${now.getTime()};
    globalThis.Date = class extends Real { constructor(...a) { if (a.length) super(...a); else super(now); } static now() { return now; } }; })()`);
  run(read('js/store.js'));
  run('var Store = window.Store, D = window.D;');
  run(read('js/core.js'));
  run('var Dashboard = window.Dashboard, DashboardModules = window.DashboardModules;');
  for (const f of ['modules/meals/meals.js', 'js/modules/uni.js', 'modules/workouts/register.js', 'js/modules/meals.js']) run(read(f));
  window.Store.load();
  return window;
}

const plain = (v) => JSON.parse(JSON.stringify(v));
const pick = (o, keys) => Object.fromEntries(keys.map((k) => [k, o[k] ?? null]));

const quick = ['2026-10-05T14:50', '2026-12-30T00:30', '2028-02-29T23:30'].map((at) => {
  const { Dashboard } = load(new Date(at));
  const base = '2026-10-09'; // the day on screen, not the day it is
  return { today: at.slice(0, 10), base, lines: lines.map((text) => ({ text, ...pick(Dashboard.parseQuick(text, base), ['kind', 'title', 'date', 'start', 'end', 'category', 'weekly']) })) };
});

const w = load(new Date('2026-10-05T14:50'));
const days = [];
for (let d = '2026-09-28'; d <= '2026-10-13'; d = w.D.addDays(d, 1)) days.push(d);
days.push('2028-02-29', '2028-03-07');

const area = (item) => w.Dashboard.category(item.category).id;

// ---------------------------------------------------------------- backups of the planner

const backup = w.Store.exportJSON();
const event = (rest) => `{"events":[{"id":"e1",${rest}}]}`;
const backups = [
  backup, JSON.stringify(planner), `\n\t ${backup} \r\n`, `\ufeff${backup}`, backup.slice(0, -20), `${backup}${backup}`, `${backup} (sent from my phone)`,
  '{"events":[]}', '{"tasks":[{"id":"t1","title":"x"}],"notes":null,"modules":"x","schema":7,"more":1}', '{"events":{},"tasks":[]}', '{"events":[],"notes":5,"modules":true}',
  JSON.stringify(meals), JSON.stringify(planner.modules.workout), '{"events":{},"tasks":{}}', '{}', '[]', '[{"events":[]}]', 'null', '5', '"text"', 'hello', '{', '',
  event('"title":"a \\n b \\" c \\\\"'), event('"title":"line\nbreak"'), event('"title":"tab\there"'), event('"title":plain'), event('“title”:"x"'), event('"title":“x”'), event("'title':'x'"),
  event('"done":true,"x":false,"y":null,"z":-1.5'), event('"done":True'), event('"n":01'), event('"n":1.'), event('"n":.5'), event('"n":+1'), event('"n":NaN'), event('"n":1,'), event('"n":[1,]'), event('"n":0x1F'),
];
const restored = (text) => {
  try { w.Store.importJSON(text.trim()); } catch { return null; } // js/app.js trims it
  return plain(w.Store.get());
};
const savedPlanner = backups.map((text) => ({ text, planner: restored(text) }));
w.Store.reset();
const blankPlanner = plain(w.Store.get());
restored(backup);
const fixtures = {
  note: 'Written by android/tools/web-fixtures.mjs from the web app. Do not edit by hand.',
  quick,
  docs: { planner, meals, uni },
  today: '2026-10-05',
  backup,
  backups: savedPlanner,
  blankPlanner,
  days: days.map((date) => ({
    date,
    events: w.Dashboard.eventsFor(date).map((e) => ({ ...pick(e, ['id', 'title', 'source']), start: e.start || null, end: e.end || null, category: area(e), weekly: !!e.weekly, sample: !!e.sample })),
    tasks: w.Dashboard.tasksFor(date).map((t) => ({ ...pick(t, ['id', 'title', 'due', 'source']), done: !!t.done, category: area(t), sample: !!t.sample })),
    meals: pick(plain(w.PDModules.meals.summary(date)), ['kcal', 'protein', 'carbs', 'fat', 'water', 'body']),
  })),
};

/** JSON with the outer [depth] levels on lines of their own: few lines, and still readable in a diff. */
const text = (v, depth, indent = '') => {
  if (!depth || v === null || typeof v !== 'object' || !Object.keys(v).length) return JSON.stringify(v);
  const inside = Object.entries(v).filter(([, x]) => x !== undefined).map(([k, x]) => `${indent} ${Array.isArray(v) ? '' : `${JSON.stringify(k)}: `}${text(x, depth - 1, `${indent} `)}`).join(',\n');
  return Array.isArray(v) ? `[\n${inside}\n${indent}]` : `{\n${inside}\n${indent}}`;
};
const write = (path, data, depth = 3) => writeFileSync(new URL(path, import.meta.url), text(plain(data), depth) + '\n');
write('../core/src/test/resources/web.json', fixtures);
write('../core/src/test/resources/uni.json', { note: fixtures.note, uni: uniPages() });
write('../core/src/test/resources/workouts.json', { note: fixtures.note, ...workouts });
write('../core/src/test/resources/meals.json', { note: fixtures.note, ...mealsPages });
write('../core/src/test/resources/tutor.json', { note: fixtures.note, ...tutorPages() });
write('../core/src/test/resources/news.json', { note: fixtures.note, ...(await newsPages()) });
writeFileSync(new URL('../core/src/main/resources/gym.json', import.meta.url), JSON.stringify(gym).replace(/\],\["/g, '],\n["') + '\n');
write('../core/src/main/resources/foods.json', foods, 4);
console.log(`${quick.length * lines.length} quick add lines, ${days.length} days, ${foods.groups.flatMap(([, list]) => list).length} foods`);
