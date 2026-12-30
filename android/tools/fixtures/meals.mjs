// The Refeições page as modules/meals/meals.js draws it and works: what is on it, as words from top to bottom,
// and what a list of taps does to the saved meals document.
import { readFileSync } from 'node:fs';
import vm from 'node:vm';
import { patch } from './words.mjs';

let code = readFileSync(new URL('../../../modules/meals/meals.js', import.meta.url), 'utf8');
code = patch(code, '  window.PDModules = window.PDModules || {};\n', `  window.PDModules = window.PDModules || {};
  window.foods = { groups: FOOD_GROUPS, renamed: OLD_NAMES };\n  window.empty = emptyState();\n  window.upgrade = upgrade;\n`);
code = patch(code, "function uid() { return Date.now().toString(36) + Math.random().toString(36).slice(2, 7); }", "var ids = 0; function uid() { return 'new' + (++ids); }");
// The app writes these with a comma too, like the page's other numbers.
code = patch(code, "r1(r.grams / 1000) + ' kg'", "dec(r.grams / 1000) + ' kg'");
for (const macro of ['protein', 'carbs', 'fat']) code = patch(code, `r1(f.${macro}))`, `dec(f.${macro}))`);

// ---------------------------------------------------------------- just enough of a browser

const camel = (name) => name.replace(/-(\w)/g, (_, c) => c.toUpperCase());

class Element {
  constructor(tag) { Object.assign(this, { tag, nodeType: 1, children: [], attrs: {}, on: {}, className: '', parentNode: null, scrollLeft: 0 }); }
  get classList() {
    const all = () => this.className.split(' ').filter(Boolean);
    return { add: (...c) => { this.className = [...new Set([...all(), ...c])].join(' '); }, remove: (...c) => { this.className = all().filter((x) => !c.includes(x)).join(' '); } };
  }
  is(c) { return ` ${this.className} `.includes(` ${c} `); }
  get isConnected() { return true; }
  get firstChild() { return this.children[0]; }
  get textContent() { return this.children.map((c) => (c.nodeType === 3 ? c.text : c.textContent)).join(''); }
  set textContent(text) { this.children = text === '' ? [] : [{ nodeType: 3, text }]; }
  get innerHTML() { return this.children; }
  set innerHTML(html) { this.children = typeof html === 'string' ? [new Element('svg')] : html; }
  get value() { return this.tag !== 'select' ? this.typed ?? '' : (this.all((e) => e.tag === 'option').find((o) => 'selected' in o.attrs) ?? this.children[0]).value; }
  set value(value) {
    if (this.tag !== 'select') this.typed = String(value);
    else for (const o of this.all((e) => e.tag === 'option')) if (o.value === String(value)) o.attrs.selected = ''; else delete o.attrs.selected;
  }
  setAttribute(name, value) { this.attrs[name] = String(value); }
  getAttribute(name) { return this.attrs[name] ?? null; }
  removeAttribute(name) { delete this.attrs[name]; }
  addEventListener(type, f) { (this.on[type] ??= []).push(f); }
  fire(type, more) { for (const f of this.on[type] ?? []) f({ target: this, currentTarget: this, ...more }); }
  appendChild(child) { this.children.push(child); child.parentNode = this; }
  remove() { this.parentNode.children = this.parentNode.children.filter((c) => c !== this); }
  all(test) { return this.children.flatMap((c) => (c.nodeType === 3 ? [] : [...(test(c) ? [c] : []), ...c.all(test)])); }
  querySelector() { return null; }
  focus() {} select() {} click() {}
}

const percent = (style) => `${+Number(style.match(/([\d.]+(?:e-?\d+)?)%/)[1]).toFixed(2)}%`;

function words(node) {
  if (node.nodeType === 3) return [node.text];
  const inside = () => node.children.flatMap(words);
  if (['nav', 'datalist', 'svg', 'style'].includes(node.tag) || (node.tag === 'button' && !node.is('pdm-link'))) return [];
  if (node.tag === 'input') return node.attrs.type === 'file' ? [] : [node.attrs.type === 'checkbox' ? (node.checked ? '[x]' : '[ ]') : `${node.attrs.placeholder ?? ''}|${node.attrs.type === 'number' ? node.value.replace('.', ',') : node.value}`];
  if (node.tag === 'textarea') return [];
  if (node.tag === 'select') return [node.all((e) => e.tag === 'option' && e.value === node.value)[0].textContent];
  if (node.is('pdm-fill') || node.is('pdm-colbar')) return [percent(node.attrs.style)];
  if (node.is('pdm-goal-line')) return [node.attrs.style.match(/([\d.]+)\)$/)[1]];
  if (node.is('pdm-bar') || node.is('pdm-col')) return [node.attrs.title ?? '', ...inside(), node.is('over') || node.all((e) => e.is('over')).length ? 'over' : ''];
  if (node.is('pdm-wchart')) return [node.attrs['aria-label'], ...inside()];
  return inside();
}
const clean = (list) => list.map((w) => String(w).replace(/[\s\u00a0]+/g, ' ').trim()).filter(Boolean);

/** The page at a time, with a meals document and one of its tabs open. */
function open(at, doc, tab = 'today') {
  let saved = JSON.stringify(doc);
  const body = new Element('body');
  const window = { addEventListener() {}, removeEventListener() {}, dispatchEvent() {} };
  const now = new Date(at).getTime();
  const context = vm.createContext({
    window, console, now, setTimeout: () => 0, clearTimeout() {}, CustomEvent: class {}, navigator: {}, URL: {}, Blob: class {},
    localStorage: { getItem: () => saved, setItem: (_, v) => { saved = v; } },
    document: { currentScript: null, body, createElement: (t) => new Element(t), createTextNode: (text) => ({ nodeType: 3, text: String(text) }) },
  });
  vm.runInContext('(() => { const Real = Date; globalThis.Date = class extends Real { constructor(...a) { if (a.length) super(...a); else super(now); } static now() { return now; } }; })();', context);
  // The app sorts names without their accents, and doesn't weigh a comma against a bracket like a browser does.
  vm.runInContext(String.raw`String.prototype.localeCompare = function (o) {
    const [a, b] = [this, o].map((s) => s.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase()); return a < b ? -1 : a > b ? 1 : 0; }`, context);
  vm.runInContext(code, context);
  const el = new Element('div');
  const page = window.PDModules.meals.mount(el, { hideTitle: true, tab });
  const button = (name, n = 0, inside = el) => inside.all((e) => e.tag === 'button' && (e.attrs['aria-label'] ?? e.textContent) === name)[n];
  /** An input by its own name, or by the words over it. */
  const field = (name, n = 0, inside = el) => inside.all((e) => ['input', 'select'].includes(e.tag) && e.attrs['aria-label'] === name)[n]
    ?? inside.all((e) => e.tag === 'label' && e.children[0].textContent === name)[n].all((e) => ['input', 'select'].includes(e.tag))[0];
  const card = (title) => el.all((e) => e.is('pdm-card') && e.all((h) => ['h3', 'summary'].includes(h.tag) && h.textContent === title).length)[0];
  return {
    window, el, page, button, field, card, doc: () => JSON.parse(saved), words: () => clean(words(el.children.find((c) => c.is('pdm-body')))),
    /** What a press makes the message over the page say. */
    said(press) {
      const toast = () => body.children.find((c) => c.is('pdm-toast'));
      const before = toast();
      press();
      const now = toast();
      return { text: now && now !== before ? now.children[0].textContent : null, undo: () => now.children[1].fire('click') };
    },
  };
}

// ---------------------------------------------------------------- documents with a bit of everything

const AT = '2026-10-07T18:05';   // a Wednesday
const day = (back) => { const d = new Date(`${AT.slice(0, 10)}T12:00`); d.setDate(d.getDate() - back); return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`; };
const entry = (id, name, grams, kcal, protein, carbs, fat) => ({ id, name, grams, kcal, protein, carbs, fat });

const full = {
  version: 1,
  goals: { kcal: 2500, protein: 150, carbs: 300, fat: 80, water: 2500 },
  customFoods: [
    { id: 'c-1', name: 'Barra caseira', kcal: 412.5, protein: 20.25, carbs: 50, fat: 12.04 }, { id: 'c-2', name: 'Pão da avó', kcal: 260, protein: 8, carbs: 51.35, fat: 1.5 }, { id: 'c-3', name: 'Zé', kcal: 0, protein: 0, carbs: 0, fat: 0 },
  ],
  meals: [
    { id: 'm1', name: 'Arroz com frango', items: [{ foodId: 'frango-assado', grams: 150 }, { foodId: 'rice-cooked', grams: 180.5 }, { foodId: 'gone', grams: 50 }] },
    { id: 'm2', name: 'Papas de aveia', items: [{ foodId: 'oats', grams: 60 }, { foodId: 'milk-semi', grams: 250 }, { foodId: 'c-1', grams: 33 }] },
    { id: 'm3', name: 'Banana', items: [{ foodId: 'banana', grams: 120 }] },
  ],
  plan: {
    [day(9)]: { lunch: [{ id: 'p0', kind: 'food', foodId: 'oats', grams: 50 }], dinner: [] },
    [day(8)]: { snack: [{ id: 'p01', kind: 'note', text: 'Fruta' }] },
    [day(2)]: { dinner: [{ id: 'p1', kind: 'meal', mealId: 'm1' }], breakfast: [{ id: 'p2', kind: 'food', foodId: 'c-1', grams: 45.5 }, { id: 'p3', kind: 'note', text: 'café' }] },
    [day(1)]: { lunch: [{ id: 'p4', kind: 'food', foodId: 'rice-cooked', grams: 1200 }, { id: 'p5', kind: 'food', foodId: 'gone', grams: 10 }, { id: 'p6', kind: 'meal', mealId: 'gone' }], snack: [] },
    [day(0)]: { breakfast: [{ id: 'p7', kind: 'meal', mealId: 'm2' }], lunch: [{ id: 'p8', kind: 'food', foodId: 'salmon', grams: 170 }, { id: 'p9', kind: 'note', text: 'salada' }], snack: [{ id: 'p10', kind: 'note', text: 'Fruta' }] },
    [day(-4)]: { dinner: [{ id: 'p11', kind: 'food', foodId: 'olive-oil', grams: 10 }] },
  },
  log: {
    [day(0)]: { breakfast: [entry('l1', 'Oats (rolled)', 60, 233.4, 10.1, 39.8, 4.1), entry('l2', 'Barra "extra"', 0, 190, 0, 0, 0)], lunch: [entry('l3', 'Bacalhau à Brás', 300, 540.2, 33.3, 30.1, 31.5)], dinner: [] },
    [day(1)]: { dinner: [entry('l4', 'Francesinha', 0, 2700, 90, 120, 95)] },
    [day(3)]: { snack: [entry('l5', 'Skyr', 150, 94.5, 16.5, 6, 0.3)] },
  },
  shopping: { [day(2)]: { 'rice-cooked': true, 'oats': false } },
  water: { [day(0)]: 750, [day(1)]: 2600 },
  body: { [day(40)]: { weight: 76.4 }, [day(36)]: { waist: 85.5 }, [day(30)]: { weight: 75.9, waist: 84, neck: 37.5 }, [day(20)]: { weight: 75.2 }, [day(12)]: { weight: 74.3, hips: 97 }, [day(5)]: { weight: 74.6 }, [day(1)]: { weight: 73.8, waist: 82 } },
  profile: { sex: 'm', birthYear: 2003, height: 178, activity: 1.55, goal: 'lose', rate: 0.5, glass: 300 },
};

// Four weeks of meals and weights, so the burn comes from them.
const logged = structuredClone(full);
for (let i = 1; i <= 28; i++) if (i % 5) logged.log[day(i)] = { lunch: [entry(`x${i}`, 'Almoço', 0, 1900 + (i * 37) % 300, 120, 200.5, 60)], dinner: [entry(`y${i}`, 'Jantar', 0, 700 + i * 3, 40, 60, 20)] };
Object.assign(logged.profile, { sex: 'f', birthYear: 1999, height: 165, goal: 'gain', rate: 0.25 });
logged.body[day(1)].hips = 99;

const bare = { version: 1, goals: { kcal: 1800 }, customFoods: [], meals: [], plan: {}, log: {}, body: { [day(3)]: { weight: 48 } }, profile: { sex: 'f', birthYear: 1950, height: 150, activity: 1.2, goal: 'lose', rate: 1 } };
const docs = [full, logged, bare, null];

// ---------------------------------------------------------------- what the app is compared with

const back = (page, name, times) => { for (let i = 0; i < times; i++) page.button(name).fire('click'); };
const screens = [];
const show = (tab, doc, more = {}) => {
  const page = open(AT, docs[doc], tab);
  if (more.back) back(page, tab === 'plan' ? 'Semana anterior' : 'Dia anterior', more.back);
  if (more.range) { page.field('Período').value = more.range; page.field('Período').fire('change'); }
  if (more.group) { page.field('Categoria').value = more.group; page.field('Categoria').fire('change'); }
  if (more.search) { page.field('Procurar alimentos').value = more.search; page.field('Procurar alimentos').fire('input'); }
  screens.push({ tab, at: AT, doc, ...more, words: page.words() });
};
for (const doc of docs.keys()) for (const tab of ['today', 'plan', 'foods', 'body', 'goals']) show(tab, doc);
show('today', 0, { back: 1 }); show('today', 0, { back: 3 }); show('plan', 0, { back: 1 }); show('plan', 0, { back: 2 }); show('body', 0, { back: 15 }); show('body', 1, { back: 1, range: 30 }); show('body', 0, { range: 365 });
for (const more of [{ search: 'feijao frade' }, { search: 'FRANGO  assado' }, { search: 'avó' }, { search: 'xyz' }, { group: 'Fruta' }, { group: 'Os meus alimentos' }, { group: 'Peixe', search: 'lata' }, { search: '5%' }]) show('foods', 0, more);

/** What each step of a play means for the page. */
const DO = {
  log: (p, { slot, text, grams }) => { const c = p.card(slot); p.field('Alimento ou refeição guardada', 0, c).value = text; if (grams != null) p.field('Gramas', 0, c).value = grams; p.button('Adicionar', 0, c).fire('click'); },
  unlog: (p, { slot, name }) => p.button(`Remover ${name}`, 0, p.card(slot)).fire('click'),
  logPlan: (p, { slot }) => p.button(slot ? 'Registar' : 'Registar o plano todo', 0, slot ? p.card(slot) : p.el).fire('click'),
  quick: (p, { name, slot, kcal, protein, carbs, fat }) => { for (const [f, v] of [['O que comeste?', name], ['Refeição', slot], ['kcal', kcal], ['Proteína', protein], ['Hidratos', carbs], ['Gordura', fat]]) if (v != null) p.field(f).value = v; p.button('Adicionar', 0, p.card('Adicionar rápido (sem procurar alimento)')).fire('click'); },
  water: (p, { name }) => p.button(name).fire('click'),
  weight: (p, { value }) => { p.field('Peso (kg)').value = value; (p.button('Guardar') ?? p.button('Atualizar')).fire('click'); },
  back: (p, { times }) => back(p, p.button('Dia anterior') ? 'Dia anterior' : 'Semana anterior', times),
  plan: (p, { day: d, slot, text, grams }) => { p.field('Dia').value = d; p.field('Refeição').value = slot; p.field('Alimento, refeição guardada ou nota').value = text; if (grams != null) p.field('Gramas').value = grams; p.button('Adicionar ao plano').fire('click'); },
  unplan: (p, { name }) => p.button(`Remover ${name}`).fire('click'),
  copyWeek: (p) => p.button('Copiar semana passada').fire('click'),
  clearWeek: (p) => p.button('Limpar semana').fire('click'),
  tick: (p, { name, on }) => { const box = p.el.all((e) => e.tag === 'label' && e.textContent.trim() === name)[0].children[0]; box.checked = on; box.fire('change'); },
  ingredient: (p, { text, grams }) => { p.field('Ingrediente').value = text; if (grams != null) p.field('Gramas').value = grams; p.button('Adicionar ingrediente').fire('click'); },
  notIngredient: (p, { i }) => p.button('Remover ingrediente', i).fire('click'),
  nameMeal: (p, { name }) => { const f = p.field('Nome da refeição'); f.value = name; f.fire('input'); },
  saveMeal: (p) => p.button('Guardar refeição').fire('click'),
  editMeal: (p, { i }) => p.button('Editar', i).fire('click'),
  dropMeal: (p, { name }) => { p.button(`Apagar ${name}`).fire('click'); p.button(`Apagar ${name}`).fire('click'); },
  food: (p, { name, kcal, protein, carbs, fat }) => { for (const [f, v] of [['Nome do alimento', name], ['kcal', kcal], ['Proteína', protein], ['Hidratos', carbs], ['Gordura', fat]]) if (v != null) p.field(f).value = v; p.button('Adicionar alimento').fire('click'); },
  dropFood: (p, { name }) => { p.button(`Apagar ${name}`).fire('click'); p.button(`Apagar ${name}`).fire('click'); },
  measure: (p, values) => { for (const [f, v] of Object.entries({ 'Peso (kg)': values.weight, 'Cintura (cm)': values.waist, 'Pescoço (cm)': values.neck, 'Anca (cm)': values.hips })) if (v != null) p.field(f).value = v; p.button('Guardar medições').fire('click'); },
  dropMeasures: (p, { label }) => { p.button(`Apagar medições de ${label}`).fire('click'); p.button(`Apagar medições de ${label}`).fire('click'); },
  goal: (p, { name, value }) => { const f = p.field(name, 0, p.card('Objetivos diários')); f.value = value; f.fire('change'); },
  profile: (p, { name, value }) => { const f = p.field(name, 0, p.card('Calcular objetivos')); f.value = value; f.fire('change'); },
  suggestion: (p) => p.button('Usar estes objetivos').fire('click'),
  wipe: (p) => { p.button('Apagar tudo').fire('click'); p.button('Apagar tudo')?.fire('click'); p.button('Toca outra vez para apagar tudo')?.fire('click'); },
};
const plays = [
  ['today', 0, [
    { do: 'log', slot: 'Almoço', text: 'salmao, COZINHADO', grams: '125.5' }, { do: 'log', slot: 'Lanche', text: 'Refeição: papas de aveia' }, { do: 'log', slot: 'Lanche', text: 'Meal: Banana' }, { do: 'log', slot: 'Jantar', text: ' banana ' },
    { do: 'log', slot: 'Jantar', text: 'frango' }, { do: 'log', slot: 'Jantar', text: 'xyz' }, { do: 'log', slot: 'Jantar', text: '  ' }, { do: 'log', slot: 'Jantar', text: 'avo', grams: '80' }, { do: 'log', slot: 'Jantar', text: 'fumado salmao', grams: '' },
    { do: 'unlog', slot: 'Pequeno-almoço', name: 'Barra "extra"', undo: true }, { do: 'unlog', slot: 'Almoço', name: 'Bacalhau à Brás' }, { do: 'logPlan', slot: 'Lanche' }, { do: 'logPlan', slot: 'Almoço' }, { do: 'logPlan', slot: 'Pequeno-almoço', undo: true }, { do: 'logPlan' },
    { do: 'quick', name: ' Francesinha ', slot: 'dinner', kcal: '1200', protein: '45.5' }, { do: 'quick', name: 'Nada' }, { do: 'quick', name: '', kcal: '100' },
    { do: 'water', name: '+300 ml' }, { do: 'water', name: '+500 ml' }, { do: 'water', name: 'Tirar 300 ml' }, { do: 'weight', value: '73.26' }, { do: 'weight', value: '15' }, { do: 'weight', value: '' },
    { do: 'back', times: 2 }, { do: 'logPlan', undo: true }, { do: 'water', name: '+300 ml' }, { do: 'water', name: 'Tirar 300 ml' }, { do: 'weight', value: '74' },
  ]],
  ['plan', 0, [
    { do: 'plan', day: day(0), slot: 'dinner', text: 'esparguete', grams: '90' }, { do: 'plan', day: day(-1), slot: 'lunch', text: 'Arroz com frango' }, { do: 'plan', day: day(-1), slot: 'lunch', text: ' Jantar fora ' }, { do: 'plan', day: day(-2), slot: 'snack', text: 'queijo flamengo', grams: '30' }, { do: 'plan', day: day(1), slot: 'snack', text: '' },
    { do: 'unplan', name: 'café', undo: true }, { do: 'unplan', name: 'Arroz com frango' }, { do: 'tick', name: 'Azeite', on: true }, { do: 'tick', name: 'Azeite', on: false },
    { do: 'copyWeek', undo: true }, { do: 'copyWeek' }, { do: 'clearWeek', undo: true }, { do: 'clearWeek' }, { do: 'back', times: 3 }, { do: 'copyWeek' },
  ]],
  ['foods', 0, [
    { do: 'saveMeal' }, { do: 'nameMeal', name: ' Lanche rápido ' }, { do: 'ingredient', text: 'skyr natural', grams: '170' }, { do: 'ingredient', text: 'zé' }, { do: 'ingredient', text: 'xyz' }, { do: 'ingredient', text: 'mel' }, { do: 'notIngredient', i: 1 }, { do: 'saveMeal' },
    { do: 'editMeal', i: 1 }, { do: 'nameMeal', name: 'Papas' }, { do: 'notIngredient', i: 0 }, { do: 'saveMeal' }, { do: 'dropMeal', name: 'Banana' },
    { do: 'food', name: ' Bolo da tia ', kcal: '380.5', fat: '15' }, { do: 'food', name: 'BANANA', kcal: '1' }, { do: 'food', name: 'Sem calorias', kcal: '' }, { do: 'food', name: 'Água das Pedras', kcal: '0' }, { do: 'dropFood', name: 'Barra caseira' },
  ]],
  ['body', 0, [{ do: 'measure', weight: '73.44', waist: '81' }, { do: 'measure', neck: '-3' }, { do: 'measure', weight: '', waist: '', neck: '', hips: '' }, { do: 'back', times: 1 }, { do: 'measure', neck: '37', hips: '96.5' }, { do: 'dropMeasures', label: 'sexta, 25/09' }]],
  ['goals', 0, [
    { do: 'goal', name: 'Calorias', value: '2600' }, { do: 'goal', name: 'Água', value: '-5' }, { do: 'goal', name: 'Gordura', value: '' }, { do: 'profile', name: 'Altura', value: '180.5' }, { do: 'profile', name: 'Altura', value: '1.80' }, { do: 'profile', name: 'Altura', value: '181' },
    { do: 'profile', name: 'Objetivo', value: 'gain' }, { do: 'profile', name: 'Ritmo', value: '0.75' }, { do: 'profile', name: 'Atividade', value: '1.9' }, { do: 'suggestion' }, { do: 'profile', name: 'Objetivo', value: 'maintain' }, { do: 'profile', name: 'Copo de água', value: '200' }, { do: 'profile', name: 'Sexo', value: '' }, { do: 'wipe' },
  ]],
  ['goals', 3, [{ do: 'goal', name: 'Proteína', value: '120.5' }, { do: 'profile', name: 'Ano de nascimento', value: '2001' }]],
].map(([tab, doc, steps]) => {
  const page = open(AT, docs[doc], tab);
  return {
    tab, doc, steps: steps.map((step) => {
      const before = JSON.stringify(page.doc());
      const { text, undo } = page.said(() => DO[step.do](page, step));
      if (step.undo) undo();
      return { ...step, toast: text, doc: JSON.stringify(page.doc()) === before ? undefined : page.doc() };
    }), words: page.words(),
  };
});

const { window } = open(AT, full);
export const foods = { groups: window.foods.groups, renamed: window.foods.renamed };
export default { docs, screens, plays, empty: window.empty, backup: open(AT, bare).window.upgrade(structuredClone(bare)) };
