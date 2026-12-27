// Works out where a story happened from its headlines, for the globe on the news page.
//
// Feeds carry no coordinates, so this looks for place names (gazetteer.mjs) in the titles and the
// lead's summary and scores each mention: a city beats a country, a country beats an adjective
// ("Russian"), and "in Beirut" beats a bare "Beirut". The best score is the story's place. It is a
// reading of the headline, not a fact from the article, and a story that names no place gets none.

import { COUNTRIES, CITIES, NOT_PLACES } from './gazetteer.mjs';

const fold = (s) => s.normalize('NFD').replace(/\p{M}/gu, '').replace(/[’‘]/g, "'");
const lines = (table) => table.trim().split('\n');
const list = (s) => s.split(',').map((x) => x.trim()).filter(Boolean);
const NAMES = ['en', 'pt-PT', 'pt'].map((l) => new Intl.DisplayNames([l], { type: 'region' }));

const SHORT = { CD: 'DR Congo', CG: 'Congo' };

const CITY = 3;
const COUNTRY = 2.2;
const PEOPLE = 1;
const HERE = 3;      // "in Beirut"
const HERE_PEOPLE = 1.5; // "at German airports"
const ELSEWHERE = -1; // "bound for Cuba", "against Russia"

// The feminine and plural forms of a Portuguese adjective.
function inflect(w) {
  if (w.endsWith('es')) return [w, w + 'a', w + 'es', w + 'as'];
  if (w.endsWith('ao')) return [w, w.slice(0, -1), w.slice(0, -2) + 'aes', w.slice(0, -2) + 'aos', w.slice(0, -1) + 's'];
  if (w.endsWith('o')) return [w, w.slice(0, -1) + 'a', w + 's', w.slice(0, -1) + 'as'];
  if (w.endsWith('ol')) return [w, w + 'a', w.slice(0, -1) + 'is', w + 'as'];
  return [w, w + 's'];
}

function build() {
  const names = new Map(); // folded name -> { place, weight, shy }
  const add = (name, place, weight) => {
    const shy = /[?!]$/.exec(name)?.[0] || '';
    const key = fold(name.replace(/[?!]$/, ''));
    if (!names.has(key)) names.set(key, { place, weight, shy });
  };
  const countries = new Map();
  for (const phrase of lines(NOT_PLACES).flatMap(list)) add(phrase, null, 0);
  for (const line of lines(COUNTRIES)) {
    const [code, at, aliases, people = ''] = line.split('|');
    const [lat, lon] = at.split(' ').map(Number);
    const place = { name: SHORT[code] || NAMES[0].of(code).replace(/ \(.*\)$| SAR China$/, ''), country: code, lat, lon, city: false };
    countries.set(code, place);
    // The table goes first, so that its "?" marks win over the plain names from Intl.
    for (const n of list(aliases)) add(n, place, COUNTRY);
    for (const n of NAMES) for (const v of [n.of(code), n.of(code).replace(/ \(.*\)$/, '')]) if (v !== code) add(v, place, COUNTRY);
    const [en = '', pt = ''] = people.split(';');
    for (const w of list(en)) { add(w, place, PEOPLE); if (!/(ese|ish|ch|s|i)$/.test(w)) add(w + 's', place, PEOPLE); if (w.endsWith('i')) add(w + 's', place, PEOPLE); }
    for (const w of list(pt).flatMap(inflect)) { add(w, place, PEOPLE); add(w[0].toUpperCase() + w.slice(1), place, PEOPLE); }
  }
  for (const line of lines(CITIES)) {
    const [code, at, aliases] = line.split('|');
    const [lat, lon] = at.split(' ').map(Number);
    const all = list(aliases);
    const place = { name: all[0].replace(/[?!]$/, ''), country: code, lat, lon, city: true };
    for (const n of all) add(n, place, CITY);
  }
  return { names, countries };
}

const { names, countries } = build();
export const allPlaces = () => [...new Set([...names.values()].map((n) => n.place).filter(Boolean))];

const alternatives = [...names.keys()].sort((a, b) => b.length - a.length).map((n) => n.replace(/[.*+?^${}()|[\]\\]/g, '\\$&'));
const FIND = new RegExp(`(?<![\\p{L}\\p{N}])(?:${alternatives.join('|')})(?![\\p{L}\\p{N}])`, 'gu');
const IN = /(?:^|[^\p{L}])(?:in|at|near|inside|outside|across|over|off|em|no|na|nos|nas|perto d[eao]|junto a|(?:coast|costa) (?:of|d[eao]s?)|(?:attack|strike|raid|assault|ataque|bombardeamento|ofensiva)\p{L}* (?:on|against|a|ao|contra))\s+(?:the\s+|o\s+|a\s+)?(?:(?:central|northern|southern|eastern|western|north|south|east|west)\s+)?$/iu;
const OF = /(?:^|[^\p{L}])(?:of|from|to|de|do|da|dos|das|para|ao)\s+$/iu;
const AWAY = /(?:^|[^\p{L}])(?:to|against|with|from|for|contra|com|para|ao|a)\s+(?:the\s+|o\s+)?$/iu;

// Every place named in a text, with the weight of each mention.
function mentions(text) {
  const t = fold(text);
  const out = [];
  for (const m of t.matchAll(FIND)) {
    const { place, weight, shy } = names.get(m[0]);
    if (!place) continue;
    const before = t.slice(Math.max(0, m.index - 30), m.index);
    const after = t.slice(m.index + m[0].length, m.index + m[0].length + 6);
    // "near the U.S. Embassy in Iraq" is not in the U.S.
    const embassy = /^ (?:embass|consul|ambassador)/i.test(t.slice(m.index + m[0].length, m.index + m[0].length + 12));
    const theirs = weight === PEOPLE && (/^ (?:airspace|waters|territory|soil|border)/i.test(t.slice(m.index + m[0].length, m.index + m[0].length + 12))
      || /(?:espaco aereo|territorio|aguas|solo) $/i.test(before)); // "Polish airspace", "espaço aéreo polaco"
    const here = !embassy && (theirs || IN.test(before));
    if (shy && !here && (shy === '!' || !OF.test(before))) continue;
    let w = embassy ? PEOPLE : weight;
    if (here) w += weight === PEOPLE ? HERE_PEOPLE : HERE;
    else if (AWAY.test(before) || /^-bound/.test(after)) w += weight === PEOPLE ? 0 : ELSEWHERE;
    if (!out.length) w += 0.5; // the first place named is more often the scene
    out.push({ place, w, here });
  }
  return out;
}

/**
 * @param {string} title    the story's lead headline
 * @param {string} summary  its summary
 * @param {string[]} others other outlets' headlines for the same story
 * @returns {{place: object, also: object[]} | null} the scene, and up to three other places named in the title
 */
export function locate(title, summary = '', others = []) {
  const main = mentions(title);
  const scores = new Map(); // place -> score
  const add = (list, factor) => { for (const { place, w } of list) scores.set(place, (scores.get(place) || 0) + w * factor); };
  add(main, 2);
  for (const o of others) add(mentions(o), 2 / others.length);
  // A summary often names places that are only background, so without a place in any headline
  // it counts only where it says "in ...".
  const extra = mentions(summary);
  add(scores.size ? extra : extra.filter((m) => m.here), 0.5);
  if (!scores.size) return null;

  // "Lebanon" speaks for Beirut too: a city takes its country's points as well.
  const total = (p) => scores.get(p) + (p.city ? scores.get(countries.get(p.country)) || 0 : 0);
  const ranked = [...scores.keys()].map((p) => [p, total(p)]).sort((a, b) => b[1] - a[1]);
  const place = ranked[0][0];
  const also = [];
  for (const { place: p } of main) {
    if (p !== place && p.country !== place.country && !also.some((q) => q.country === p.country)) also.push(p);
  }
  return { place: shape(place), also: also.slice(0, 3).map(shape) };
}

// Jerusalem's status is disputed, so it is shown without a country.
const shape = ({ name, country, lat, lon, city }) =>
  ({ name, country: city && name !== 'Jerusalem' ? countries.get(country)?.name || '' : '', lat, lon });

// Adds `place` and `also` to each story that names one.
export function placeStories(stories, items) {
  const byId = new Map(items.map((i) => [i.id, i]));
  return stories.map((s) => {
    const lead = byId.get(s.lead);
    const found = locate(lead.title, lead.summary, s.related.map((id) => byId.get(id).title));
    return found ? { ...s, ...found } : s;
  });
}
