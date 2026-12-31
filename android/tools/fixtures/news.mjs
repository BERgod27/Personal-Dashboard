// The News page and its globe as modules/news draws them: the words on the page from top to bottom, and for the
// globe also where every line and pin goes.
import { readFileSync } from 'node:fs';
import { NOW, SAMPLE } from '../../../modules/news/test/stories.sample.mjs';
import { merge } from '../../../modules/news/server.mjs';
import { words } from './words.mjs';

const read = (path) => JSON.parse(readFileSync(new URL(`../../../modules/news/${path}`, import.meta.url)));

// ---------------------------------------------------------------- the news

const hour = 3600e3;
const at = (h) => new Date(NOW - h * hour).toISOString();
const article = (id, source, topic, published, title, extra = {}) => ({ id, source, topic, published, title, link: `https://example.com/${id}`, summary: '', image: '', ...extra });
const clubs = ['Arouca', 'Boavista', 'Chaves', 'Estoril', 'Famalicão', 'Gil Vicente', 'Leixões', 'Marítimo', 'Moreirense', 'Nacional', 'Penafiel', 'Portimonense', 'Rio Ave', 'Tondela', 'Vizela', 'Académica', 'Feirense', 'Oliveirense', 'Farense', 'Varzim'];

// What the sample headlines lack: no time or one that is still to come, "the" in names, sources that are found
// through another one, odd addresses, and stories that many write about, one of them twice.
const more = [
  ...['The Guardian', 'the Economist', 'Associated Press', 'Reuters', 'The  Verge', 'Le Monde (EN)'].map((source, i) => article(`q${i}`, source, 'world', at(0.6 + i / 3),
    ['Earthquake strikes Turkey near Syria border', 'Turkey earthquake: strong quake strikes near Syria border', 'Strong earthquake strikes Turkey, Syria border shaken'][i % 3], { via: i === 3 ? 'Google News · Mundo' : undefined, summary: i ? '' : 'Rescue teams < 24 h away & "ready".' })),
  ...[0, 1, 2, 3, 4].map((i) => article(`p${i}`, 'Público', 'portugal', at(30 + i), `Porto recebe cimeira ibérica: parte ${i + 1} da cimeira do Porto`)),
  ...clubs.map((club, i) => article(`c${i}`, i % 3 ? 'Record' : '24 Horas', 'sports', at(20 + i), `${club} ${['contrata', 'perde', 'despede', 'renova', 'recebe'][i % 5]}`, i % 4 ? {} : { image: i % 8 ? 'ftp://example.com/x.jpg' : `http://example.com/${club}.jpg` })),
  article('n1', '«Avante!»', 'culture', null, 'Bienal de Cerveira abre portas', { link: 'javascript:alert(1)', image: 'data:image/png;base64,AAAA' }),
  article('n2', '???', 'culture', at(-3), 'Wellington theatre festival announced', { via: 'Google News · Cultura' }),
  article('n3', 'NPR', 'world', at(0.01), 'Fiji and Samoa sign ocean treaty in Honolulu'),
  article('n4', 'Associated Press', 'world', at(9), 'Spain signs fishing treaty with New Zealand and Peru'),   // from one side of the globe to the other
];
const names = [...new Set([...SAMPLE, ...more].map((i) => i.source))];
const cfg = { ...read('feeds.json'), topics: [...read('feeds.json').topics, { id: 'weather', label: 'Weather & sea' }] };
const results = [
  ...names.map((name) => { const items = [...SAMPLE, ...more].filter((i) => i.source === name); return { items, status: { name, topic: items[0].topic, ok: true, error: null, count: items.length } }; }),
  { items: [], status: { name: 'Google News · Mundo', topic: 'world', ok: true, error: null, count: 1 } },
  { items: [], status: { name: 'Expresso Online', topic: 'portugal', ok: false, error: 'HTTP 403', count: 0 } },
  { items: [], status: { name: 'Blitz Rádio', topic: 'culture', ok: false, error: '', count: 0 } },
];
const answer = (list, topics, now) => ({
  format: 3, updatedAt: new Date(now).toISOString(), refreshMinutes: cfg.refreshMinutes, topics, categories: topics, feeds: list.map((r) => r.status), ...merge({ ...cfg, topics }, list, now),
});
const plain = (value) => JSON.parse(JSON.stringify(value));
const docs = {
  full: plain(answer(results, cfg.topics, NOW)),
  // One story of a topic that is not in the list any more, and nothing for the front page.
  few: { ...plain(answer([{ items: [article('x1', 'Público', 'old', at(3), 'Eleições em Itália')], status: { name: 'Público', topic: 'old', ok: true, count: 1 } }], cfg.topics.slice(0, 2), NOW)), top: [] },
  none: plain(answer([], cfg.topics.slice(0, 1), NOW)),
};

// ---------------------------------------------------------------- the page

/** Runs [work] with the clock at NOW + [minutes], and with what the page expects of a browser. */
async function inBrowser(work) {
  const before = {};
  const put = (name, value) => { before[name] = Object.getOwnPropertyDescriptor(globalThis, name); Object.defineProperty(globalThis, name, { value, configurable: true, writable: true }); };
  const clock = { now: NOW, frames: [], tick: 0 };
  const Real = Date;
  put('Date', class extends Real { constructor(...a) { if (a.length) super(...a); else super(clock.now); } static now() { return clock.now; } });
  put('HTMLElement', class { getAttribute() { return null; } hasAttribute() { return false; } dispatchEvent() {} getBoundingClientRect() { return { top: 0 }; } });
  put('customElements', { get: () => null, define() {} });
  put('getComputedStyle', () => ({ getPropertyValue: () => '#cdf24b', fontFamily: 'Inter' }));
  put('matchMedia', () => ({ get matches() { return !clock.moves; } }));
  put('performance', { now: () => clock.tick });
  put('devicePixelRatio', 1);
  put('requestAnimationFrame', (f) => clock.frames.push(f));
  put('cancelAnimationFrame', () => {});
  put('ResizeObserver', class { constructor(f) { this.f = f; } observe() { this.f(); } disconnect() {} });
  put('setTimeout', () => 0);
  try { return await work(clock); } finally {
    for (const [name, was] of Object.entries(before)) if (was) Object.defineProperty(globalThis, name, was); else delete globalThis[name];
  }
}

const node = (extra = {}) => ({
  hidden: false, innerHTML: '', textContent: '', value: '', on: {}, classList: { add() {}, remove() {}, toggle() {} },
  setAttribute() {}, removeAttribute() {}, focus() {}, addEventListener(type, f) { this.on[type] = f; }, querySelector: () => null, ...extra,
});

/** The words of a part of the page as a phone (or a [wide] screen) shows them, with what is chosen (*), topic colours, addresses and pictures. */
function pageWords(html, wide) {
  return words(html
    .replace(/<button[^>]* aria-pressed="true"/g, '\0*\0$&')
    .replace(/<button[^>]* class="bad"\s+title="([^"]*)"/g, '\0⚠ $1\0$&')
    .replace(/<(ul|ol) class="(rel|all)"[^>]* hidden>[\s\S]*?<\/\1>/g, '')
    .replace(/<ul class="rel">([\s\S]*?)<\/ul>/g, (all, list) => (wide ? list : list.split('</li>').slice(0, 2).join('</li>')))
    .replace(/<button class="cov narrow-only" type="button" aria-expanded="false"[\s\S]*?<\/button>/g, (all) => (wide ? '' : all))
    .replace(/<span class="dot" data-t="([^"]*)"/g, '\0• $1\0$&')
    .replace(/<a class="(?!thumb)[^"]*" href="([^"]*)"/g, '\0→ $1\0$&')
    .replace(/<img src="([^"]*)"/g, '\0▣ $1\0$&'));
}

async function pages(clock) {
  const { default: NewsPanel } = await import('../../../modules/news/news-panel.js');
  const out = [];
  for (const [name, doc] of Object.entries(docs)) {
    const parts = { '.status': node(), summary: node(), '.feed-list': node(), '.body': node(), '.chips': node() };
    parts['.feeds'] = node({ querySelector: (s) => parts[s] });
    const panel = Object.create(NewsPanel.prototype);
    Object.assign(panel, { shadowRoot: { querySelector: (s) => parts[s] ?? null }, query: '', source: null, offline: false, open: new Set(), more: new Set(), remembered: 'top' });
    globalThis.fetch = async () => ({ ok: true, json: async () => plain(doc) });
    await panel.load();
    const page = (state, minutes = 0) => {
      clock.now = NOW + minutes * 60e3;
      const { topic = 'top', more = false, open = [], source = null, typed = '', offline = false } = state;
      Object.assign(panel, { remembered: topic, more: new Set(more ? [topic] : []), open: new Set(open), source, query: typed, offline });
      panel.render();
      for (const wide of [false, true]) {
        out.push({ doc: name, now: new Date(clock.now).toISOString(), topic, more, open, source, typed, offline, wide,
          words: ['.chips', '.status', ...(parts['.feeds'].hidden ? [] : ['summary', '.feed-list']), '.body'].flatMap((part) => pageWords(parts[part].innerHTML, wide)) });
      }
      clock.now = NOW;
    };
    page({});
    if (name !== 'full') { page({ topic: doc.topics[0].id }, 200); page({ typed: 'itália' }); continue; }
    const covered = doc.stories.filter((s) => s.related.length > 2).map((s) => s.id);
    page({ more: true, offline: true }, 3 * 24 * 60);
    page({ open: covered }, 59);
    for (const { id } of doc.topics) page({ topic: id }, 5);
    page({ topic: 'sports', more: true });
    page({ topic: 'world', open: covered });
    page({ topic: 'gone' });
    for (const typed of ['ceasefire', 'sporting', 'orçamento do estado', 'rio ave', 'nothing like this']) page({ typed });
    for (const source of ['Record', 'Google News · Mundo', 'Expresso Online', 'NPR']) page({ source, topic: 'tech' });
    page({ source: 'Record', typed: 'benfica' });
    page({ source: 'BBC News', typed: 'gaza' });
  }
  return out;
}

// ---------------------------------------------------------------- the globe

/** A canvas that writes down what is drawn on it. */
function paper() {
  const log = [];
  let path;
  const round = (n) => Math.round(n * 100) / 100;
  const point = (kind) => (x, y) => { path[kind]++; path.x += x; path.y += y; };
  const drawn = (op, style) => () => log.push({ op, style: ctx[style], dash: ctx.dash, ...path, x: round(path.x), y: round(path.y) });
  const ctx = {
    dash: false, log, setTransform() {}, clearRect() {}, beginPath() { path = { moves: 0, lines: 0, closed: 0, x: 0, y: 0 }; },
    moveTo: point('moves'), lineTo: point('lines'), closePath() { path.closed++; }, arc(x, y, r) { path.at = [x, y, r].map(round); }, setLineDash(d) { ctx.dash = d.length > 0; },
    measureText: (text) => ({ width: text.length * 6.5 }), strokeText() {}, fillText(text, x, y) { log.push({ op: 'text', text, x: round(x), y: round(y) }); },
  };
  ctx.fill = drawn('fill', 'fillStyle');
  ctx.stroke = drawn('stroke', 'strokeStyle');
  return ctx;
}

/** What one frame shows, sorted out by the order it is drawn in. */
function frame(log) {
  const path = ({ moves, lines, closed, x, y }) => ({ moves, lines, closed, x, y });
  const [sea, grid, land, borders, coasts, limb, ...rest] = log;
  if (limb.at.join() !== sea.at.join()) throw new Error('The globe draws in another order now');
  const links = rest.filter((l) => l.dash);
  const ends = [];
  while (rest.length && (rest[0].dash || (rest[0].op === 'stroke' && rest[0].style !== 'rgb(13 14 17 / 0.85)'))) { const l = rest.shift(); if (!l.dash) ends.push(l.at.slice(0, 2)); }
  const pins = [];
  const labels = [];
  for (const l of rest) {
    if (l.op === 'fill') pins.push({ at: l.at, count: 1, chosen: l.style === '#cdf24b' });
    else if (l.op === 'text' && /^\d+$/.test(l.text)) pins.at(-1).count = Number(l.text);
    else if (l.op === 'text') labels.push({ name: l.text, at: [l.x, l.y] });
  }
  return { globe: sea.at, grid: path(grid), land: path(land), borders: path(borders), coasts: path(coasts), links: links.map(path), ends, pins, labels };
}

async function globe(clock) {
  const { default: NewsPanel } = await import('../../../modules/news/news-panel.js');
  globalThis.fetch = async (url) => ({ ok: true, json: async () => read(String(url).split('/').at(-1)) });
  const out = [];
  for (const [doc, w, h, cardHeight] of [['full', 326, 365, 150], ['full', 700, 560, 130], ['none', 326, 365, 0]]) {
    const ctx = paper();
    const card = node({ offsetLeft: 12, offsetTop: h - 12 - cardHeight, offsetWidth: Math.min(w - 24, 400), offsetHeight: cardHeight });
    const section = node();
    const parts = { '.g-stage': node({ clientWidth: w, clientHeight: h }), canvas: node({ getContext: () => ctx, getBoundingClientRect: () => ({ left: 0, top: 0 }), setPointerCapture() {} }), '.g-card': card, '.g-msg': node(), '.g-note': node(), '.g-list': node() };
    const body = node({ querySelector: (s) => parts[s], querySelectorAll: () => [], firstElementChild: { nextElementSibling: section } });
    const panel = Object.create(NewsPanel.prototype);
    globalThis.fetch = async (url) => ({ ok: true, json: async () => (String(url).endsWith('world.json') ? read('world.json') : plain(docs[doc])) });
    Object.assign(panel, { shadowRoot: { querySelector: () => null }, query: '', source: null, remembered: 'top' });
    await panel.load();
    clock.frames.length = 0;
    await panel.openGlobe(body);
    await new Promise((done) => { setImmediate(done); });   // the map
    const steps = [];
    let said = '';
    const look = (does, extra = {}) => {
      ctx.log.length = 0;
      for (const f of clock.frames.splice(0)) f(clock.tick);
      const words = [parts['.g-note'].textContent || parts['.g-msg'].textContent, ...(card.hidden ? [] : pageWords(card.innerHTML)), ...pageWords(parts['.g-list'].innerHTML).filter((w) => w !== '*')];
      steps.push({ does, ...extra, words: words.join() === said ? undefined : words, frame: frame(ctx.log) });
      said = words.join();
    };
    const press = (dataset) => section.on.click({ target: { closest: () => ({ dataset, isConnected: true }) } });
    const finger = (type, id, x, y) => parts.canvas.on[`pointer${type}`]({ type: `pointer${type}`, pointerId: id, clientX: x, clientY: y, pointerType: 'touch' });
    const { cx, cy } = { cx: w / 2, cy: (w < 620 && cardHeight ? h - cardHeight - 12 : h) / 2 };
    look('open');
    if (doc === 'none') { press({ span: '6' }); look('span', { hours: 6 }); out.push({ doc, w, h, card: cardHeight, steps }); continue; }
    press({ g: 'next' }); look('next');
    press({ g: 'in' }); look('in');
    press({ g: 'in' }); look('in');
    press({ g: 'out' }); look('out');
    finger('down', 1, cx, cy); finger('move', 1, cx + 60, cy + 25); finger('up', 1, cx + 60, cy + 25); look('drag', { by: [60, 25] });
    finger('down', 1, cx - 40, cy); finger('down', 2, cx + 40, cy); finger('move', 2, cx + 10, cy); finger('up', 1, 0, 0); finger('up', 2, 0, 0); look('pinch', { by: 50 / 80 });
    press({ g: 'whole' }); look('whole');
    // A few pins, then the one that holds the most, which goes on to its next story with each tap.
    const most = (pins) => pins.reduce((a, b) => (b.count > a.count ? b : a));
    const chosen = (pins) => pins.at(-1);
    for (const which of [(pins) => pins[0], (pins) => pins[2], most, chosen, chosen, chosen]) {
      const [x, y] = which(steps.at(-1).frame.pins).at;
      finger('down', 1, x + 6, y - 6); finger('up', 1, x + 6, y - 6);
      look('tap', { at: [x + 6, y - 6] });
    }
    press({ g: 'prev' }); look('prev');
    for (const s of docs[doc].stories.filter((s) => s.also?.length)) { press({ storyId: s.id }); look('pick', { story: s.id }); }
    for (let i = 0; i < 4; i++) press({ g: 'in' });
    look('in', { times: 4 });
    press({ span: '6' }); look('span', { hours: 6 });
    press({ span: '24' }); look('span', { hours: 24 });
    // A few moments of a flight from one story to the next, up close and from far away.
    for (const near of [true, false]) {
      if (!near) { press({ g: 'whole' }); look('whole'); }
      clock.moves = true;
      press({ g: 'prev' });
      const start = clock.tick;
      for (const t of [0, 0.1, 0.35, 0.5, 0.8, 1]) { clock.tick = start + 800 * t; look('fly', { t }); }
      clock.moves = false;
    }
    out.push({ doc, w, h, card: cardHeight, steps });
  }
  return out;
}

export default async () => {
  const fetchWas = globalThis.fetch;
  try { return { docs, ...(await inBrowser(async (clock) => ({ pages: await pages(clock), globes: await globe(clock) }))) }; } finally { globalThis.fetch = fetchWas; }
};
