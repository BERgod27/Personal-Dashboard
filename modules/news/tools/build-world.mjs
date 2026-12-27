#!/usr/bin/env node
// Makes world.json, the map the globe draws, from Natural Earth's 1:50m countries (public domain)
// as packaged by world-atlas (ISC). Only needed to change the map's level of detail:
//
//   npm pack world-atlas@2.0.2 && tar xzf world-atlas-2.0.2.tgz
//   node tools/build-world.mjs package/countries-50m.json
//
// Output: { scale, arcs, countries }. An arc is one stretch of coast or border as a flat list
// [x, y, dx, dy, ...] of steps in 1/scale degrees. A country is { id, rings }, where id is the ISO
// 3166 numeric code and a ring lists arc numbers (~n: arc n backwards), as in TopoJSON.

import { readFileSync, writeFileSync } from 'node:fs';

const SCALE = 50;         // 0.02 degrees, about 2 km
const TOLERANCE = 0.05;   // how far, in degrees, the simplified line may stray
const MIN_ISLAND = 0.02;  // square degrees; smaller islands go, unless they are a country's largest

const topo = JSON.parse(readFileSync(process.argv[2], 'utf8'));
const { scale: [kx, ky], translate: [tx, ty] } = topo.transform;
const arcs = topo.arcs.map((arc) => {
  let x = 0;
  let y = 0;
  return arc.map(([dx, dy]) => [(x += dx) * kx + tx, (y += dy) * ky + ty]);
});

// Douglas-Peucker. A closed arc (an island) is split at its farthest point first.
function simplify(pts) {
  const keep = new Set([0, pts.length - 1]);
  const far = (a, b) => {
    const [ax, ay] = pts[a];
    const [bx, by] = pts[b];
    const len2 = (bx - ax) ** 2 + (by - ay) ** 2;
    let max = 0;
    let at = -1;
    for (let i = a + 1; i < b; i++) {
      const [px, py] = pts[i];
      const t = len2 ? Math.max(0, Math.min(1, ((px - ax) * (bx - ax) + (py - ay) * (by - ay)) / len2)) : 0;
      const d = Math.hypot(px - ax - t * (bx - ax), py - ay - t * (by - ay));
      if (d > max) { max = d; at = i; }
    }
    return [max, at];
  };
  const stack = [[0, pts.length - 1, true]];
  while (stack.length) {
    const [a, b, first] = stack.pop();
    const [d, i] = far(a, b);
    const closed = first && pts[a][0] === pts[b][0] && pts[a][1] === pts[b][1];
    if (i > 0 && (closed || d > TOLERANCE)) { keep.add(i); stack.push([a, i], [i, b]); }
  }
  return [...keep].sort((a, b) => a - b).map((i) => pts[i]);
}

const ringPoints = (ring) => ring.flatMap((n) => (n < 0 ? [...arcs[~n]].reverse() : arcs[n]));
const area = (pts) => Math.abs(pts.reduce((s, [x, y], i) => { const [u, v] = pts[(i + 1) % pts.length]; return s + x * v - u * y; }, 0)) / 2;

const used = new Map();
const slot = (n) => {
  const i = n < 0 ? ~n : n;
  if (!used.has(i)) used.set(i, used.size);
  return n < 0 ? ~used.get(i) : used.get(i);
};
const countries = [];
for (const g of topo.objects.countries.geometries) {
  const polys = g.type === 'Polygon' ? [g.arcs] : g.type === 'MultiPolygon' ? g.arcs : [];
  const sized = polys.flat().map((ring) => ({ ring, a: area(ringPoints(ring)) })).sort((p, q) => q.a - p.a);
  const rings = sized.filter((r, i) => i === 0 || r.a >= MIN_ISLAND).map((r) => r.ring.map(slot));
  if (rings.length) countries.push({ id: g.id ?? '', rings });
}
const out = [...used.keys()].map((i) => {
  let px = 0;
  let py = 0;
  const flat = [];
  simplify(arcs[i]).forEach(([lon, lat], n) => {
    const x = Math.round(lon * SCALE);
    const y = Math.round(lat * SCALE);
    if (n && x === px && y === py) return;
    flat.push(x - px, y - py);
    px = x; py = y;
  });
  return flat;
});
const json = JSON.stringify({ scale: SCALE, arcs: out, countries });
writeFileSync(new URL('../world.json', import.meta.url), json);
console.log(`${countries.length} countries, ${out.length} lines, ${out.reduce((s, a) => s + a.length / 2, 0)} points, ${(json.length / 1024).toFixed(0)} KB`);
