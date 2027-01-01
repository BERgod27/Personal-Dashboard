/*
 * Ask tutor as an assistant: what goes around js/tutor-actions.js.
 *
 * A model this small does one thing well at a time, so a message takes up to three short steps, each with its own
 * instructions (setups()):
 *   sort  what the message wants: something new, a change to what is there, taking back, or an answer;
 *   edit  moves, changes, deletes or ticks off what is on the dashboard, which it sees with an id for each thing;
 *   talk  the answer, in its own words and his language, with his data in front of it.
 * Something new goes through the actions and checks of js/tutor-actions.js.
 *
 * What the model picks is checked here against his words and the dashboard: a thing that isn't there can't be changed,
 * days come from what he wrote, and what stays doubtful waits for a tap. Nothing that it says can save anything.
 *
 * Everything is pure. The "board" is what the app knows now:
 *   { today, now, food: [{key, name, date, slot, grams, kcal}], eaten: [{date, kcal, protein, carbs, fat}],
 *     goals: {kcal, protein, carbs, fat}, water: [{date, ml}], waterGoal, weight: [{date, kg}],
 *     recent: [keys of what the last answer was about], tasks: [{key, title, due}], events: [{key, title, date, start, end, weekly}] (key only for his own), workouts: [{key, date, title, sets}] }
 */
(function (root) {
  'use strict';
  var A = root.TutorActions;

  /* ---------- what the model is told ---------- */

  var SORT = [
    'You sort the messages that Bernardo writes to the assistant of their personal dashboard (meals, water, weight, workouts, tasks, calendar). They write in English or European Portuguese, often with typos and without question marks. "Already there" lists things on the dashboard that the message may be about.',
    'Answer with one word:',
    'ASK: they want an answer, an idea, advice or an explanation.',
    'CHAT: small talk, feelings, thanks, complaints, what they feel like or don’t feel like doing.',
    'EDIT: something that is already there must move to another day or meal, get another amount, name or time, be deleted, or a task is finished: they bought, paid, handed in or did it.',
    'UNDO: they only want back what the assistant did last.',
    'NEW: they state something new that they ate, drank, trained or weighed, or something new to do or put in the calendar.',
    '',
    '"what did I eat on Monday" ASK', '"2 torradas ao lanche" NEW', '"passa o que está nas refeições para ontem" EDIT', '"tenho aulas na sexta" ASK',
    '"tenho dentista na sexta às 9h" NEW', '"não percebeste nada" CHAT', '"afinal foram só 100g de frango" EDIT', '"quanto corri na última vez" ASK',
    '"corri 6 km" NEW', '"fui nadar" NEW', '"o iogurte foi ao lanche" EDIT', '"should I go for a run" ASK', '"remind me to call grandma" NEW', '"já entreguei o trabalho" EDIT',
    '"desfaz isso" UNDO', '"dá-me ideias para o jantar" ASK', '"quais são as minhas aulas amanhã" ASK', '"estou com sono" CHAT',
    '"exame de cálculo dia 12 às 9h" NEW', '"everything I logged today was yesterday" EDIT', '"undo that and put it on Tuesday" EDIT',
    '"can I still have dessert" ASK', '"bebi um copo de água" NEW', '"a consulta afinal é às 16h" EDIT', '"tira o queijo" EDIT', '"take that back" UNDO',
    '"ajuda-me a planear a semana" ASK', '"mete a sopa no jantar em vez do almoço" EDIT', '"almocei arroz de pato" NEW', '"I bought the milk" EDIT',
    '"como correu o meu mês" ASK', '"am I drinking enough" ASK', '"go back" UNDO', '"the match starts at 20:30 instead" EDIT', '"o que consegues fazer" CHAT', '"não me apetece estudar" CHAT', '"agachamento 3x10 com 70" NEW', '"falta-me muita proteína" ASK', '"olá" CHAT', '"adia a roupa para domingo" EDIT'
  ].join('\n');

  var EDIT = [
    'You change what is already on Bernardo’s personal dashboard (meals, water, weight, workouts, tasks, calendar). They write in English or European Portuguese, often with typos. The message comes with what is on the dashboard now. Call the tool that does exactly what they ask, with the ids shown.',
    '- move: another day or another meal. For everything they ate use what=food.',
    '- change: another amount, name or time of one thing.',
    '- delete: take something away, only when they ask for that.',
    '- complete_task: they did, paid, bought or handed in what a task says.',
    'Examples:',
    '"passa tudo o que está nas refeições para ontem" -> move what=food from=today to=yesterday',
    '"isto foi tudo ontem" -> move what=food from=today to=yesterday',
    '"o lanche foi ao almoço" -> move what=snack to_meal=lunch',
    '"limpa a comida de hoje" -> delete what=food day=today',
    '"adia a consulta para sexta" -> move with the id of the appointment, to=friday',
    '"a aula afinal é às 11h" -> change with the id of the class, start=11:00'
  ].join('\n');

  var TALK = [
    'You are the personal assistant of Bernardo, a student in Portugal, inside the app where they keep meals, water, weight, workouts, tasks and calendar. You talk to them directly, like a friend: warm, honest, one to three short sentences, plain text without lists or emojis.',
    '- Answer exactly what they asked, first thing. Do not add numbers, goals or reminders that they did not ask about.',
    '- About their day or data: use only what the dashboard says. What is not there, you don’t have; say that.',
    '- What was said before counts only when the message is about it. A new subject gets a new answer; never repeat an earlier answer or come back to an earlier subject.',
    '- Ideas and advice: be concrete, with a food and an amount, an exercise, or a time, that fits the dashboard.',
    '- General questions: answer from what you know.',
    '- You can also log, move, change and delete things on the dashboard, if they tell you to. Say that you did something only when it is under [Done just now].',
    '- European Portuguese is written with "tu" and verbs like "comeste", "bebeste", "tens", "fizeste"; never "você". What is on the dashboard was done by them, not by you.',
    '',
    'Examples:',
    '"quanta água me falta" -> "Faltam-te 1200 ml para chegares ao objetivo."',
    '"when did I last lift" -> "On Tuesday: squats, 3 x 5 at 80 kg."',
    '"o que consegues fazer" -> "Diz-me o que comeste, treinaste ou tens para fazer e eu registo, mudo ou apago. Também respondo sobre o teu dia e dou ideias."',
    '"devo treinar hoje" -> "Sim, treina: fizeste peito na terça, por isso hoje faz pernas."',
    '"já estou cheio" -> "Então para por aqui, ouve o teu corpo."',
    '"estou farto disto" -> "Percebo, há dias assim. Queres contar-me o que se passou?"',
    '"thanks" -> "Anytime!"',
    '"não percebes nada" -> "Desculpa. Diz-me o que correu mal e eu corrijo."',
    '"isto foi ontem" [Done just now] Moved: 3 foods · From today to yesterday -> "Mudei os três alimentos para ontem."',
    '"tira o leite" [Done just now] Deleted: Leite · From breakfast today -> "Apaguei o leite do pequeno-almoço."',
    '"já paguei a renda" [Done just now] Ticked off: Pagar a renda -> "Boa, risquei a renda da lista."',
    '"I had a banana" [Done just now] Added: Banana · 120 g · 107 kcal · Snack -> "Got it, a banana as a snack."'
  ].join('\n');

  // For a dish that no list has. What comes out is only offered, never saved by itself.
  var GUESS = [
    'You know what is in food, above all Portuguese dishes. For the food you get, estimate the nutrition as it is eaten (cooked, with its sauce). Write one line and nothing else:',
    'kcal=<per 100 g> protein=<g per 100 g> carbs=<g per 100 g> fat=<g per 100 g> portion=<grams of a normal portion>',
    'For what is no food or drink, write: none',
    'grilled chicken breast -> kcal=165 protein=31 carbs=0 fat=4 portion=150',
    'arroz de pato -> kcal=190 protein=10 carbs=18 fat=9 portion=350',
    'bolo de mel -> kcal=380 protein=5 carbs=62 fat=12 portion=70',
    'carro -> none'
  ].join('\n');

  function tool(name, description, props, required) {
    return { name: name, description: description, parameters: { type: 'object', properties: props, required: required } };
  }
  function str(description, list) { var o = { type: 'string' }; if (description) o.description = description; if (list) o.enum = list; return o; }
  var DAY = str('today, yesterday, tomorrow, a weekday, or YYYY-MM-DD');
  var WHAT = 'an id shown on the dashboard, such as f2, t1 or e3; or food, breakfast, lunch, snack, dinner, water or workout for all of it on that day';
  var EDITS = [
    tool('move', 'Move what is already on the dashboard to another day or another meal', { what: str(WHAT), from: DAY, to: DAY, to_meal: str('', ['breakfast', 'lunch', 'snack', 'dinner']) }, ['what']),
    tool('change', 'Change the amount, name or time of one thing that is already on the dashboard', {
      id: str('its id, such as f2, t1 or e3'), amount: { type: 'number', description: 'new grams, ml or kg' }, title: str('new name'), start: str('HH:MM'), end: str('HH:MM')
    }, ['id']),
    tool('delete', 'Delete what is already on the dashboard', { what: str(WHAT), day: DAY }, ['what']),
    tool('complete_task', 'Tick off a task that the user finished', { id: str('its id, such as t1') }, ['id'])
  ];
  function setups() { return { sort: { system: SORT, tools: [] }, edit: { system: EDIT, tools: EDITS }, talk: { system: TALK, tools: [] }, guess: { system: GUESS, tools: [] } }; }

  /* ---------- words for days and things ---------- */

  var SLOTS = ['breakfast', 'lunch', 'snack', 'dinner'];
  function days(from, to) { return Math.round((Date.UTC.apply(null, parts(to)) - Date.UTC.apply(null, parts(from))) / 864e5); }
  function parts(s) { var p = s.split('-'); return [+p[0], p[1] - 1, +p[2]]; }
  function near(date, today) { var n = days(today, date); return n === 0 ? 'today' : n === -1 ? 'yesterday' : n === 1 ? 'tomorrow' : null; }
  function dayName(date) { var p = parts(date); return A.DAYS[A.weekday(date)].slice(0, 3) + ' ' + p[2] + ' ' + A.MONTHS[p[1]].slice(0, 3); }
  function onDay(date, today) { return near(date, today) || dayName(date); }
  function cap(s) { return s.charAt(0).toUpperCase() + s.slice(1); }
  function round(n) { return Math.round(n * 10) / 10; }
  function words(s) { return A.flat(s).split(/[^a-z0-9]+/).filter(function (w) { return w.length > 2 && !SMALL.test(w); }); }
  // Words that are in many names, or say where a thing is and not which one.
  var SMALL = /^(com|sem|para|dos|das|the|and|with|for|uma|hoje|ontem|amanha|today|yesterday|tomorrow|almoco|jantar|lanche|lunch|dinner|snack|breakfast|comida|food|cozid[ao]|branco|natural|pequeno|muda|passa|apaga|tira|afinal|foi|foram|era|eram)$/;
  function alike(a, b) { var n = Math.min(5, a.length, b.length); return n >= 3 && a.slice(0, n) === b.slice(0, n); }
  function shares(name, text) { var t = words(text); return words(name).some(function (a) { return t.some(function (b) { return alike(a, b); }); }); }

  /* Everything that can be changed, with the short id that the model sees. */
  function things(b) {
    var out = [];
    function add(letter, kind, list, make) {
      list.forEach(function (x, i) { if (x.key || kind === 'water' || kind === 'weight') out.push(Object.assign({ id: letter + (i + 1), kind: kind }, x, make(x))); });
    }
    add('f', 'food', b.food, function (x) { return { title: x.name }; });
    add('a', 'water', b.water.filter(function (x) { return x.ml; }), function () { return { title: 'Water' }; });
    add('p', 'weight', b.weight, function () { return { title: 'Weight' }; });
    add('t', 'task', b.tasks, function (x) { return { date: x.due }; });
    add('e', 'event', b.events.filter(function (x) { return x.key; }), function () { return {}; });
    add('w', 'workout', b.workouts, function (x) { return { title: x.title || 'Workout' }; });
    return out;
  }
  /* Is this thing named in the message? "pão" is a Carcaça too: the food list knows that. */
  function named(x, text, env) {
    if (shares(x.title, text)) return true;
    if (x.kind === 'water') return /\b(water|agua)\b/.test(A.flat(text));
    if (x.kind === 'weight') return /\b(weight|weigh|peso|pes[oe]i|kg)\b/.test(A.flat(text));
    if (x.kind === 'workout') return /\b(workout|training|treino|corrida|run|gym)\b/.test(A.flat(text)) || shares(x.sets || '', text);
    return x.kind === 'food' && words(text).some(function (w) {
      var hit = env.findFood(w, 'g')[0];
      return hit && hit.food && hit.food.name === x.name;
    });
  }

  /* Days he names, other than today and yesterday: the app adds what is there to the board. */
  function daysIn(text, today) {
    var out = [];
    A.read(text).dates.concat(bareDay(text)).forEach(function (d) {
      [true, false].forEach(function (past) { var day = A.resolve(d, today, past); if (out.indexOf(day) === -1 && Math.abs(days(today, day)) <= 400) out.push(day); });
    });
    return out.slice(0, 4);
  }
  // "to day 30", which findDates() leaves to be safe.
  function bareDay(text) { var m = A.flat(text).match(/\bday (\d{1,2})\b/); return m && +m[1] >= 1 && +m[1] <= 31 ? [{ d: +m[1] }] : []; }

  /* ---------- the texts ---------- */

  var PT = /\b(o|os|as|um|uma|de|do|da|dos|das|que|quantas?|quantos?|para|hoje|ontem|amanha|nao|sim|tenho|comi|bebi|fiz|corri|meu|minha|e|foi|eram|com|ao|esta|estou|muda|apaga|tira|poe|mete|passa|qual|quais|quando|como|porque|obrigad[oa]|ola|bom|boa|burro|agua|isto|isso|aquilo|ja|mais|almocei|jantei|almoco|jantar|treino|devo|posso|podes|falta|faltam|desfaz|muito|quem|tu|es|te|afinal|foram|uns|umas|era|quero|consegues|sou|so|ou|sei|percebes|ajuda|volta|atras|fui|treinar|burro|peso|perdi)\b/g;
  var EN = /\b(the|what|how|is|are|my|i|to|of|for|and|did|do|you|have|today|yesterday|tomorrow|ate|eat|had|drank|ran|on|in|it|was|were|that|this|move|delete|remove|change|can|should|when|which|thanks|hello|hi|please|left|with|not|undo|put|log|transfer|why|good|day)\b/g;
  /* "pt", "en", or null when the words don't tell. */
  function language(text) {
    var low = A.flat(text), pt = (low.match(PT) || []).length + (/[ãõçâêô]/i.test(text) ? 2 : 0), en = (low.match(EN) || []).length;
    return pt > en ? 'pt' : en > pt ? 'en' : null;
  }
  /* chat: [{ who: 'user' | 'you', text }], the oldest first. */
  function languageOf(text, chat) {
    for (var said = [text].concat(chat.filter(function (c) { return c.who === 'user'; }).map(function (c) { return c.text; }).reverse()), i = 0; i < said.length; i++) { var l = language(said[i]); if (l) return l; }
    return 'pt';
  }
  function cut(s, n) { s = String(s).replace(/\s+/g, ' ').trim(); return s.length > n ? s.slice(0, n - 1) + '…' : s; }
  function before(chat, turns) { return chat.slice(-turns).map(function (c) { return (c.who === 'user' ? 'They: ' : 'You: ') + cut(c.text, 160); }).join('\n'); }

  function sortText(text, chat, board, env) {
    var there = things(board).filter(function (x) { return /food|task|event/.test(x.kind) && named(x, text, env); });
    return (there.length ? 'Already there: ' + there.slice(0, 4).map(function (x) { return cut(x.title, 50) + ' (' + x.kind + ')'; }).join('; ') + '\n' : '') +
      (chat.length ? before(chat, 2) + '\n' : '') + 'Message: "' + text + '"';
  }
  /* ---------- foods he names without a sentence around them ---------- */

  // "comi uma", right after they talked about francesinhas; "leitão" alone is something he ate.
  var ONE = /^((?:e |sim,? |ja |hoje |ontem |yes,? )*(?:comi|bebi|quero registar|regista|mete|poe|acrescenta|i (?:just )?(?:had|ate|drank)|had|ate|log|add)) (um|uma|dois|duas|tres|isso|isto|esse|essa|one|two|three|it|that)\b(?=$|[ ,.!](?:ao|no|na|ontem|hoje|for|at|as|today|yesterday)\b|[.!]$)/;
  function whole(text, chat, env) {
    var low = A.flat(text).trim(), m = ONE.exec(low);
    if (bareFood(text, env)) return (languageOf(text, chat) === 'pt' ? 'comi ' : 'I had ') + text;
    if (!m || !env.mentioned || env.mentioned(text).length) return text;
    for (var i = chat.length - 1, n = 0; i >= 0 && n < 2; i--) {
      if (chat[i].who !== 'user') continue;
      n++;
      var hit = env.mentioned(chat[i].text);
      if (hit.length === 1) return m[1] + ' ' + (/^(isso|isto|esse|essa|it|that)$/.test(m[2]) ? '' : m[2] + ' ') + hit[0].food.name.replace(/\(.*?\)/g, '').split(',')[0].trim() + low.slice(m[0].length);
    }
    return text;
  }
  /* Only the name of a food, or some of them: "Leitão", "arroz e feijão". */
  var NOT_ONLY = /[?\d]|^(?:e|and|com|with|also|tambem|mais|more|uma?|dois|duas|tres|an?|one|two|three)\b|\b(comi|comemos|bebi|almocei|jantei|lanchei|tomei|had|ate|drank|eat|comer|beber|nao|no|not|sem|quero|want|comprar|buy|fazer|ideias?|ideas?|receita|recipe)\b/;
  function bareFood(text, env) {
    var low = A.flat(text).trim().replace(/[.!]+$/, '');
    if (!low || low.split(/\s+/).length > 5 || NOT_ONLY.test(low) || ASKS.test(low)) return false;
    var hits = env.findFood(text, 'piece');
    // Every word has to belong to a food, and not only one of them.
    return !!env.mentioned && hits.length > 0 && hits.every(function (h) { return h.food && (env.mentioned(h.text).length || A.flat(h.text).trim().split(/\s+/).length === 1); });
  }
  /*
   * What he says right after a food was not in the list: "é porco bebé", or its name again. entry: the one that waits.
   * Returns it with the food it is, or null when he talks about something else.
   */
  function meant(text, entry, env) {
    var low = A.flat(text).trim(), name = A.flat(entry.data.name || ''), is = /^\s*(?:n[ãa]o[, ]+)?é /i.test(text);
    if (/[?]/.test(text) || low.split(/\s+/).length > 9 || ASKS.test(low) || !is && /^(?:e|com|and|with|tambem|also) /.test(low)) return null;
    var about = is || /^(?:nao[, ]+)?(?:era|foi|sao|tipo|ou seja|quer dizer|queria dizer|it'?s|it is|it was|i mean[t]?|like)\b/.test(low) ||
      words(text).some(function (w) { return words(name).some(function (n) { return alike(w, n); }); });
    if (!about) return null;
    var one = env.findFood(text, 'piece')[0], hit = one && one.food ? { food: one.food, grams: one.grams } : env.mentioned(text)[0];
    if (!hit) return null;
    var d = entry.data, grams = d.unit === 'piece' || !d.unit ? env.gramsFor(hit.food, d.count || 1, '', hit.grams) : d.count;
    return { type: 'food', data: Object.assign({}, d, { food: hit.food.id, name: hit.food.name, grams: grams, kcal: Math.round((hit.food.kcal || 0) * grams / 100) }) };
  }
  /* The model's estimate for a food that is in no list, as something to tap; null when it makes no sense. */
  function guessed(said, entry) {
    var v = {}, d = entry.data;
    String(said).replace(/(kcal|protein|carbs|fat|portion)\s*=\s*(\d+(?:[.,]\d+)?)/g, function (_, k, n) { if (!(k in v)) v[k] = parseFloat(n.replace(',', '.')); });
    if (!(v.kcal >= 0 && v.protein >= 0 && v.carbs >= 0 && v.fat >= 0) || v.protein + v.carbs + v.fat > 101) return null;
    // Its parts are closer than its sum; beer and wine have energy of their own.
    var sum = 4 * v.protein + 4 * v.carbs + 9 * v.fat;
    if (sum > v.kcal * 1.15 || sum > 60 && sum < v.kcal * 0.85) v.kcal = Math.round(sum);
    if (!v.kcal || v.kcal > 900) return null;
    var portion = v.portion >= 5 && v.portion <= 700 ? v.portion : 150, grams = d.unit && d.unit !== 'piece' ? d.count : Math.round(portion * (d.count || 1));
    return { name: d.name, grams: grams, kcal: Math.round(v.kcal * grams / 100), estimate: { kcal: v.kcal, protein: v.protein, carbs: v.carbs, fat: v.fat } };
  }
  /* What the food list knows about what he asks: the model makes these numbers up. */
  var NUTRITION = /\b(calorias?|calorica|kcal|cal|proteinas?|hidratos|carbo\w*|gorduras?|macros|engorda\w*|saudavel|calories|protein|carbs|fat|fattening|healthy|nutri\w*|quantas (?:tem|leva|sao))\b/;
  function facts(text, chat, b, env) {
    var low = A.flat(text);
    var asked = chat.filter(function (c) { return c.who === 'user'; }).pop(), goesOn = /^(?:e|and)\b/.test(low);
    var may = /\b(posso|can i|could i|devo|should i) (?:\w+ )?(?:comer|beber|eat|have|drink)\b/.test(low);
    if (!env.mentioned || !may && !NUTRITION.test(low) && !(goesOn && asked && NUTRITION.test(A.flat(asked.text)))) return '';
    function per(x, g) { return Math.round((x.kcal || 0) * g / 100) + ' kcal' + (x.protein == null ? '' : ', ' + round(x.protein * g / 100) + ' g protein, ' + round(x.carbs * g / 100) + ' g carbs, ' + round(x.fat * g / 100) + ' g fat'); }
    // "How much protein did I eat" is about the day.
    var day = /\b(hoje|ontem|dia|semana|today|yesterday|week|faltam?|left|comi|ate|objetivo|goal|restam|sobram)\b/.test(low), named = env.mentioned(text).filter(function (h) { return !NUTRITION.test(h.text); }).slice(0, 4);
    if (named.length) return '\n[From the food list]\n' + named.map(function (h) { var g = env.gramsFor(h.food, 1, '', h.grams); return h.food.name + ': one portion (' + round(g) + ' g) has ' + per(h.food, g) + '.' + (/\b100\b/.test(low) ? ' 100 g has ' + Math.round(h.food.kcal || 0) + ' kcal.' : '') + (may ? fits(per(h.food, g), b) : ''); }).join('\n') + '\n';
    var last = (b.food || []).filter(function (x) { return (b.recent || []).indexOf(x.key) !== -1; });
    if (may) return '';
    if (day && !/\b(ontem|yesterday|semana|week)\b/.test(low)) return today(low, b);
    if (day || !last.length || !(/\b(isso|isto|disso|disto|esse|essa|aquilo|that|this|it|those|them)\b/.test(low) || goesOn)) return '';
    var sums = { kcal: 0, protein: 0, carbs: 0, fat: 0 };
    last.forEach(function (x) { Object.keys(sums).forEach(function (k) { sums[k] += x[k] || 0; }); });
    return '\n[They mean this, and not the whole day]\n' + last.map(function (x) { return x.name + ' ' + round(x.grams) + ' g: ' + per(x, 100); }).join('\n') + (last.length > 1 ? '\nTogether: ' + per(sums, 100) : '') + '\n';
  }

  function fits(has, b) {
    var t = b.eaten.filter(function (x) { return x.date === b.today; })[0], left = Math.round(b.goals.kcal - (t ? t.kcal : 0)), n = parseInt(has, 10);
    return ' Today ' + Math.max(0, left) + ' kcal are left, so one portion ' + (n <= left ? 'fits.' : 'goes ' + (n - left) + ' kcal over the goal.');
  }
  // "Quantos dias faltam para o teste": it counts those wrong.
  function until(text, b) {
    var low = A.flat(text);
    if (!/\b(quant[oa]s (?:dias|semanas|tempo)|quanto tempo|how (?:many days|long)|days (?:until|till|left))\b/.test(low)) return '';
    var on = b.events.concat(b.tasks.map(function (t) { return { title: t.title, date: t.due }; })).filter(function (x) { return x.date && x.date >= b.today && shares(x.title, text); }).sort(function (x, y) { return x.date < y.date ? -1 : 1; })[0];
    return on ? '\n[Worked out for you]\n' + on.title + ' is ' + dayName(on.date) + ', in ' + days(b.today, on.date) + ' days.\n' : '';
  }
  // Today's number that he asks for, so that it isn't looked up in the wrong line.
  function today(low, b) {
    var t = b.eaten.filter(function (x) { return x.date === b.today; })[0] || {}, g = b.goals, out = [];
    [['kcal', /\b(calorias?|kcal|calories)\b/, ' kcal', 'Calories'], ['protein', /\b(proteinas?|protein)\b/, ' g', 'Protein'], ['carbs', /\b(hidratos|carbo\w*|carbs)\b/, ' g', 'Carbs'], ['fat', /\b(gorduras?|fat)\b/, ' g', 'Fat']].forEach(function (k) {
      if (!k[1].test(low) || !g[k[0]]) return;
      var n = Math.round(t[k[0]] || 0), goal = Math.round(g[k[0]]);
      out.push(k[3] + ' today: ' + n + k[2] + ' eaten, the goal is ' + goal + k[2] + '. ' + (n > goal ? 'Nothing is left: it is ' + (n - goal) + k[2] + ' over the goal.' : (goal - n) + k[2] + ' left.'));
    });
    return out.length ? '\n[The numbers they ask for]\n' + out.join('\n') + '\n' : '';
  }

  /* What to do: 'new', 'edit', 'undo', 'ask' or 'chat'. */
  var ASKS = /^(?:what|how|why|when|which|who|where|should|can i|could i|may i|am i|do i|did i|have i|o que|que horas|que dia|quant[oa]s?|qual|quais|quando|como (?:foi|correu|esta|estou|faco|posso|e que)|porque|porqu[e]|quem|onde|devo|posso|sera que|tenho (?:alguma?|algo|aulas?|testes?|exames?|treino)(?! [^?]*\d))\b/;
  var BARE = /^(?:(?:foram|eram|era|sao|so|uns|umas|cerca de|about|only|just|it was|they were|para|to|muda para|change to|make it) )*\d+(?:[.,]\d+)? ?(?:g|gr|gramas?|grams?|ml|kg)[.!]?$/;
  function sorted(word, text, board, env, chat) {
    var m = /\b(ASK|CHAT|EDIT|UNDO|NEW)\b/.exec(String(word).toUpperCase()), is = m ? m[1].toLowerCase() : 'new';
    if (is === 'new' && /\?\s*$/.test(text)) return 'ask';
    if (is !== 'undo' && bareFood(text, env)) return 'new';
    var r = A.read(text), low = r.low.trim();
    if ((is === 'new' || is === 'chat') && ASKS.test(low) && !/^(?:o que|what can you) (?:consegues|sabes|podes)?\b.*\b(?:fazer|do)\b/.test(low)) return 'ask';
    // "Do I have the same food twice today?" asks; "can you delete the coffee?" doesn't.
    if (is === 'edit' && /\?\s*$/.test(low) && !/\b(can you|could you|would you|podes|podias|consegues|importas|muda|mudas|apaga|apagas|tira|tiras|passa|passas|move|change|delete|remove|put)\b/.test(low)) return 'ask';
    // "Comi sopa", with no soup there yet, changes nothing that is there.
    if (is === 'edit' && /^(?:hoje |ontem |today |yesterday )?(?:comi|bebi|almocei|jantei|lanchei|i had|i ate|i drank|had|ate|drank)\b/.test(low) && !r.deleting && env.mentioned && env.mentioned(text).length &&
      !things(board).some(function (x) { return x.kind === 'food' && named(x, text, env); })) return 'new';
    // "200 g", after something was logged without an amount.
    if (chat && chat.length && BARE.test(low)) return 'edit';
    // "The family lunch starts at 13:30": it is there already.
    if (is === 'new' && r.times.length && !r.dates.length && things(board).some(function (x) { return x.kind === 'event' && words(x.title).length && words(x.title).every(function (w) { return shares(w, text); }); })) return 'edit';
    if (is === 'undo' && (r.dates.length || r.meals.length)) return 'edit'; // "undo that and register it on yesterday"
    return is;
  }

  function list(items, max) { return items.length > max ? items.slice(0, max).join('; ') + '; and ' + (items.length - max) + ' more' : items.join('; '); }
  function mealsOn(b, all, date, show) {
    return SLOTS.map(function (slot) {
      var here = all.filter(function (x) { return x.kind === 'food' && x.date === date && x.slot === slot; });
      return here.length ? { slot: slot, text: list(here.map(show), 14) } : null;
    }).filter(Boolean);
  }
  function span(e) { return e.start ? ' ' + e.start + (e.end ? '-' + e.end : '') : ''; }
  function datesOf(b) { var out = []; b.eaten.forEach(function (x) { if (out.indexOf(x.date) === -1) out.push(x.date); }); return out; }

  function editText(text, chat, b) {
    var all = things(b), today = b.today, lines = ['Today is ' + A.DAYS[A.weekday(today)] + ' ' + today + '.', 'On the dashboard:'];
    datesOf(b).forEach(function (date) {
      mealsOn(b, all, date, function (x) { return x.id + ' ' + cut(x.name, 40) + (x.grams ? ' ' + round(x.grams) + ' g' : ''); }).forEach(function (m) { lines.push(onDay(date, today) + ', ' + m.slot + ': ' + m.text); });
    });
    function row(kind, title, show, max) { var rows = all.filter(function (x) { return x.kind === kind; }).map(show); if (rows.length) lines.push(title + ': ' + list(rows, max)); }
    function when(date) { return near(date, today) || dayName(date) + ' ' + date.slice(0, 4); }
    row('water', 'water', function (x) { return x.id + ' ' + when(x.date) + ' ' + Math.round(x.ml) + ' ml'; }, 4);
    row('weight', 'weight', function (x) { return x.id + ' ' + round(x.kg) + ' kg on ' + when(x.date); }, 2);
    row('task', 'open tasks', function (x) { return x.id + ' ' + cut(x.title, 50) + (x.due ? ' (' + when(x.due) + ')' : ''); }, 14);
    row('event', 'calendar', function (x) { return x.id + ' ' + cut(x.title, 50) + ' (' + (x.weekly ? 'every ' + A.DAYS[A.weekday(x.date)] : when(x.date)) + span(x) + ')'; }, 14);
    row('workout', 'workouts', function (x) { return x.id + ' ' + when(x.date) + ' ' + cut(x.title, 40); }, 4);
    return lines.join('\n') + '\n' + (chat.length ? '\nBefore this:\n' + before(chat, 2) + '\n' : '') + '\nMessage: ' + text;
  }

  function board(b) {
    var all = things(b), today = b.today, out = [];
    datesOf(b).forEach(function (date) {
      var t = b.eaten.filter(function (x) { return x.date === date; })[0], name = onDay(date, today), g = b.goals;
      var meals = mealsOn(b, all, date, function (x) { return cut(x.name, 40) + (x.grams ? ' ' + round(x.grams) + ' g' : '') + ' (' + Math.round(x.kcal) + ' kcal)'; });
      if (!meals.length) { out.push('Food ' + name + ': nothing logged.' + (date === today ? ' The goal is ' + Math.round(g.kcal) + ' kcal and ' + Math.round(g.protein) + ' g protein.' : '')); return; }
      function left(n, goal, unit) { return Math.round(n) + unit + ' of the ' + Math.round(goal) + unit + ' goal, so ' + (n <= goal ? Math.round(goal - n) + unit + ' left' : 'nothing is left: already ' + Math.round(n - goal) + unit + ' too much'); }
      out.push('Food ' + name + ': ' + (date === today ? left(t.kcal, g.kcal, ' kcal') + '. Protein ' + left(t.protein, g.protein, ' g') : Math.round(t.kcal) + ' kcal, protein ' + Math.round(t.protein) + ' g') +
        '. Carbs ' + Math.round(t.carbs) + ' g, fat ' + Math.round(t.fat) + ' g.');
      out.push(meals.map(function (m) { return cap(m.slot) + ' ' + name + ': ' + m.text + '.'; }).join(' '));
    });
    b.water.forEach(function (w) { out.push('Water ' + onDay(w.date, today) + ': ' + Math.round(w.ml) + ' ml' + (w.date === today ? ' of the ' + Math.round(b.waterGoal) + ' ml goal, so ' + (w.ml < b.waterGoal ? Math.round(b.waterGoal - w.ml) + ' ml left' : 'it is reached') : '') + '.'); });
    out.push('Weight: ' + (b.weight.length ? b.weight.map(function (w) { return round(w.kg) + ' kg on ' + onDay(w.date, today); }).join(', ') : 'never logged') + '.');
    out.push('Tasks to do: ' + (b.tasks.length ? list(b.tasks.map(function (t) { return cut(t.title, 60) + (t.due ? ' (' + (t.due < today ? 'overdue, was due ' : 'due ') + onDay(t.due, today) + ')' : ' (no date)'); }), 12) : 'none') + '.');
    var dates = [];
    b.events.forEach(function (e) { if (dates.indexOf(e.date) === -1) dates.push(e.date); });
    [today, A.addDays(today, 1)].forEach(function (d) { if (dates.indexOf(d) === -1) dates.push(d); });
    dates.sort().slice(0, 12).forEach(function (d) {
      var on = b.events.filter(function (e) { return e.date === d; });
      out.push(cap(near(d, today) ? near(d, today) + ', ' + dayName(d) : dayName(d) + (d > today ? ' (in ' + days(today, d) + ' days)' : '')) + ': ' + (on.length ? list(on.map(function (e) { return (span(e).trim() + ' ' + cut(e.title, 60)).trim(); }), 8) : 'nothing on the calendar') + '.');
    });
    out.push('Workouts: ' + (b.workouts.some(function (w) { return w.date === today; }) ? '' : 'none today. ') + (b.workouts.length ? 'Last: ' + b.workouts.map(function (w) { return onDay(w.date, today) + (w.title ? ' ' + cut(w.title, 30) : '') + (w.sets ? ' (' + cut(w.sets, 160) + ')' : ''); }).join('; ') + '.' : 'Never logged.'));
    return cut2(out, 2600);
  }
  function cut2(lines, max) { var s = ''; for (var i = 0; i < lines.length && s.length + lines[i].length < max; i++) s += lines[i] + '\n'; return s; }

  /* A model this small can't calculate: "15% de 80", "3 x 42,5". */
  function sum(text) {
    var n = '(\\d+(?:[.,]\\d+)?)', low = A.flat(text), m = low.match(new RegExp(n + ' ?% ?(?:de|of) ?' + n)), v = null;
    function f(s) { return parseFloat(s.replace(',', '.')); }
    if (m) v = f(m[1]) * f(m[2]) / 100;
    else if (/^(?:quanto (?:e|sao|da)|what(?:'s| is)|how much is|calcula)\b/.test(low) && (m = low.match(new RegExp(n + ' ?(\\+|-|x|\\*|/|vezes|times|mais|plus|menos|minus|a dividir por|divided by) ?' + n)))) {
      var a = f(m[1]), b = f(m[3]), by = m[2];
      v = /^(\+|mais|plus)$/.test(by) ? a + b : /^(-|menos|minus)$/.test(by) ? a - b : /^(x|\*|vezes|times)$/.test(by) ? a * b : b ? a / b : null;
    }
    return v == null ? '' : '\n[Worked out for you]\n' + m[0] + ' = ' + Math.round(v * 1000) / 1000 + '\n';
  }
  var VERBS = { Added: ['Registei', 'I logged'], Moved: ['Mudei', 'I moved'], Copied: ['Copiei', 'I copied'], Changed: ['Mudei', 'I changed'], Deleted: ['Apaguei', 'I deleted'], 'Ticked off': ['Risquei', 'I ticked off'], 'Taken back': ['Desfiz', 'I undid'] };
  /*
   * What the model reads to answer. kind: 'ask', 'chat', 'done', or 'undone' after an Undo. done: what was just saved or taken back, as lines;
   * waiting: what waits for his tap; note: what to say when nothing could be done.
   */
  function talkText(kind, text, chat, b, done, waiting, note, env) {
    var p = parts(b.today), l = languageOf(text, chat);
    var tongue = l === 'pt' ? 'European Portuguese' : 'English', did = kind !== 'ask' && kind !== 'chat' && !note, back = kind === 'undone';
    if (kind === 'chat' && text.trim().split(/\s+/).length < 3) chat = []; // a hello is no question about what came before
    var known = kind === 'ask' ? sum(text) + until(text, b) + (env ? facts(text, chat, b, env) : '') : '', short = known || NUTRITION.test(A.flat(text));
    var verbs = [];
    (done || []).forEach(function (d) { var v = VERBS[back ? 'Taken back' : d.split(':')[0]]; if (v && verbs.indexOf(v) === -1) verbs.push(v); });
    verbs = verbs.map(function (v) { return '"' + v[l === 'pt' ? 0 : 1] + '"'; }).join(' or ') || (l === 'pt' ? '"Feito"' : '"Done"');
    return '[Dashboard]\nIt is ' + A.DAYS[A.weekday(b.today)] + ' ' + p[2] + ' ' + A.MONTHS[p[1]] + ' ' + p[0] + ', ' + A.clock(b.now) + '.\n' + (kind === 'ask' ? board(b) : '') +
      (chat.length ? '\n[Before this]\n' + before(chat, 4) + '\n' : '') + '\n[Message]\n' + text + '\n' + known +
      (done && done.length ? '\n[' + (back ? 'Undone just now: it is again as it was before' : 'Done just now') + ']\n' + done.slice(0, 8).join('\n') + '\n' : '') +
      (waiting && waiting.length ? '\n[Not done yet: it waits for their tap on a button below]\n' + waiting.slice(0, 5).join('\n') + '\n' : '') +
      (note ? '\n[Nothing was done]\n' + note + '\n' : '') + '\n' +
      (did && done && done.length ? 'Tell them in ' + tongue + ', in one short sentence, what you did, starting with ' + verbs + '.' :
        did ? 'Ask them in ' + tongue + ', in one short sentence, to confirm it below.' : note ? 'Say this to them in ' + tongue + ', in one short sentence.' :
        'Answer in ' + tongue + ', only what they asked, in ' + (short ? 'one short sentence.' : 'one or two short sentences.'));
  }

  /* The model's words, as they may be shown. did: something was done. "" when nothing of it can be used. */
  var CLAIM = /\b(?:(?:ja|agora|acabei de) )?(?:apaguei|apagar o que pediste|registei|mudei|movi|passei|adicionei|acrescentei|juntei|anotei|marquei|removi|eliminei|atualizei|alterei|desfiz)\b|\b(?:i(?:'ve| have| just|'ve just)?|all) (?:now |already )?(?:moved|deleted|logged|added|changed|removed|updated|registered|undid|undone|scheduled)\b|^(?:moved|deleted|logged|changed|undone|ticked off)\b/;
  function spoken(said, did) {
    var s = String(said || '').replace(/<[^>]*>/g, ' ').replace(/[*_`#]+/g, '').replace(/^\s*[-•]\s*/gm, '').replace(/\s+/g, ' ').trim().replace(/^["“](.*)["”]$/, '$1');
    if (!did) s = s.replace(/([.!?]) /g, '$1\n').split('\n').filter(function (x) { return !CLAIM.test(A.flat(x)); }).join(' ').trim();
    return s.slice(0, 900);
  }

  /* ---------- what the model picked, checked ---------- */

  var WHOLE = /\b(comida|refeic\w*|tudo|isto|isso|aquilo|food|meals?|everything|all|eat|ate|eaten|comi|comeste|logged|registei|what i|that|those|them)\b/;
  // Words of a message that names no thing: "muda para 400 g" is about what was just said.
  var VERB = /^(\d+\w*|muda|mudar|mete|poe|passa|troca|change|make|put|move|set|foram|era|eram|foi|sao|gramas?|grams?|register|registar|regista|undo|desfaz|only|just|apenas|apaga|apagar|delete|remove|tira|cancela|esquece|nao|not|was|were|day|dia|segunda|terca|quarta|quinta|sexta|sabado|domingo|\w+day)$/;
  var COPY = /\b(tambem|also|too|as well|copia\w*|copy|repete|repetir|duplica\w*|outra vez|again|o mesmo|same)\b/;
  var THIS_ONE = 'Is this the right one?', SURE = 'Is this right?';

  /* calls: [{name, arguments}]. Returns { entries: [...] }, for the app to carry out; empty when nothing fits. */
  function edits(calls, text, b, env, chat) {
    var r = A.read(text), all = things(b), today = b.today, out = [], low = r.low, earlier = (chat || []).slice(-2).map(function (c) { return c.text; }).join(' ');
    var dates = r.dates.concat(bareDay(text));
    function put(e) { var k = JSON.stringify([e.type, e.data]); if (!out.some(function (o) { return JSON.stringify([o.type, o.data]) === k; })) out.push(e); return e; }
    function saidDays(past) { return dates.map(function (d) { return A.resolve(d, today, past); }); }
    function given(v, past) { var d = v && A.findDates(A.flat(v)).list[0]; return d ? A.resolve(d, today, past) : null; }

    /* Of two that are called the same, the one that was just talked about. */
    function latest(items) {
      return items.map(function (x) { return b.recent && b.recent.indexOf(x.key) === -1 && all.filter(function (o) { return o.kind === x.kind && o.title === x.title && b.recent.indexOf(o.key) !== -1; })[0] || x; })
        .filter(function (x, i, l) { return l.indexOf(x) === i; });
    }
    // All of a day or a meal, only when he says so: "apaga a sopa" is about the soup, and when there is none, about nothing.
    var ALL = /\b(comida|refeic\w*|tudo|todos|todas|food|foods|meals?|everything|all|alimentos)\b/, said1 = env.mentioned ? env.mentioned(text) : [];
    function target(what, day) {
      var t = pick(what, day);
      if (!t.group) t.items = t.unsure && said1.length ? [] : latest(t.items);
      else if (!ALL.test(low) && said1.length && t.items.some(function (x) { return x.kind === 'food'; })) {
        var those = t.items.filter(function (x) { return named(x, text, env); });
        if (!those.length) those = all.filter(function (x) { return x.kind === 'food' && named(x, text, env); });
        t = { items: latest(those) };
      } else if (!ALL.test(low) && !r.meals.length && t.items.length > 1) t.vague = true;
      return t;
    }
    /* What "what" stands for: { group, date } or { items }. */
    function pick(what, day) {
      what = A.flat(what || '');
      var ids = what.match(/\b[faptew]\d+\b/g) || [], items = all.filter(function (x) { return ids.indexOf(x.id) !== -1; }), m = /\b(food|breakfast|lunch|snack|dinner|water|workout|weight)\b/.exec(what);
      if (items.length) {
        var known = items.filter(function (x) { return named(x, text, env); });
        if (known.length) return { items: known };
        // "Apaga isso", "muda para 400 g": whatever the last answer was about.
        var that = /\b(that|it|this|those|them|isso|isto|esse|essa)\b/.test(low) || !words(text).some(function (w) { return !VERB.test(w); }), every = /\b(tudo|all|everything|comida|food|meals?|refeic\w*)\b/.test(low);
        var recent = that && !every ? all.filter(function (x) { return x.key && (b.recent || []).indexOf(x.key) !== -1; }) : [];
        if (recent.length) return { items: recent };
        // He names something else that is there: that one.
        var others = all.filter(function (x) { return x.kind === items[0].kind && named(x, text, env); });
        if (others.length) return { items: [others[0]] };
        // "Undo that and put it on yesterday": what was just talked about.
        var talked = earlier && !every && (that || /\btambem\b/.test(low)) ? all.filter(function (x) { return x.kind === items[0].kind && named(x, earlier, env); }) : [];
        talked = latest(talked);
        var both = talked.filter(function (x) { return items.indexOf(x) !== -1; });
        if (both.length || talked.length === 1) return { items: both.length ? both : talked };
        // "What I ate today": the model names the first of them, he means all.
        var slot = slotIn(items[0].date);
        if (items[0].kind === 'food' && (WHOLE.test(low) || slot)) {
          return { group: slot || 'food', vague: !every && !slot, date: items[0].date, items: all.filter(function (x) { return x.kind === 'food' && x.date === items[0].date && (!slot || x.slot === slot); }) };
        }
        return { items: items, unsure: true };
      }
      if (!m) {
        var byName = all.filter(function (x) { return words(what).length && shares(x.title, what); });
        return { items: byName.slice(0, 1) };
      }
      var date = given(day, true), said = saidDays(true);
      if (!date || said.length && said.indexOf(date) === -1 && date !== today) date = today;
      var kind = SLOTS.indexOf(m[1]) !== -1 ? 'food' : m[1];
      var items2 = all.filter(function (x) { return x.kind === kind && x.date === date && (kind !== 'food' || m[1] === 'food' || x.slot === m[1]); });
      if (!items2.length && kind !== 'food') items2 = all.filter(function (x) { return x.kind === kind; }).slice(0, 1);
      return { group: m[1], date: date, items: items2 };
    }
    // The meal it is about, when he names one that holds something.
    function slotIn(date) { return r.meals.filter(function (s) { return all.some(function (x) { return x.kind === 'food' && x.date === date && x.slot === s; }); })[0]; }

    /* The day something goes to. His words win; a day that he never wrote is only a guess. */
    function goal(v, now, past) {
      var model = given(v, past), said = saidDays(past).filter(function (d) { return d !== now; });
      if (said.length) return { date: said.indexOf(model) !== -1 ? model : said[said.length - 1] };
      return model && model !== now ? { date: model, guess: true } : { date: null };
    }

    calls.forEach(function (c) {
      var a = c.arguments || {}, t, x;
      // "Change it to 400 g" is not about a day or a meal.
      if (c.name === 'move' && !dates.length && !r.meals.length && /\d ?(g|gr|gramas?|grams?|ml|kg)\b/.test(low)) { c = { name: 'change', arguments: { id: a.what } }; a = c.arguments; }
      // "Remove everything I ate yesterday" is no move either.
      if (c.name === 'move' && r.deleting && !/\b(move|put|transfer|undo|desfaz|muda|passa|mete|poe|para|to)\b/.test(low)) { c = { name: 'delete', arguments: { what: a.what, day: a.from } }; a = c.arguments; }
      if (c.name === 'move') {
        t = target(a.what, a.from);
        // "That was all yesterday": the day he names is where it goes, and it is on today's page now.
        var one = saidDays(true);
        if (t.group && one.length === 1 && one[0] === t.date && t.date < today && !COPY.test(low) && !/\b(de ontem|from yesterday|yesterday'?s)\b/.test(low)) {
          t.items = all.filter(function (x) { return x.date === today && t.items.some(function (o) { return o.kind === x.kind; }) && (SLOTS.indexOf(t.group) === -1 || x.slot === t.group); });
          a = Object.assign({}, a, { to: t.date });
        }
        var logs = t.items.filter(function (i) { return /food|water|workout/.test(i.kind); });
        if (SLOTS.indexOf(a.to) !== -1 && !a.to_meal) a.to_meal = a.to; // it mixes these up
        var toSlot = r.meals.filter(function (s) { return s === a.to_meal; })[0] || (SLOTS.indexOf(a.to_meal) !== -1 && !dates.length && r.meals.length ? r.meals[r.meals.length - 1] : null);
        // One move for each day that things come from.
        logs.map(function (i) { return i.date; }).filter(function (d, i, l) { return l.indexOf(d) === i; }).forEach(function (from) {
          var g = goal(a.to, from, true), here = logs.filter(function (i) { return i.date === from; }), slot = toSlot;
          // "the dinner was yesterday" names where it is, not where it goes.
          if (slot && g.date && here.every(function (i) { return i.slot === slot; })) slot = null;
          if (!g.date && !slot) return;
          // "That was yesterday, not today" doesn't move yesterday's to today as well.
          if (out.some(function (o) { return o.type === 'move' && o.data.date === from && o.data.from === g.date; })) return;
          var food = here.filter(function (i) { return i.kind === 'food'; }), e = {
            type: COPY.test(low) && food.length ? 'copy' : 'move', data: { from: from, date: g.date || from, food: !!food.length, water: here.some(function (i) { return i.kind === 'water'; }), workouts: here.some(function (i) { return i.kind === 'workout'; }),
              foods: food.map(function (i) { return i.key; }), sessions: here.filter(function (i) { return i.kind === 'workout'; }).map(function (i) { return i.key; }) }
          };
          if (slot) e.data.toSlot = slot;
          if (t.unsure) e.hold = THIS_ONE; else if (g.guess && !(e.type === 'copy' && g.date === today) || g.date > today) e.hold = g.date > today ? 'That day hasn’t come yet. Move it there?' : SURE;
          put(e);
        });
        t.items.filter(function (i) { return /task|event/.test(i.kind); }).slice(0, 5).forEach(function (i) {
          var g = goal(a.to, i.date, false);
          if (g.date) change(i, i.kind === 'task' ? { due: g.date } : { date: g.date }, t.unsure ? THIS_ONE : g.guess ? SURE : null);
        });
      } else if (c.name === 'change') {
        t = target(a.id); x = t.items[0];
        if (!x) return;
        var hold = t.unsure || t.group ? THIS_ONE : null, n = Number(a.amount);
        if (x.kind === 'food' || x.kind === 'water' || x.kind === 'weight') {
          if (/\b(metade|half)\b/.test(low) && x.kind !== 'weight') n = (x.grams || x.ml) / 2;
          else if (/\b(dobro|double)\b/.test(low) && x.kind !== 'weight') n = (x.grams || x.ml) * 2;
          else if (!r.numbers.some(function (v) { return v === n || v * 1000 === n; })) { // read wrong, or never said
            var written = r.numbers.filter(function (v) { return low.indexOf(String(v).replace('.', ',')) !== -1 || low.indexOf(String(v)) !== -1; });
            if (!written.length) { if (!(n > 0)) return; hold = hold || SURE; } else n = written[written.length - 1];
          }
          if (!(n > 0)) return;
          if (x.kind === 'food') {
            // "3 eggs" are pieces, unless he wrote grams.
            if (n <= 12 && !new RegExp('\\b' + String(n).replace('.', '[.,]') + ' ?(g|gr|grams?|gramas?|ml|kg)\\b').test(low)) { var hit = env.findFood(x.name, 'piece')[0]; if (hit && hit.food) n = env.gramsFor(hit.food, n, '', hit.grams); }
            change(x, { grams: n }, hold || (n > 3000 ? SURE : null));
          } else change(x, x.kind === 'water' ? { ml: n < 20 ? n * 1000 : n } : { kg: n }, hold);
          return;
        }
        var set = {}, time = r.times[r.times.length - 1], start = time ? time.start : valid(a.start), end = time ? time.end : valid(a.end), g2 = goal(null, x.date, false);
        if (x.kind === 'event' && start && start !== x.start) {
          set.start = start;
          set.end = end || (x.start && x.end ? A.clock((A.mins(start) + A.mins(x.end) - A.mins(x.start) + 1440) % 1440) : x.end || null);
        } else if (x.kind === 'event' && end && end !== x.end) set.end = end;
        if (g2.date) set[x.kind === 'task' ? 'due' : 'date'] = g2.date;
        // A new name has to be his own words, and not only what the thing is called already.
        if (a.title && A.flat(a.title) !== A.flat(x.title) && words(a.title).some(function (w) { return !shares(x.title, w); }) && words(a.title).every(function (w) { return shares(w, text) || shares(w, x.title); })) set.title = cut(a.title, 120);
        if (Object.keys(set).length && x.kind !== 'workout') change(x, set, hold);
      } else if (c.name === 'delete') {
        t = target(a.what, a.day);
        // "Apaga o jantar" leaves the breakfast.
        if (t.group === 'food' && r.meals.length) t.items = t.items.filter(function (i) { return r.meals.indexOf(i.slot) !== -1; });
        // To delete, he has to have said so.
        var said = r.deleting || low.length < 40 && A.read(earlier).deleting || /\b(esquece|forget|fora|off|sem|without|nao (?:comi|bebi|fiz)|didn'?t|cancel\w*|drop|scrap|retir\w*)\b/.test(low);
        t.items.slice(0, 60).forEach(function (i) {
          var e = { type: 'delete', data: { kind: i.kind, id: i.key || '', title: i.title, date: i.date || null } };
          if (i.kind === 'food') e.data.slot = i.slot;
          if (t.unsure || t.vague || !said) e.hold = said ? THIS_ONE : 'Delete this?';
          else if (i.weekly) e.hold = 'This repeats every week. Delete all of them?';
          put(e);
        });
      } else if (c.name === 'complete_task') {
        t = target(a.id); x = t.items.filter(function (i) { return i.kind === 'task'; })[0];
        // "Put the rent on Friday" is no "done".
        var later = x && saidDays(false).filter(function (d) { return d >= today && d !== x.date; })[0];
        if (later && !/\b(ja|already|done|finished|did|paid|paguei|entreguei|fiz|feito|feita|acabei|comprei)\b/.test(low)) change(x, { due: later }, null);
        else if (x) { var d = put({ type: 'done', data: { id: x.key, title: x.title } }); if (t.unsure) d.hold = 'Did you finish this?'; }
      }
    });

    function valid(v) { return /^([01]\d|2[0-3]):[0-5]\d$/.test(v || '') ? v : null; }
    function change(x, set, hold) {
      var e = { type: 'change', data: { kind: x.kind, id: x.key || '', title: x.title, date: x.date || null, set: set } };
      if (x.slot) e.data.slot = x.slot;
      // For the line in the chat: how it was.
      e.data.was = { grams: x.grams, ml: x.ml, kg: x.kg, title: x.title, due: x.due, date: x.date, start: x.start, end: x.end };
      Object.keys(e.data.was).forEach(function (k) { if (!(k in set) || e.data.was[k] == null) delete e.data.was[k]; });
      if (hold) e.hold = hold; else if (x.weekly && (set.date || set.start)) e.hold = 'This repeats every week. Change all of them?';
      put(e);
    }
    // When it points at everything, it has understood nothing.
    if (out.filter(function (e) { return e.hold === THIS_ONE; }).length > 3) out = out.filter(function (e) { return e.hold !== THIS_ONE; });
    return { entries: out };
  }

  root.TutorAssistant = { setups: setups, daysIn: daysIn, language: language, languageOf: languageOf, sortText: sortText, sorted: sorted, editText: editText, edits: edits, talkText: talkText, spoken: spoken, whole: whole, bareFood: bareFood, meant: meant, guessed: guessed, things: things };
})(typeof window !== 'undefined' ? window : globalThis);
