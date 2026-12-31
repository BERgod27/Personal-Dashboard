// The app's side of the website's checks for Ask tutor. TutorRules.kt runs js/tutor-actions.js with the lists of
// names (modules/meals/food-names.js, modules/workouts/exercise-names.js) and calls these: JSON in, JSON out.
var Tutor = (function () {
  'use strict';
  var A = TutorActions, library = [], foods = [];

  // What context() in js/tutor-data.js finds in the page, the app sends along. The functions are added here.
  function env(e) {
    e.findFood = function (text, unit) { return MealFoodNames.findAll(text, foods, unit); };
    e.gramsFor = MealFoodNames.gramsFor;
    e.findExercise = function (name) { return WorkoutExerciseNames.find(name, e.used, library); };
    return e;
  }

  return {
    /* The exercise library. Returns what the model is told. */
    setup: function (q) { library = q; return { system: A.SYSTEM, tools: A.TOOLS }; },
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
    /* What a message that makes no sense alone may take from the one before it. */
    goOn: function (q) { return A.mayGoOn(q.text, q.last) ? A.beforeOf(q.last) : null; }
  };
})();
function call(name, json) { return JSON.stringify(Tutor[name](JSON.parse(json))); }
