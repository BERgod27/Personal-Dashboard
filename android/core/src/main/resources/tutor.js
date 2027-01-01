// The app's side of the website's checks for Ask tutor. TutorRules.kt runs js/tutor-actions.js with the lists of
// names (modules/meals/food-names.js, modules/workouts/exercise-names.js), and js/tutor-assistant.js around them, and
// calls these: JSON in, JSON out.
var Tutor = (function () {
  'use strict';
  var A = TutorActions, S = TutorAssistant, library = [], foods = [];

  // What context() in js/tutor-data.js finds in the page, the app sends along. The functions are added here.
  function env(e) {
    e.findFood = function (text, unit) { return MealFoodNames.findAll(text, foods, unit); };
    e.mentioned = function (text) { return MealFoodNames.mentioned(text, foods); };
    e.gramsFor = MealFoodNames.gramsFor;
    e.findExercise = function (name) { return WorkoutExerciseNames.find(name, e.used, library); };
    return e;
  }

  return {
    /* The exercise library. Returns what the model is told. */
    setup: function (q) { library = q; return Object.assign({ log: { system: A.SYSTEM, tools: A.TOOLS } }, S.setups()); },
    /* The foods and saved meals to choose from. */
    foods: function (q) { foods = q; return null; },
    plan: function (q) {
      return q.before ? A.planOn(q.calls, q.text, env(q.env), q.said, q.before) : A.plan(q.calls, q.text, env(q.env), q.said);
    },
    /* follow() names the entries to take back; the app gets their places in q.past, as [message, entry]. */
    follow: function (q) {
      var next = A.follow(q.text, q.past, env(q.env));
      if (next && next.undo) next.undo = next.undo.map(function (entry) {
        for (var i = 0; i < q.past.length; i++) {
          var at = (q.past[i].entries || []).indexOf(entry);
          if (at !== -1) return [i, at];
        }
      });
      return next;
    },
    /* The steps of js/tutor-assistant.js. q: { text, chat, board, env }, and what each needs more. */
    days: function (q) { return S.daysIn(q.text, q.today); },
    sortText: function (q) { return S.sortText(q.text, q.chat, q.board, env(q.env)); },
    sorted: function (q) { return S.sorted(q.word, q.text, q.board, env(q.env), q.chat); },
    editText: function (q) { return S.editText(q.text, q.chat, q.board); },
    edits: function (q) { return S.edits(q.calls, q.text, q.board, env(q.env), q.chat).entries; },
    talkText: function (q) { return S.talkText(q.kind, q.text, q.chat, q.board, q.done, q.waiting, q.note, env(q.env)); },
    whole: function (q) { return S.whole(q.text, q.chat, env(q.env)); },
    bareFood: function (q) { return S.bareFood(q.text, env(q.env)); },
    meant: function (q) { return S.meant(q.text, q.entry, env(q.env)); },
    guessed: function (q) { return S.guessed(q.said, q.entry); },
    spoken: function (q) { return S.spoken(q.said, q.did); },
    /* What a message that makes no sense alone may take from the one before it. */
    goOn: function (q) { return A.mayGoOn(q.text, q.last) ? A.beforeOf(q.last) : null; }
  };
})();
function call(name, json) { return JSON.stringify(Tutor[name](JSON.parse(json))); }
