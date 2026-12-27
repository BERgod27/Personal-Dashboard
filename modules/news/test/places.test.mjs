// Finding a story's place in its headlines, and the globe's map file: node --test modules/news/test/
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import { locate, placeStories, allPlaces } from '../lib/places.mjs';

const at = (title, summary, others) => locate(title, summary, others)?.place.name ?? null;

test('the scene is the place where it happened, not every place named', () => {
  assert.equal(at('Russia Hammers Kyiv After Christmas Cease-Fire Ends'), 'Kyiv');
  assert.equal(at('Rússia confirma retoma das hostilidades com ataque a Kiev'), 'Kyiv');
  assert.equal(at('Dominican Republic seizes Cuba-bound fuel shipment'), 'Dominican Republic');
  assert.equal(at('Iran-allied Militia Warns Residents Near U.S. Embassy in Iraq to Evacuate'), 'Iraq');
  assert.equal(at('Navio de guerra dos EUA avistado ao largo da costa de Cuba'), 'Cuba');
  assert.equal(at('Long waits for UK travellers at German airports'), 'Germany');
  assert.equal(at('Drone "provavelmente russo" viola espaço aéreo polaco'), 'Poland');
});

test('a city is preferred to its country, also across outlets', () => {
  const { place, also } = locate('Protestos no Líbano. Hezbollah bloqueia acessos ao aeroporto de Beirute');
  assert.deepEqual([place.name, place.country], ['Beirut', 'Lebanon']);
  assert.deepEqual(also, []);
  assert.equal(at('Thousands protest against new government in Israel', '', ['Milhares de manifestantes em Telavive']), 'Tel Aviv');
});

test('names that are usually something else are left alone', () => {
  assert.equal(at('PCP acusa Montenegro de "narrativa efabulada"'), null, "Portugal's prime minister");
  assert.equal(at('Elections in Montenegro'), 'Montenegro');
  assert.equal(at('Michael Jordan sells his team'), null);
  assert.equal(at('The New York Times names a new editor'), null);
  assert.equal(at('Buscas retomadas esta manhã'), null, 'no place, so no pin');
});

test('the summary only counts where it says the story is somewhere', () => {
  assert.equal(at('Lula vai regressar após 20 anos', 'O encontro realiza-se em Davos.'), 'Davos');
  assert.equal(at('Top football scores', 'France, Spain and Italy are favourites.'), null);
});

test('stories get a place, and every place is on the map', () => {
  const items = [{ id: 'a', title: 'Fire in Lisbon' }, { id: 'b', title: 'Lisboa: incêndio dominado' }, { id: 'c', title: 'No place here' }];
  const [one, two] = placeStories([{ id: 's1', lead: 'a', related: ['b'] }, { id: 's2', lead: 'c', related: [] }], items);
  assert.equal(one.place.name, 'Lisbon');
  assert.equal(two.place, undefined);
  for (const p of allPlaces()) assert.ok(Math.abs(p.lat) <= 90 && Math.abs(p.lon) <= 180 && p.name, JSON.stringify(p));
});

test('world.json only points at lines it has', async () => {
  const { scale, arcs, countries } = JSON.parse(await readFile(new URL('../world.json', import.meta.url), 'utf8'));
  assert.ok(scale > 0 && countries.length > 200);
  for (const c of countries) for (const ring of c.rings) for (const n of ring) assert.ok(arcs[n < 0 ? ~n : n], c.id);
});
