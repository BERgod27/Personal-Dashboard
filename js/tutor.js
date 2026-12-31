/*
 * Ask tutor: the Ask button and its chat, on every tab. He says what he did, ate or has to do,
 * and it is filled in on the right page, with an Undo on every entry.
 *
 *   js/tutor-worker.js    downloads a small language model once and runs it on this device
 *   js/tutor-actions.js   the actions the model may pick, checked against what he wrote
 *   js/tutor-data.js      saves, takes back and looks up things in the app's data
 *   this file             the chat, the download card, and when the model is in memory
 *
 * What he types stays on this device: the chat is kept in localStorage ('pd.tutor.chat.v2') and
 * never sent. Online mode only, because the server sends the worker's files the way it needs.
 */
(function () {
  'use strict';
  if (!window.PDOnline) return;

  var A = window.TutorActions, T = window.TutorData;
  var KEY = 'pd.tutor.chat.v2', RESUME = 'pd.tutor.download';
  var MAX_KEEP = 40;
  var IDLE_MS = 5 * 60e3, HIDDEN_MS = 60e3; // then the model's memory is given back
  var MAX_CHARS = 800; // more would not fit in the model's 2,048 tokens
  var EXAMPLES = [
    '2 eggs and 80 g of oats for breakfast',
    'bench press 3x8 at 60 kg',
    'corri 5 km em 27 minutos',
    'remind me to hand in the report on Friday',
    'aulas de inglês todas as terças das 18h às 19h30',
    'what do I have tomorrow?'
  ];

  var unsent = '';                       // a message the page was closed on, back in the box
  var messages = load();                 // { role: 'user', text } or { role: 'tutor', entries, say, ask, show, ... }
  var model = { is: 'unknown', have: 0, size: 0, trouble: '', ms: 0 };
  var waiting = null;                    // the message the model is working on: { id, text, shown }
  var worker = null, idle = 0, count = 0, speed = null, wake = null;
  var el = {};

  function load() {
    try {
      var m = JSON.parse(localStorage.getItem(KEY));
      if (!Array.isArray(m)) return [];
      if (m.length && m[m.length - 1].role === 'user') unsent = m.pop().text;
      return m;
    } catch (e) { return []; }
  }
  function save() {
    if (messages.length > MAX_KEEP) messages.splice(0, messages.length - MAX_KEEP);
    try { localStorage.setItem(KEY, JSON.stringify(messages)); } catch (e) { /* storage blocked */ }
  }

  function h(tag, attrs, kids) {
    var n = document.createElement(tag);
    Object.keys(attrs || {}).forEach(function (k) {
      if (k === 'text') n.textContent = attrs[k];
      else if (k === 'html') n.innerHTML = attrs[k]; // static markup only
      else if (k === 'onclick') n.addEventListener('click', attrs[k]);
      else n.setAttribute(k, attrs[k]);
    });
    (kids || []).forEach(function (c) { if (c) n.appendChild(c); });
    return n;
  }

  // Lucide icons (lucide.dev)
  var ICON = {
    ask: '<svg class="ic" viewBox="0 0 24 24" aria-hidden="true"><path d="M22 17a2 2 0 0 1-2 2H6.828a2 2 0 0 0-1.414.586l-2.202 2.202A.71.71 0 0 1 2 21.286V5a2 2 0 0 1 2-2h16a2 2 0 0 1 2 2z"/></svg>',
    close: '<svg class="ic" viewBox="0 0 24 24" aria-hidden="true"><path d="M18 6 6 18"/><path d="m6 6 12 12"/></svg>',
    fresh: '<svg class="ic" viewBox="0 0 24 24" aria-hidden="true"><path d="M12 3H5a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2v-7"/><path d="M18.375 2.625a1 1 0 0 1 3 3l-9.013 9.014a2 2 0 0 1-.853.505l-2.873.84a.5.5 0 0 1-.62-.62l.84-2.873a2 2 0 0 1 .506-.852z"/></svg>',
    send: '<svg class="ic" viewBox="0 0 24 24" aria-hidden="true"><path d="m5 12 7-7 7 7"/><path d="M12 19V5"/></svg>',
    stop: '<svg class="ic" viewBox="0 0 24 24" aria-hidden="true"><rect width="10" height="10" x="7" y="7" rx="1.5" class="fill"/></svg>',
    pen: '<svg class="ic" viewBox="0 0 24 24" aria-hidden="true"><path d="M12 20h9"/><path d="M16.376 3.622a1 1 0 0 1 3.002 3.002L7.368 18.635a2 2 0 0 1-.855.506l-2.872.838a.5.5 0 0 1-.62-.62l.838-2.872a2 2 0 0 1 .506-.854z"/></svg>'
  };

  /* ---------- the model: a worker that is started when needed ---------- */

  function tell(m) {
    if (!worker) {
      worker = new Worker('js/tutor-worker.js');
      worker.onmessage = function (e) { heard(e.data); };
      worker.onerror = function (e) { e.preventDefault(); heard({ is: 'problem', why: 'load', detail: e.message || 'The worker could not start' }); };
    }
    worker.postMessage(m);
    rest();
  }
  function setup() { return { system: A.SYSTEM, tools: A.TOOLS }; }
  // Loaded, the model fills about as much memory as its file, so it goes when nobody uses it.
  function rest() {
    clearTimeout(idle);
    idle = setTimeout(function () { if (waiting || model.is === 'progress') rest(); else shutDown(); }, document.hidden ? HIDDEN_MS : IDLE_MS);
  }
  function shutDown() {
    clearTimeout(idle);
    if (worker) worker.terminate();
    worker = null;
    if (model.is === 'loaded' || model.is === 'loading') setModel('stored');
  }
  function setModel(is, m) {
    model.is = is;
    if (m && m.size) { model.have = m.have; model.size = m.size; }
    drawModel();
  }
  function warmUp() {
    if (model.is !== 'stored') return;
    setModel('loading');
    tell({ do: 'load', setup: setup() });
  }

  function heard(m) {
    switch (m.is) {
      case 'progress': measure(m); return setModel('progress', m);
      case 'stored':
      case 'missing':
      case 'paused':
        if (m.is === 'missing' && flag()) { setModel('missing', m); return download(); } // the page reloaded in the middle of the download
        if (m.is === 'stored') model.trouble = '';
        downloading(false);
        setModel(m.is, m);
        if (m.is === 'stored' && !el.panel.hidden) warmUp();
        return;
      case 'unsupported': model.trouble = m.why; return setModel('unsupported');
      case 'loaded': return setModel('loaded');
      case 'answer': return answered(m);
      case 'problem': return trouble(m);
    }
  }

  /* ---------- the one-time download ---------- */

  function flag(on) {
    try {
      if (on === undefined) return sessionStorage.getItem(RESUME) === '1';
      if (on) sessionStorage.setItem(RESUME, '1'); else sessionStorage.removeItem(RESUME);
    } catch (e) { /* storage blocked */ }
    return false;
  }
  function download() {
    model.trouble = ''; speed = null;
    // Ask the browser not to clear the file when the disk gets full.
    if (navigator.storage && navigator.storage.persist) navigator.storage.persist().catch(function () {});
    downloading(true);
    setModel('progress');
    tell({ do: 'download' });
  }
  function downloading(on) { flag(on); keepAwake(on); }
  // A phone that goes to sleep stops the download.
  function keepAwake(on) {
    if (!on) { if (wake) wake.release().catch(function () {}); wake = null; return; }
    if (!navigator.wakeLock || document.hidden) return;
    navigator.wakeLock.request('screen').then(function (w) { if (model.is === 'progress') wake = w; else w.release(); }, function () {});
  }
  document.addEventListener('visibilitychange', function () {
    if (worker) rest();
    if (!document.hidden && model.is === 'progress') keepAwake(true); // the browser drops it with the tab
  });
  // Bytes a second over the last 20 seconds, for "about 4 min left".
  function measure(m) {
    var now = Date.now();
    speed = (speed || []).filter(function (p) { return now - p.at < 20000; });
    speed.push({ at: now, have: m.have });
  }
  function timeLeft() {
    var a = speed && speed[0], b = speed && speed[speed.length - 1];
    if (!a || b.at - a.at < 3000 || b.have <= a.have) return '';
    var min = (model.size - b.have) / ((b.have - a.have) / (b.at - a.at)) / 60000;
    return min < 1 ? 'less than a minute left' : 'about ' + (min < 60 ? Math.round(min) + ' min' : Math.round(min / 6) / 10 + ' h') + ' left';
  }
  function gb(n) { return n >= 1e9 ? (n / 1e9).toFixed(1) + ' GB' : Math.round(n / 1e6) + ' MB'; }

  var TROUBLE = {
    network: 'The connection dropped.',
    busy: 'The download site limits how much one network can fetch. Try again in a few minutes, or on another network.',
    space: 'This device doesn’t have enough free space for the model.',
    'other-tab': 'The dashboard is already downloading it in another tab.',
    gone: 'The model file can’t be reached right now.'
  };
  function card(title, text, button, more) {
    return h('div', { class: 'tt-card' }, [h('h3', { text: title }), text && h('p', { text: text }), more, button]);
  }
  function action(label, primary, fn) { return h('button', { class: 'btn' + (primary ? ' primary' : ''), type: 'button', text: label, onclick: fn }); }

  function modelCard() {
    var size = gb(model.size), mobile = navigator.connection && navigator.connection.type === 'cellular';
    if (model.is === 'unsupported') {
      return model.trouble === 'gpu'
        ? card('The tutor can’t use this device’s graphics chip', 'It runs on the graphics chip, and the browser says it isn’t available. In Chrome or Edge, turn on graphics acceleration under Settings > System, then open this again.')
        : card('The tutor doesn’t run in this browser', 'It needs an up-to-date Chrome or Edge, on a computer or an Android phone.');
    }
    if (model.is === 'missing' || model.is === 'paused') {
      if (model.have) return card('Download paused', (TROUBLE[model.trouble] ? TROUBLE[model.trouble] + ' ' : '') + gb(model.have) + ' of ' + size + ' is on this device.', action('Continue', true, download));
      return card('Set up the tutor on this device', TROUBLE[model.trouble] ||
        'It runs on a small AI model that is kept on this device, so what you type stays here. That takes one download of ' + size + '. ' + (mobile ? 'You are on mobile data now.' : 'Use Wi-Fi.'), action('Download ' + size, true, download));
    }
    if (model.is === 'progress') {
      var pct = model.size ? Math.floor(model.have / model.size * 100) : 0;
      var bar = h('div', { class: 'tt-bar', role: 'progressbar', 'aria-label': 'Download', 'aria-valuemin': '0', 'aria-valuemax': '100', 'aria-valuenow': String(pct) }, [h('span', { style: 'width:' + pct + '%' })]);
      return card('Downloading the tutor', '', action('Pause', false, function () { tell({ do: 'pause' }); }),
        h('div', { class: 'tt-progress' }, [bar, h('p', { text: [gb(model.have) + ' of ' + size, timeLeft()].filter(Boolean).join(' · ') }), h('p', { text: 'You can use the dashboard meanwhile. Keep this page open.' })]));
    }
    return null;
  }

  /* ---------- the panel ---------- */

  function build() {
    el.fab = h('button', { class: 'tutor-fab', type: 'button', 'aria-expanded': 'false', 'aria-controls': 'tutor-panel', html: ICON.ask + '<span>Ask</span>' });
    el.list = h('div', { class: 'tt-list', role: 'log', 'aria-live': 'polite' });
    el.model = h('div', { class: 'tt-model', hidden: '' });
    el.input = h('textarea', { id: 'tutor-input', rows: '1', placeholder: 'Say what you did or ate', enterkeyhint: 'send', maxlength: String(MAX_CHARS) });
    el.send = h('button', { class: 'btn primary icon tt-send', type: 'submit', 'aria-label': 'Send', html: ICON.send });
    el.note = h('p', { class: 'tt-note', role: 'status' });
    el.form = h('form', { class: 'tt-composer', autocomplete: 'off' }, [h('label', { class: 'sr-only', for: 'tutor-input', text: 'Your message' }), el.input, el.send]);
    var newBtn = h('button', { class: 'btn ghost icon', type: 'button', 'aria-label': 'New chat', title: 'New chat', html: ICON.fresh });
    var closeBtn = h('button', { class: 'btn ghost icon', type: 'button', 'aria-label': 'Close', title: 'Close', html: ICON.close });
    el.panel = h('section', { class: 'tutor-panel', id: 'tutor-panel', role: 'dialog', 'aria-labelledby': 'tutor-title', hidden: '' }, [
      h('header', { class: 'tt-head' }, [
        h('div', { class: 'tt-title' }, [h('h2', { id: 'tutor-title', text: 'Tutor' }), h('p', { text: 'Fills in your dashboard, on this device' })]),
        newBtn, closeBtn
      ]),
      el.list, el.model, el.note, el.form
    ]);
    document.body.appendChild(el.fab);
    document.body.appendChild(el.panel);

    el.fab.addEventListener('click', function () { toggle(el.panel.hidden); });
    closeBtn.addEventListener('click', function () { toggle(false); });
    newBtn.addEventListener('click', function () { stop(); messages = []; save(); draw(); el.input.focus(); });
    el.form.addEventListener('submit', function (e) { e.preventDefault(); if (waiting) stop(); else send(el.input.value); });
    el.input.addEventListener('keydown', function (e) {
      if (e.key === 'Enter' && !e.shiftKey && !e.isComposing) { e.preventDefault(); if (!waiting) send(el.input.value); }
    });
    el.input.addEventListener('input', function () { grow(); warmUp(); });
    document.addEventListener('keydown', function (e) {
      if (el.panel.hidden) return;
      if (e.key === 'Escape') toggle(false);
      else if (e.key === 'Tab' && fullScreen.matches) trapTab(e);
    });
    if (unsent) { el.input.value = unsent; save(); }
    draw(); drawModel();
    if (flag()) tell({ do: 'check' }); // the page reloaded during the download
  }

  /* Below 960px the chat covers the page, so Tab stays inside it like any other dialog.
     On desktop it is a corner panel next to the page, and Tab moves freely. */
  var fullScreen = window.matchMedia('(max-width: 959.98px)');
  function trapTab(e) {
    var items = Array.prototype.filter.call(
      el.panel.querySelectorAll('button, textarea, input, summary, a[href], [tabindex]:not([tabindex="-1"])'),
      function (n) { return !n.disabled && n.getClientRects().length; });
    if (!items.length) return;
    var first = items[0], last = items[items.length - 1];
    var inside = el.panel.contains(document.activeElement);
    if (e.shiftKey && (document.activeElement === first || !inside)) { e.preventDefault(); last.focus(); }
    else if (!e.shiftKey && (document.activeElement === last || !inside)) { e.preventDefault(); first.focus(); }
  }

  function grow() {
    el.input.style.height = 'auto';
    el.input.style.height = Math.min(el.input.scrollHeight, 160) + 'px';
  }
  function toEnd() { el.list.scrollTop = el.list.scrollHeight; }

  function toggle(open) {
    el.panel.hidden = !open;
    el.fab.setAttribute('aria-expanded', String(open));
    document.documentElement.classList.toggle('tutor-open', open);
    if (!open) return el.fab.focus();
    if (model.is === 'unknown' || model.is === 'unsupported') tell({ do: 'check' });
    else warmUp();
    setTimeout(function () { grow(); (el.form.hidden ? el.panel.querySelector('.tt-model .btn, .tt-head .btn') : el.input).focus(); toEnd(); }, 30);
  }

  // The download card, the line above the box, and the percentage on the Ask button.
  function drawModel() {
    var c = modelCard(), had = el.model.contains(document.activeElement);
    el.model.textContent = '';
    el.model.hidden = !c;
    if (c) el.model.appendChild(c);
    if (c && had) { var b = el.model.querySelector('.btn'); if (b) b.focus(); }
    var ready = model.is === 'stored' || model.is === 'loading' || model.is === 'loaded';
    el.form.hidden = !ready;
    el.panel.classList.toggle('is-setup', !ready);
    el.note.textContent = model.is === 'loading' ? 'Starting the model. The first time takes longest.' : '';
    var pct = model.is === 'progress' && model.size ? Math.floor(model.have / model.size * 100) + '%' : 'Ask';
    el.fab.lastChild.textContent = pct;
    el.fab.setAttribute('aria-label', pct === 'Ask' ? 'Ask the tutor' : 'Ask the tutor, download at ' + pct);
    // Before the download the examples only show what it can do; there is no box to put them in yet.
    el.list.querySelectorAll('.tt-suggestion').forEach(function (b) { b.disabled = !ready; });
    var about = el.list.querySelector('.tt-about');
    if (about) {
      about.hidden = !ready;
      about.firstChild.textContent = 'Gemma 4 E2B, ' + gb(model.size) + ' on this device' + (model.ms ? ', last answer in ' + (model.ms / 1000).toFixed(1) + ' s' : '') + '. ';
    }
  }

  /* ---------- messages ---------- */

  function draw() {
    el.list.textContent = '';
    messages.forEach(function (m) { el.list.appendChild(bubble(m)); });
    if (!messages.length) { el.list.appendChild(empty()); drawModel(); }
    toEnd();
  }

  function empty() {
    var list = h('ul', { class: 'tt-suggest', 'aria-label': 'Examples' });
    EXAMPLES.forEach(function (s) {
      // Into the box, not sent: these would be saved as real entries.
      var b = h('button', { class: 'tt-suggestion', type: 'button', html: '<span></span>' + ICON.pen, onclick: function () { el.input.value = s; grow(); el.input.focus(); } });
      b.firstChild.textContent = s;
      list.appendChild(h('li', null, [b]));
    });
    var about = h('p', { class: 'tt-about' }, [
      h('span'),
      h('button', { class: 'linklike', type: 'button', text: 'Remove it', onclick: function () { stop(); model.trouble = ''; tell({ do: 'remove' }); } })
    ]);
    return h('div', { class: 'tt-empty' }, [
      h('p', { class: 'tt-empty-title', text: 'Say it, and it gets filled in' }),
      h('p', { class: 'tt-empty-text', text: 'Meals, water, weight, workouts, tasks and events, in English or Portuguese. If something is wrong, say so: “no, it was 300 g”.' }),
      h('p', { class: 'tt-suggest-label', text: 'Examples' }),
      list, about
    ]);
  }

  function bubble(m) {
    if (m.role === 'user') return h('div', { class: 'tt-msg is-user', text: m.text });
    var box = h('div', { class: 'tt-msg is-bot' });
    var entries = m.entries || [], done = entries.filter(function (e) { return !e.hold; }), held = entries.filter(function (e) { return e.hold; });
    function again(focus) { // redraw this message only, and keep the keyboard where it was
      save();
      var n = bubble(m);
      box.replaceWith(n);
      var b = n.querySelectorAll('.tt-row .btn')[focus];
      if (b) b.focus();
    }
    if (done.length) {
      box.appendChild(h('p', { class: 'tt-label', text: done.every(function (e) { return e.type === 'done'; }) ? 'Ticked off' : done.every(function (e) { return e.type === 'move'; }) ? 'Moved' : m.changed ? 'Changed' : 'Added' }));
      box.appendChild(h('ul', { class: 'tt-rows' }, done.map(function (e, i) { return savedRow(e, function () { again(i); }); })));
    }
    held.forEach(function (e) {
      box.appendChild(h('p', { class: 'tt-label', text: e.hold }));
      box.appendChild(h('ul', { class: 'tt-rows' }, heldRows(e, function () { again(entries.filter(function (x) { return !x.hold; }).indexOf(e)); })));
    });
    if (m.say || m.ask) box.appendChild(h('p', { text: m.say || m.ask }));
    if (m.detail) box.appendChild(h('details', { class: 'tt-details' }, [h('summary', { text: 'Details' }), h('code', { text: m.detail })]));
    if (m.show) lookUp(m.show).forEach(function (n) { box.appendChild(n); });
    return box;
  }

  function row(title, detail, end) {
    return h('li', { class: 'tt-row' }, [h('div', { class: 'tt-row-text' }, [h('span', { class: 'tt-row-title', text: title }), detail && h('span', { class: 'tt-row-detail', text: detail })]), end]);
  }
  function savedRow(e, changed) {
    var d = T.describe(e), off = e.state === 'undone', label = !off ? 'Undo' : e.type === 'done' ? 'Tick off' : e.type === 'move' ? 'Move again' : 'Add back';
    var li = row(d.title, off ? 'Taken back' : d.detail, h('button', {
      class: 'btn small', type: 'button', text: label, 'aria-label': label + ' ' + d.title,
      onclick: function () { if (off) T.apply(e); else T.undo(e); changed(); }
    }));
    if (off) li.classList.add('is-off');
    return li;
  }
  // Not saved yet: one row to confirm, one per food it could be, or one with the number that is missing.
  function heldRows(e, changed) {
    function add() { T.apply(e); delete e.options; delete e.need; changed(); }
    if (e.missing === 'food') {
      if (!e.options.length) return [row(e.data.name, 'Add it to your foods in Refeições, then tell me again', h('a', { class: 'btn small', href: '#meals', text: 'Open', onclick: leave }))];
      return e.options.map(function (o) {
        return row(o.name, o.grams + ' g · ' + o.kcal + ' kcal', h('button', { class: 'btn small', type: 'button', text: 'Add', 'aria-label': 'Add ' + o.name, onclick: function () { Object.assign(e.data, o); add(); } }));
      });
    }
    var d = T.describe(e), input = null;
    var button = h('button', { class: 'btn small', type: 'button', text: e.type === 'move' ? 'Move' : 'Add', 'aria-label': (e.type === 'move' ? 'Move ' : 'Add ') + d.title, onclick: function () {
      if (input) {
        var v = parseFloat(input.value.replace(',', '.'));
        if (!(v > 0) && !(v === 0 && e.need.field === 'weight')) { input.setAttribute('aria-invalid', 'true'); return input.focus(); }
        e.data[e.need.field] = v;
      }
      add();
    } });
    if (!e.need) return [row(d.title, d.detail, button)];
    input = h('input', { type: 'text', inputmode: 'decimal', class: 'tt-number', 'aria-label': e.need.unit });
    input.addEventListener('keydown', function (ev) { if (ev.key === 'Enter') { ev.preventDefault(); button.click(); } });
    return [row(d.title, d.detail, h('div', { class: 'tt-need' }, [input, h('span', { text: e.need.unit }), button]))];
  }
  function leave() { if (fullScreen.matches) toggle(false); }

  var PAGES = { today: 'Today', uni: 'Uni', workouts: 'Workouts', meals: 'Refeições' };
  function lookUp(s) {
    return [
      h('p', { class: 'tt-label', text: s.title }),
      s.rows.length ? h('ul', { class: 'tt-rows' }, s.rows.map(function (r) { return row(r.title, r.detail); })) : h('p', { text: s.empty }),
      h('a', { class: 'tt-open', href: '#' + s.page, text: 'Open ' + PAGES[s.page], onclick: leave })
    ];
  }

  /* ---------- sending ---------- */

  var NOT_HERE = 'I can only fill in and look up what is on this dashboard: meals, water, weight, workouts, tasks, events and exams. Nothing was changed.';

  function reply(m) { m.role = 'tutor'; m.at = Date.now(); messages.push(m); save(); draw(); }

  // What was said and done before, newest first, for messages that go on from there.
  function past() {
    var out = [];
    messages.forEach(function (m, i) {
      var from = messages[i - 1];
      if (m.role === 'tutor' && m.at && from && from.role === 'user' && ((m.entries || []).length || m.looked)) out.unshift({ text: m.asked || from.text, entries: m.entries, looked: m.looked, age: (Date.now() - m.at) / 60e3 });
    });
    return out;
  }
  // Takes entries back: saved ones out of the app, waiting ones out of the chat.
  function withdraw(list) {
    list.forEach(function (e) {
      if (e.state === 'saved') return T.undo(e);
      messages.forEach(function (m) {
        var at = (m.entries || []).indexOf(e);
        if (at !== -1) m.entries.splice(at, 1);
        if (at !== -1 && !m.entries.length && !m.say) m.say = 'Changed below.';
      });
    });
  }
  function goOn(f, text) {
    if (f.say) return reply({ ask: f.say, asked: text });
    if (f.move) {
      var m = T.move(f);
      if (m.entry && !m.entry.hold) T.apply(m.entry);
      return reply(m.entry ? { entries: [m.entry] } : { say: m.say });
    }
    if (f.show) return reply({ show: T.answer(f.show), looked: f.show });
    var first = (past()[0] || {}).text; // what these entries are about, for the next message
    withdraw(f.undo);
    if (!f.add.length) return reply({ say: takenBack(f.undo) });
    f.add.forEach(function (e) { if (!e.hold) T.apply(e); });
    reply({ entries: f.add, changed: !!f.changed, asked: first });
  }
  function takenBack(list) { return 'Taken back: ' + list.map(function (e) { return T.describe(e).title; }).join(', ') + '.'; }

  function setWaiting(w) {
    waiting = w;
    el.send.innerHTML = w ? ICON.stop : ICON.send;
    el.send.setAttribute('aria-label', w ? 'Stop' : 'Send');
  }

  function send(text) {
    text = String(text || '').trim();
    if (!text || waiting) return;
    var last = messages[messages.length - 1];
    messages.push({ role: 'user', text: text });
    save();
    el.input.value = ''; grow();
    draw();

    if (/^(undo|undo that|undo it|desfaz|desfazer|anula|anular)[.!]?$/i.test(text)) return undoLast();
    // Only a number, right after "What weight?": it goes in the open field.
    var open = (last && last.entries || []).filter(function (e) { return e.hold && e.need; });
    var n = text.match(/^(?:com |with |at |a )?(\d+(?:[.,]\d+)?) ?(kgs?|lbs?|reps?|min|minutes?|minutos?)?$/i);
    if (open.length === 1 && n) {
      open[0].data[open[0].need.field] = parseFloat(n[1].replace(',', '.'));
      last.entries.splice(last.entries.indexOf(open[0]), 1);
      delete open[0].need;
      return reply({ entries: [T.apply(open[0])] });
    }

    // An answer to the tutor's question goes to the model together with what he said first.
    var full = last && last.ask && !/\?$/.test(text) ? last.asked + '. ' + text : text;
    var before = past(), next = A.follow(full, before, T.context());
    if (next && !next.before) return goOn(next, full);
    ask(full, text, next && next.before);
  }

  // before: what the message goes on from. The model gets both, if there is room for them.
  function ask(full, text, before, again) {
    setWaiting({ id: ++count, text: full, shown: text, before: before, again: again });
    if (before && before.text.length + full.length <= MAX_CHARS) full = before.text + '. ' + full;
    el.list.appendChild(h('div', { class: 'tt-msg is-bot tt-thinking', text: 'Working on it…' }));
    toEnd();
    warmUp();
    tell({ do: 'ask', id: count, text: full, setup: setup() });
  }

  function answered(m) {
    if (!waiting || m.id !== waiting.id || m.stopped) return;
    var text = waiting.text, was = waiting;
    setWaiting(null);
    model.ms = m.ms;
    if (model.is !== 'loaded') setModel('loaded');
    var p = was.before ? A.planOn(m.calls, text, T.context(), m.text, was.before) : A.plan(m.calls, text, T.context(), m.text);
    // It makes no sense alone: once more, together with the message before it. That is a guess, so it waits for a tap.
    var last = past()[0];
    if ((p.nothing || p.ask) && !was.before && last && A.mayGoOn(text, last)) {
      el.list.removeChild(el.list.lastChild);
      return ask(text, was.shown, A.beforeOf(last), p);
    }
    if (was.again) {
      if (p.entries.length) p.entries.forEach(function (e) { e.hold = e.hold || 'Is this what you meant?'; });
      else p = was.again;
    }
    var out = { entries: p.entries, say: p.nothing ? NOT_HERE : p.say, ask: p.ask, asked: p.ask ? text : '', looked: p.show };
    p.entries.forEach(function (e) { if (!e.hold) T.apply(e); });
    if (p.show) out.show = T.answer(p.show);
    reply(out);
  }

  // Back to the box, so nothing he typed is lost.
  function takeBack() {
    var text = waiting.shown;
    setWaiting(null);
    messages.pop(); save(); draw();
    if (!el.input.value) { el.input.value = text; grow(); }
  }
  function stop() {
    if (!waiting) return;
    tell({ do: 'stop' });
    takeBack();
    el.input.focus();
  }

  function undoLast() {
    for (var i = messages.length - 1; i >= 0; i--) {
      var saved = (messages[i].entries || []).filter(function (e) { return e.state === 'saved'; });
      if (saved.length) {
        saved.forEach(function (e) { T.undo(e); });
        return reply({ say: takenBack(saved) });
      }
    }
    reply({ say: 'There is nothing to undo.' });
  }

  function trouble(m) {
    if (m.why === 'answer' || m.why === 'load' || m.why === 'check') {
      if (waiting) takeBack();
      var began = m.why !== 'check' && model.is !== 'progress';
      shutDown(); // a fresh start next time
      if (m.why === 'check') { model.is = 'unsupported'; model.trouble = 'browser'; drawModel(); return; }
      if (began) reply({ say: 'The model stopped. Send it again to restart it. If it keeps stopping, the reason is under Details.', detail: m.detail });
      return;
    }
    model.trouble = m.why; // the 'paused' that follows shows it
  }

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', build);
  else build();
})();
