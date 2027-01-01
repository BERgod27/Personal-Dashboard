// The app's own rules (js/tutor-actions.js, js/tutor-assistant.js) in Node, and made-up dashboards to go with them.
// Nothing here is real data: every dashboard is drawn from the lists below.
import { readFileSync } from 'node:fs';
import vm from 'node:vm';

const read = (name) => readFileSync(new URL(`../../../${name}`, import.meta.url), 'utf8');
const ctx = vm.createContext({ console });
ctx.window = ctx;
for (const f of ['modules/meals/food-names.js', 'modules/workouts/exercise-names.js', 'modules/workouts/exercises.js', 'js/tutor-actions.js', 'js/tutor-assistant.js']) vm.runInContext(read(f), ctx, { filename: f });

/** Made in another context, so compared and printed as plain JSON. */
export const plain = (v) => JSON.parse(JSON.stringify(v));
export const A = ctx.TutorActions, S = ctx.TutorAssistant, N = ctx.MealFoodNames;
const groups = vm.runInNewContext(read('modules/meals/meals.js').match(/var FOOD_GROUPS = (\[[\s\S]*?\n {2}\]);/)[1]);
export const FOODS = groups.flatMap(([group, rows]) => rows.map(([id, name, kcal, protein, carbs, fat]) => ({ id, name, kcal, protein, carbs, fat, group, builtin: true })));
export const food = (id) => FOODS.find((f) => f.id === id) ?? (() => { throw new Error(`no food ${id}`); })();
export const setups = () => plain({ log: { system: A.SYSTEM, tools: A.TOOLS }, ...S.setups() });

export function env(board) {
  return {
    today: board.today, now: board.now, glass: 250, unit: 'kg', weight: board.weight[0]?.kg ?? null, used: [],
    tasks: board.tasks.map((t) => ({ id: t.key, title: t.title })),
    findFood: (text, unit) => N.findAll(text, FOODS, unit), mentioned: (text) => N.mentioned(text, FOODS), gramsFor: N.gramsFor,
    findExercise: (name) => ctx.WorkoutExerciseNames.find(name, [], ctx.WorkoutExercises.list),
  };
}

/** The same numbers every time, so that the same lists give the same examples. */
export function dice(seed) {
  const next = () => { seed = (seed + 0x6d2b79f5) | 0; let t = Math.imul(seed ^ (seed >>> 15), 1 | seed); t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t; return ((t ^ (t >>> 14)) >>> 0) / 4294967296; };
  const int = (a, b) => a + Math.floor(next() * (b - a + 1));
  const one = (list) => list[int(0, list.length - 1)];
  const some = (list, n) => { const left = [...list], out = []; while (out.length < n && left.length) out.push(left.splice(int(0, left.length - 1), 1)[0]); return out; };
  return { next, int, one, some, chance: (p) => next() < p };
}

const DAY = {
  breakfast: ['oats', 'papo-seco', 'bread-whole', 'egg', 'banana', 'yogurt-greek', 'skyr', 'queijo-flamengo', 'coffee-milk', 'cafe', 'milk-semi', 'granola', 'butter', 'croissant'],
  lunch: ['rice-cooked', 'chicken-breast', 'bacalhau-bras', 'feijoada', 'soup-veg', 'salmon', 'potato-boiled', 'arroz-pato', 'bitoque', 'pasta-cooked', 'tuna-can', 'lettuce', 'tomato', 'cafe'],
  snack: ['banana', 'apple', 'pera', 'yogurt-greek', 'almonds', 'pastel-nata', 'walnuts', 'iogurte-proteico', 'bolacha-maria', 'orange', 'papo-seco', 'ham'],
  dinner: ['caldo-verde', 'dourada', 'porco-febras', 'rice-cooked', 'broccoli', 'sweet-potato', 'omelete', 'francesinha', 'turkey-breast', 'pasta-cooked', 'cod', 'chickpeas', 'vaca-alcatra', 'canja'],
};
export const TASKS = ['Entregar relatório de Bases de Dados', 'Pagar a renda', 'Comprar prenda para a Inês', 'Renovar o passe', 'Marcar consulta no dentista', 'Estudar para Álgebra', 'Devolver livros à biblioteca', 'Levar o carro à oficina', 'Ligar ao senhorio',
  'Fix the printer', 'Email the professor', 'Buy protein powder', 'Clean the kitchen', 'Finish the slides', 'Lavar a roupa', 'Enviar o currículo', 'Cortar o cabelo', 'Call the bank'];
const EVENTS = [['Exame de Estatística', '09:30', '11:30'], ['Consulta no oftalmologista', '16:00', '16:45'], ['Jantar com a Marta', '20:00', '22:00'], ['Reunião de grupo', '14:30', '15:30'], ['Sistemas Operativos', '10:00', '12:00'], ['Programação Web', '08:30', '10:30'],
  ['Aniversário do avô', '19:30', '22:30'], ['Dentist', '11:15', '12:00'], ['Football with Tiago', '18:00', '19:30'], ['Entrevista de estágio', '15:00', '15:45'], ['Concerto', '21:30', '23:30'], ['Exame de Química', '14:00', '16:00']];
const WORKOUTS = [['Pernas', 'Squat 4 × 8 at 85 kg, Leg press 3 × 12 at 150 kg'], ['Costas', 'Deadlift 3 × 5 at 110 kg, Lat pulldown 3 × 10 at 55 kg'], ['Peito', 'Bench press 4 × 6 at 72.5 kg, Push-up 3 × 15'], ['Ombros', 'Shoulder press 4 × 8 at 40 kg'],
  ['', 'Running 6 km in 32 min'], ['', 'Swimming 40 min'], ['Pull', 'Barbell row 4 × 10 at 60 kg, Biceps curl 3 × 12 at 14 kg'], ['', 'Cycling 21 km in 55 min']];

/** A made-up dashboard, in the shape that js/tutor-assistant.js calls the board. */
export function dashboard(d, { full = false, empty = false } = {}) {
  const today = A.addDays('2026-10-01', d.int(0, 270)), yesterday = A.addDays(today, -1);
  const b = { today, now: d.int(8 * 60, 23 * 60 + 30), food: [], eaten: [], goals: { kcal: d.int(18, 30) * 100, protein: d.int(10, 18) * 10, carbs: d.int(20, 32) * 10, fat: d.int(5, 9) * 10 }, water: [], waterGoal: d.one([2000, 2500, 3000]), weight: [], recent: [], tasks: [], events: [], workouts: [] };
  let n = 0;
  for (const date of [today, yesterday]) {
    const sum = { kcal: 0, protein: 0, carbs: 0, fat: 0 };
    for (const slot of Object.keys(DAY)) {
      if (empty && date === today) continue;
      if (!full && d.chance(0.35)) continue;
      for (const id of d.some(DAY[slot], d.int(1, 3))) {
        const f = food(id), usual = N.names[id]?.[1] === undefined ? 100 : N.names[id][0], grams = usual >= 100 ? Math.round(usual * d.one([0.8, 1, 1, 1.2, 1.5]) / 10) * 10 : usual;
        const row = { key: `k${++n}`, name: f.name, date, slot, grams };
        for (const k of Object.keys(sum)) { row[k] = Math.round(f[k] * grams) / 100; sum[k] += row[k]; }
        b.food.push(row);
      }
    }
    b.eaten.push({ date, ...sum });
  }
  b.water.push({ date: today, ml: empty ? 0 : d.int(0, 9) * 250 });
  if (d.chance(0.7)) b.water.push({ date: yesterday, ml: d.int(2, 11) * 250 });
  const kg = d.int(620, 860) / 10;
  if (d.chance(0.85)) b.weight.push({ date: A.addDays(today, -d.int(0, 5)), kg }, { date: A.addDays(today, -d.int(7, 14)), kg: Math.round((kg + d.int(-9, 9) / 10) * 10) / 10 });
  b.tasks = d.some(TASKS, d.int(2, 5)).map((title) => ({ key: `k${++n}`, title, due: d.chance(0.25) ? null : A.addDays(today, d.int(-4, 9)) })).sort((x, y) => ((x.due ?? '9') < (y.due ?? '9') ? -1 : 1));
  b.events = d.some(EVENTS, d.int(2, 4)).map(([title, start, end]) => ({ key: `k${++n}`, title, date: A.addDays(today, d.int(0, 7)), start, end, weekly: /Sistemas|Programação/.test(title) })).sort((x, y) => (x.date + x.start < y.date + y.start ? -1 : 1));
  let back = d.int(0, 2);
  b.workouts = d.some(WORKOUTS, d.int(1, 4)).map(([title, sets]) => { const date = A.addDays(today, -back); back += d.int(1, 4); return { key: `k${++n}`, date, title, sets }; });
  return b;
}

/** Puts one more food on a dashboard, and returns it. */
export function eat(b, id, grams, slot, date = b.today) {
  const f = food(id), row = { key: `x${b.food.length}`, name: f.name, date, slot, grams }, day = b.eaten.find((e) => e.date === date);
  for (const k of ['kcal', 'protein', 'carbs', 'fat']) { row[k] = Math.round(f[k] * grams) / 100; day[k] += row[k]; }
  b.food.push(row);
  return row;
}

const day = (b, date) => { const n = Math.round((new Date(date) - new Date(b.today)) / 864e5); return n === 0 ? 'today' : n === -1 ? 'yesterday' : n === 1 ? 'tomorrow' : `${A.DAYS[A.weekday(date)].slice(0, 3)} ${+date.slice(8)} ${A.MONTHS[+date.slice(5, 7) - 1].slice(0, 3)}`; };
const up = (s) => s.charAt(0).toUpperCase() + s.slice(1);

/** An entry as TutorData.describe() in the app puts it into words, for what the model reads under [Done just now]. */
export function line(b, e) {
  const x = e.data, on = x.date && x.date !== b.today ? ` · ${day(b, x.date)}` : '';
  const was = b.food.find((f) => f.key === (x.foods?.[0] ?? x.id));
  switch (e.type) {
    case 'food': return `Added: ${x.name} · ${x.grams} g · ${x.kcal} kcal · ${up(x.slot)}${on}`;
    case 'water': return `Added: Water · ${x.ml} ml${on}`;
    case 'weight': return `Added: Weight · ${x.kg} kg${on}`;
    case 'sets': return `Added: ${x.exercise} · ${x.sets} × ${x.reps || '?'}${x.weight ? ` at ${x.weight} kg` : ''}${on}`;
    case 'cardio': return `Added: ${x.exercise} · ${[x.km && `${x.km} km`, x.min && `${x.min} min`].filter(Boolean).join(' in ') || 'Workout'}${on}`;
    case 'task': return `Added: ${x.title} · Task · ${x.due ? `due ${day(b, x.due)}` : 'no date'}`;
    case 'event': return `Added: ${x.title} · ${x.weekly ? `Every ${A.DAYS[A.weekday(x.date)]} from ${day(b, x.date)}` : up(day(b, x.date))}${x.start ? ` · ${x.start} to ${x.end}` : ' · all day'}`;
    case 'done': return `Ticked off: ${x.title}`;
    case 'delete': return `Deleted: ${x.title} · From ${[x.slot, x.kind !== 'task' && x.date && day(b, x.date)].filter(Boolean).join(' ')}`.replace(/ · From $/, '');
    case 'move': case 'copy': return `${e.type === 'move' ? 'Moved' : 'Copied'}: ${x.foods.length > 1 ? `${x.foods.length} foods` : was?.name ?? 'Water'} · From ${x.from === x.date ? was?.slot : day(b, x.from)} to ${[x.toSlot && up(x.toSlot), x.from !== x.date && day(b, x.date)].filter(Boolean).join(' ')}`;
    case 'change': {
      const part = (o) => [o.grams && `${o.grams} g`, o.ml && `${o.ml} ml`, o.kg && `${o.kg} kg`, (o.due || o.date) && day(b, o.due || o.date), o.start && `${o.start}${o.end ? `–${o.end}` : ''}`].filter(Boolean).join(' ');
      return `Changed: ${x.set.title ?? x.title}${x.set.title ? ` · Was “${x.title}”` : ''}${part(x.set) ? ` · From ${part(x.was ?? {})} to ${part(x.set)}` : ''}`;
    }
    default: throw new Error(e.type);
  }
}
