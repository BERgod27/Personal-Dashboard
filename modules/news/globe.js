// The globe on the news page: the most important stories, pinned where they happened.
// news-panel.js loads this file (and world.json, the map) the first time the Globe tab opens.
//
//   const globe = createGlobe(element, helpers);   // helpers: the panel's esc, ago, link, ...
//   globe.update(view);                            // the panel's normalized data
//   globe.destroy();
//
// Stories get their `place` (and `also`: other places in the headline) from lib/places.mjs on the
// server. The map is a plain 2D canvas in orthographic projection. It draws only when something
// changes, so an untouched globe costs nothing.

const MAP_URL = new URL('./world.json', import.meta.url).href;
const MAX_STORIES = 30;
const SPANS = [6, 24, 48];
const ZOOM = { min: 0.9, max: 12, open: 2.4 };
const FLY_MS = 800;
const RAD = Math.PI / 180;

// The stage is dark in every theme, like a map room, so its greys are fixed here.
const INK = { sea: '#131417', land: '#2b2c31', coast: 'rgb(255 255 255 / 0.34)', border: 'rgb(255 255 255 / 0.13)', grid: 'rgb(255 255 255 / 0.055)',
  limb: 'rgb(255 255 255 / 0.22)', line: 'rgb(255 255 255 / 0.6)', pin: '#e9e9ee', pinText: '#131417', label: '#dcdce1', halo: 'rgb(13 14 17 / 0.85)' };

const svg = (body) => `<svg class="ic" viewBox="0 0 24 24" aria-hidden="true">${body}</svg>`;
const ICON = { // Lucide
  plus: svg('<path d="M5 12h14"/><path d="M12 5v14"/>'),
  minus: svg('<path d="M5 12h14"/>'),
  globe: svg('<circle cx="12" cy="12" r="10"/><path d="M12 2a14.5 14.5 0 0 0 0 20 14.5 14.5 0 0 0 0-20"/><path d="M2 12h20"/>'),
  prev: svg('<path d="m15 18-6-6 6-6"/>'),
  next: svg('<path d="m9 18 6-6-6-6"/>'),
};

const CSS = `
.g { display:grid; grid-template-columns:minmax(0, 1fr); overflow:hidden; }
.g-stage { position:relative; height:min(112cqw, 560px); background:#0d0e11; overflow:hidden; border-radius:var(--radius) var(--radius) 0 0; }
.g-stage canvas { position:absolute; inset:0; width:100%; height:100%; display:block; cursor:grab; touch-action:pan-y; }
.g-stage canvas.drag { cursor:grabbing; }
.g-stage canvas.hit { cursor:pointer; }
.g-stage canvas:focus-visible { outline:2px solid var(--focus); outline-offset:-3px; border-radius:var(--radius); }
.g-zoom { position:absolute; right:var(--space-3); top:var(--space-3); display:grid; border:1px solid rgb(255 255 255 / 0.1); border-radius:var(--radius-pill); background:rgb(27 28 32 / 0.9); }
.g-zoom button, .g-step button { width:var(--tab-h, 36px); height:var(--tab-h, 36px); display:grid; place-items:center; padding:0; border:0; border-radius:50%; background:transparent; color:#c4c4ca; }
.g-zoom button:hover, .g-step button:hover { background:rgb(255 255 255 / 0.1); color:#f5f5f7; }
.g-msg { position:absolute; inset:0; display:grid; place-items:center; padding:var(--space-6); text-align:center; color:#c4c4ca; font-size:var(--fs-13); pointer-events:none;
  text-shadow:0 0 4px #0d0e11, 0 0 8px #0d0e11, 0 0 12px #0d0e11, 0 0 16px #0d0e11; }
.g-card { position:absolute; left:var(--space-3); right:var(--space-3); bottom:var(--space-3); padding:var(--space-3) var(--space-4); color:#f5f5f7;
  background:rgb(27 28 32 / 0.94); border:1px solid rgb(255 255 255 / 0.1); border-radius:var(--radius-sm); }
.g-where { display:flex; align-items:center; gap:var(--space-2); min-height:36px; margin:-4px -8px 0 0; font-size:var(--fs-12); color:#a8a8ae; }
.g-where b { color:#f5f5f7; font-size:var(--fs-13); font-weight:var(--fw-semibold); }
.g-where .xy { font-variant-numeric:tabular-nums; white-space:nowrap; }
.g-step { display:flex; margin-left:auto; }
.g-card h4 { font-size:var(--fs-14); font-weight:var(--fw-semibold); line-height:var(--lh-tight); text-wrap:pretty; }
.g-card .src, .g-card .meta { color:#c4c4ca; }
.g-card .meta { margin-top:6px; }
.g-also { margin-top:6px; color:#a8a8ae; font-size:var(--fs-12); }
.g-side .sec-h { flex-wrap:nowrap; gap:var(--space-2); padding-bottom:var(--space-2); }
.g-side h3 { white-space:nowrap; }
.g-side { display:flex; flex-direction:column; min-width:0; min-height:0; }
.g-spans { display:flex; gap:2px; margin-left:auto; padding:3px; background:var(--well); border-radius:var(--radius-pill); }
.g-spans button { position:relative; height:max(28px, var(--seg-h, 28px)); padding:0 10px; border:0; border-radius:var(--radius-pill); background:transparent; color:var(--text-2); font-size:var(--fs-12); font-weight:var(--fw-medium); }
.g-spans button::after { content:""; position:absolute; inset:calc(-1 * var(--hit, 0px)) 0; }
.g-spans button { white-space:nowrap; }
.g-spans button:hover { color:var(--text-1); }
.g-spans button[aria-pressed="true"] { background:var(--fill-3); color:var(--text-1); }
.g-note { padding:0 var(--space-4) var(--space-2); color:var(--text-3); font-size:var(--fs-12); }
.g-list { padding:0 var(--space-2) var(--space-2); overflow:auto; overscroll-behavior:auto; }
.g-list button { display:grid; grid-template-columns:24px minmax(0, 1fr); gap:0 var(--space-2); width:100%; padding:10px var(--space-2); border:0; border-radius:var(--radius-sm); background:transparent; text-align:left; }
.g-list button:hover { background:var(--fill-1); }
.g-list button[aria-pressed="true"] { background:var(--fill-2); }
.g-list button:focus-visible { outline-offset:-2px; }
.g-list .n { color:var(--text-3); font-size:var(--fs-12); line-height:18px; font-variant-numeric:tabular-nums; text-align:right; }
.g-list .p { display:flex; align-items:center; gap:6px; min-width:0; color:var(--text-2); font-size:var(--fs-12); font-weight:var(--fw-medium); }
.g-list .p .t { margin-left:auto; color:var(--text-3); font-weight:var(--fw-regular); white-space:nowrap; }
.g-list .h { display:block; margin-top:2px; font-size:var(--fs-13); font-weight:var(--fw-medium); line-height:var(--lh-tight); text-wrap:pretty; }
@container (min-width: 860px) {
  .g { grid-template-columns:minmax(0, 1fr) 360px; height:clamp(480px, calc(100vh - 226px), 860px); }
  .g-stage { height:auto; border-radius:var(--radius) 0 0 var(--radius); }
  .g-card { right:auto; width:min(400px, calc(100% - 24px)); }
}
`;

let mapPromise = null;
// The map, once per page. Lines become unit vectors, so turning the globe is only a rotation.
function loadMap() {
  mapPromise ??= fetch(MAP_URL).then((r) => { if (!r.ok) throw new Error(r.status); return r.json(); }).then(({ scale, arcs, countries }) => {
    const uses = new Uint8Array(arcs.length);
    const rings = countries.flatMap((c) => c.rings);
    for (const ring of rings) for (const n of ring) uses[n < 0 ? ~n : n]++;
    const lines = arcs.map((flat, i) => {
      const xyz = new Float32Array(flat.length / 2 * 3);
      const seam = new Uint8Array(flat.length / 2); // on the map's edge (the 180° meridian or a pole), which is not a coast
      let x = 0;
      let y = 0;
      for (let k = 0; k < flat.length; k += 2) {
        x += flat[k]; y += flat[k + 1];
        xyz.set(vector(y / scale, x / scale), k / 2 * 3);
        seam[k / 2] = Math.abs(x / scale) > 179.95 || y / scale < -89.9 ? 1 : 0;
      }
      return { xyz, seam, border: uses[i] > 1, out: new Float32Array(flat.length / 2 * 3) };
    });
    return { lines, rings };
  }).catch((e) => { mapPromise = null; throw e; });
  return mapPromise;
}

function vector(lat, lon) {
  const c = Math.cos(lat * RAD);
  return [c * Math.sin(lon * RAD), Math.sin(lat * RAD), c * Math.cos(lon * RAD)];
}

const wrap = (d) => ((d + 540) % 360 + 360) % 360 - 180;
const clamp = (v, a, b) => Math.max(a, Math.min(b, v));
const coords = ({ lat, lon }) => `${Math.abs(lat).toFixed(2)}° ${lat < 0 ? 'S' : 'N'}, ${Math.abs(lon).toFixed(2)}° ${lon < 0 ? 'W' : 'E'}`;
const placeName = (p) => (p.country && p.country !== p.name ? `${p.name}, ${p.country}` : p.name);

export function createGlobe(root, { esc, ago, link, source, dot }) {
  root.innerHTML = `<style>${CSS}</style><section class="card g" aria-labelledby="news-globe" aria-live="off">
    <div class="g-stage"><canvas tabindex="0" role="img"></canvas>
      <div class="g-zoom"><button type="button" data-g="in" title="Zoom in" aria-label="Zoom in">${ICON.plus}</button><button type="button" data-g="out" title="Zoom out" aria-label="Zoom out">${ICON.minus}</button><button type="button" data-g="whole" title="Whole globe" aria-label="Show the whole globe">${ICON.globe}</button></div>
      <div class="g-msg" hidden></div><div class="g-card" aria-live="polite" hidden></div></div>
    <div class="g-side"><header class="sec-h"><h3 id="news-globe">Where it happened</h3>
      <div class="g-spans" role="group" aria-label="Published in the last">${SPANS.map((h) => `<button type="button" data-span="${h}">${h} h</button>`).join('')}</div></header>
      <p class="g-note"></p><ol class="g-list"></ol></div></section>`;
  const $ = (s) => root.querySelector(s);
  const stage = $('.g-stage');
  const canvas = $('canvas');
  const card = $('.g-card');
  const msg = $('.g-msg');
  const ctx = canvas.getContext('2d');
  const calm = matchMedia('(prefers-reduced-motion: reduce)');
  const accent = getComputedStyle(root).getPropertyValue('--accent').trim() || '#cdf24b';
  const font = getComputedStyle(root).fontFamily;

  let map = null;
  let data = null;
  let span = 48;
  let stories = [];  // { s, lead, place }, most important first
  let spots = [];    // stories at the same place share one
  let pins = [];     // what the last frame drew: spots that touch on screen share a pin
  let selected = null; // story id
  let cam = { lat: 25, lon: 5, zoom: 1 };
  let size = { w: 0, h: 0 };
  let frame = 0;
  let flight = 0;
  let gone = false;

  // ---------- data ----------

  function update(view) {
    data = view;
    refresh(true);
  }

  function refresh(keep) {
    const since = Date.now() - span * 3600e3;
    const rank = new Map(data.top.map((id, i) => [id, i])); // the page's top stories first, then by score
    const all = data.stories.filter((s) => !s.published || Date.parse(s.published) >= since)
      .map((s, i) => ({ s, order: rank.get(s.id) ?? data.top.length + i })).sort((a, b) => a.order - b.order);
    stories = all.filter(({ s }) => s.place).slice(0, MAX_STORIES).map(({ s }) => ({ s, lead: data.byId.get(s.lead), place: s.place }));
    const found = new Map();
    for (const it of stories) {
      const key = `${it.place.lat},${it.place.lon}`;
      if (!found.has(key)) found.set(key, { place: it.place, v: vector(it.place.lat, it.place.lon), stories: [] });
      found.get(key).stories.push(it);
    }
    spots = [...found.values()];
    const still = keep && stories.some((x) => x.s.id === selected);
    if (!still) selected = stories[0]?.s.id ?? null;
    $('.g-note').textContent = stories.length
      ? `The ${stories.length === 1 ? 'top story' : `${stories.length} top stories`} that name a place. Read from the headline, so a pin can be off.` : '';
    for (const b of root.querySelectorAll('[data-span]')) b.setAttribute('aria-pressed', String(Number(b.dataset.span) === span));
    $('.g-list').innerHTML = stories.map(({ s, lead, place }, i) => `<li><button type="button" data-story-id="${esc(s.id)}" aria-pressed="${s.id === selected}">
      <span class="n">${i + 1}</span><span><span class="p">${dot(s.topic)}<span class="src-name">${esc(placeName(place))}</span><span class="t">${esc(ago(s.published))}</span></span>
      <span class="h">${esc(lead.title)}</span></span></button></li>`).join('');
    canvas.setAttribute('aria-label', `Globe with ${stories.length} stories. Arrow keys turn it, plus and minus zoom. The list has the same stories.`);
    say(stories.length ? '' : `No story from the last ${span} hours names a place.`);
    showCard();
    if (!still && current()) go(current().place, cam.zoom);
    draw();
  }

  function say(text) { msg.textContent = text; msg.hidden = !text; }
  const current = () => stories.find((x) => x.s.id === selected);

  function showCard() {
    const it = current();
    card.hidden = !it;
    if (!it) return;
    const { s, lead, place } = it;
    card.innerHTML = `<div class="g-where"><b class="src-name">${esc(placeName(place))}</b><span class="xy">${coords(place)}</span>
        <span class="g-step"><button type="button" data-g="prev" title="Previous story" aria-label="Previous story">${ICON.prev}</button><button type="button" data-g="next" title="Next story" aria-label="Next story">${ICON.next}</button></span></div>
      <h4>${link(lead, '', esc(lead.title))}</h4>
      <div class="meta">${source(lead.source)}<span>${esc(ago(s.published))}</span>${s.sources > 1 ? `<span>${s.sources} sources</span>` : ''}</div>
      ${s.also?.length ? `<p class="g-also">Also named: ${s.also.map((p) => esc(p.name)).join(', ')}</p>` : ''}`;
  }

  function select(id, { zoom = Math.max(cam.zoom, ZOOM.open), scroll = true } = {}) {
    selected = id;
    for (const b of root.querySelectorAll('[data-story-id]')) {
      const on = b.dataset.storyId === id;
      b.setAttribute('aria-pressed', String(on));
      // Only the list scrolls, never the page (on phones the list is part of the page).
      const list = $('.g-list');
      if (on && scroll && list.scrollHeight > list.clientHeight) {
        const top = b.offsetTop - list.offsetTop;
        if (top < list.scrollTop || top + b.offsetHeight > list.scrollTop + list.clientHeight) list.scrollTop = top - list.clientHeight / 3;
      }
    }
    showCard();
    go(current().place, zoom);
  }

  function step(by) {
    const i = stories.findIndex((x) => x.s.id === selected);
    select(stories[(i + by + stories.length) % stories.length].s.id);
  }

  // ---------- camera ----------

  function stop() { cancelAnimationFrame(flight); flight = 0; }

  function go({ lat, lon }, zoom) {
    stop();
    const from = { ...cam };
    const to = { lat: clamp(lat, -80, 80), lon, zoom: clamp(zoom, ZOOM.min, ZOOM.max) };
    const turn = wrap(to.lon - from.lon);
    if (calm.matches || !size.w) { cam = { ...to }; draw(); return; }
    // A long way round pulls back a little on the way, so the eye can follow.
    const dip = Math.min(0.45, Math.hypot(turn, to.lat - from.lat) / 300) * (Math.min(from.zoom, to.zoom) > 1.2 ? 1 : 0);
    const start = performance.now();
    const tick = (now) => {
      const t = clamp((now - start) / FLY_MS, 0, 1);
      const e = t < 0.5 ? 4 * t ** 3 : 1 - (2 - 2 * t) ** 3 / 2;
      cam = { lat: from.lat + (to.lat - from.lat) * e, lon: wrap(from.lon + turn * e),
        zoom: Math.exp(Math.log(from.zoom) + Math.log(to.zoom / from.zoom) * e) * (1 - dip * Math.sin(Math.PI * e)) };
      paint();
      flight = t < 1 ? requestAnimationFrame(tick) : 0;
    };
    flight = requestAnimationFrame(tick);
  }

  function zoomBy(f) { stop(); cam.zoom = clamp(cam.zoom * f, ZOOM.min, ZOOM.max); draw(); }

  // ---------- drawing ----------

  function draw() {
    if (!frame && !gone) frame = requestAnimationFrame(() => { frame = 0; paint(); });
  }

  // The part of the stage the card leaves free is where the globe sits.
  function view() {
    const narrow = size.w < 620;
    const free = narrow && !card.hidden ? size.h - card.offsetHeight - 12 : size.h;
    return { cx: size.w / 2, cy: free / 2, r: Math.min(size.w, free) * 0.46 * cam.zoom };
  }

  function rotation() {
    const a = cam.lon * RAD;
    const b = cam.lat * RAD;
    const [ca, sa, cb, sb] = [Math.cos(a), Math.sin(a), Math.cos(b), Math.sin(b)];
    // x right, y up, z towards the viewer
    return (x, y, z) => { const u = z * ca + x * sa; return [x * ca - z * sa, y * cb - u * sb, y * sb + u * cb]; };
  }

  function paint() {
    if (gone || !size.w) return;
    const { cx, cy, r } = view();
    const turn = rotation();
    const dpr = canvas.width / size.w;
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    ctx.clearRect(0, 0, size.w, size.h);
    ctx.lineJoin = 'round';

    ctx.beginPath(); ctx.arc(cx, cy, r, 0, 7);
    ctx.fillStyle = INK.sea; ctx.fill();
    grid(turn, cx, cy, r);
    if (map) land(cx, cy, r);
    ctx.beginPath(); ctx.arc(cx, cy, r, 0, 7);
    ctx.strokeStyle = INK.limb; ctx.lineWidth = 1; ctx.stroke();

    links(turn, cx, cy, r);
    marks(turn, cx, cy, r);
  }

  function grid(turn, cx, cy, r) {
    ctx.beginPath();
    const run = (at) => {
      let pen = false;
      for (let k = 0; k <= 90; k++) {
        const [x, y, z] = turn(...at(k / 90));
        if (z < 0) { pen = false; continue; }
        ctx[pen ? 'lineTo' : 'moveTo'](cx + x * r, cy - y * r);
        pen = true;
      }
    };
    const every = cam.zoom > 4 ? 5 : 15;
    for (let lon = -180; lon < 180; lon += every) run((t) => vector(-75 + 150 * t, lon));
    for (let lat = -75; lat <= 75; lat += every) run((t) => vector(lat, -180 + 360 * t));
    ctx.strokeStyle = INK.grid; ctx.lineWidth = 1; ctx.stroke();
  }

  function land(cx, cy, r) {
    const a = cam.lon * RAD;
    const b = cam.lat * RAD;
    const [ca, sa, cb, sb] = [Math.cos(a), Math.sin(a), Math.cos(b), Math.sin(b)];
    for (const { xyz, out } of map.lines) { // rotation() by hand: some 25,000 points a frame
      for (let i = 0; i < xyz.length; i += 3) {
        const u = xyz[i + 2] * ca + xyz[i] * sa;
        out[i] = xyz[i] * ca - xyz[i + 2] * sa;
        out[i + 1] = xyz[i + 1] * cb - u * sb;
        out[i + 2] = xyz[i + 1] * sb + u * cb;
      }
    }
    // Land. Points on the far side slide out to the rim, which closes each shape along it.
    // Steps under a pixel are skipped, here and in the lines below: nobody sees them.
    const fine = 0.8 / r;
    ctx.beginPath();
    for (const ring of map.rings) {
      if (!ring.some((n) => { const { out } = map.lines[n < 0 ? ~n : n]; for (let i = 2; i < out.length; i += 3) if (out[i] > 0) return true; return false; })) continue;
      let first = true;
      let lx = 9;
      let ly = 9;
      for (const n of ring) {
        const { out } = map.lines[n < 0 ? ~n : n];
        const count = out.length / 3;
        for (let k = 0; k < count; k++) {
          const i = (n < 0 ? count - 1 - k : k) * 3;
          let x = out[i];
          let y = out[i + 1];
          if (out[i + 2] < 0) { const l = Math.hypot(x, y) || 1; x /= l; y /= l; }
          if (Math.abs(x - lx) < fine && Math.abs(y - ly) < fine) continue;
          lx = x; ly = y;
          if (first) { ctx.moveTo(cx + x * r, cy - y * r); first = false; } else ctx.lineTo(cx + x * r, cy - y * r);
        }
      }
      ctx.closePath();
    }
    ctx.fillStyle = INK.land; ctx.fill();
    for (const border of [true, false]) {
      ctx.beginPath();
      for (const l of map.lines) {
        if (l.border !== border) continue;
        const { out, seam } = l;
        let pen = false;
        let last = 0;
        for (let i = 0, k = 0; i < out.length; i += 3, k++) {
          if (out[i + 2] < 0) { pen = false; continue; }
          if (pen && !seam[k] && i + 3 < out.length && Math.abs(out[i] - out[last]) < fine && Math.abs(out[i + 1] - out[last + 1]) < fine) continue;
          last = i;
          ctx[pen && !(seam[k] && seam[k - 1]) ? 'lineTo' : 'moveTo'](cx + out[i] * r, cy - out[i + 1] * r);
          pen = true;
        }
      }
      ctx.strokeStyle = border ? INK.border : INK.coast; ctx.lineWidth = border ? 1 : 0.9; ctx.stroke();
    }
  }

  // From the selected story's place to the others its headline names, lifted off the surface.
  function links(turn, cx, cy, r) {
    const it = current();
    if (!it?.s.also?.length) return;
    const a = vector(it.place.lat, it.place.lon);
    ctx.strokeStyle = INK.line; ctx.lineWidth = 1.25; ctx.setLineDash([4, 4]);
    for (const p of it.s.also) {
      const b = vector(p.lat, p.lon);
      const angle = Math.acos(clamp(a[0] * b[0] + a[1] * b[1] + a[2] * b[2], -1, 1));
      if (angle < 0.001) continue;
      ctx.beginPath();
      let pen = false;
      for (let k = 0; k <= 48; k++) {
        const t = k / 48;
        const [f, g] = [Math.sin((1 - t) * angle) / Math.sin(angle), Math.sin(t * angle) / Math.sin(angle)];
        const h = 1 + 0.18 * angle * Math.sin(Math.PI * t);
        const [x, y, z] = turn(...[0, 1, 2].map((i) => (a[i] * f + b[i] * g) * h));
        if (z < 0 && Math.hypot(x, y) < 1) { pen = false; continue; }
        ctx[pen ? 'lineTo' : 'moveTo'](cx + x * r, cy - y * r);
        pen = true;
      }
      ctx.stroke();
      const [x, y, z] = turn(...b);
      if (z > 0) { ctx.setLineDash([]); ctx.beginPath(); ctx.arc(cx + x * r, cy - y * r, 3.5, 0, 7); ctx.stroke(); ctx.setLineDash([4, 4]); }
    }
    ctx.setLineDash([]);
  }


  // Spots in view, as pins. Two that would touch become one with a count; zooming in parts them.
  function cluster(turn, cx, cy, r) {
    pins = [];
    const chosen = current();
    for (const { place, v, stories: here } of [...spots].sort((a, b) => b.stories.includes(chosen) - a.stories.includes(chosen))) {
      const [x, y, z] = turn(...v);
      if (z < 0.05) continue;
      const [px, py] = [cx + x * r, cy - y * r];
      const near = pins.find((p) => Math.hypot(p.x - px, p.y - py) < 17);
      if (near) near.stories.push(...here);
      else pins.push({ place, x: px, y: py, stories: [...here], mine: here.includes(chosen) });
    }
    for (const p of pins) p.r = p.stories.length > 1 ? 9 : 4 + Math.min(3, (p.stories[0].s.sources - 1) * 0.8);
  }

  function marks(turn, cx, cy, r) {
    cluster(turn, cx, cy, r);
    const taken = [];
    const free = (box) => box[0] > 4 && box[2] < size.w - 4 && taken.every((t) => box[2] < t[0] || box[0] > t[2] || box[3] < t[1] || box[1] > t[3]);
    if (!card.hidden) taken.push([card.offsetLeft, card.offsetTop, card.offsetLeft + card.offsetWidth, card.offsetTop + card.offsetHeight]);
    for (const p of pins) taken.push([p.x - p.r, p.y - p.r, p.x + p.r, p.y + p.r]);
    ctx.textBaseline = 'middle';
    // The selected pin goes on top; its label is placed first.
    for (const p of [...pins].reverse().sort((a, b) => a.mine - b.mine)) {
      ctx.beginPath(); ctx.arc(p.x, p.y, p.r, 0, 7);
      ctx.fillStyle = p.mine ? accent : INK.pin; ctx.fill();
      ctx.strokeStyle = INK.halo; ctx.lineWidth = 1.5; ctx.stroke();
      if (p.stories.length > 1) {
        ctx.fillStyle = INK.pinText; ctx.font = `600 11px ${font}`; ctx.textAlign = 'center';
        ctx.fillText(String(p.stories.length), p.x, p.y + 0.5);
      }
      if (p.mine) brackets(p);
    }
    for (const p of pins) { // the selected one is first
      const strong = p.mine;
      ctx.font = `${strong ? 600 : 500} 12px ${font}`;
      const w = ctx.measureText(p.place.name).width;
      const gap = p.r + (strong ? 12 : 5);
      const spots = [[p.x + gap, p.y], [p.x - gap - w, p.y], [p.x - w / 2, p.y - gap - 7], [p.x - w / 2, p.y + gap + 7]];
      const at = spots.find(([x, y]) => free([x - 2, y - 8, x + w + 2, y + 8])) || (strong ? spots[0] : null);
      if (!at) continue;
      taken.push([at[0] - 2, at[1] - 8, at[0] + w + 2, at[1] + 8]);
      ctx.textAlign = 'left';
      ctx.strokeStyle = INK.halo; ctx.lineWidth = 3; ctx.strokeText(p.place.name, at[0], at[1]);
      ctx.fillStyle = strong ? '#ffffff' : INK.label; ctx.fillText(p.place.name, at[0], at[1]);
    }
  }

  function brackets({ x, y, r }) {
    const d = r + 6;
    const l = 5;
    ctx.beginPath();
    for (const [i, j] of [[-1, -1], [1, -1], [1, 1], [-1, 1]]) {
      ctx.moveTo(x + i * d, y + j * (d - l)); ctx.lineTo(x + i * d, y + j * d); ctx.lineTo(x + i * (d - l), y + j * d);
    }
    ctx.strokeStyle = accent; ctx.lineWidth = 1.5; ctx.stroke();
  }

  // ---------- input ----------

  const fingers = new Map();
  let moved = 0;
  let spread = 0;
  const at = (e) => { const b = canvas.getBoundingClientRect(); return [e.clientX - b.left, e.clientY - b.top]; };
  const pinAt = (e) => {
    const [x, y] = at(e);
    const reach = e.pointerType === 'touch' ? 22 : 10;
    let best = null;
    let min = Infinity;
    for (const p of pins) {
      const d = Math.hypot(p.x - x, p.y - y);
      if (d < p.r + reach && d < min) { min = d; best = p; }
    }
    return best;
  };
  const gap = () => { const [a, b] = [...fingers.values()]; return Math.hypot(a[0] - b[0], a[1] - b[1]); };

  canvas.addEventListener('pointerdown', (e) => {
    if (e.button) return;
    stop();
    canvas.setPointerCapture(e.pointerId);
    fingers.set(e.pointerId, at(e));
    if (fingers.size === 1) moved = 0;
    if (fingers.size === 2) { spread = gap(); moved = 99; }
  });
  canvas.addEventListener('pointermove', (e) => {
    const was = fingers.get(e.pointerId);
    if (!was) { canvas.classList.toggle('hit', !!pinAt(e)); return; }
    const now = at(e);
    fingers.set(e.pointerId, now);
    if (fingers.size === 2) { const g = gap(); if (spread) zoomBy(g / spread); spread = g; return; }
    if (fingers.size > 2) return;
    moved += Math.hypot(now[0] - was[0], now[1] - was[1]);
    if (moved < 4) return;
    canvas.classList.add('drag');
    const perPixel = 1 / view().r / RAD; // the ground follows the pointer at the middle of the globe
    cam.lon = wrap(cam.lon - (now[0] - was[0]) * perPixel / Math.max(0.35, Math.cos(cam.lat * RAD)));
    cam.lat = clamp(cam.lat + (now[1] - was[1]) * perPixel, -80, 80);
    draw();
  });
  const up = (e) => {
    if (!fingers.delete(e.pointerId)) return;
    canvas.classList.remove('drag');
    if (e.type !== 'pointerup' || moved >= 4) return;
    const pin = pinAt(e);
    if (!pin) return;
    // Clicking the selected pin again moves on to the next story it holds.
    const i = pin.stories.findIndex((x) => x.s.id === selected);
    select(pin.stories[(i + 1) % pin.stories.length].s.id, { zoom: cam.zoom });
  };
  canvas.addEventListener('pointerup', up);
  canvas.addEventListener('pointercancel', up);
  canvas.addEventListener('dblclick', (e) => { if (!pinAt(e)) zoomBy(1.6); });
  // A plain wheel scrolls the page; with Ctrl or Cmd, or a trackpad pinch, it zooms.
  canvas.addEventListener('wheel', (e) => {
    if (!e.ctrlKey && !e.metaKey) return;
    e.preventDefault();
    zoomBy(Math.exp(-clamp(e.deltaY, -60, 60) * 0.01));
  }, { passive: false });
  canvas.addEventListener('keydown', (e) => {
    if (e.ctrlKey || e.metaKey || e.altKey) return;
    const turn = 12 / cam.zoom;
    const keys = { ArrowLeft: () => { cam.lon = wrap(cam.lon - turn); }, ArrowRight: () => { cam.lon = wrap(cam.lon + turn); },
      ArrowUp: () => { cam.lat = clamp(cam.lat + turn, -80, 80); }, ArrowDown: () => { cam.lat = clamp(cam.lat - turn, -80, 80); },
      '+': () => zoomBy(1.4), '=': () => zoomBy(1.4), '-': () => zoomBy(1 / 1.4), 0: () => go(cam, 1) };
    if (!keys[e.key]) return;
    e.preventDefault(); e.stopPropagation(); // the dashboard has arrow-key shortcuts of its own
    stop(); keys[e.key](); draw();
  });
  root.firstElementChild.nextElementSibling.addEventListener('click', (e) => {
    const b = e.target.closest('button');
    if (!b) return;
    if (b.dataset.storyId) return select(b.dataset.storyId, { scroll: false });
    if (b.dataset.span) { span = Number(b.dataset.span); return refresh(true); }
    const act = { in: () => zoomBy(1.5), out: () => zoomBy(1 / 1.5), whole: () => go(cam, 1), prev: () => step(-1), next: () => step(1) }[b.dataset.g];
    if (!act) return;
    act();
    // The card was drawn again: keep the keyboard on the same button.
    if (!b.isConnected) card.querySelector(`[data-g="${b.dataset.g}"]`)?.focus({ preventScroll: true });
  });

  const watch = new ResizeObserver(() => {
    const { clientWidth: w, clientHeight: h } = stage;
    if (!w || !h) return;
    const dpr = Math.min(devicePixelRatio || 1, 2);
    size = { w, h };
    canvas.width = Math.round(w * dpr); canvas.height = Math.round(h * dpr);
    paint(); // at once: setting the size cleared the canvas
  });
  watch.observe(stage);

  loadMap().then((m) => { map = m; draw(); }, () => { if (!gone && stories.length) say('The map did not load. The list still works.'); });

  return { update, destroy() { gone = true; stop(); cancelAnimationFrame(frame); watch.disconnect(); } };
}
