/*
 * Ask tutor's language model: Gemma 4 E2B (Google, Apache 2.0), run on this device's graphics
 * chip by LiteRT-LM (vendor/litert-lm-0.21.0). It lives in a worker so the page stays smooth and
 * its memory can be handed back by ending the worker.
 *
 * The model file is downloaded once, into this site's private storage, in parts, so a pause, a
 * lost connection or a closed tab only costs the parts that were under way. After that, nothing
 * he writes leaves the device.
 *
 * The page (js/tutor.js) sends { do: 'check' | 'download' | 'pause' | 'load' | 'ask' | 'stop' |
 * 'remove' } and gets { is: 'missing' | 'progress' | 'paused' | 'stored' | 'loaded' | 'answer' |
 * 'problem' | 'unsupported' }.
 *
 * Kept as a classic worker: LiteRT-LM starts its WebAssembly with importScripts, and in a module
 * worker it would need eval, which the security policy forbids (WORKER_CSP in server/server.mjs).
 */
'use strict';

var ENGINE = '../vendor/litert-lm-0.21.0/';
// One exact version of the file, so what was tested is what runs. To move to a newer one, change
// all three; devices then download it again. The one of December 2026 (c6a1202a) has the very same
// language model, plus picture and sound parts the tutor has no use for, and is 0.4 GB bigger.
var MODEL = {
  version: 'b3ca0d2f',
  url: 'https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/b3ca0d2f076785a8f4b2219ddbd2bdb99954eae1/gemma-4-E2B-it-gpu.litertlm',
  size: 2008432640
};
var PART = 32 * 1024 * 1024, PARTS = Math.ceil(MODEL.size / PART);
var AT_ONCE = 3, TRIES = 6, STALLED_MS = 30000;
var DATA = 'tutor-model.litertlm', LIST = 'tutor-model.json';

function post(m) { self.postMessage(m); }
function problem(why, e, id) { post({ is: 'problem', why: why, detail: e ? String(e.message || e).slice(0, 400) : '', id: id }); }

/* ---------- can this device run it? ---------- */

// A tiny WebAssembly module that uses relaxed SIMD: valid only where the browser has it.
var RELAXED_SIMD = new Uint8Array([0, 97, 115, 109, 1, 0, 0, 0, 1, 5, 1, 96, 0, 1, 123, 3, 2, 1, 0, 10, 15, 1, 13, 0, 65, 1, 253, 15, 65, 2, 253, 15, 253, 128, 2, 11]);

async function unsupported() {
  if (!('Suspending' in WebAssembly) || !WebAssembly.validate(RELAXED_SIMD) || !navigator.gpu || !(navigator.storage && navigator.storage.getDirectory)) return 'browser';
  return (await navigator.gpu.requestAdapter({ powerPreference: 'high-performance' }).catch(function () { return null; })) ? '' : 'gpu';
}

/* ---------- the model file ---------- */

function folder() { return navigator.storage.getDirectory(); }
// Which parts are here: [1, 1, 0, ...], or null when nothing usable is.
async function readList() {
  try {
    var j = JSON.parse(await (await (await (await folder()).getFileHandle(LIST)).getFile()).text());
    return j.version === MODEL.version && j.parts.length === PARTS ? j.parts : null;
  } catch (e) { return null; }
}
function partSize(i) { return Math.min(PART, MODEL.size - i * PART); }
function sizeOf(parts) { return (parts || []).reduce(function (n, done, i) { return n + (done ? partSize(i) : 0); }, 0); }

async function check() {
  var why = await unsupported();
  if (why) return post({ is: 'unsupported', why: why });
  var have = sizeOf(await readList());
  post({ is: have === MODEL.size ? 'stored' : 'missing', have: have, size: MODEL.size });
}

var job = null; // the running download
var link = '';  // where Hugging Face sent us: one address that serves every part, for about an hour

async function download() {
  if (job) return;
  var stop = job = new AbortController(), file = null, list = null, parts = null;
  var arrived = 0, told = 0, failed = null;
  function tell(now) {
    if (!now && Date.now() - told < 250) return;
    told = Date.now();
    post({ is: 'progress', have: arrived, size: MODEL.size });
  }
  try {
    var dir = await folder();
    parts = await readList();
    if (!parts) { await forget(); parts = new Array(PARTS).fill(0); }
    // Both stay open, and locked, for the whole download: a second tab can't write into them.
    file = await (await dir.getFileHandle(DATA, { create: true })).createSyncAccessHandle();
    list = await (await dir.getFileHandle(LIST, { create: true })).createSyncAccessHandle();
    if (file.getSize() !== MODEL.size) file.truncate(MODEL.size); // takes the space now, so a full disk shows at once
    arrived = sizeOf(parts);
    tell(true);

    var save = function () {
      var bytes = new TextEncoder().encode(JSON.stringify({ version: MODEL.version, parts: parts }));
      list.truncate(0); list.write(bytes, { at: 0 }); list.flush();
    };
    var fetchPart = async function (i) {
      for (var tries = 1; ; tries++) {
        var got = 0;
        try {
          await stream(i, stop.signal, function (bytes) {
            if (got + bytes.length > partSize(i)) throw new Error('part ' + i + ' is too long');
            file.write(bytes, { at: i * PART + got });
            got += bytes.length; arrived += bytes.length;
            tell();
          });
          if (got !== partSize(i)) throw new Error('part ' + i + ' ended early');
          file.flush(); parts[i] = 1; save();
          return;
        } catch (e) {
          arrived -= got;
          link = ''; // it may have run out, or not work on the network he moved to
          if (stop.signal.aborted || e.why === 'gone' || tries >= TRIES) throw e;
          await pauseFor(500 * Math.pow(2, tries), stop.signal);
        }
      }
    };
    var todo = parts.map(function (done, i) { return done ? -1 : i; }).filter(function (i) { return i !== -1; });
    await Promise.all(new Array(AT_ONCE).fill(0).map(async function () {
      try { while (todo.length && !stop.signal.aborted) await fetchPart(todo.shift()); }
      catch (e) { if (!stop.signal.aborted) { failed = e; stop.abort(); } }
    }));
  } catch (e) { failed = e; }
  if (file) file.close();
  if (list) list.close();
  job = null;
  if (failed) problem(failed.name === 'QuotaExceededError' ? 'space' : failed.name === 'NoModificationAllowedError' ? 'other-tab' : failed.why || 'network', failed);
  var have = sizeOf(parts);
  post({ is: have === MODEL.size ? 'stored' : 'paused', have: have, size: MODEL.size });
}

// Fetches one part and hands over its bytes as they arrive. Gives up when nothing comes for a while.
async function stream(i, signal, onBytes) {
  var own = new AbortController(), timer = 0;
  function cancel() { own.abort(); }
  function alive() { clearTimeout(timer); timer = setTimeout(cancel, STALLED_MS); }
  signal.addEventListener('abort', cancel);
  try {
    alive();
    var from = i * PART;
    var known = link, r = await fetch(known || MODEL.url, { headers: { Range: 'bytes=' + from + '-' + (from + partSize(i) - 1) }, signal: own.signal, cache: 'no-store', credentials: 'omit', referrerPolicy: 'no-referrer' });
    // Trying again helps with "too many requests", server trouble and a link that ran out, not when Hugging Face itself has no such file.
    if (r.status !== 206) throw Object.assign(new Error('the download answered ' + r.status), { why: r.status === 429 ? 'busy' : known || r.redirected || r.status >= 500 || r.status === 408 ? 'network' : 'gone' });
    link = r.url;
    for (var reader = r.body.getReader(), x; !(x = await reader.read()).done;) { alive(); onBytes(x.value); }
  } finally { clearTimeout(timer); signal.removeEventListener('abort', cancel); if (!own.signal.aborted) own.abort(); }
}
function pauseFor(ms, signal) {
  return new Promise(function (go) { var t = setTimeout(go, ms); signal.addEventListener('abort', function () { clearTimeout(t); go(); }, { once: true }); });
}

async function forget() {
  var dir = await folder();
  for (var name of [DATA, LIST]) await dir.removeEntry(name).catch(function (e) { if (e.name !== 'NotFoundError') throw e; });
}
async function remove() {
  if (job) return;
  try {
    if (engine) { await engine.close(); engine = base = loading = last = null; }
    await forget();
    await check();
  } catch (e) { problem('remove', e); }
}

/* ---------- running it ---------- */

var engine = null, base = null, loading = null, talk = null, last = null, stopped = false;

// setup: { system, tools } from js/tutor-actions.js. They are read into the model once, and each
// message starts from a copy of that, so only the message itself takes time.
function load(setup) {
  loading = loading || (async function () {
    if (!self.LiteRT) {
      importScripts(ENGINE + 'litert-lm.js');
      await LiteRT.loadLiteRtLm(new URL(ENGINE + 'litertlm_wasm_internal.js', self.location.href).href);
    }
    var file = await (await (await folder()).getFileHandle(DATA)).getFile();
    engine = await LiteRT.Engine.create({ model: file, maxNumTokens: 2048 });
    base = await engine.createConversation({
      systemMessage: setup.system,
      tools: setup.tools.map(function (t) { return { type: 'function', function: t }; }),
      automaticToolCalling: false,               // the page checks and carries out the calls
      thinkingConfig: { enableThinking: false },
      samplerConfig: { k: 1 },                   // always the likeliest word, so the same message gives the same result
      sessionConfig: { maxOutputTokens: 400 },
      prefillPrefaceOnInit: true
    });
    post({ is: 'loaded' });
  })().catch(function (e) { loading = null; throw e; });
  return loading;
}

async function ask(m) {
  stopped = false;
  try {
    await load(m.setup);
    if (stopped) return post({ is: 'answer', id: m.id, stopped: true });
    var from = performance.now();
    talk = await base.clone();
    // Only now may the previous copy go: the engine makes each copy wait for the one before it, and
    // once that one is closed it refuses ("Dependency task 1 is invalid").
    if (last) last.close().catch(function () {});
    last = talk;
    var r = await talk.sendMessage(m.text);
    if (stopped) return post({ is: 'answer', id: m.id, stopped: true });
    post({
      is: 'answer', id: m.id, ms: Math.round(performance.now() - from),
      calls: (r.tool_calls || []).map(function (c) { return { name: c.function.name, arguments: c.function.arguments }; }),
      text: typeof r.content === 'string' ? r.content : (r.content || []).map(function (c) { return c.text || ''; }).join('')
    });
  } catch (e) {
    if (stopped) post({ is: 'answer', id: m.id, stopped: true });
    else problem(base ? 'answer' : 'load', e, m.id);
  } finally {
    talk = null;
  }
}

self.onmessage = function (ev) {
  var m = ev.data;
  switch (m.do) {
    case 'check': return check().catch(function (e) { problem('check', e); });
    case 'download': return download();
    case 'pause': return job && job.abort();
    case 'load': return load(m.setup).catch(function (e) { problem('load', e); });
    case 'ask': return ask(m);
    case 'stop': stopped = true; return talk && talk.cancel();
    case 'remove': return remove();
  }
};
