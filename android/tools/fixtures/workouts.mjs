// The Workouts page as modules/workouts/workouts.js draws it and works: what is on it, as words from top to
// bottom, and what a list of taps does to the workout in progress and to the log.
import { readFileSync } from 'node:fs';
import vm from 'node:vm';
import { ENGLISH, patch, words } from './words.mjs';

const read = (name) => readFileSync(new URL(`../../../modules/workouts/${name}`, import.meta.url), 'utf8');

// Drawings become words, so they can be compared: which muscles are lit, and how strongly.
let code = read('workouts.js');
code = patch(code, '  function bodySvg(view, levels, viewBox, cls) {\n', `  function bodySvg(view, levels) {
    return '\\0' + view + ' ' + Object.keys(levels).sort().map(function (m) { return m + levels[m]; }).join(' ') + '\\0';
  }
  function drawing(view, levels, viewBox, cls) {\n`);
code = patch(code, '  function thumb(muscle, size) {\n', "  function thumb(muscle) { return '\\0[' + muscle + ']\\0'; }\n  function drawnThumb(muscle, size) {\n");
code = patch(code, '  function ic(name, cls) {\n', "  function ic(name) { return ['trophy', 'up'].indexOf(name) < 0 ? '' : '\\0(' + name + ')\\0'; }\n  function drawnIcon(name, cls) {\n");
code = patch(code, "    title: 'Workouts',\n", "    title: 'Workouts',\n    gym: { library: LIBRARY, templates: TEMPLATES, guesses: GUESSES.map(function (g) { return [g[0].source, g[1]]; }) },\n");
const scripts = ['exercises.js', 'exercise-howto.js'].map(read).concat(code, read('insights.js'), read('transfer.js'));

function pageWords(html) {
  return words(html
    .replace(/<div class="wt-tabs"[\s\S]*?<\/div>/, '')
    .replace(/<button class="wt-(btn|iconbtn|check|delset|back|banner)\b[\s\S]*?<\/button>|<div class="wt-(seg|legend)"[\s\S]*?<\/div>/g, '')
    .replace(/<select[\s\S]*?<option[^>]* selected>([^<]*)[\s\S]*?<\/select>/g, '\0$1\0')
    .replace(/<input type="number"[^>]*placeholder="([^"]*)" value="([^"]*)"[^>]*>/g, '\0$1|$2\0').replace(/<input [^>]* value="([^"]*)">/g, '\0$1\0')
    .replace(/<div class="wt-set-row( is-done)?( is-warm)?" role="row">/g, '\0row$1$2\0')
    .replace(/<\w+ class="wt-(?:wd|cal-day)( is-on)?( is-today)?( is-sel)?"/g, '\0$1$2$3\0$&')
    .replace(/<i class="(l\d|is-future)[^"]*"/g, '\0$1\0$&')
    .replace(/<svg class="wt-chart" [\s\S]*?<\/svg>/g, (svg) => svg.replace(/<text[\s\S]*?<\/text>/g, '')));   // its axis is up to the app
}

/** The page at a time, with a log and what is open on it. tap() presses a button by its data- fields. */
function open(at, log, state = {}) {
  let now = new Date(at).getTime();
  let saved = log;
  const toasts = [];
  const node = () => {
    const on = {};
    return {
      dataset: {}, classList: { add() {}, remove() {}, toggle() {} }, innerHTML: '', isConnected: true, clientWidth: 328, children: [], on, setAttribute() {},
      addEventListener(type, f) { on[type] = f; }, contains: () => true, querySelector: () => null, querySelectorAll: () => [], remove() {}, focus() {}, getBoundingClientRect: () => ({ top: 0 }),
      appendChild(child) { this.children.push(child); if (child.className === 'wt-toast') toasts.push(child); },
    };
  };
  const window = { localStorage: { getItem: () => null, setItem() {}, removeItem() {} } };
  const context = vm.createContext({
    window, console, setTimeout() {}, setInterval() {}, clearInterval() {}, clock: () => now,
    document: { currentScript: null, documentElement: node(), body: node(), createElement: node },
    FileReader: class { readAsText(text) { this.result = text; this.onload(); } },
  });
  vm.runInContext("(() => { const Real = Date; globalThis.Date = class extends Real { constructor(...a) { if (a.length) super(...a); else super(clock()); } static now() { return clock(); } }; })();", context);
  vm.runInContext(ENGLISH, context);
  vm.runInContext('Math.random = () => 0.5', context);   // for the same ids every time
  // The app doesn't weigh a comma against a bracket like a browser does when it sorts names.
  vm.runInContext('String.prototype.localeCompare = function (o) { const [a, b] = [this.toLowerCase(), o.toLowerCase()]; return a < b ? -1 : a > b ? 1 : 0; }', context);
  for (const script of scripts) vm.runInContext(script, context);
  const el = node();
  const layer = context.document.body;
  const module = window.DashboardModules.workouts;
  const storage = { load: () => structuredClone(saved), save: (d) => { saved = JSON.parse(JSON.stringify(d)); } };
  const page = module.mount(el, { storage, state, embedded: true });
  const target = (fields) => ({
    dataset: Object.fromEntries(Object.entries(fields).filter(([, v]) => v !== undefined).map(([k, v]) => [k, String(v)])), value: fields.value, files: [fields.file],
    closest: (what) => (what === 'button' ? target(fields) : null),
  });
  const does = (type, fields) => {
    toasts.length = 0;
    el.on[type]({ target: target(fields) });
    return { toast: toasts.map((t) => t.textContent)[0] ?? null, undo: toasts.map((t) => t.children[0]?.on.click)[0] };
  };
  return {
    module, state, words: () => pageWords(el.innerHTML), picker: () => pageWords(layer.children[0].innerHTML),
    log: () => saved, tap: (fields) => does('click', fields), type: (fields) => does('input', fields), choose: (fields) => does('change', fields), later: (minutes) => { now += minutes * 60_000; },
    redraw: () => page.refresh(), transfer: window.DashboardModules.workoutTransfer,
  };
}

// ---------------------------------------------------------------- a log with a bit of everything

const lift = (name, sets, extra = {}) => ({ name, sets: sets.map(([weight, reps, warmup]) => ({ reps, weight, ...(warmup && { warmup }) })), ...extra });
const cardio = (name, ...sets) => ({ name, sets });
let made = 0;
const workout = (date, title, exercises, extra = {}) => ({ id: `w${++made}`, date, title, notes: '', exercises, createdAt: 1000 + made, ...extra });
const log = {
  version: 1, unit: 'kg', rest: 120, muscles: { zumba: 'cardio', 'press da casa': 'shoulders' },
  sessions: [
    workout('2026-07-15', 'Push', [lift('Bench press', [[40, 10, true], [60, 8], [60, 8], [60, 7]]), lift('Lateral raise', [[8, 12], [8, 12]])], { duration: 48 }),
    workout('2026-08-26', 'Push', [lift('Bench press', [[60, 8], [62.5, 6]]), lift('Overhead press', [[35, 8], [35, 8], [35, 6]], { rest: 180 })], { duration: 61 }),
    workout('2026-09-16', 'Pull', [lift('Pull-up', [[0, 8], [0, 7]]), lift('Barbell row', [[50, 10], [50, 10], [50, 10]]), lift('hammer  CURL', [[12, 10]])], { duration: 52, notes: 'Short on time.' }),
    workout('2026-09-18', 'Corrida', [cardio('Running', { km: 5, min: 27.5 }), cardio('Zumba', { min: 30 })]),
    workout('2026-09-22', 'Push', [lift('Bench press', [[42.5, 10, true], [65, 6], [65, 6], [65, 5]]), lift('Overhead press', [[37.5, 8]]), lift('Lateral raise', [[10, 12]]), lift('Triceps pushdown', [[25, 12]]), lift('Press da casa', [[20, 10]])], { duration: 125 }),
    workout('2026-09-24', '', [lift('Mystery move', [[10, 10]]), lift('Supino inclinado', [[50, 8]]), lift('Agachamento livre', [[80, 5]])]),
    workout('2026-09-30', 'pull ', [lift('Pull-up', [[0, 10], [0, 8], [5, 5]]), lift('Barbell row', [[55, 8], [55, 8]]), lift('Hammer curl', [[14, 8], [12, 10]])], { duration: 45 }),
    workout('2026-10-02', 'Corrida', [cardio('Running', { km: 6.25, min: 33 }, { km: 1, min: 6 })], { duration: 39 }),
    workout('2026-10-05', 'Legs', [lift('Squat', [[60, 5, true], [100, 5], [100, 5], [102.5, 3]]), lift('Romanian deadlift', [[80, 10], [80, 10]]), lift('Standing calf raise', [[60, 15], [60, 15], [60, 15]]), lift('Plank', [[0, 60]])], { duration: 71.6, notes: 'Knee fine.\nMore <sleep> & water' }),
    workout('2026-10-05', 'Push', [lift('Bench press', [[70, 5], [67.5, 5]]), lift('Bench press', [[40, 20]])]),
    workout('2026-10-07', 'Push', [lift('Bench press', [[70, 5], [70, 4]]), lift('Overhead press', [[40, 8]])], { duration: 40 }),
  ],
};
const pounds = {
  version: 1, unit: 'lb', sessions: [
    workout('2026-10-01', 'Run', [cardio('Running', { km: 3, min: 27 })]), workout('2026-10-03', '', [lift('Push-up', [[0, 20], [0, 15]])]), workout('2026-10-08', 'Run', [cardio('Running', { km: 3.1, min: 27 })]),
    workout('2026-10-09', 'Heavy', [lift('Deadlift', [[225, 1], [315, 1], [185, 20], [205, 11]]), lift('Push-up', [[0, 21]])]),
  ],
};
const AT = '2026-10-07T18:05';

// ---------------------------------------------------------------- what the app is compared with

const screens = [
  ['start', AT, log], ['start', '2026-10-12T08:00', log], ['start', AT, pounds], ['start', AT, { version: 1, unit: 'kg', sessions: [] }],
  ['history', AT, log, { histMore: 99 }], ['history', AT, pounds, { histDay: '2026-10-03', histMonth: '2026-08' }],
  ['progress', AT, log, { weekMetric: 'volume' }], ['progress', '2026-10-10T08:00', log, { weekMetric: 'time', muscleDays: 7 }], ['progress', AT, pounds],
  ...['bench press', 'pull-up', 'running', 'zumba', 'mystery move', 'overhead press'].map((progressEx) => ['progress', AT, log, { progressEx }]),
  ...['volume', 'top'].map((metric) => ['progress', AT, log, { progressEx: 'bench press', metric }]), ['progress', AT, log, { progressEx: 'running', metric: 'min' }], ['progress', AT, log, { progressEx: 'pull-up', metric: 'volume' }],
  ['progress', AT, pounds, { progressEx: 'deadlift' }], ['progress', AT, pounds, { progressEx: 'running' }], ['progress', AT, pounds, { progressEx: 'push-up', metric: 'reps' }],
].map(([tab, at, data, state = {}]) => ({ screen: tab, at, log: data === log ? 0 : data === pounds ? 1 : 2, ...state, words: open(at, data, { tab: tab === 'start' ? 'log' : tab, ...state }).words() }));

const t = (a, ex, set, more) => ({ do: 'tap', a, ex, set, ...more });
const type = (f, value, ex, set) => ({ do: 'type', f, value, ex, set });
const plays = [
  // A template, with sets logged in every way there is.
  [
    t('start-template', undefined, undefined, { i: 0 }), t('done', 0, 0), t('done', 0, 0), t('done', 0, 0), type('weight', '72.5', 0, 1), type('reps', '6', 0, 1), t('done', 0, 1), t('warm', 0, 0), t('use-prev', 0, 2), t('add-set', 0),
    t('done', 5, 0), type('reps', '12', 5, 0), t('done', 5, 0), t('del-set', 0, 3, { undo: true }), t('del-set', 3, 0), t('del-ex', 1), t('move-up', 2), t('move-down', 0),
    { do: 'choose', a: 'rest', ex: 0, value: 45 }, type('title', '  Push   day '), type('notes', ' Good one\n'), { do: 'wait', minutes: 47.4 }, t('save'),
  ],
  // The same workout again, and one more exercise of each kind.
  [
    t('start-from', undefined, undefined, { id: 'w9' }), t('add-ex'), t('pick', undefined, undefined, { name: 'Running' }), t('done', 4, 0), t('add-ex'), t('pick', undefined, undefined, { name: 'Pull-up' }), t('done', 5, 2), t('use-prev', 5, 0), t('use-prev', 5, 1),
    t('add-ex'), t('pick', undefined, undefined, { name: 'Good morning' }), type('weight', '30', 6, 1), type('reps', '10', 6, 1), t('done', 6, 1), t('replace', 1), t('pick', undefined, undefined, { name: 'Zumba' }), t('done', 1, 0), t('use-prev', 1, 0), t('done', 1, 0), t('done', 0, 0), t('done', 3, 0),
    t('save'),
  ],
  // An empty one that lasts too long to be true.
  [t('start'), t('save'), t('add-ex'), t('pick', undefined, undefined, { name: 'Plank' }), t('save'), t('done', 0, 0), { do: 'wait', minutes: 601 }, t('save')],
  // An old one, changed.
  [t('edit', undefined, undefined, { id: 'w5' }), type('reps', '7', 0, 1), type('weight', '', 4, 0), type('reps', '', 1, 0), type('date', '2026-09-23'), t('add-set', 3), t('save')],
  [t('edit', undefined, undefined, { id: 'w4' }), type('km', '5.5', 0, 0), type('min', '28', 0, 0), t('save')],
].map((steps) => {
  const page = open(AT, log);
  return steps.map(({ do: what, undo, ...fields }) => {
    const before = JSON.stringify(page.log());
    let toast = null;
    if (what === 'wait') page.later(fields.minutes);
    else {
      const said = page[what](fields);
      toast = said.toast;
      if (undo) said.undo({ stopPropagation() {} });
    }
    if (what !== 'tap') page.redraw();
    const live = page.state.tab === 'log' && !page.state.picker;
    return { do: what, undo, ...fields, toast, words: live ? page.words() : undefined, log: JSON.stringify(page.log()) === before ? undefined : page.log() };
  });
});

const picks = [
  {}, { q: 'dumbbell press' }, { q: 'CURL', muscle: 'biceps' }, { q: 'row', eq: 'Cable' }, { muscle: 'glutes' }, { q: 'supino' }, { q: ' Remada  alta ', muscle: 'back' }, { q: 'bench press' }, { q: 'xyz' }, { muscle: 'cardio' }, { q: 'hold', eq: 'Bodyweight' }, { q: '90' },
].map((search) => {
  const page = open(AT, log);
  page.tap({ a: 'add-ex' });
  Object.assign(page.state.picker, { limit: 2000, ...search });
  page.redraw();
  return { ...search, words: page.picker() };
});

const howTo = ['bench press', 'zumba', 'plank', 'squat', 'running'].map((name) => {
  const page = open(AT, log);
  page.tap({ a: 'add-ex' });
  Object.assign(page.state.picker, { info: name, q: name });
  page.redraw();
  const all = page.picker();
  const from = all.findIndex((w) => /^(front|back) /.test(w));
  return { name, words: from < 0 ? [] : all.slice(from, all.findIndex((w, i) => i > from && w.startsWith('['))).filter((w) => !/^\d+ match(es)?$/.test(w)) };
});

const csv = {
  hevy: '"title","start_time","end_time","description","exercise_title","superset_id","exercise_notes","set_index","set_type","weight_kg","reps","distance_km","duration_seconds","rpe"\n"Morning, legs","1 Oct 2026, 07:41","1 Oct 2026, 08:45","said ""ok""","Squat (Barbell)","","","0","warmup","60","5","","",""\n"Morning, legs","1 Oct 2026, 07:41","1 Oct 2026, 08:45","","Squat (Barbell)","","","1","normal","102.5","5","","",""\n"Morning, legs","1 Oct 2026, 18:00","1 Oct 2026, 18:20","","Treadmill","","","0","normal","","","3.2","1200",""\n',
  strong: 'Date;"Workout Name";Duration;"Exercise Name";"Set Order";Weight;Reps;Distance;Seconds;Notes;"Workout Notes"\n2026-09-30 18:00:00;"Evening";1h 5m;"Bench Press (Barbell)";W;45;10;0;0;"";"tired"\n2026-09-30 18:00:00;"Evening";1h 5m;"Bench Press (Barbell)";1;132,5;5;0;0;"";""\n2026-09-30 18:00:00;"Evening";1h 5m;"Bench Press (Barbell)";Rest Timer;0;0;0;90;"";""\n2026-09-30 18:00:00;"Evening";1h 5m;"Plank";1;0;0;0;0;"";""\n',
  fitnotes: 'Date,Exercise,Category,Weight,Weight Unit,Reps,Distance,Distance Unit,Time,Comment\n2026-09-28,Lat Pulldown,Back,110,lbs,10,,,,"wide, slow"\n2026-09-28,Rowing,Cardio,,,,2000,m,0:08:30,\n2026-09-29,Cycling,Cardio,,,,10,mi,35:30,\n',
  byHand: 'Data,Exercício,Peso,Repetições,Notas\n31/12/2025,Supino,60,8,bom\n31/12/2025,Supino,60,8,\n5.1.2026,Remada,=1+1,10,\n12/13/2025,Prensa,100,12,\n,Sem data,1,1,\n30/12/2025,,1,1,\n30/12/2025,Nada,,,\n"Jan 2, 2026 10:15",Agachamento,80,5,\n',
  same: null, nothing: 'Date,Exercise\n', noColumns: 'a,b\n1,2\n', odd: '\ufeffdate,exercise,reps,weight,warmup,duration\r\n2026-10-01,"Line\nbreak",8.4,50,x,3900\r\n2026-10-01,"\'=Sum",8,50,no,45\r\n2026-10-02,\'-Minus,8,50,,\r\n',
};
const imports = [['kg', log], ['lb', { version: 1, unit: 'lb', sessions: [] }]].flatMap(([unit, data], i) => Object.entries(csv).map(([name, text]) => {
  const page = open(AT, data, { tab: 'data' });
  const file = text ?? page.transfer.toCSV(log).replace('Push', 'Changed');
  const before = page.log().sessions.length;
  const { toast } = page.choose({ a: 'import', file });
  return { name, log: i === 0 ? 0 : 2, unit, text: file, toast, new: page.log().sessions.slice(before) };
}));

export default { logs: [log, pounds, { version: 1, unit: 'kg', sessions: [] }], screens, plays, picks, howTo, imports, csv: open(AT, log).transfer.toCSV(log) };
export const gym = open(AT, log).module.gym;
