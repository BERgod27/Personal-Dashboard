/*
 * Ask tutor, the part that does things.
 *
 * The small model on the device (js/tutor-worker.js) only picks actions: "log_food, 2 eggs,
 * breakfast". Everything it returns is checked here against what he actually wrote before it is
 * saved, because a small model drops an end time, copies a number from the wrong place or gets
 * "terça" wrong:
 *   - days, times, distances and amounts are read from his own words where they are there;
 *   - a number he did not write, or a food or task that cannot be found, is held back and shown
 *     with a button instead of being saved;
 *   - nothing here can delete, and everything saved or moved can be undone.
 *
 * plan() is pure (tests run it in Node); context(), apply(), undo() and answer() use the app.
 */
(function (root) {
  'use strict';

  /* ---------- what the model is told ---------- */

  var DAY = { type: 'string', description: "'today', 'yesterday', 'tomorrow', a weekday such as 'friday', or a date as YYYY-MM-DD. Default: today" };
  // Looked up with words from outside, so without the names every object has ("constructor").
  function map(o) { return Object.assign(Object.create(null), o); }
  function tool(name, description, props, required) {
    return { name: name, description: description, parameters: { type: 'object', properties: props, required: required } };
  }
  function str(description, list) { var o = { type: 'string' }; if (description) o.description = description; if (list) o.enum = list; return o; }
  function nr(description, type) { var o = { type: type || 'number' }; if (description) o.description = description; return o; }

  var TOOLS = [
    tool('log_food', 'Log what the user ate or drank (not water) in the meal diary', {
      meal: str('', ['breakfast', 'lunch', 'snack', 'dinner']),
      items: { type: 'array', items: { type: 'object', properties: {
        food: str(), quantity: nr(), unit: str('piece for counted things, such as 2 eggs or 1 banana', ['g', 'ml', 'piece'])
      }, required: ['food', 'quantity', 'unit'] } },
      day: DAY
    }, ['meal', 'items']),
    tool('log_sets', 'Log one strength exercise the user did. Call once per exercise', {
      exercise: str(), sets: nr('', 'integer'), reps: nr('Reps in each set', 'integer'), weight_kg: nr('0 for bodyweight'), day: DAY
    }, ['exercise', 'sets', 'reps']),
    tool('log_cardio', 'Log a run, ride, swim or walk', { activity: str(), km: nr(), minutes: nr(), day: DAY }, ['activity']),
    tool('log_water', 'Log water the user drank. One glass is 250 ml', { ml: nr(), day: DAY }, ['ml']),
    tool('log_weight', "Log the user's body weight", { kg: nr(), day: DAY }, ['kg']),
    tool('add_task', 'Add something the user has to do to the task list', { title: str(), due: DAY }, ['title']),
    tool('complete_task', 'Tick off a task from the open task list that the user says is finished', { title: str() }, ['title']),
    tool('add_event', 'Add an event with a time to the calendar', {
      title: str(), day: DAY, start: str('HH:MM, 24-hour'), end: str('HH:MM, 24-hour'), weekly: { type: 'boolean', description: 'true if it repeats every week' }
    }, ['title', 'day', 'start']),
    tool('look_up', "Show what is already saved in the dashboard, when the user asks about their own day, tasks, meals, water, weight, workouts or exams", {
      what: str('', ['schedule', 'tasks', 'deadlines', 'exams', 'food', 'water', 'weight', 'workouts']), day: DAY
    }, ['what']),
    tool('ask_detail', 'Use this when the user did or ate something but the food, exercise or other main detail is missing', {}, []),
    tool('not_possible', 'Use this for everything else: general questions, small talk, how the user feels, and requests to delete, cancel or change things', {}, [])
  ];

  var SYSTEM = "You fill in Bernardo's personal dashboard. When he says what he did, ate, drank, weighed, finished or has to do, call the matching tools with exactly what he said. " +
    'Never invent details he did not give. He writes in English or European Portuguese. ' +
    'Always call exactly the tools that fit; if none of them fits, call not_possible.';


  /* ---------- dates ---------- */

  var DAYS = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday', 'Sunday'];
  var MONTHS = ['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October', 'November', 'December'];
  function pad(n) { return (n < 10 ? '0' : '') + n; }
  function ymd(d) { return d.getFullYear() + '-' + pad(d.getMonth() + 1) + '-' + pad(d.getDate()); }
  function parse(s) { var p = s.split('-'); return new Date(+p[0], +p[1] - 1, +p[2]); }
  function addDays(s, n) { var d = parse(s); d.setDate(d.getDate() + n); return ymd(d); }
  function weekday(s) { return (parse(s).getDay() + 6) % 7; } // Monday = 0
  function clock(min) { return pad(Math.floor(min / 60) % 24) + ':' + pad(min % 60); }
  function mins(hhmm) { var p = hhmm.split(':'); return +p[0] * 60 + +p[1]; }
  function valid(y, m, d) { var x = new Date(y, m - 1, d); return x.getMonth() === m - 1 && x.getDate() === d; }

  function txt(v) { return typeof v === 'string' || (typeof v === 'number' && isFinite(v)) ? String(v) : ''; } // whatever the model sent
  // Lower case without accents, the same length as the text, so a match says where it was.
  function flat(s) {
    return txt(s).normalize('NFC').replace(/[\u00C0-\u024F]/g, function (c) { return c.normalize('NFD').charAt(0); }).toLowerCase()
      .replace(/[\u2018\u2019]/g, "'").replace(/[\u2013\u2014]/g, '-').replace(/\u00d7/g, 'x');
  }
  function blank(s, at, len) { return s.slice(0, at) + new Array(len + 1).join(' ') + s.slice(at + len); }

  var MONTH_RX = '(jan(?:uary|eiro)?|feb(?:ruary)?|fev(?:ereiro)?|mar(?:ch|co)?|apr(?:il)?|abr(?:il)?|may|maio?|june?|junho|july?|julho|aug(?:ust)?|ago(?:sto)?|sept?(?:ember)?|setembro|oct(?:ober)?|outubro|nov(?:ember|embro)?|dec(?:ember)?|dez(?:embro)?)';
  function monthOf(w) {
    var k = { jan: 1, feb: 2, fev: 2, mar: 3, apr: 4, abr: 4, may: 5, mai: 5, jun: 6, jul: 7, aug: 8, ago: 8, sep: 9, set: 9, oct: 10, out: 10, nov: 11, dec: 12, dez: 12 };
    return k[w.slice(0, 3)];
  }
  var DAY_NAMES = {
    monday: 0, mon: 0, segunda: 0, tuesday: 1, tues: 1, tue: 1, terca: 1, wednesday: 2, wed: 2, quarta: 2, thursday: 3, thurs: 3, thur: 3, thu: 3, quinta: 3,
    friday: 4, fri: 4, sexta: 4, saturday: 5, sat: 5, sabado: 5, sunday: 6, sun: 6, domingo: 6
  };
  var LEAD = '(?:(?:on|by|until|till|before|due|for|in|from|at|para|ate|em|a|o|no|na|nos|nas|ao|aos|as|dia|de|do|da|this|esta|este|the) )*';

  /* Every day named in the message: where it is and what it says. */
  function findDates(low) {
    var found = [], rest = low;
    function scan(rx, make) {
      rest = rest.replace(new RegExp(rx, 'g'), function () {
        var m = [].slice.call(arguments), at = m[m.length - 2], hit = make(m);
        if (!hit) return m[0];
        hit.at = at; hit.len = m[0].length;
        found.push(hit);
        return blank(m[0], 0, m[0].length);
      });
    }
    var D2 = '(\\d{1,2})(?:st|nd|rd|th)?';
    scan('\\b' + LEAD + '(\\d{4})-(\\d{2})-(\\d{2})\\b', function (m) { return valid(+m[1], +m[2], +m[3]) && { y: +m[1], m: +m[2], d: +m[3] }; });
    scan('\\b' + LEAD + D2 + ' (?:de |of )?' + MONTH_RX + '\\b(?:(?:,| de)? (\\d{4})\\b)?', function (m) { return valid(+m[3] || 2028, monthOf(m[2]), +m[1]) && { y: +m[3] || null, m: monthOf(m[2]), d: +m[1] }; });
    scan('\\b' + LEAD + MONTH_RX + ' (?:the )?' + D2 + '\\b(?:,? (\\d{4})\\b)?', function (m) { return valid(+m[3] || 2028, monthOf(m[1]), +m[2]) && { y: +m[3] || null, m: monthOf(m[1]), d: +m[2] }; });
    scan('\\b(' + LEAD + ')(\\d{1,2})/(\\d{1,2})(?:/(\\d{4}|\\d{2}))?\\b', function (m) {
      if (/^(ate )?$/.test(m[1]) && /^[123]$/.test(m[2]) && /^[234]$/.test(m[3])) return null; // 1/2 litre, "ate 3/4 of a pizza"
      return valid(+m[4] || 2028, +m[3], +m[2]) && { y: m[4] ? (+m[4] < 100 ? 2000 + +m[4] : +m[4]) : null, m: +m[3], d: +m[2] };
    });
    scan('\\b' + LEAD + '(?:day after tomorrow|depois de amanha)\\b', function () { return { days: 2 }; });
    scan('\\b(?:the )?(?:day before yesterday|anteontem|antes de ontem)\\b', function () { return { days: -2 }; });
    scan('\\b' + LEAD + '(?:tomorrow|tmrw?|amanha)(?: (?:morning|afternoon|evening|night|de manha|a tarde|a noite))?\\b', function () { return { days: 1 }; });
    scan('\\b(?:yesterday(?: (?:morning|afternoon|evening|night))?|last night|ontem(?: (?:de manha|a tarde|a noite))?)\\b', function () { return { days: -1 }; });
    scan('\\b(?:until |by |ate |para )?(?:today|tonight|hoje(?: (?:de manha|a tarde|a noite))?|this (?:morning|afternoon|evening)|esta (?:manha|tarde|noite)|later today|later on|mais logo|logo a (?:tarde|noite))\\b', function () { return { days: 0 }; });
    scan('\\b(?:in|daqui a|dentro de|em) (\\d{1,2}|two|three|dois|duas|tres) (?:days|dias)\\b', function (m) { return { days: count(m[1]) }; });
    scan('\\b(?:in a week|daqui a uma semana)\\b', function () { return { days: 7 }; });
    scan('\\b(?:ha )?(\\d{1,2}|two|three|dois|duas|tres) (?:days ago|dias atras)\\b|\\bha (\\d{1,2}|dois|tres) dias\\b', function (m) { return { days: -count(m[1] || m[2]) }; });
    // Weekdays. "Segunda", "quarta"... also mean second, fourth: "a segunda série" is no Monday.
    scan('\\b((?:(?:on|by|until|till|before|due|for|this|next|last|past|every|each|todas|todos|as|aos|a|o|na|no|nas|nos|ao|ate|para|de|da|do|das|dos|esta|este|proxima|proximo|cada) )*)' +
      '(monday|tuesday|wednesday|thursday|friday|saturday|sunday|tues|thurs|thur|mon|tue|wed|thu|fri|sat|sun|segunda|terca|quarta|quinta|sexta|sabado|domingo)(s?)(?:[- ]feiras?)?\\b' +
      '(?! (?:serie|vez|parte|fase|ficha|tentativa|volta|edicao))((?: (?:passad[ao]|que vem))?)', function (m) {
      if (/^(sat|sun)$/.test(m[2]) && !/(on|by|this|next|last|every|each|until) $/.test(m[1])) return null;
      var weekly = /\b(every|each|todas|todos|cada)\b/.test(m[1]) || (m[3] === 's' && !/(tue|thur)$/.test(m[2]));
      return { wd: DAY_NAMES[m[2]], weekly: weekly, mod: /\b(next|proxim[ao])\b/.test(m[1]) || /que vem/.test(m[4]) ? 'next' : /\b(last|past)\b/.test(m[1]) || /passad/.test(m[4]) ? 'last' : null };
    });
    scan('\\b(?:(?:on|by|until|due|no|ate|ate ao|ao|para o) )*dia (\\d{1,2})\\b', function (m) { return +m[1] >= 1 && +m[1] <= 31 && { d: +m[1] }; });
    scan('\\b(?:(?:on|by|until|due|before) )*(?:the )?(\\d{1,2})(?:st|nd|rd|th)\\b', function (m) { return +m[1] >= 1 && +m[1] <= 31 && { d: +m[1] }; });
    found.sort(function (a, b) { return a.at - b.at; });
    return { list: found, rest: rest };
  }

  /* The calendar date a found day stands for. past: he is logging something, so it already happened. */
  function resolve(f, today, past) {
    var d;
    if (f.days != null) return addDays(today, f.days);
    if (f.wd != null) {
      var ahead = (f.wd - weekday(today) + 7) % 7;
      if (f.mod === 'last' || (past && f.mod !== 'next')) return addDays(today, -((7 - ahead) % 7 || (f.mod === 'last' ? 7 : 0)));
      return addDays(today, ahead || (f.mod === 'next' ? 7 : 0));
    }
    var y = +today.slice(0, 4), m = +today.slice(5, 7);
    if (f.m) {
      if (f.y) return ymd(new Date(f.y, f.m - 1, f.d));
      d = ymd(new Date(y, f.m - 1, f.d));
      if (!past && d < today) d = ymd(new Date(y + 1, f.m - 1, f.d));
      if (past && d > today) d = ymd(new Date(y - 1, f.m - 1, f.d));
      return d;
    }
    // Only a day of the month: the next one, or the last one when logging.
    for (var i = 0; i < 3; i++) {
      var step = past ? -i : i, first = new Date(y, m - 1 + step, 1);
      if (!valid(first.getFullYear(), first.getMonth() + 1, f.d)) continue;
      d = ymd(new Date(first.getFullYear(), first.getMonth(), f.d));
      if (past ? d <= today : d >= today) return d;
    }
    return today;
  }

  /* ---------- times ---------- */

  var T = '(\\d{1,2})(?:[:h.](\\d{2})(?!\\d)|( ?h(?:oras?|rs?)?\\b| horas?\\b))?(?: ?(am|pm|a\\.m\\.|p\\.m\\.)(?![a-z]))?';
  var PART = '(?: (da manha|da tarde|da noite|in the morning|in the afternoon|in the evening|at night))?';
  function hour(h, m, ap, part) {
    h = +h; m = m ? +m : 0;
    var pm = /^p/.test(ap || '') || /tarde|noite|afternoon|evening|night/.test(part || '');
    if (pm && h < 12) h += 12;
    if (/^a/.test(ap || '') && h === 12) h = 0;
    return h > 24 || m > 59 || (h === 24 && m) ? null : clock((h % 24) * 60 + m);
  }

  /* Clock times in the message: { start, end, at, len, sure }. sure: written like a time, not a bare "14-16". */
  function findTimes(rest) {
    var out = [], m, rx = new RegExp('(^|[^\\w/.,-])((?:from|between|das|entre as|de|desde as) )?' + T + PART + ' ?(-|to|until|till|ate as|ate|as|e as|and) ?' + T + PART + '(?![\\w/])', 'g');
    while ((m = rx.exec(rest))) {
      var lead = m[2], sure = !!(m[4] || m[5] || m[6] || m[10] || m[11] || m[12]) || (!!lead && !/^de /.test(lead));
      var a = hour(m[3], m[4], m[6] || (m[12] && +m[3] < 12 && +m[3] <= +m[9] ? m[12] : ''), m[7]), b = hour(m[9], m[10], m[12], m[13]);
      var before = rest.slice(0, m.index + m[1].length);
      if (!a || !b || /(x|sets?|series|reps?|chapters?|capitulos?|cap|pages?|paginas?|pag|exercises?|exercicios?|questions?|perguntas?|problems?) ?$/.test(before)) { rx.lastIndex = m.index + m[1].length + 1; continue; }
      if (!sure && !(m[8] === '-' && +m[3] >= 6 && +m[9] > +m[3])) { rx.lastIndex = m.index + m[1].length + 1; continue; }
      // "from 2 to 4" is the afternoon; "9 to 11" stays the morning.
      if (!m[6] && !m[12] && !m[4] && !m[5] && !m[7] && +m[3] >= 1 && +m[3] <= 6 && +m[9] <= 11) { a = clock(mins(a) + 720); b = clock(mins(b) + 720); }
      out.push({ start: a, end: b, at: m.index + m[1].length, len: m[0].length - m[1].length, sure: sure });
      rest = blank(rest, m.index + m[1].length, m[0].length - m[1].length);
    }
    var one = new RegExp('(^|[^\\w/.,-])((?:(?:at|as|pelas|by|around|la para as|@) ?)?)' + T + PART + '(?![\\w/:]|[.,]\\d)', 'g');
    while ((m = one.exec(rest))) {
      var led = /\S/.test(m[2]), marked = !!(m[4] || m[6]), h = /h$/.test((m[5] || '').trim());
      // 2h or "3 horas" alone is how long, not when; so is anything after "for".
      var isTime = marked || (led && !/^ ?(kg|g|ml|km|min|%|x|reps?|sets?|series)/.test(rest.slice(m.index + m[0].length))) || (h && +m[3] >= 6);
      if (/(for|durante|por|x|in|em) ?$/.test(rest.slice(0, m.index + m[1].length)) && !m[6]) isTime = false;
      if (m[4] && !led && !m[6] && /\./.test(m[0]) ) isTime = false; // 7.30 on its own is a number
      var t = isTime && hour(m[3], m[4], m[6], m[7]);
      if (!t) continue;
      if (led && !m[4] && !m[5] && !m[6] && !m[7] && +m[3] >= 1 && +m[3] <= 6) t = clock(mins(t) + 720); // "at 3" is the afternoon
      out.push({ start: t, end: null, at: m.index + m[1].length, len: m[0].length - m[1].length, sure: true });
      rest = blank(rest, m.index + m[1].length, m[0].length - m[1].length);
    }
    rest = rest.replace(/\b(?:at |ao )?(noon|midday|meio-dia|meio dia|midnight|a meia-noite|meia-noite|meia noite)\b/g, function (all, w, at) {
      out.push({ start: /noon|midday|dia/.test(w) ? '12:00' : '00:00', end: null, at: at, len: all.length, sure: true });
      return blank(all, 0, all.length);
    });
    out.sort(function (a, b) { return a.at - b.at; });
    return { list: out, rest: rest };
  }

  /* ---------- numbers ---------- */

  var WORDS = map({
    a: 1, an: 1, one: 1, two: 2, couple: 2, three: 3, four: 4, five: 5, six: 6, seven: 7, eight: 8, nine: 9, ten: 10, eleven: 11, twelve: 12, dozen: 12, fifteen: 15, twenty: 20, thirty: 30, half: 0.5, quarter: 0.25,
    um: 1, uma: 1, dois: 2, duas: 2, par: 2, tres: 3, quatro: 4, cinco: 5, seis: 6, sete: 7, oito: 8, nove: 9, dez: 10, onze: 11, doze: 12, duzia: 12, quinze: 15, vinte: 20, trinta: 30, meio: 0.5, meia: 0.5
  });
  function toNum(s) { var n = parseFloat(String(s).replace(',', '.')); return isFinite(n) ? n : null; }
  function count(w) { return w == null ? null : WORDS[w] != null ? WORDS[w] : toNum(w); }
  function num(v) { return typeof v === 'number' ? (isFinite(v) ? v : null) : v == null || v === '' ? null : toNum(v); }

  function findNumbers(low) {
    var out = [];
    low.replace(/(\d+)\/(\d+)|\d+(?:[.,]\d+)?/g, function (m, a, b) { if (a) { out.push(+a / +b, +a, +b); } else out.push(toNum(m)); return m; });
    low.replace(/[a-z]+/g, function (w) { if (WORDS[w] != null) out.push(WORDS[w]); return w; });
    if (/\b(and a half|e meio|e meia)\b/.test(low)) out.slice().forEach(function (n) { out.push(n + 0.5); });
    return out;
  }
  var N = '(\\d+(?:[.,]\\d+)?|half an?|half|one|an?|two|three|four|five|six|um|uma|dois|duas|tres|quatro|cinco|seis|meio|meia)';
  function amount(w) { return /^half/.test(w) ? 0.5 : count(w); }

  // Millilitres of water: "1.5l", "meio litro", "2 glasses", "um copo".
  function readWater(low, glass) {
    var total = 0, hit = false;
    function add(rx, each) {
      low = low.replace(new RegExp(rx, 'g'), function (all, n, half) { total += amount(n) * each + (typeof half === 'string' ? each / 2 : 0); hit = true; return ' '; });
    }
    add('\\b' + N + ' ?(?:l|lt|litros?|litres?|liters?)\\b( e meio| and a half)?', 1000);
    add('\\b' + N + ' ?ml\\b', 1);
    add('\\b' + N + ' ?cl\\b', 10);
    add('\\b' + N + ' (?:big |large |small |more |mais )?(?:glass|glasses|copos?|cups?)\\b', glass);
    add('\\b' + N + ' (?:big |large |small |more )?(?:bottles?|garrafas?|garrafinhas?)\\b', 500);
    return hit ? Math.round(total) : null;
  }
  function readKm(low) {
    var m = low.match(/(\d+(?:[.,]\d+)?) ?(?:k|kms?|quilometros?|kilomet(?:er|re)s?)\b/);
    if (m) return toNum(m[1]);
    m = low.match(/(\d+(?:[.,]\d+)?) ?(?:miles?|mi|milhas?)\b/);
    if (m) return Math.round(toNum(m[1]) * 160.934) / 100;
    m = low.match(/(\d{3,5}) ?(?:m|metros?|met(?:er|re)s)\b/);
    if (m) return +m[1] / 1000;
    return /\bhalf marathon|meia maratona\b/.test(low) ? 21.1 : null;
  }
  function readMinutes(low) {
    var m = low.match(/\b(\d{1,2}|an?|one|uma|two|duas) ?(?:h|hours?|horas?|hrs?)\b(?: ?(?:e|and)? ?(\d{1,2}|a half|meia)\b ?(?:m|min|mins|minutes|minutos)?)?/) || low.match(/\b(\d{1,2})h(\d{2})\b/);
    if (m) return count(m[1]) * 60 + (m[2] ? (/half|meia/.test(m[2]) ? 30 : +m[2]) : 0);
    if (/\b(hora e meia|hour and a half)\b/.test(low)) return 90;
    if (/\b(half an hour|half hour|meia hora)\b/.test(low)) return 30;
    m = low.match(/(\d{1,3}):(\d{2})\b/);
    if (m) return Math.round((+m[1] + +m[2] / 60) * 10) / 10;
    m = low.match(/(\d+(?:[.,]\d+)?) ?(?:m|min|mins|minutes?|minutos?)\b/);
    return m ? toNum(m[1]) : null;
  }

  /* ---------- the message, read once ---------- */

  var MEALS = [
    ['breakfast', /\b(breakfast|pequeno[- ]almoco|cafe da manha|brekkie)\b/g],
    ['lunch', /\b(lunch|almoco|almocei|almocar|almocamos)\b/g],
    ['snack', /\b(snack|snacks|lanche|lanchei|lanchar|ceia)\b/g],
    ['dinner', /\b(dinner|supper|jantar|jantei|jantamos)\b/g]
  ];
  function read(text) {
    var low = flat(text), rest = low, meals = [];
    MEALS.forEach(function (m) {
      rest = rest.replace(m[1], function (w) { if (meals.indexOf(m[0]) === -1) meals.push(m[0]); return blank(w, 0, w.length); });
    });
    var days = findDates(low), times = findTimes(days.rest);
    return {
      text: String(text).normalize('NFC'), low: low, meals: meals, dates: days.list, times: times.list,
      bare: times.rest, plain: times.rest.replace(/[^]/g, function (c, i) { return rest[i] === ' ' ? ' ' : c; }), // without days and times; and without meals
      weekly: /\b(weekly|every week|todas as semanas|semanal|semanalmente)\b/.test(low) || days.list.some(function (d) { return d.weekly; }),
      numbers: findNumbers(low),
      deleting: /\b(delete|remove|erase|clear|undo|cancel|apaga|apagar|apague|elimina|eliminar|remover|limpa|limpar|cancela|cancelar|desmarca|desmarcar|tira|retira)\b/.test(low),
      negative: /\b(not|never|didn't|didnt|haven't|havent|don't|dont|won't|wont|can't|cant|skipped|nao|nunca|nem)\b/.test(low)
    };
  }
  function wrote(r, n) { return r.numbers.some(function (x) { return Math.abs(x - n) < 0.0011; }); }

  /*
   * Which day an action is on. His own words win over the model's answer; with several days in one
   * message, the model says which of them. alone: this is the only kind of action in the message.
   */
  function dayOf(given, r, env, past, alone) {
    var said = r.dates.map(function (d) { return resolve(d, env.today, past); });
    var g = given == null || given === '' ? null : findDates(flat(given)).list[0];
    var other = g && g.days !== 0; // the model saw a day here, even if it got it wrong
    if (!said.length) return past && env.before ? env.before.day : null; // "e um café", after yesterday's dinner
    if (said.length === 1) return alone || other ? said[0] : null;
    var model = g && resolve(g, env.today, past);
    return model && said.indexOf(model) !== -1 ? model : other ? said[0] : null;
  }

  /* ---------- titles ---------- */

  // The words said to the app, not about the thing: "remind me to", "add a task:", "marca".
  var POLITE = '^(?:(?:please|por favor|hey|ola|oi|and|e|also|ok|then|depois),? )*(?:(?:can|could) you |podes )?';
  var MUST = "(?:(?:i|we) (?:have|need|must|gotta|got|want|should)(?: to)? (?:(?:a|an) (?!lot))?|i've got (?:to |an? )?|i'?m going to |i am going to |need to |have to |gotta |" +
    'tenho (?:de |que |um |uma )?|preciso de |devo |vou (?:ter (?:um |uma )?)?|remind me (?:to |of |about |that )?|lembra-?me (?:de |que tenho de |do |da )?)';
  var ADD = 'add|adiciona|mete|poe|regista|anota|apontar?', MAKE = ADD + '|create|new|put|make|schedule|book|set up|cria|marca|agenda|nova|novo';
  var ITEM = '(?:task|to ?do|event|reminder|tarefa|evento|lembrete)s?\\b(?: (?:to|for|called|para|de))? ?:? ?';
  function verbs(list) { return '(?:' + list + ')(?: me)?:? (?:(?:a|an|the|my|um|uma|o|os|as|meu|minha|new|nova|novo|this) )*'; }
  // "Make a cake" is a task as it stands; "make an event" and "marca reunião às 10h" are not.
  var COMMAND = {}; // by what it is a title for
  [['task', ADD], ['event', MAKE]].forEach(function (k) {
    COMMAND[k[0]] = new RegExp(POLITE + '(?:' + MUST + '*(?:' + verbs(MAKE) + ')?' + ITEM + MUST + '*|' + MUST + '+|' + verbs(k[1]) + ')');
  });
  var EDGE = /^[\s,.;:!?-]+|[\s,.;:!?-]+$/g;
  var LOOSE_END = /(?:\s|^)(?:on|at|by|until|till|from|for|in|to|and|the|em|no|na|ate|para|as|a|o|das|dos|de|da|do|e|ao|every|each|todas|todos)$/i;

  /* What is left of his words once the days, times and "remind me to" are out. */
  function titleFrom(r, kind) {
    var t = r.text, low = r.low;
    r.dates.concat(r.times).sort(function (a, b) { return b.at - a.at; }).forEach(function (s) {
      t = t.slice(0, s.at) + ' ' + t.slice(s.at + s.len); low = low.slice(0, s.at) + ' ' + low.slice(s.at + s.len);
    });
    // Collapse both the same way, so positions still match.
    var a = '', b = '', space = true;
    for (var i = 0; i < t.length; i++) {
      var sp = /\s/.test(t[i]);
      if (sp && space) continue;
      a += sp ? ' ' : t[i]; b += sp ? ' ' : low[i]; space = sp;
    }
    var m = b.match(COMMAND[kind]);
    if (m && m[0].length < b.trim().length) a = a.slice(m[0].length);
    return tidyTitle(a);
  }
  function tidyTitle(t) {
    t = String(t || '').replace(/\b(weekly|every week|todas as semanas|semanalmente)\b/i, ' ').replace(/\s+/g, ' ').replace(EDGE, '')
      .replace(/ (?:(?:to|on) (?:the|my) (?:to-?do |task |shopping )?list|(?:à|na|para a) (?:minha )?lista(?: de (?:tarefas|compras))?)$/i, '');
    var before;
    do { before = t; t = t.replace(LOOSE_END, '').replace(EDGE, ''); } while (t !== before);
    return t ? t.charAt(0).toUpperCase() + t.slice(1) : '';
  }
  var SMALL = /^(the|and|for|with|from|que|com|para|dos|das|uma|por|meu|minha|meus|minhas|you|your|his|her|new|task|event)$/;
  function wordsOf(s) { return flat(s).split(/[^a-z0-9]+/).filter(function (w) { return w.length > 2 && !SMALL.test(w); }); }
  function same(a, b) { var n = Math.min(4, a.length, b.length); return n >= 3 && a.slice(0, n) === b.slice(0, n); }
  // How much of a title comes from his own words, 0 to 1. The model may tidy a title, not swap it.
  function overlap(title, text) {
    var w = wordsOf(title), t = wordsOf(text);
    if (!w.length) return 0;
    return w.filter(function (x) { return t.some(function (y) { return same(x, y); }); }).length / w.length;
  }
  function pickTitle(given, r, kind, alone) {
    var t = txt(given).trim(), low = flat(t), m = low.match(COMMAND[kind]);
    if (m && m[0].length < low.length) t = t.slice(m[0].length);
    // Days and times belong in their own fields.
    var d = findDates(flat(t)), h = findTimes(d.rest);
    d.list.concat(h.list).sort(function (a, b) { return b.at - a.at; }).forEach(function (s) { t = t.slice(0, s.at) + ' ' + t.slice(s.at + s.len); });
    t = tidyTitle(t);
    var own = alone ? titleFrom(r, kind) : '';
    if (t && overlap(t, r.text) >= 0.5) return t;
    return own || t;
  }

  /* ---------- actions from the model, checked ---------- */

  var KIND = map({ log_food: 'food', log_sets: 'sets', log_cardio: 'cardio', log_water: 'water', log_weight: 'weight', add_task: 'task', complete_task: 'done', add_event: 'event' });
  var SLOT_NAMES = map({ breakfast: 'Breakfast', lunch: 'Lunch', snack: 'Snack', dinner: 'Dinner' });

  function slotOf(given, r, env, date, alone) {
    if (r.meals.length === 1) return r.meals[0];
    if (r.meals.length > 1) return r.meals.indexOf(given) !== -1 ? given : r.meals[0];
    if (env.before && env.before.slot && env.before.day === date) return env.before.slot;
    if (date !== env.today) return /\b(last night|ontem a noite)\b/.test(r.low) ? 'dinner' : SLOT_NAMES[given] ? given : 'snack';
    // He did not say which meal: keep the model's guess unless the clock rules it out.
    var h = /\b(this morning|esta manha|hoje de manha)\b/.test(r.low) ? 9 * 60 : env.now;
    var fits = h < 11 * 60 ? ['breakfast', 'snack'] : h < 15 * 60 + 30 ? ['lunch', 'snack'] : h < 18 * 60 + 30 ? ['snack'] : ['dinner', 'snack'];
    return fits.indexOf(given) !== -1 ? given : fits[0];
  }

  /* What he wrote around a food, up to the items next to it: { before: "2 fatias de ", all: "2 fatias de pao" }. */
  var NEXT_ITEM = /,(?!\d)|\+|;|:|\bwith\b|\bcom\b|\band\b(?! a half)|\be\b(?! mei)|\bhad\b|\bcomi\b/;
  function around(name, r) {
    var key = wordsOf(name)[0], at = key ? r.low.indexOf(key.length > 4 ? key.slice(0, key.length - 1) : key) : -1;
    if (at < 0) return { before: '', all: '' };
    // In "a spoon of honey in my yogurt" the spoon is not the yogurt's.
    var before = r.low.slice(Math.max(0, at - 40), at).split(NEXT_ITEM).pop().split(/\b(?:in|on|into|over|no|na|nos|nas)\b/).pop();
    return { before: before, all: before + r.low.slice(at).split(NEXT_ITEM)[0] };
  }

  function foodEntries(a, r, env, out, alone) {
    var date = dayOf(a.day, r, env, true, alone) || env.today;
    var slot = slotOf(a.meal, r, env, date, alone);
    var items = Array.isArray(a.items) ? a.items : a.items && typeof a.items === 'object' ? [a.items] : a.food ? [a] : [];
    items = items.map(function (it) {
      var name = txt((it && (it.food || it.name)) || it).trim().replace(/^(?:comi|bebi|almocei|jantei|lanchei|i had|i ate|ate|had) (?=\S)/i, '');
      return { name: name, quantity: num(it && it.quantity), unit: it && it.unit, words: around(name, r) };
    }).filter(function (it) { return it.name; });
    function says(it, n) { return findNumbers(it.words.all).indexOf(n) !== -1; }
    items.forEach(function (it) {
      var name = it.name, n = it.quantity, unit = /^(g|ml)$/.test(it.unit) ? it.unit : 'piece';
      // "150 g of pasta and broccoli" is not 150 g of broccoli.
      if (n !== 1 && it.words.all && !says(it, n) && items.some(function (o) { return says(o, n); })) n = null;
      if (/^(water|agua|glass of water|copo de agua)s?$/.test(flat(name))) {
        waterEntry({ ml: unit === 'piece' ? (n || 1) * env.glass : n, day: a.day }, r, env, out, alone);
        return;
      }
      var sure = true;
      if (n == null || n <= 0) { n = 1; unit = 'piece'; }
      if (unit !== 'piece') {
        var from = r.low.match(new RegExp('(^|[^\\d.,])' + String(n).replace('.', '[.,]') + ' ?(kg|cl|l|litros?|litres?|liters?)\\b'));
        if (from) n = n * (from[2] === 'cl' ? 10 : 1000);                       // 0.5 kg, 33 cl
        else if (!wrote(r, n)) sure = wrote(r, n / 1000) || wrote(r, n / 10) && /\bcl\b/.test(r.low);
        // "2 eggs" sometimes comes back as 2 g.
        if (n < 10 && !new RegExp(String(n).replace('.', '[.,]') + ' ?(g|gr|grams?|gramas?|ml)\\b').test(r.low)) unit = 'piece';
      }
      if (unit === 'piece') sure = n === 1 || wrote(r, n);
      var hits = env.findFood(name, unit);
      // It sometimes misspells what he wrote right: "Leiteo" for "leitão".
      if (!hits.some(function (h) { return h.food; })) {
        var his = name.split(/\s+/).map(function (w) { return inHisWords(w, r.text); }).join(' '), better = his !== name && env.findFood(his, unit);
        if (better) { name = his; hits = better; }
      }
      hits.forEach(function (hit, i) {
        var c = i ? 1 : n, u = i ? 'piece' : unit; // "toast with butter": the amount is the toast's
        var e = { type: 'food', data: { date: date, slot: slot, count: c, unit: u } };
        function fill(food, own) {
          var g = u === 'piece' ? env.gramsFor(food, c, i ? '' : it.words.before, own) : c;
          return { food: food.id, name: food.name, grams: g, kcal: Math.round((food.kcal || 0) * g / 100) };
        }
        if (hit.food) {
          Object.assign(e.data, fill(hit.food, hit.grams));
          if (!overlap(name, r.text)) e.hold = MEANT;
          else if (!sure || e.data.grams > 3000) e.hold = 'I’m not sure about the amount.';
        } else {
          e.data.name = hit.text.charAt(0).toUpperCase() + hit.text.slice(1);
          e.hold = '“' + e.data.name + '” is not in your food list.' + (hit.options.length ? ' Is it one of these?' : '');
          e.options = hit.options.map(function (f) { return fill(f, null); });
          e.missing = 'food';
        }
        out.entries.push(e);
      });
    });
    if (!items.length) out.ask = out.ask || questionFor(r);
  }

  function inHisWords(w, text) {
    var f = flat(w), said = text.split(/[^A-Za-zÀ-ÿ0-9-]+/).filter(Boolean);
    if (f.length < 4 || said.some(function (s) { return flat(s) === f; })) return w;
    return said.filter(function (s) {
      var a = flat(s), i = 0, j = 0;
      if (a.length < 4 || Math.abs(a.length - f.length) > 1) return false;
      while (i < a.length && a[i] === f[i]) i++;
      while (j < a.length - i && j < f.length - i && a[a.length - 1 - j] === f[f.length - 1 - j]) j++;
      return i >= 3 && Math.max(a.length, f.length) - i - j <= 2;
    })[0] || w;
  }

  // The model may word a thing its own way ("run" for "ran"), but it has to be in the message.
  var MEANT = 'Is this what you meant?';
  function mentions(name, ex, r, env) {
    return overlap(name, r.text) > 0 || r.low.split(/[^a-z0-9]+/).some(function (w) { var x = w.length > 2 && env.findExercise(w); return x && x.known && x.name === ex.name; });
  }

  function setsEntry(a, r, env, out, alone, sole) {
    var ex = env.findExercise(txt(a.exercise));
    if (!ex) { out.ask = out.ask || 'Which exercise was it?'; return; }
    if (ex.cardio && !num(a.weight_kg) && (!num(a.reps) || readMinutes(r.low) || readKm(r.low))) return cardioEntry({ activity: a.exercise, day: a.day }, r, env, out, alone, sole);
    if (!r.numbers.length) { if (!r.negative) out.ask = out.ask || 'How many sets and reps, and with what weight?'; return; }
    var sets = Math.round(num(a.sets) || 1), reps = Math.round(num(a.reps) || 0), kg = num(a.weight_kg);
    var e = { type: 'sets', data: { date: dayOf(a.day, r, env, true, alone) || env.today, exercise: ex.name, sets: sets, reps: reps, weight: kg || 0 } };
    var pounds = /\d ?(lbs?|pounds?|libras?)\b/.test(r.low) && !/\d ?(kgs?|quilos?|kilos?)\b/.test(r.low);
    if (kg && pounds !== (env.unit === 'lb')) e.data.weight = Math.round((pounds ? kg / 2.20462 : kg * 2.20462) * 2) / 2;
    if (!mentions(a.exercise, ex, r, env)) e.hold = MEANT;
    else if (!reps) { e.hold = 'How many reps in each set?'; e.need = { field: 'reps', unit: 'reps' }; }
    else if (kg == null && !ex.bodyweight && !/\b(bodyweight|body weight|peso corporal|sem peso|peso do corpo)\b/.test(r.low)) { e.hold = 'What weight?'; e.need = { field: 'weight', unit: env.unit }; }
    else if ((sets > 1 && !wrote(r, sets)) || !wrote(r, reps) || (kg && !wrote(r, kg)) || sets > 20 || reps > 200) e.hold = 'Check these numbers before I add them.';
    out.entries.push(e);
  }

  function cardioEntry(a, r, env, out, alone, sole) {
    var ex = env.findExercise(txt(a.activity)) || { name: 'Running', known: true };
    // "walk with the dog": one of the words says it.
    if (!ex.known) flat(a.activity).split(/[^a-z]+/).forEach(function (w) { var x = env.findExercise(w); if (!ex.known && x && x.known && x.cardio) ex = x; });
    var km = num(a.km), min = num(a.minutes);
    if (sole) { km = readKm(r.low) || km; min = readMinutes(r.low) || min; }
    var e = { type: 'cardio', data: { date: dayOf(a.day, r, env, true, alone) || env.today, exercise: ex.name, km: km || null, min: min || null } };
    if (!mentions(a.activity, ex, r, env)) e.hold = MEANT;
    else if (!km && !min) { e.hold = 'How long was it?'; e.need = { field: 'min', unit: 'min' }; }
    else if ((km && km !== readKm(r.low) && !wrote(r, km)) || (min && min !== readMinutes(r.low) && !wrote(r, min) && !wrote(r, min / 60)) || km > 400 || min > 1440) e.hold = 'Check these numbers before I add them.';
    out.entries.push(e);
  }

  function waterEntry(a, r, env, out, alone) {
    var said = readWater(r.low, env.glass), ml = said || num(a.ml);
    if (!ml) { out.ask = out.ask || 'How much water?'; return; }
    var e = { type: 'water', data: { date: dayOf(a.day, r, env, true, alone) || env.today, ml: Math.round(ml) } };
    if (!ABOUT.water.test(r.low)) e.hold = 'Was this water?';
    else if ((!said && !wrote(r, ml) && !wrote(r, ml / 1000)) || ml > 5000 || ml < 20) e.hold = 'Check the amount before I add it.';
    out.entries.push(e);
  }

  function weightEntry(a, r, env, out, alone) {
    var kg = num(a.kg);
    if (!kg) { out.ask = out.ask || 'What did the scale say?'; return; }
    var e = { type: 'weight', data: { date: dayOf(a.day, r, env, true, alone) || env.today, kg: Math.round(kg * 10) / 10 } };
    if (!wrote(r, kg) || kg < 30 || kg > 250) e.hold = 'Check the number before I add it.';
    else if (env.weight && Math.abs(kg - env.weight) > env.weight * 0.08) e.hold = 'Your last weight was ' + env.weight + ' kg. Is this right?';
    out.entries.push(e);
  }

  function taskEntry(a, r, env, out, alone) {
    var time = r.times.filter(function (t) { return t.sure || r.dates.length; })[0];
    // A task with a clock time is an event, as in Quick add.
    if (alone === 'only' && time) return eventEntry({ title: a.title, day: a.due }, r, env, out, alone);
    var title = pickTitle(a.title, r, 'task', alone === 'only');
    if (!title) { out.ask = out.ask || 'What do you have to do?'; return; }
    var e = { type: 'task', data: { title: title, due: dayOf(a.due, r, env, false, alone) } };
    if (env.tasks.some(function (t) { return flat(t.title) === flat(title); })) e.hold = 'This is already on your list.';
    else if (!overlap(title, r.text)) e.hold = MEANT;
    else if (r.deleting && /^(delete|remove|erase|clear|cancel|undo|apaga|elimina|limpa|cancela|desmarca|tira)/.test(flat(title)) && !/\b(remind|task|need to|have to|lembra|tarefa|tenho de|preciso)\b/.test(r.low)) e.hold = 'I can’t cancel or delete things. Add it as a task instead?';
    out.entries.push(e);
  }

  function doneEntry(a, r, env, out) {
    var given = txt(a.title), best = null, top = 0;
    env.tasks.forEach(function (t) {
      var score = flat(t.title) === flat(given) ? 2 : Math.max(overlap(given, t.title) * overlap(t.title, given), 0);
      score += overlap(t.title, r.text) * 0.5;
      if (score > top) { top = score; best = t; }
    });
    if (!best || top < 0.5) { out.say = out.say || 'I couldn’t find “' + (tidyTitle(given) || 'that') + '” on your task list.'; return; }
    if (out.entries.some(function (e) { return e.type === 'done' && e.data.id === best.id; })) return;
    out.entries.push({ type: 'done', data: { id: best.id, title: best.title } });
  }

  /*
   * "Bought the running shoes" when "Buy running shoes" is on the list. The model never sees the
   * list, so it can't know that this finishes a task.
   */
  var FINISHED = /\b(already|done|finished|bought|sent|paid|made|did|got|took|wrote|read|[a-z]+[^\We]ed|ja|feito|feita|[a-z]{2,}ei|fiz|fui|vi|li|dei|pus|trouxe|escrevi|respondi|imprimi|resolvi|recebi|corrigi|consegui|vendi|pedi|devolvi)\b/;
  var STILL_TO_DO = /\b(need to|have to|must|should|remind|going to|will|want to|tenho de|tenho que|preciso|devo|lembra|vou|quero|falta|faltam)\b/;
  function finished(r, env) {
    if (!FINISHED.test(r.low) || STILL_TO_DO.test(r.low) || r.negative || /\?/.test(r.low)) return null;
    var best = null, top = 0;
    env.tasks.forEach(function (t) {
      var score = overlap(t.title, r.text);
      if (score > top) { top = score; best = t; }
    });
    if (top < 0.5) return null;
    var e = { type: 'done', data: { id: best.id, title: best.title } };
    if (top < 0.6) e.hold = 'Did you finish this?';
    return e;
  }

  function eventEntry(a, r, env, out, alone) {
    var title = pickTitle(a.title, r, 'event', alone === 'only');
    if (!title) { out.ask = out.ask || 'What is the event?'; return; }
    var given = findTimes(' ' + flat(a.start || '').replace(/^(\d{1,2}):(\d{2}).*$/, '$1:$2')).list[0];
    var start = given ? given.start : null, t = null;
    if (r.times.length === 1) t = r.times[0];
    else if (r.times.length > 1) t = r.times.filter(function (x) { return start && mins(x.start) % 720 === mins(start) % 720; })[0] || r.times[0];
    var end = null;
    if (t) {
      // "at 7" can be morning or evening: there the model's reading counts, and dinner is never in the morning.
      var open = !/\d(:|h|\.)|am|pm|manha|tarde|noite/.test(r.low.slice(t.at, t.at + t.len));
      start = open && start && mins(start) % 720 === mins(t.start) % 720 ? start : t.start;
      if (open && mins(start) < 720 && r.meals.indexOf('dinner') !== -1) start = clock(mins(start) + 720);
      end = t.end;
    } else start = null;
    var said = r.dates.filter(function (d) { return d.wd != null; })[0];
    var weekly = r.weekly, date = dayOf(a.day, r, env, false, alone);
    if (!date) date = env.today;
    // "Wednesday at 15:00", said on a Wednesday evening, is next week.
    if (date === env.today && said && start && mins(start) <= env.now) date = addDays(date, 7);
    if (start && (!end || mins(end) <= mins(start))) end = clock(Math.min(mins(start) + 60, 1439));
    var days = [date];
    // "todas as segundas e quartas" is one event on each of those days.
    if (weekly && alone === 'only') r.dates.forEach(function (d) { var x = resolve(d, env.today, false); if (d.wd != null && days.indexOf(x) === -1) days.push(x); });
    days.sort().forEach(function (x) {
      var e = { type: 'event', data: { title: title, date: x, start: start, end: start ? end : null, weekly: weekly } };
      if (!overlap(title, r.text)) e.hold = MEANT;
      // "9 to 11" sometimes comes back as two events, one at 9 and one at 11.
      if (!out.entries.some(function (o) { return JSON.stringify(o) === JSON.stringify(e); })) out.entries.push(e);
    });
  }

  /*
   * A small model sometimes takes the first thing he lists and forgets the rest. This goes through
   * the parts of the message that no entry is about, and adds what can be read without the model:
   * foods and exercises from the app's lists, tasks and events. What can't is named, so he can say it again.
   */
  // Between two parts. "With 100" and "com 80 kg" belong to what comes before; "with 300ml of milk" does not.
  var BREAK = /,(?!\d)|;|:(?!\d)|\+|\.(?=\s)|\n|\b(?:with|com)\b(?! ?\d+(?:[.,]\d+)?(?![\d.,]| ?(?:g|gr|ml|cl|[a-z]{4,})\b))|\b(?:and|then|also|plus)\b(?! a half)|\be\b(?! mei)|\b(?:depois|tambem|had|having|ate|drank|was|comi|bebi|almocei|jantei|lanchei|foi)\b/;
  var MEASURE = /^(\d.*|kgs?|quilos?|kilos?|gr|grams?|gramas?|lit(?:ro|er|re)s?|mins?|minut.*|hours?|horas?|reps?|repeticoes|sets?|series?|copos?|glass(?:es)?|times|vezes|each|cada)$/;
  var ATE = /\b(had|having|ate|eat|drank|comi|bebi|almocei|jantei|lanchei)\b/;
  function addLeftOut(calls, r, env, out) {
    var parts = r.low.split(new RegExp('(' + BREAK.source + ')')), at = 0, named = [], unread = [];
    if (parts.length < 2) return;
    (function gather(v) {
      if (typeof v === 'string') named = named.concat(wordsOf(v));
      else if (v && typeof v === 'object') Object.keys(v).forEach(function (k) { gather(v[k]); });
    })([calls.filter(function (c) { return !/_task$/.test(c.name); }).map(function (c) { return c.arguments; }), out.entries.map(function (e) { return [e.data.name, e.data.title]; })]);
    function has(type) { return out.entries.some(function (e) { return e.type === type; }); }
    function exercise(w) { var x = w && env.findExercise(w); return x && x.known ? x.name : null; }
    function did(name) { return name && out.entries.some(function (e) { return e.data.exercise === name; }); }
    function food(name) { return name && env.findFood(name, 'piece')[0].food ? name : ''; }
    var meal = calls.filter(function (c) { return c.name === 'log_food'; })[0], ate = has('food') || r.meals.length || ATE.test(r.low);
    parts.forEach(function (low, i) {
      var from = at;
      at += low.length;
      if (i % 2) return; // the comma or the "and" itself
      var bare = r.plain.slice(from, at), words = wordsOf(bare).filter(function (w) { return !MEASURE.test(w); }); // days, times and meals aside
      var ex = exercise(words.join(' '));
      if (!words.length || (ex ? did(ex) : words.some(function (w) { return did(exercise(w)) || named.some(function (n) { return same(w, n); }); }))) return;
      if (has('water') && ABOUT.water.test(bare) || has('weight') && ABOUT.weight.test(bare)) return;
      var text = r.text.slice(from, at).trim(), own = read(text), n = findNumbers(bare)[0], was = out.entries.length, tick;
      var thing = tidyTitle(bare.trim().replace(/^\d+(?:[.,]\d+)? ?(?:(?:g|gr|grams?|gramas?|ml) )?/, '').replace(/^(?:um|uma|uns|umas|an?|some|o|os|as?|de|of) /, ''));
      var sets = bare.match(/(\d+) ?(?:x|sets? (?:of )?|series (?:de )?) ?(\d+)(?:\D*?(\d+(?:[.,]\d+)?))?/);
      var ml = ABOUT.water.test(bare) && readWater(bare, env.glass);
      // "2 slices of pizza" is about the pizza.
      thing = !ml && ate && (food(thing) || food(thing.replace(/^\S+ (?:of|de) /, '')));
      if (ml) waterEntry({ ml: ml, day: calls[0].arguments && calls[0].arguments.day }, r, env, out);
      else if (thing) {
        foodEntries(Object.assign({}, meal && meal.arguments, { items: [{ food: thing, quantity: n || 1, unit: /\d ?(?:g|gr|grams?|gramas?|ml)\b/.test(bare) ? 'g' : 'piece' }] }), r, env, out);
        // "A flat white with oat milk" is one drink.
        if (/^(with|com)$/.test(parts[i - 1]) && !/\d/.test(bare)) out.entries.slice(was).forEach(function (e) { e.hold = e.hold || 'Did you have this too?'; });
      } else if (ex && sets) {
        // "Costas: puxada 4x12" sometimes comes back as "puxada de costas".
        if (out.entries.some(function (e) { return e.data.sets === +sets[1] && e.data.reps === +sets[2] && overlap(e.data.exercise, text); })) return;
        setsEntry({ exercise: ex, sets: sets[1], reps: sets[2], weight_kg: sets[3] && sets[3].replace(',', '.') }, r, env, out);
      } else if ((tick = finished(own, env))) {
        if (!out.entries.some(function (e) { return e.data.id === tick.data.id; })) out.entries.push(tick);
        return;
      } else if (own.low.replace(COMMAND.task, '').trim()) withoutModel(own, env, out);
      if (out.entries.length === was && (/\d/.test(bare) || r.times.some(function (t) { return t.at >= from && t.at < at; }))) unread.push(text);
    });
    if (unread.length) out.say = 'I didn’t get “' + unread.join(', ') + '”, so that isn’t added. Try it on its own.';
  }

  var TOO_SOON = 'That day is still to come. Add it anyway?';
  function tooSoon(e, env) { return e.type !== 'task' && e.type !== 'event' && e.data.date > env.today; }

  /*
   * Checks the model's actions against the message. Returns
   *   entries: things to save, each { type, data } plus hold (why it needs a tap), options, need
   *   show:    a look-up { what, date } to answer from the app's own data
   *   ask:     a question back to him;  say: a plain answer;  nothing: true when nothing fits
   * said is what the model wrote instead of an action. It is never shown: every word in the chat
   * is the app's own, so a small model can't make things up there.
   */
  function plan(calls, text, env, said) {
    var r = read(text), question = /\?/.test(r.low) || ASKING.test(r.low);
    calls = (calls || []).filter(function (c) { return c && c.name; });
    var out = decide(calls, r, env, said, question);
    if (out.entries.length && !question && !r.deleting && !r.negative) addLeftOut(calls, r, env, out);
    out.entries.forEach(function (e) {
      if (e.hold) return;
      if (tooSoon(e, env)) e.hold = TOO_SOON;
      else if (r.negative && e.type !== 'task' && e.type !== 'event') e.hold = 'It sounds like you didn’t. Add it anyway?';
    });
    return out;
  }
  function decide(calls, r, env, said, question) {
    var out = { entries: [], show: null, ask: '', say: '', nothing: false }, tick;
    var acts = calls.filter(function (c) { return KIND[c.name]; });
    if (acts.every(function (c) { return c.name === 'add_task' || c.name === 'complete_task'; }) && acts.length < 2) {
      tick = finished(r, env);
      if (tick) { out.entries.push(tick); return out; }
    }
    acts.forEach(function (c) {
      var a = c.arguments && typeof c.arguments === 'object' ? c.arguments : {};
      var alike = acts.filter(function (x) { return x.name === c.name; }).length;
      var alone = acts.length === 1 ? 'only' : alike === acts.length ? 'kind' : '';
      ({ log_food: foodEntries, log_sets: setsEntry, log_cardio: cardioEntry, log_water: waterEntry, log_weight: weightEntry,
        add_task: taskEntry, complete_task: doneEntry, add_event: eventEntry })[c.name](a, r, env, out, alone, alike === 1);
    });
    // "Paguei as propinas" is no food either.
    if (out.entries.length && out.entries.every(function (e) { return e.missing; }) && (tick = finished(r, env))) out.entries = [tick];
    var logs = out.entries.filter(function (e) { return e.type !== 'task' && e.type !== 'event'; });
    if (r.deleting && logs.length && !/\b(done|finished|did|fiz|acabei|terminei|comi|ate|had|bebi|drank)\b/.test(r.low)) {
      out.entries = out.entries.filter(function (e) { return logs.indexOf(e) === -1; });
      if (!out.entries.length) out.say = CANT_DELETE;
    }
    if (out.entries.length) { out.ask = ''; return out; }
    if (r.negative && acts.length) { out.ask = ''; out.say = 'Then there is nothing to add.'; return out; } // "não bebi água hoje"
    if (/^(many )?(thanks|thank you|thx|obrigad[oa])\b.{0,20}$/.test(r.low)) { out.say = 'You’re welcome.'; return out; }
    calls.forEach(function (c) {
      if (c.name === 'ask_detail') out.ask = out.ask || questionFor(r);
      if (c.name !== 'look_up' || out.show || out.ask || out.say) return;
      if (r.deleting && !question) return;
      if (RECORD.test(r.low) && !question) out.ask = questionFor(r); // "regista o meu treino"
      else out.show = lookUpFor(c.arguments || {}, r, env);
    });
    if (!calls.length && /\?/.test(said || '') && RECORD.test(r.low)) out.ask = questionFor(r);
    // "Quantas proteínas comi hoje?": a question about his own data that the model turned down.
    if (!out.show && !out.ask && !out.say && !r.deleting && OWN.test(r.low) && ASKING.test(r.low) && !/\b(should|devo|devia)\b/.test(r.low) &&
      Object.keys(ABOUT).some(function (k) { return ABOUT[k].test(r.bare); })) out.show = lookUpFor({}, r, env);
    if (out.show || out.ask || out.say) return out;
    if (r.deleting) out.say = CANT_DELETE;
    else {
      if (!question) withoutModel(r, env, out);
      out.nothing = !out.entries.length;
    }
    return out;
  }

  /* ---------- messages that go on from the ones before ---------- */

  /*
   * The model reads every message on its own, so what one means after the last ones is worked out
   * here. past: the latest answers, newest first, each { text: what he wrote, entries, looked: the
   * look-up, age: minutes ago }. Returns null when the message stands on its own, or
   *   undo:   entries to take back;  add: what takes their place, or once more ("o mesmo ao jantar")
   *   show:   the same look-up for another day ("e amanhã?")
   *   move:   what is on the pages already goes to another day, see moveOf()
   *   say:    a plain answer
   *   before: { text, day, slot }, for the model and plan(): "e também um café"
   */
  var LONG = 12 * 60, SHORT = 30; // minutes in which he can correct, and simply go on
  var GO_ON = /^(?:(?:ah|oh|ok|sim|yes|yeah),? )?(?:and|e|also|plus|mais|tambem|then|depois)\b|\b(?:tambem|also|too|as well)\b/;
  var FIX = /^(?:no|nao|nope|actually|afinal|na verdade|sorry|desculpa|oops|ups|wait|espera|i mean|i meant|quer dizer|quis dizer|queria dizer|errei|enganei-me|my mistake|correction|correcao)\b[,.:!]? ?/;
  var CHANGE = /^(?:it was|it's|it is|that was|they were|there were|make (?:it|that)|change (?:it|that|the)?|set it|move it|era|eram|foi|foram|muda|mudar|altera|alterar|corrige|corrigir|troca|trocar|passa|poe|sao)\b/;
  // What a correction is made of, next to the new value itself.
  var FILLER = new RegExp("\\b(?:no|nao|not|it|it's|that|this|was|were|is|there|they|make|change|set|move|to|the|for|at|on|of|in|a|o|as|os|um|uma|an?|era|eram|foi|foram|sao|e|muda|mudar|altera|alterar|corrige|corrigir|troca|trocar|passa|poe|para|por|pelas?|ao|na|no|do|da|de|das|dos|isso|isto|only|just|so|apenas|afinal|actually|instead|kgs?|quilos?|kilos?|lbs?|" +
    "g|gr|grams?|gramas?|ml|cl|l|lt|litros?|lit(?:er|re)s?|km|kms|k|min|mins|minutes?|minutos?|h|horas?|hours?|reps?|repeticoes|sets?|series?|x|copos?|glass(?:es)?|with|com|half|meio|meia)\\b|[\\d.,!:;/×-]+", 'g');
  var THAT = /^(?:please |por favor )?(?:delete|remove|erase|undo|cancel|forget|apaga|elimina|remove|cancela|tira|retira|anula|esquece|desfaz)(?:r)? ?(?:it|that|this|isso|isto|esse|essa|o ultimo|a ultima|the last (?:one|entry)|that last one)?(?: please| por favor)?[.!]?$/;
  var ONCE_MORE = /^(?:and |e |mais )?(?:(?:the )?same(?: (?:thing|again))?|again|another(?: one)?|one more|o mesmo|a mesma coisa|igual|outra vez|de novo|mais (?:um|uma|outro|outra)|outr[oa])\b(?! (?:de|que|do|da|as|than|from) )/, ONE = /another|one more|mais|outr/;

  function live(e) { return e.type !== 'done' && (e.state === 'saved' || e.hold && !e.missing); }
  function isAbout(e, r, env) { // does the message name this entry?
    var name = e.data.name || e.data.exercise || e.data.title;
    if (e.type === 'water') return ABOUT.water.test(r.low);
    if (e.type === 'weight') return ABOUT.weight.test(r.low);
    if (overlap(r.low, name) > 0) return true;
    return wordsOf(r.plain).some(function (w) {
      if (e.type === 'food') { var f = env.findFood(w, 'piece')[0].food; return f && f.id === e.data.food; }
      var x = e.data.exercise && env.findExercise(w);
      return x && x.known && x.name === e.data.exercise;
    });
  }

  /* The entry with what the message says instead, or null when it says nothing about this kind. */
  function corrected(e, r, env) {
    var d = Object.assign({}, e.data), low = r.low.replace(/\b(?:not|nao(?: foi| foram| era| eram)?|em vez de|instead of|rather than)\b.*$/, function (m, at) { return at ? ' ' : m; }).replace(FIX, '');
    var own = read(low), log = e.type !== 'task' && e.type !== 'event', hit = false;
    var date = own.dates.length ? resolve(own.dates[own.dates.length - 1], env.today, log) : null;
    function put(k, v) { if (v != null && v !== d[k]) { d[k] = v; hit = true; } }
    if (date) put(e.type === 'task' ? 'due' : 'date', date);
    var n = own.numbers.length ? toNum((own.bare.match(/\d+(?:[.,]\d+)?/) || [''])[0]) : null;
    if (e.type === 'food') {
      if (own.meals.length === 1) put('slot', own.meals[0]);
      var g = own.bare.match(/(\d+(?:[.,]\d+)?) ?(kg|gr?|grams?|gramas?|ml|cl|l|litros?)\b/), was = d.grams, one = d.unit === 'piece' && d.count ? d.grams / d.count : 0;
      if (g) { put('grams', toNum(g[1]) * (/^(kg|l)/.test(g[2]) ? 1000 : g[2] === 'cl' ? 10 : 1)); d.count = d.grams; d.unit = /l/.test(g[2]) ? 'ml' : 'g'; }
      else {
        var many = n != null ? n : own.numbers[0];
        if (one && many && wordsOf(own.bare.replace(FILLER, ' ')).every(function (w) { return WORDS[w] != null || isAbout(e, read(w), env); })) { put('count', many); d.grams = Math.round(one * many * 10) / 10; }
      }
      if (was) d.kcal = Math.round(d.kcal * d.grams / was);
    } else if (e.type === 'water') put('ml', readWater(own.bare, env.glass) || (n && n <= 12 ? n * env.glass : n >= 50 ? n : null)); // "foram 3": glasses
    else if (e.type === 'weight') { if (n != null) put('kg', Math.round(n * 10) / 10); }
    else if (e.type === 'cardio') { put('km', readKm(own.bare)); put('min', readMinutes(own.low.replace(/\d+(?:[.,]\d+)? ?(?:kms?|k)\b/, ' '))); }
    else if (e.type === 'sets') {
      var by = own.bare.match(/(\d+) ?x ?(\d+)/), kg = own.bare.match(/(\d+(?:[.,]\d+)?) ?(?:kgs?|quilos?|kilos?|lbs?)\b/), reps = own.bare.match(/(\d+) ?(?:reps?|repeticoes)\b/), sets = own.bare.match(/(\d+) ?(?:sets?|series?)\b/);
      if (by) { put('sets', +by[1]); put('reps', +by[2]); }
      if (kg) put('weight', toNum(kg[1]));
      if (reps) put('reps', +reps[1]);
      if (sets) put('sets', +sets[1]);
    } else if (e.type === 'event') {
      var t = own.times[0];
      if (t) {
        var long = d.start && d.end ? mins(d.end) - mins(d.start) : 60;
        put('start', t.start); put('end', t.end || clock(Math.min(mins(t.start) + long, 1439)));
      }
    }
    return hit ? { type: e.type, data: d } : null;
  }

  /*
   * "Aquilo que está na página de comida muda para ontem": what is on the pages already goes to
   * another day, or a meal to another meal. Read from his words alone, whoever added it. Returns null, or
   *   move: { from, date, food, water, workouts: which kinds, slot and toSlot: only that meal, and where to,
   *           names: only the food with one of these names, hold }   or   say: a question back
   * page: only when he names the food as a whole. One meal, one food or a workout can also be about
   * what was just said in the chat, so those are tried after the corrections.
   */
  var MOVE = /\b(?:mud[ae]r?|mudas|move|mover|pass[ae]r?|alter[ae]r?|transfer(?:e|ir|ere)?|troc[ae]r?|change|shift|switch)\b/, PUT = /\b(?:poe|poes|mete|metes|coloca|colocar|put)\b/;
  var FOOD_PAGE = /\b(?:pagina|separador|aba|ecra|seccao|secao) (?:de |da |das |do |dos )?(?:comidas?|refeicoes|refeicao|alimentacao|meals?|food)\b|\b(?:meals?|food|refeicoes) (?:page|tab|screen)\b|\bnas refeicoes\b/g;
  var FOOD = /\b(?:comidas?|refeicoes|refeicao|alimentos?|alimentacao|foods?|meals?|comi|ate|eaten)\b/g, WATER = /\b(?:water|agua)\b/g;
  var WORKOUT = /\b(?:(?:pagina|separador|aba) (?:de |do |dos )?)?(?:treinos?|treinei|workouts?|training)\b(?: (?:page|tab|session))?/g;
  var HERE = /\b(?:aquilo|isto|isso|tudo|o que|as coisas|everything|all|what|what's|stuff|things)\b/;
  var AROUND = new RegExp('\\b(?:aquilo|isto|isso|tudo|todos?|todas?|que|esta|estao|tem|tenho|nas?|nos?|pagina|coisas?|regist(?:os?|ad[oa]s?|ei)|entradas?|everything|all|what|what\'?s|whats|there|that|those|these|this|things?|stuff|entries|entry|logged|log|page|had|ate|comi|bebi|dia|day|' +
    'por favor|please|podes|consegues|can|could|you|quero|queria|want|meus?|minhas?|app|sao|eram?|foi|foram|was|were|afinal|actually|sorry|desculpa|nao|not|instead|tambem|also|too|and)\\b', 'g');
  function moveOf(r, env, page) {
    var low = r.low, asks = /\?\s*$/.test(low);
    if (low.length > 120 || r.deleting || (asks && !/^\s*(?:por favor |please )?(?:podes|consegues|da para|can you|could you)\b/.test(low))) return null;
    var all = FOOD_PAGE.test(low); FOOD_PAGE.lastIndex = 0;
    var kinds = { food: all || low.search(FOOD) !== -1 && !/\bate\b/.test(low.replace(/\bate\b(?= (?:today|yesterday|last))/g, '').replace(/\bi ate\b/g, '')), water: all || low.search(WATER) !== -1, workouts: low.search(WORKOUT) !== -1 };

    // Where to: the day or the meal right after the last "para".
    var spots = [], left = low, mark = null, m, rx = /\b(?:para|pra|pro|to|into)\b/g;
    r.dates.forEach(function (d) { spots.push({ at: d.at, end: d.at + d.len, day: d }); });
    MEALS.forEach(function (k) { left = left.replace(k[1], function (w) { var at = arguments[arguments.length - 2]; spots.push({ at: at, end: at + w.length, slot: k[0] }); return blank(w, 0, w.length); }); });
    spots.sort(function (a, b) { return a.at - b.at; });
    function next(end) { // what follows, with nothing but small words in between
      return spots.filter(function (s) { return s.at + 1 >= end && /^(?:\s|\b(?:o|a|the|my|be|on|dia|de|do|da|of|day)\b)*$/.test(low.slice(end, s.at)) || s.day && s.at < end && s.end > end; })[0];
    }
    while ((m = rx.exec(low))) { var goal = next(m.index + m[0].length); if (goal) mark = { at: m.index, len: m[0].length, to: goal }; }
    var moves = MOVE.test(low), only = spots[spots.length - 1];
    if (mark ? !moves && !(PUT.test(low) && (HERE.test(low) || all)) : true) { // "a comida de hoje é de ontem"
      if (!only || !only.day || !(all || kinds.food && (HERE.test(low) || r.dates.length > 1))) return null;
      if (!/\b(?:e|era|eram|sao|foi|foram|is|was|were) (?:de |do |from |for |para |em )?$/.test(low.slice(0, only.at) + (/^para /.test(low.slice(only.at)) ? 'para ' : '')) || /[a-z0-9]/.test(low.slice(only.end).replace(/^'s\b/, ''))) return null;
      mark = { at: only.at, len: 0, to: only };
    }
    var to = mark.to, day = to.day ? to : null, meal = to.slot ? to : null;
    var after = next(to.end); // "para o jantar de ontem", "para ontem ao jantar"
    if (after && after !== to) { if (after.day && !day) day = after; else if (after.slot && !meal && /\b(?:ao|at)\b/.test(low.slice(to.end - 3, after.at))) meal = after; }
    if (day && day.day.weekly) return null;
    var from = spots.filter(function (s) { return s.day && s !== day; }), slots = spots.filter(function (s) { return s.slot && s !== meal; });
    if (from.length > 1 || slots.length > 1) return null;

    spots.forEach(function (s) { left = blank(left, s.at, s.end - s.at); });
    if (mark.len) left = blank(left, mark.at, mark.len);
    [FOOD_PAGE, FOOD, WATER, WORKOUT, MOVE, PUT, AROUND].forEach(function (x) { left = left.replace(new RegExp(x.source, 'g'), ' '); });
    left = left.replace(/[^a-z0-9 -]/g, ' ').replace(/\b(?:(?:[a-z]|na|no|em|de|da|do|as|os|ao|on|in|at|of|it|is|my|the|and|um|uma)\b ?)+/g, ' ').replace(/\s+/g, ' ').trim();
    if (/\d/.test(left)) return null;
    var whole = kinds.food || kinds.water, names = null, hit;
    if (left) {
      if (kinds.workouts || whole || !moves) return null;
      hit = env.findFood(left, 'piece'); // "muda a banana para ontem"
      if (hit.length !== 1 || !hit[0].food) return null;
      names = [hit[0].food.name, left];
    }
    if (page && !(all || kinds.food && !slots.length)) return null;
    var today = env.today, date = day ? resolve(day.day, today, true) : null;
    if (!whole && !kinds.workouts && !slots.length && !names) {
      return HERE.test(low) && day && date < today ? { say: 'What should I move: the food, the water or the workout?' } : null;
    }
    if (kinds.workouts && (whole || slots.length || !day)) return null;
    // "Muda o jantar para sexta" is about a plan, not about what he ate.
    if (!whole && day && (date > today || day.day.wd != null && day.day.mod !== 'last')) return null;
    var start = from[0] ? resolve(from[0].day, today, true) : date === today ? addDays(today, -1) : today;
    if (!day) date = start;
    if (date === start && (!meal || !slots.length && !names || slots.length && slots[0].slot === meal.slot)) return null;
    var move = { from: start, date: date };
    if (kinds.workouts) move.workouts = true;
    if (kinds.food || slots.length || names) move.food = true;
    if (kinds.water && !slots.length) move.water = true;
    if (all) move.page = true;
    if (slots.length) move.slot = slots[0].slot;
    if (meal) move.toSlot = meal.slot;
    if (names) move.names = names;
    var out = { move: move };
    if (date > today) out.hold = 'That day is still to come. Move it anyway?';
    return out;
  }

  function follow(text, past, env) {
    var r = read(text), first = moveOf(r, env, !past.some(moved)); // after a move, another one is not a correction of it
    return first && first.move ? first : followUp(r, past, env) || moveOf(r, env) || onward(r, past[0]);
  }
  function moved(last) { return (last.entries || []).some(function (e) { return e.type === 'move'; }); }
  function onward(r, last) { return last && !moved(last) && last.age <= SHORT && r.low.trim().length <= 80 && !/\?\s*$/.test(r.low) && !r.deleting && GO_ON.test(r.low.trim()) ? { before: beforeOf(last) } : null; }
  function followUp(r, past, env) {
    var low = r.low.trim(), last = past[0];
    if (!last || last.age > LONG || low.length > 80) return null;
    var question = /\?$/.test(low), recent = last.age <= SHORT;
    var near = past.filter(function (p) { return p.age <= LONG; }), all = [];
    near.forEach(function (p) { all = all.concat((p.entries || []).filter(live)); });
    var those = (last.entries || []).filter(live);

    // "e amanhã?", "and the water?"
    if (last.looked && recent && (question || GO_ON.test(low))) {
      var about = Object.keys(ABOUT).filter(function (k) { return ABOUT[k].test(r.bare); });
      var left = r.bare.replace(FILLER, ' ').replace(/\b(?:and|what about|how about|e|entao)\b/g, ' ').replace(/[?\s]+/g, '');
      if (r.dates.length === 1 && !left) return { show: Object.assign({}, last.looked, { week: false, next: false, date: resolve(r.dates[0], env.today, ['food', 'water', 'weight', 'workouts'].indexOf(last.looked.what) !== -1) }) };
      if (about.length === 1 && wordsOf(r.bare).length === 1) return { show: { what: about[0], date: r.dates.length ? resolve(r.dates[0], env.today, true) : last.looked.date, week: false, next: false } };
    }
    if (question) return null;

    if (r.deleting) {
      if (THAT.test(low)) return those.length ? { undo: those, add: [] } : null;
      // "tira o café": the newest one with that name, and only when all the words are about it.
      var thing = read(r.low.replace(/^\s*(?:please |por favor )?\S+/, ' ')), words = wordsOf(thing.plain);
      var named = all.filter(function (e) { return e.state === 'saved' && words.length && words.every(function (w) { return isAbout(e, read(w), env); }); });
      return named.length ? { undo: [named[0]], add: [] } : null;
    }

    var again = low.match(ONCE_MORE);
    if (again && those.length && recent && those.every(function (e) { return e.type !== 'move'; })) {
      var bare = r.bare.replace(again[0], ' ');
      if (!read(bare).plain.replace(FILLER, ' ').trim()) {
        var add = those.map(function (e) {
          var d = Object.assign({}, e.data), log = e.type !== 'task' && e.type !== 'event';
          if (r.dates.length) d[e.type === 'task' ? 'due' : 'date'] = resolve(r.dates[0], env.today, log);
          if (e.type === 'food' && r.meals.length) d.slot = r.meals[0];
          // "Mais um" after two eggs is one egg, and after two glasses one glass.
          if (ONE.test(again[0]) && !/outra vez/.test(again[0])) {
            if (e.type === 'food' && d.unit === 'piece' && d.count > 1) { d.grams = Math.round(d.grams / d.count * 10) / 10; d.kcal = Math.round(d.kcal / d.count); d.count = 1; }
            if (e.type === 'water') d.ml = readWater(low, env.glass) || env.glass;
          }
          return { type: e.type, data: d };
        });
        return { undo: [], add: late(add, env) };
      }
    }

    // "afinal eram 300 g", "não, foi ontem", "muda para as 16h"
    var fix = FIX.test(low), body = low.replace(FIX, '');
    if ((fix || CHANGE.test(low) || /^\s*é\s/i.test(r.text) || /^(?:so|only|just|apenas) \d/.test(low)) && all.length) {
      var named2 = all.filter(function (e) { return isAbout(e, r, env); }), from = named2.length ? named2 : those;
      // Words that belong to nothing he said before make it a new message: "afinal comi também uma maçã".
      var rest = wordsOf(read(body).plain.replace(FILLER, ' ')).filter(function (w) { return !named2.some(function (e) { return isAbout(e, read(w), env); }) && WORDS[w] == null; });
      if (!rest.length) {
        var changed = from.map(function (e) { return { was: e, now: corrected(e, r, env) }; }).filter(function (c) { return c.now; });
        // The same food in two messages: the newest is meant.
        if (named2.length && changed.length > 1) changed = [changed[0]];
        var only = r.dates.length || r.meals.length ? !/\d/.test(r.plain) : false; // "foi ontem" is about all of it
        if (changed.length > 1 && !only) return { say: 'Which one do you mean? Name it too, such as “' + (from[0].data.name || from[0].data.exercise || from[0].data.title || 'water').split(',')[0].toLowerCase() + ' ' + body.replace(CHANGE, '').trim() + '”.', ask: true };
        if (changed.length) return { undo: changed.map(function (c) { return c.was; }), add: late(changed.map(function (c) { return c.now; }), env), changed: true };
      }
      // "era peru, não frango"
      if (fix || /^(?:it was|era|eram|foi)\b/.test(low)) {
        var other = body.replace(CHANGE, '').split(/,|\b(?:not|nao|em vez de|instead of)\b/)[0].replace(FILLER, ' ').replace(/\s+/g, ' ').trim(), foods = (last.entries || []).filter(function (e) { return live(e) && e.type === 'food'; });
        var old = foods.length > 1 ? foods.filter(function (e) { return isAbout(e, r, env); }) : foods, hit = other && env.findFood(other, 'piece')[0];
        if (hit && hit.food && old.length === 1 && hit.food.id !== old[0].data.food && !/\b(comi|ate|had|bebi|drank|tambem|also|too)\b/.test(low)) {
          var d = Object.assign({}, old[0].data);
          if (d.unit === 'piece') d.grams = env.gramsFor(hit.food, d.count || 1, '', hit.grams);
          d.food = hit.food.id; d.name = hit.food.name; d.kcal = Math.round((hit.food.kcal || 0) * d.grams / 100);
          return { undo: [old[0]], add: [{ type: 'food', data: d }], changed: true };
        }
      }
    }
    return null;
  }
  // May a message the model could not place be about the one before?
  function mayGoOn(text, last) { var r = read(text); return last.age <= SHORT && !moved(last) && r.low.length <= 80 && !/\?/.test(r.low) && !ASKING.test(r.low) && !r.deleting && !r.negative; }
  function late(list, env) { list.forEach(function (e) { if (tooSoon(e, env)) e.hold = TOO_SOON; }); return list; }
  /* What a message takes over from the one before it. */
  function beforeOf(last) {
    var logs = (last.entries || []).filter(function (e) { return live(e) && ['task', 'event', 'move'].indexOf(e.type) === -1; }), meal = logs.filter(function (e) { return e.type === 'food'; }).pop();
    return { text: last.text, day: logs.length ? logs[logs.length - 1].data.date : null, slot: meal ? meal.data.slot : null };
  }
  /* The model was shown the message before too, so what is only about that one goes. */
  function planOn(calls, text, env, said, before) {
    var p = plan(calls, text, Object.assign({}, env, { before: before }), said), known = p.entries.length;
    p.entries = p.entries.filter(function (e) { return e.hold !== MEANT && !(e.type === 'water' && !ABOUT.water.test(read(text).low)) && !(e.missing && !overlap(e.data.name, text)); });
    if (known && !p.entries.length && !p.say && !p.ask && !p.show) p.nothing = true;
    return p;
  }

  /* A task or an event the model turned down or passed over, read from his words alone. */
  var ASKED = /\b(task|to ?-?do|reminder|remind me|tarefa|lembrete|lembra-?me)\b/, NEEDED = /\b(need to|have to|tenho de|tenho que|preciso de)\b/;
  function withoutModel(r, env, out) {
    var was = out.entries.length, asked = ASKED.test(r.low);
    if (asked || NEEDED.test(r.low) || ERRAND.test(r.low)) taskEntry({}, r, env, out, 'only');
    else if (r.dates.length && r.times.some(function (t) { return t.sure; }) && !FINISHED.test(r.low) && !/\b(woke|went|slept|was|were|had|met|saw|came|left)\b/.test(r.low)) eventEntry({}, r, env, out, 'only'); // "flight to Madrid on 20 March at 7:15"
    out.entries.slice(was).forEach(function (e) { if (!asked) e.hold = e.hold || (e.type === 'task' ? 'Add this as a task?' : 'Add this to your schedule?'); });
  }
  // "Buy milk", "ligar à avó": something to do, for when the model turns it down.
  var ERRAND = new RegExp('^(?:buy|get|pick up|call|phone|text|email|pay|book|order|send|return|renew|print|finish|submit|hand in|study|revise|read|review|prepare|pack|clean|wash|tidy|fix|go to|take|bring|write|reply|sign up|register|sell|' +
    'comprar?|ligar?|telefonar|pagar?|marcar|enviar|mandar|entregar|estudar|rever|ler|acabar|terminar|lavar|limpar|arrumar|arranjar|preparar|imprimir|renovar|devolver|levar|buscar|ir|tratar|responder|escrever|assinar|fazer|encomendar|reservar|trazer|vender|trocar) (?!me |us )');
  var ASKING = /^(what|when|which|how much|how many|did i|have i|do i|am i|que |o que|quando|quant[ao]s?|qual|quais|ja )/;
  var OWN = /\b(i|my|me|i've|tenho|comi|bebi|fiz|corri|treinei|pesei|peso|consumi|meus?|minhas?|falta|faltam)\b/;
  var CANT_DELETE = 'I can’t delete what is already there, so nothing changed. Undo works for everything I added.';
  var RECORD = /^(?:please |can you |could you |podes )?(?:log|add|record|save|track|note|regista|registar|anota|adiciona|mete|marca|poe|cria)\b/;
  function questionFor(r) {
    if (ABOUT.workouts.test(r.low)) return 'Which exercise did you do, and how many sets and reps?';
    if (r.meals.length || ABOUT.food.test(r.low) || /\b(meal|food|refeicao|comida)\b/.test(r.low)) return 'What did you eat, and how much?';
    if (ABOUT.water.test(r.low)) return 'How much water?';
    if (ABOUT.weight.test(r.low)) return 'What did the scale say?';
    if (/\b(events?|eventos?|meeting|reuniao|appointment|consulta|class|aula)\b/.test(r.low)) return 'What is it called, and when is it?';
    if (ABOUT.tasks.test(r.low)) return 'What do you have to do?';
    return 'What exactly should I add?';
  }
  var ABOUT = map({
    water: /\b(water|agua)\b/, weight: /\b(weigh|weight|peso|pesava|pesei)\b/, exams: /\b(exams?|exames?|tests?|testes?|frequencias?|midterms?)\b/,
    deadlines: /\b(deadlines?|assignments?|due|hand in|entregas?|entregar|prazos?)\b/, tasks: /\b(tasks?|to ?-?do|todos?|tarefas?)\b/,
    food: /\b(calories|calorias|kcal|protein|proteinas?|carbs|hidratos|fat|gordura|macros|eat|ate|eaten|comi|comido)\b/,
    workouts: /\b(workouts?|training|trained|gym|treinos?|treinei|ginasio|bench|squat|deadlift|supino|agachamento|ran|corri|km)\b/
  });
  function lookUpFor(a, r, env) {
    var said = /até/i.test(r.text) ? r.bare.replace(/\bate\b/g, ' ') : r.bare; // "até" is not "ate"
    var what = a.what, named = Object.keys(ABOUT).filter(function (k) { return ABOUT[k].test(said); });
    if (named.length === 1 || (named.length && named.indexOf(what) === -1)) what = named[0];
    if (what !== 'schedule' && !ABOUT[what]) what = 'schedule';
    var past = ['food', 'water', 'weight', 'workouts'].indexOf(what) !== -1;
    var week = /\b(this week|esta semana|next 7 days|proximos 7 dias|week|semana)\b/.test(r.low);
    return { what: what, date: r.dates.length ? resolve(r.dates[0], env.today, past) : null, week: week, next: /\b(next week|proxima semana|semana que vem)\b/.test(r.low) };
  }

  root.TutorActions = { TOOLS: TOOLS, SYSTEM: SYSTEM, plan: plan, planOn: planOn, follow: follow, beforeOf: beforeOf, mayGoOn: mayGoOn, read: read,
    findDates: findDates, findTimes: findTimes, resolve: resolve, flat: flat, addDays: addDays, weekday: weekday, clock: clock, mins: mins,
    DAYS: DAYS, MONTHS: MONTHS, SLOT_NAMES: SLOT_NAMES };
})(typeof window !== 'undefined' ? window : globalThis);
