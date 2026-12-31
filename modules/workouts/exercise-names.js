/*
 * What people call the exercises: "supino", "bench" and "bench press" are all Bench press.
 *
 * The tracker knows each exercise by one English name, and history, records and charts go by it.
 * Ask tutor (js/tutor-actions.js) uses this to file "supino 4x8 com 70" under Bench press.
 * The names on the left are the popular ones at the top of the library in workouts.js.
 * Pure functions: tests run them in Node.
 */
(function (root) {
  'use strict';

  var NAMES = {
    'Bench press': 'bench|flat bench|barbell bench press|supino|supino reto|supino plano|supino com barra',
    'Incline bench press': 'incline bench|incline press|incline barbell press|supino inclinado',
    'Dumbbell bench press': 'dumbbell bench|dumbbell press|db bench|db press|supino com halteres',
    'Incline dumbbell press': 'incline db press|incline dumbbell bench press|supino inclinado com halteres',
    'Chest fly': 'fly|pec fly|pec deck|peck deck|dumbbell fly|aberturas|crucifixo|voador',
    'Cable crossover': 'crossover|cable fly|cruzamento de cabos|cruzamento na polia',
    'Push-up': 'pushup|press up|flexao|flexoes de bracos',
    'Chest press': 'machine chest press|machine press|prensa de peito|supino na maquina',
    'Deadlift': 'conventional deadlift|barbell deadlift|peso morto|levantamento terra',
    'Pull-up': 'pullup|elevacoes|elevacoes na barra|barra fixa',
    'Chin-up': 'chinup|elevacoes supinadas',
    'Lat pulldown': 'pulldown|lat pull down|pull down|puxada|puxada alta|puxada frontal|puxador',
    'Barbell row': 'row|bent over row|pendlay row|remada|remada com barra|remada curvada',
    'Dumbbell row': 'one arm row|single arm row|db row|remada com halter|remada unilateral|serrote',
    'Seated cable row': 'cable row|seated row|remada sentada|remada baixa|remada na polia|remada no cabo',
    'T-bar row': 't bar|remada cavalinho|remada t',
    'Back extension': 'hyperextension|extensao lombar|hiperextensao|lombares',
    'Overhead press': 'ohp|shoulder press|military press|barbell shoulder press|press militar|press de ombros|desenvolvimento|desenvolvimento militar|desenvolvimento de ombros',
    'Dumbbell shoulder press': 'db shoulder press|seated dumbbell press|dumbbell overhead press|desenvolvimento com halteres|press de ombros com halteres',
    'Lateral raise': 'side raise|side lateral raise|dumbbell lateral raise|elevacao lateral|laterais',
    'Cable lateral raise': 'elevacao lateral na polia|elevacao lateral no cabo',
    'Front raise': 'elevacao frontal|dumbbell front raise',
    'Rear delt fly': 'reverse fly|rear delt|rear delt raise|deltoide posterior|passaro|aberturas invertidas',
    'Arnold press': 'arnold',
    'Face pull': 'rope face pull',
    'Shrug': 'dumbbell shrug|barbell shrug|encolhimento|encolhimento de ombros|trapezio',
    'Barbell curl': 'ez bar curl|bicep curl with barbell|curl com barra|rosca direta',
    'Dumbbell curl': 'curl|bicep curl|biceps curl|biceps|bicep|curl de biceps|curl com halteres|rosca|rosca com halteres',
    'Hammer curl': 'curl martelo|rosca martelo|martelo',
    'Preacher curl': 'curl scott|banco scott|rosca scott',
    'Cable curl': 'curl na polia|curl no cabo|cable bicep curl',
    'Incline dumbbell curl': 'incline curl|curl inclinado',
    'Triceps pushdown': 'pushdown|tricep pushdown|rope pushdown|triceps rope|triceps|tricep|triceps na polia|triceps na corda|triceps corda|triceps com corda',
    'Skull crusher': 'skullcrusher|lying triceps extension|triceps testa',
    'Overhead triceps extension': 'overhead extension|overhead tricep extension|tricep extension|triceps extension|triceps frances|extensao de triceps',
    'Close-grip bench press': 'close grip bench|supino fechado|supino pega fechada',
    'Dips': 'dip|chest dip|triceps dip|bar dip|fundos|paralelas|mergulhos',
    'Wrist curl': 'curl de punho|flexao de punho',
    "Farmer's walk": 'farmer walk|farmers walk|farmer carry|farmers carry',
    'Plank': 'prancha|front plank',
    'Crunch': 'abs|abdominal|abdominais',
    'Hanging leg raise': 'leg raise|knee raise|hanging knee raise|elevacao de pernas',
    'Cable crunch': 'abdominais na polia',
    'Russian twist': 'rotacao russa',
    'Ab wheel rollout': 'ab wheel|ab roller|rollout|roda abdominal',
    'Squat': 'back squat|barbell squat|agachamento|agachamento livre|agachamento com barra',
    'Front squat': 'agachamento frontal',
    'Leg press': 'prensa|prensa de pernas|press de pernas',
    'Leg extension': 'quad extension|extensao de pernas|extensora|cadeira extensora',
    'Walking lunge': 'lunge|afundo|afundos|passada|passadas',
    'Bulgarian split squat': 'bulgarian|bulgarian squat|split squat|agachamento bulgaro|bulgaro',
    'Hack squat': 'hack|agachamento hack',
    'Goblet squat': 'goblet|agachamento goblet',
    'Romanian deadlift': 'rdl|stiff|stiff leg deadlift|peso morto romeno',
    'Lying leg curl': 'leg curl|hamstring curl|curl femoral|curl de pernas|flexao de pernas|mesa flexora',
    'Seated leg curl': 'cadeira flexora|curl femoral sentado|leg curl sentado',
    'Good morning': 'barbell good morning',
    'Nordic curl': 'nordic|nordic hamstring curl',
    'Hip thrust': 'barbell hip thrust|elevacao pelvica|elevacao da anca',
    'Glute bridge': 'ponte de gluteos|ponte',
    'Cable kickback': 'glute kickback|kickback|coice|coice na polia',
    'Hip abduction': 'abductor|abductor machine|abdutor|abdutora|abducao|abducao da anca',
    'Standing calf raise': 'calf raise|calves|gemeos|gemeos em pe|elevacao de gemeos|panturrilha',
    'Seated calf raise': 'gemeos sentado',
    'Running': 'run|ran|jog|jogging|treadmill|corrida|correr|corri|corremos|passadeira|sprint',
    'Cycling': 'cycle|cycled|bike|biking|bike ride|ride|spinning|stationary bike|bicicleta|ciclismo|andar de bicicleta|andei de bicicleta|pedalar|pedalei|btt|mountain bike',
    'Rowing machine': 'rowing|rower|rowed|erg|remo|remei|maquina de remo',
    'Elliptical': 'cross trainer|eliptica',
    'Stair climber': 'stairs|stairmaster|stair master|escadas',
    'Walking': 'walk|walked|hike|hiking|hiked|caminhada|caminhar|caminhei|andar|andei|andar a pe|andei a pe|passeio|passear|passeei',
    'Swimming': 'swim|swam|natacao|nadar|nadei|piscina',
    'Jump rope': 'skipping|skipping rope|saltar a corda|saltei a corda|corda'
  };
  var BODYWEIGHT = ['Push-up', 'Pull-up', 'Chin-up', 'Back extension', 'Dips', 'Plank', 'Crunch', 'Hanging leg raise', 'Russian twist', 'Ab wheel rollout', 'Nordic curl', 'Glute bridge', 'Walking lunge'];
  var CARDIO = ['Running', 'Cycling', 'Rowing machine', 'Elliptical', 'Stair climber', 'Walking', 'Swimming', 'Jump rope'];

  var FILLER = Object.create(null);
  'a an the my some of on at with for in and do da de dos das com na no em os as um uma machine maquina exercise exercicio serie series set sets i did do done finished fiz fizemos treinei'.split(' ').forEach(function (w) { FILLER[w] = true; });

  function fold(s) { return String(s || '').normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase().replace(/'/g, '').replace(/[^a-z0-9]+/g, ' ').trim(); }
  // Singular and plural end up the same, in English and Portuguese: flexões/flexão, flies/fly.
  function stem(w) {
    return w.length < 3 ? w : w.replace(/ies$/, 'y').replace(/(ch|sh|ss)es$/, '$1').replace(/ais$/, 'al').replace(/(ao|oes|aos)$/, 'o').replace(/([^s])s$/, '$1');
  }
  function key(s, short) {
    var list = fold(s).split(' ').filter(function (w) { return w && !(short && FILLER[w]); });
    return list.map(stem).sort().join(' ');
  }

  var full = Object.create(null), loose = Object.create(null);
  Object.keys(NAMES).forEach(function (name) {
    [name].concat(NAMES[name].split('|')).forEach(function (n) {
      full[key(n)] = full[key(n)] || name;
      loose[key(n, true)] = loose[key(n, true)] || name;
    });
  });

  // Where each name of the library is in it. Worked out once: every word of a message is looked up in hundreds of names.
  var library = { list: null };
  function index(list) {
    if (library.list === list) return library;
    library = { list: list, full: Object.create(null), loose: Object.create(null) };
    list.forEach(function (x, i) {
      [[library.full, key(x[0])], [library.loose, key(x[0], true)]].forEach(function (y) { if (!(y[1] in y[0])) y[0][y[1]] = i; });
    });
    return library;
  }

  /*
   * The tracker's name for an exercise. used: names already in his history, which win.
   * list: the full library (WorkoutExercises.list). A name nobody knows is kept as he wrote it.
   */
  function find(text, used, list) {
    var k = key(text), l = key(text, true), name = null, i;
    if (!k) return null;
    for (i = 0; used && i < used.length && !name; i++) if (key(used[i]) === k) name = used[i];
    name = name || full[k] || loose[l];
    if (!name && list) {
      var ix = index(list), at = Math.min(k in ix.full ? ix.full[k] : Infinity, l in ix.loose ? ix.loose[l] : Infinity);
      if (at < Infinity) name = list[at][0];
    }
    var known = !!name;
    if (!name) { name = String(text).trim().replace(/\s+/g, ' '); name = name.charAt(0).toUpperCase() + name.slice(1); }
    var row = (list || []).filter(function (x) { return x[0] === name; })[0];
    return {
      name: name, known: known,
      cardio: CARDIO.indexOf(name) !== -1 || !!row && row[1] === 'cardio',
      bodyweight: BODYWEIGHT.indexOf(name) !== -1 || !!row && /body ?weight/i.test(row[2])
    };
  }

  root.WorkoutExerciseNames = { find: find, names: NAMES };
})(typeof window !== 'undefined' ? window : globalThis);
