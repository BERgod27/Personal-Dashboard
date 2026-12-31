/*
 * Ask tutor, the part that reads and writes the app's own data:
 *   context()      what the checks in tutor-actions.js need to know about today
 *   move(q)        an entry for what goes to another day, or a sentence when there is nothing to move
 *   apply(entry)   saves one entry and returns what undo needs, as plain data the chat can keep
 *   undo(entry)    takes it back, also after a reload
 *   describe(entry)  how an entry reads in the chat
 *   answer(show)   "what do I have tomorrow?", from what is saved, without the model
 */
(function () {
  'use strict';

  var A = window.TutorActions;
  function meals() { return window.PDModules && window.PDModules.meals; }
  function list(n, one, many) { return n + ' ' + (n === 1 ? one : many || one + 's'); }
  function short(n) { return String(Math.round(n * 10) / 10); }

  /* ---------- workouts: kept in the planner's document, see modules/workouts/register.js ---------- */

  function workouts() {
    var W = window.DashboardModules && window.DashboardModules.workouts;
    var saved = Store.get().modules.workout || null;
    return W ? W.normalize(saved && JSON.parse(JSON.stringify(saved))) : saved || { version: 1, unit: 'kg', sessions: [] };
  }
  function saveWorkouts(w) { Store.update(function (d) { d.modules.workout = w; }); }
  // The Workouts page rewrites a day's sets when he edits it, and then no minutes are 0 minutes.
  function sameSet(a, b) { return ['reps', 'weight', 'km', 'min'].every(function (k) { return (a[k] || 0) === (b[k] || 0); }); }

  // Sets go into that day's workout, or start one.
  function addSets(date, name, sets) {
    var w = workouts();
    var s = w.sessions.filter(function (x) { return x.date === date; }).sort(function (a, b) { return (b.createdAt || 0) - (a.createdAt || 0); })[0];
    if (!s) w.sessions.push(s = { id: Store.uid(), date: date, title: '', notes: '', exercises: [], createdAt: Date.now() });
    var ex = s.exercises.filter(function (x) { return x.name.toLowerCase() === name.toLowerCase(); })[0];
    if (!ex) s.exercises.push(ex = { name: name, sets: [] });
    ex.sets = ex.sets.concat(sets);
    saveWorkouts(w);
    return { session: s.id, name: ex.name, sets: sets };
  }
  function takeSets(u) {
    var w = workouts(), s = w.sessions.filter(function (x) { return x.id === u.session; })[0];
    var ex = s && s.exercises.filter(function (x) { return x.name === u.name; })[0];
    if (!ex) return;
    u.sets.forEach(function (st) {
      for (var i = ex.sets.length - 1; i >= 0; i--) if (sameSet(ex.sets[i], st)) { ex.sets.splice(i, 1); return; }
    });
    if (!ex.sets.length) s.exercises.splice(s.exercises.indexOf(ex), 1);
    if (!s.exercises.length) w.sessions.splice(w.sessions.indexOf(s), 1);
    saveWorkouts(w);
  }

  /* ---------- what the checks need to know ---------- */

  function context() {
    var now = new Date(), today = D.ymd(now), m = meals(), w = workouts(), used = [];
    w.sessions.slice().reverse().forEach(function (s) {
      s.exercises.forEach(function (x) { if (used.indexOf(x.name) === -1) used.push(x.name); });
    });
    var body = m && m.summary(today).body;
    return {
      today: today, now: now.getHours() * 60 + now.getMinutes(),
      tasks: Store.get().tasks.filter(function (t) { return !t.done; })
        .sort(function (a, b) { return (a.due || '9').localeCompare(b.due || '9'); })
        .map(function (t) { return { id: t.id, title: t.title }; }),
      glass: m ? m.glassSize() : 250,
      unit: w.unit === 'lb' ? 'lb' : 'kg',
      weight: body ? body.weight : null,
      findFood: function (text, unit) { return m ? m.findFoods(text, unit) : [{ text: text, options: [] }]; },
      gramsFor: window.MealFoodNames.gramsFor,
      findExercise: function (name) { return window.WorkoutExerciseNames.find(name, used, (window.WorkoutExercises || {}).list); }
    };
  }

  /* ---------- from one day to another ---------- */

  function foodToMove(d) {
    if (!d.food || !meals()) return [];
    var names = d.names && d.names.map(A.flat);
    return meals().logged(d.from).filter(function (e) { return (!d.slot || e.slot === d.slot) && (!names || names.indexOf(A.flat(e.name)) !== -1); });
  }
  function waterToMove(d) { return d.water && meals() ? meals().summary(d.from).water : 0; }
  function workoutsToMove(d) { return d.workouts ? workouts().sessions.filter(function (s) { return s.date === d.from; }) : []; }
  function setDate(ids, from, to) {
    var w = workouts();
    w.sessions.forEach(function (s) { if (ids.indexOf(s.id) !== -1 && s.date === from) s.date = to; });
    saveWorkouts(w);
  }
  // What moveOf() in tutor-actions.js asked for, as an entry for the chat; or, when there is nothing to move, a sentence.
  function move(q) {
    var d = Object.assign({}, q.move), parts = [], food = foodToMove(d), water = waterToMove(d), sessions = workoutsToMove(d);
    if (food.length) parts.push(food.length > 3 ? list(food.length, 'food') : food.map(function (e) { return e.name; }).join(', '));
    if (water) parts.push(water + ' ml of water');
    if (sessions.length) parts.push(sessions.length > 1 ? list(sessions.length, 'workout') : sessions[0].title || 'Workout');
    if (!parts.length) {
      var what = d.names ? d.names[0] : d.slot ? A.SLOT_NAMES[d.slot].toLowerCase() : d.workouts ? 'workout' : d.food ? 'food' : 'water';
      return { say: 'There is no ' + what + ' logged ' + dayName(d.from) + ', so nothing was moved.' };
    }
    d.title = parts.join(' and ');
    return { entry: Object.assign({ type: 'move', data: d }, q.hold ? { hold: q.hold } : {}) };
  }

  /* ---------- saving and taking back ---------- */

  function category(title) { return Dashboard.parseQuick(title, D.today()).category; }
  function removeFrom(key, id) { Store.update(function (d) { d[key] = d[key].filter(function (x) { return x.id !== id; }); }); }
  function tick(id, done) {
    Store.update(function (d) {
      d.tasks.forEach(function (t) { if (t.id === id) { t.done = done; t.doneAt = done ? new Date().toISOString() : null; } });
    });
  }

  var SAVE = {
    food: function (d) { return { ids: meals().logFood(d.date, d.slot, d.food, d.grams) }; },
    water: function (d) { meals().addWater(d.ml, d.date); return {}; },
    weight: function (d) { return { before: meals().setWeight(d.kg, d.date) }; },
    sets: function (d) {
      var sets = [];
      for (var i = 0; i < d.sets; i++) sets.push({ reps: d.reps, weight: d.weight });
      return addSets(d.date, d.exercise, sets);
    },
    cardio: function (d) {
      var set = {}, miles = workouts().unit === 'lb';
      if (d.km) set.km = miles ? Math.round(d.km / 1.609344 * 100) / 100 : d.km;
      if (d.min) set.min = d.min;
      return addSets(d.date, d.exercise, [set]);
    },
    task: function (d) {
      var id = Store.uid();
      Store.update(function (all) {
        all.tasks.push({ id: id, title: d.title, due: d.due || null, done: false, doneAt: null, category: category(d.title), notes: '', created: new Date().toISOString() });
      });
      return { id: id };
    },
    done: function (d) { tick(d.id, true); return {}; },
    event: function (d) {
      var id = Store.uid();
      Store.update(function (all) {
        all.events.push({ id: id, title: d.title, date: d.date, start: d.start || null, end: d.end || null, category: category(d.title), weekly: !!d.weekly, notes: '' });
      });
      return { id: id };
    },
    move: function (d) {
      var places = {}, u = {}, food = foodToMove(d), water = waterToMove(d), sessions = workoutsToMove(d);
      if (food.length) {
        food.forEach(function (e) { places[e.id] = d.toSlot || e.slot; });
        meals().moveLogged(d.from, d.date, places);
        u.food = food.map(function (e) { return [e.id, e.slot]; });
      }
      if (water) { meals().addWater(-water, d.from); meals().addWater(water, d.date); u.water = water; }
      if (sessions.length) { u.sessions = sessions.map(function (s) { return s.id; }); setDate(u.sessions, d.from, d.date); }
      return u;
    }
  };
  var UNDO = {
    food: function (d, u) { meals().removeLogged(u.ids); },
    move: function (d, u) {
      var places = {}, water = u.water ? Math.min(u.water, meals().summary(d.date).water) : 0;
      (u.food || []).forEach(function (x) { places[x[0]] = x[1]; });
      if (u.food) meals().moveLogged(d.date, d.from, places);
      if (water) { meals().addWater(-water, d.date); meals().addWater(water, d.from); }
      if (u.sessions) setDate(u.sessions, d.date, d.from);
    },
    water: function (d) { meals().addWater(-d.ml, d.date); },
    weight: function (d, u) {
      var now = meals().setWeight(u.before, d.date);
      if (Math.abs(now - d.kg) >= 0.1) meals().setWeight(now, d.date); // he has corrected it since: that one stays
    },
    sets: function (d, u) { takeSets(u); },
    cardio: function (d, u) { takeSets(u); },
    task: function (d, u) { removeFrom('tasks', u.id); },
    done: function (d) { tick(d.id, false); },
    event: function (d, u) { removeFrom('events', u.id); }
  };
  function apply(e) { e.undo = SAVE[e.type](e.data); e.state = 'saved'; delete e.hold; return e; }
  function undo(e) { if (e.state === 'saved') { UNDO[e.type](e.data, e.undo || {}); e.state = 'undone'; } return e; }

  /* ---------- words for the chat ---------- */

  // today, tomorrow, "Fri 1 Jan", with the year only when it is far off.
  function dayName(date) {
    var today = D.today();
    if (date === today) return 'today';
    if (date === D.addDays(today, 1)) return 'tomorrow';
    if (date === D.addDays(today, -1)) return 'yesterday';
    var d = D.parse(date);
    return A.DAYS[D.weekday(date)].slice(0, 3) + ' ' + d.getDate() + ' ' + A.MONTHS[d.getMonth()].slice(0, 3) + (Math.abs(d - D.parse(today)) > 300 * 864e5 ? ' ' + date.slice(0, 4) : '');
  }
  function cardioText(km, min, unit) {
    return [km ? short(km) + ' ' + (unit || 'km') : '', min ? short(min) + ' min' : ''].filter(Boolean).join(' in ');
  }
  // { title, detail }: what was saved and where, so a wrong entry is easy to spot.
  function describe(e) {
    var d = e.data, on = d.date && d.date !== D.today() ? ' · ' + dayName(d.date) : '';
    switch (e.type) {
      case 'food': return { title: d.name, detail: (d.grams ? short(d.grams) + (d.unit === 'ml' ? ' ml' : ' g') + ' · ' + d.kcal + ' kcal · ' : '') + A.SLOT_NAMES[d.slot] + on };
      case 'water': return { title: 'Water', detail: d.ml + ' ml' + on };
      case 'weight': return { title: 'Weight', detail: short(d.kg) + ' kg' + on };
      case 'sets': return { title: d.exercise, detail: d.sets + ' × ' + (d.reps || '?') + (d.weight ? ' at ' + short(d.weight) + ' ' + workouts().unit : '') + on };
      case 'cardio': return { title: d.exercise, detail: (cardioText(d.km, d.min) || 'Workout') + on };
      case 'task': return { title: d.title, detail: 'Task' + (d.due ? ' · due ' + dayName(d.due) : ' · no date') };
      case 'done': return { title: d.title, detail: 'Ticked off' };
      case 'move':
        var there = d.toSlot ? A.SLOT_NAMES[d.toSlot] : '', here = d.slot ? A.SLOT_NAMES[d.slot] : '', same = d.from === d.date;
        return { title: d.title, detail: 'From ' + (same ? here || dayName(d.from) : (here ? here + ' ' : '') + dayName(d.from)) + ' to ' + (there + (same ? '' : ' ' + dayName(d.date))).trim() };
      case 'event': return { title: d.title, detail: (d.weekly ? 'Every ' + A.DAYS[D.weekday(d.date)] + ' from ' + dayName(d.date) : cap(dayName(d.date))) + (d.start ? ' · ' + d.start + ' to ' + d.end : ' · all day') };
    }
  }
  function cap(s) { return s.charAt(0).toUpperCase() + s.slice(1); }

  /* ---------- look-ups, answered from what is saved ---------- */

  function answer(q) {
    var today = D.today(), date = q.date || today, m = meals();
    var out = { title: '', rows: [], page: 'today' };
    function row(text, detail) { out.rows.push({ title: text, detail: detail || '' }); }
    function events(day, named) {
      Dashboard.eventsFor(day).forEach(function (e) { row(e.title, (named ? cap(dayName(day)) + ' · ' : '') + (e.start ? e.start + (e.end ? ' to ' + e.end : '') : 'all day')); });
    }
    function due(from, to) {
      var seen = {};
      for (var day = from; day <= to; day = D.addDays(day, 1)) {
        Dashboard.tasksFor(day).forEach(function (t) {
          if (t.done || seen[t.id] || !t.due) return;
          seen[t.id] = 1;
          row(t.title, (t.due < today ? 'Overdue, was due ' : 'Due ') + dayName(t.due));
        });
      }
    }
    var week = q.next ? D.addDays(today, 7 - D.weekday(today)) : today;

    if (q.what === 'tasks') {
      out.title = 'Open tasks'; out.empty = 'No open tasks.';
      Store.get().tasks.filter(function (t) { return !t.done && (!q.date || (t.due && t.due <= date)); })
        .sort(function (a, b) { return (a.due || '9').localeCompare(b.due || '9'); })
        .forEach(function (t) { row(t.title, !t.due ? 'No date' : (t.due < today ? 'Overdue, was due ' : 'Due ') + dayName(t.due)); });
    } else if (q.what === 'deadlines') {
      out.title = q.date ? 'Due ' + dayName(date) : q.next ? 'Due next week' : 'Due in the next 7 days';
      out.empty = 'Nothing is due then.';
      if (q.date) due(date, date); else due(week, D.addDays(week, q.next ? 6 : 7));
    } else if (q.what === 'exams') {
      out.title = 'Next exams'; out.empty = 'I can’t find any exams on your schedule.'; out.page = 'uni';
      for (var i = 0; i < 120 && out.rows.length < 5; i++) {
        var day = D.addDays(q.date || today, i);
        Dashboard.eventsFor(day).forEach(function (e) {
          if (/\b(exam|exame|teste|test|frequ[eê]ncia|midterm|recurso)\b/i.test(e.title + ' ' + (e.notes || ''))) row(e.title, cap(dayName(day)) + (e.start ? ' · ' + e.start : ''));
        });
      }
    } else if (q.what === 'food' && m) {
      var s = m.summary(date), eaten = m.logged(date);
      out.title = 'Eaten ' + dayName(date); out.page = 'meals'; out.empty = 'Nothing logged ' + dayName(date) + '.';
      if (eaten.length) {
        row(s.kcal + ' of ' + Math.round(s.goals.kcal) + ' kcal', s.protein + ' g protein · ' + s.carbs + ' g carbs · ' + s.fat + ' g fat');
        eaten.forEach(function (e) { row(e.name, A.SLOT_NAMES[e.slot] + ' · ' + Math.round(e.kcal) + ' kcal' + (e.grams ? ' · ' + short(e.grams) + ' g' : '')); });
      }
    } else if (q.what === 'water' && m) {
      var w = m.summary(date);
      out.title = 'Water ' + dayName(date); out.page = 'meals';
      row(w.water + ' ml', 'Goal ' + Math.round(w.goals.water || 2000) + ' ml');
    } else if (q.what === 'weight' && m) {
      var b = m.summary(date).body;
      out.title = 'Weight'; out.page = 'meals'; out.empty = 'No weight logged yet.';
      if (b) row(short(b.weight) + ' kg', cap(dayName(b.weightDate)) + (b.kgPerWeek != null ? ' · ' + (b.kgPerWeek > 0 ? '+' : '') + b.kgPerWeek + ' kg a week' : ''));
    } else if (q.what === 'workouts') {
      var data = workouts(), all = data.sessions.slice().sort(function (x, y) { return y.date.localeCompare(x.date); });
      var pick = q.date ? all.filter(function (x) { return x.date === date; }) : all.slice(0, 1);
      out.title = q.date ? 'Workout ' + dayName(date) : pick[0] ? 'Last workout, ' + dayName(pick[0].date) : 'Workouts';
      out.page = 'workouts'; out.empty = q.date ? 'No workout logged ' + dayName(date) + '.' : 'No workouts logged yet.';
      pick.forEach(function (x) { x.exercises.forEach(function (ex) { row(ex.name, setsText(ex.sets, data.unit)); }); });
    } else {
      out.title = q.week && !q.date ? (q.next ? 'Next week' : 'The next 7 days') : cap(dayName(date));
      out.empty = 'Nothing on your schedule and nothing due.';
      if (q.week && !q.date) { for (var n = 0; n < 7; n++) events(D.addDays(week, n), true); due(week, D.addDays(week, 6)); }
      else { events(date); due(date, date); }
    }
    return out;
  }
  function setsText(sets, unit) {
    var out = [];
    sets.forEach(function (st) {
      var t = st.km || st.min ? cardioText(st.km, st.min, unit === 'lb' ? 'mi' : 'km') : st.reps + (st.weight ? ' at ' + short(st.weight) + ' ' + unit : ''), last = out[out.length - 1];
      if (last && last.t === t) last.n++; else out.push({ t: t, n: 1 });
    });
    return out.map(function (x) { return (x.n > 1 ? x.n + ' × ' : '') + x.t; }).join(', ');
  }

  window.TutorData = { context: context, move: move, apply: apply, undo: undo, describe: describe, answer: answer, dayName: dayName };
})();
