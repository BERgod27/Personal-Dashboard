/*
 * What people call the built-in foods, and how much one of them weighs.
 *
 * meals.js lists the foods by their Portuguese name with values per 100 g. "2 eggs and a toast"
 * or "um bife e batatas" needs more: English and everyday names, and the weight of one egg, one
 * slice or one bowl. Ask tutor (js/tutor-actions.js) uses this to turn words into log entries.
 *
 * Weights are typical portions, so entries made from them are shown as estimates.
 * Everything here is pure: tests run it in Node.
 */
(function (root) {
  'use strict';

  // id: [grams of one, 'name|name*grams|…', usual serving when nobody counts]
  // "*grams" gives that name its own weight. Accents, plurals and word order don't matter.
  var NAMES = {
    'vaca-alcatra': [150, 'steak|beef|beef steak|sirloin|rump steak|bife|bife de vaca|bife de alcatra|alcatra|carne de vaca|vaca|carne'],
    'vaca-lombo': [150, 'fillet steak|filet mignon|beef tenderloin|striploin|lombo de vaca|vazia'],
    'vaca-entrecote': [200, 'ribeye|rib eye|entrecote'],
    'vaca-picanha': [150, 'picanha'],
    'vaca-acem': [150, 'beef stew|stewed beef|braised beef|carne estufada|acem|estufado de vaca'],
    'vaca-rosbife': [100, 'roast beef|rosbife'],
    'vaca-crua': [150, 'raw beef|raw steak|carne de vaca crua|bife cru'],
    'novilho-bife': [150, 'bife de novilho|novilho'],
    'vitela-bife': [150, 'veal|veal steak|vitela|bife de vitela'],
    'vitela-assada': [150, 'roast veal|vitela assada'],
    'beef-mince': [150, 'beef mince|minced beef|ground beef|mince|lean mince|carne picada|carne picada de vaca|carne picada magra'],
    'vaca-picada-20': [150, 'fatty mince|fatty ground beef|carne picada gorda'],
    'vaca-picada-crua': [150, 'raw mince|raw ground beef|carne picada crua'],
    'vaca-hamburguer': [120, 'burger patty|beef patty|hamburger patty|hamburguer de vaca|hamburguer no prato|hamburguer sem pao'],
    'vaca-figado': [120, 'liver|beef liver|figado|iscas'],
    'pork-loin': [150, 'pork|pork loin|roast pork|porco|carne de porco|lombo de porco|lombo assado|lombo'],
    'porco-lombo-cru': [150, 'raw pork|raw pork loin|porco cru'],
    'porco-febras': [120, 'pork steak|febra|febras|bife de porco'],
    'porco-costeleta': [150, 'pork chop|costeleta|costeleta de porco'],
    'porco-entrecosto': [200, 'ribs|pork ribs|spare ribs|entrecosto|piano de porco'],
    'porco-secretos': [150, 'secretos|secretos de porco preto'],
    'porco-plumas': [150, 'plumas|plumas de porco preto'],
    'porco-pa': [150, 'pork shoulder|pulled pork|pa de porco'],
    'porco-perna': [150, 'pork leg|leg of pork|perna de porco'],
    'porco-picada': [150, 'pork mince|minced pork|ground pork|carne picada de porco'],
    'porco-bacon': [12, 'bacon|toucinho|bacon rasher', 30],
    'chicken-breast': [150, 'chicken|chicken breast|chicken fillet|chicken strips|frango|peito de frango|bife de frango|tiras de frango'],
    'frango-peito-cru': [150, 'raw chicken|raw chicken breast|frango cru'],
    'frango-coxa': [100, 'chicken thigh|chicken leg|chicken drumstick|drumstick|coxa de frango|perna de frango'],
    'frango-coxa-pele': [110, 'chicken thigh with skin|coxa de frango com pele'],
    'frango-asa': [35, 'chicken wing|wing|asa de frango|asas', 175],
    'frango-assado': [200, 'roast chicken|rotisserie chicken|frango assado'],
    'frango-churrasco': [200, 'bbq chicken|barbecue chicken|piri piri chicken|frango de churrasco|frango no churrasco|churrasco'],
    'turkey-breast': [150, 'turkey|turkey breast|turkey steak|peru|peito de peru|bife de peru'],
    'peru-picado': [150, 'turkey mince|ground turkey|minced turkey|carne picada de peru'],
    'pato-assado': [150, 'duck|roast duck|pato|pato assado'],
    'coelho': [150, 'rabbit|coelho'],
    'ham': [20, 'ham|cooked ham|fiambre', 40],
    'fiambre-peru': [20, 'turkey ham|sliced turkey|fiambre de peru|fiambre de frango', 40],
    'presunto': [15, 'prosciutto|cured ham|serrano ham|presunto', 40],
    'chourico': [10, 'chorizo|chourico|linguica', 50],
    'salpicao': [8, 'salpicao', 40],
    'alheira': [150, 'alheira'],
    'farinheira': [100, 'farinheira'],
    'morcela': [80, 'black pudding|blood sausage|morcela'],
    'salsichas': [45, 'sausage|frankfurter|salsicha|salsicha fresca', 90],
    'mortadela': [20, 'mortadella|mortadela', 40],
    'cod': [150, 'cod|codfish|salt cod|bacalhau|posta de bacalhau|bacalhau cozido'],
    'pescada': [150, 'hake|white fish|fish|peixe|pescada|posta de pescada|peixe cozido|peixe grelhado'],
    'salmon': [150, 'salmon|salmon fillet|salmao|posta de salmao|lombo de salmao'],
    'salmao-fumado': [15, 'smoked salmon|salmao fumado', 50],
    'dourada': [200, 'sea bream|bream|dourada'],
    'robalo': [200, 'sea bass|seabass|robalo'],
    'carapau': [100, 'horse mackerel|carapau|jaquinzinhos*20'],
    'sardinha-assada': [60, 'grilled sardine|sardinha|sardinha assada|sardinha grelhada', 240],
    'sardines': [90, 'canned sardines|tinned sardines|sardine|sardinha em lata|sardinha de conserva|lata de sardinhas'],
    'cavala': [120, 'mackerel|cavala'],
    'atum-fresco': [150, 'tuna steak|fresh tuna|atum fresco|bife de atum'],
    'tuna-can': [100, 'tuna|canned tuna|tinned tuna|tuna in water|atum|atum em lata|atum ao natural|lata de atum'],
    'atum-oleo': [100, 'tuna in oil|tuna in olive oil|atum em oleo|atum em azeite'],
    'peixe-espada': [150, 'scabbardfish|peixe espada'],
    'linguado': [150, 'sole|linguado'],
    'truta': [200, 'trout|truta'],
    'polvo': [150, 'octopus|polvo'],
    'lulas': [150, 'squid|calamari|lula|lulas'],
    'choco': [150, 'cuttlefish|choco'],
    'douradinhos': [28, 'fish finger|fish stick|douradinho|panado de peixe', 112],
    'camarao': [10, 'shrimp|prawn|camarao|gamba', 100],
    'ameijoas': [6, 'clam|ameijoa', 100],
    'mexilhao': [8, 'mussel|mexilhao', 100],
    'sapateira': [150, 'crab|sapateira|caranguejo'],
    'delicias-mar': [16, 'surimi|crab stick|delicias do mar', 80],
    'egg': [50, 'egg|boiled egg|hard boiled egg|poached egg|ovo|ovo cozido|ovo escalfado'],
    'egg-white': [33, 'egg white|clara|clara de ovo'],
    'ovo-gema': [17, 'egg yolk|yolk|gema|gema de ovo'],
    'ovo-estrelado': [46, 'fried egg|ovo estrelado|ovo frito'],
    'ovos-mexidos': [55, 'scrambled egg|scrambled eggs|ovo mexido|ovos mexidos', 110],
    'omelete': [120, 'omelette|omelet|omelete|omeleta'],
    'milk-semi': [250, 'milk|semi skimmed milk|leite|leite meio gordo'],
    'leite-gordo': [250, 'whole milk|full fat milk|leite gordo|leite inteiro'],
    'leite-magro': [250, 'skimmed milk|skim milk|leite magro'],
    'leite-chocolate': [200, 'chocolate milk|leite com chocolate|leite achocolatado|ucal'],
    'bebida-aveia': [250, 'oat milk|oat drink|bebida de aveia|leite de aveia'],
    'bebida-soja': [250, 'soy milk|soya milk|soy drink|bebida de soja|leite de soja'],
    'bebida-amendoa': [250, 'almond milk|almond drink|bebida de amendoa|leite de amendoa'],
    'iogurte-natural': [125, 'yogurt|yoghurt|natural yogurt|plain yogurt|iogurte|iogurte natural'],
    'iogurte-magro': [125, 'low fat yogurt|fat free yogurt|iogurte magro'],
    'iogurte-aromas': [125, 'fruit yogurt|strawberry yogurt|flavoured yogurt|iogurte de aromas|iogurte de fruta|iogurte de morango|iogurte liquido*180'],
    'yogurt-greek': [150, 'greek yogurt|greek yoghurt|iogurte grego|iogurte grego natural'],
    'iogurte-grego': [125, 'sweetened greek yogurt|iogurte grego acucarado'],
    'skyr': [150, 'skyr'],
    'iogurte-proteico': [160, 'protein yogurt|high protein yogurt|iogurte proteico|iogurte de proteina|yopro'],
    'cheese-fresh': [70, 'fresh cheese|queijo fresco'],
    'queijo-fresco-magro': [70, 'low fat fresh cheese|queijo fresco magro'],
    'requeijao': [25, 'ricotta|requeijao', 50],
    'cottage': [100, 'cottage cheese|cottage|queijo cottage'],
    'queijo-flamengo': [20, 'cheese|gouda|edam|queijo|queijo flamengo|queijo gouda', 30],
    'queijo-flamengo-magro': [20, 'light cheese|low fat cheese|queijo magro|queijo light', 30],
    'cheese-cheddar': [20, 'cheddar|cheddar cheese', 30],
    'mozzarella': [125, 'mozzarella|mozarela'],
    'parmesao': [10, 'parmesan|parmesao'],
    'queijo-ovelha': [20, 'sheep cheese|queijo de ovelha|queijo curado|queijo da serra', 30],
    'natas': [15, 'cream|double cream|cooking cream|natas para cozinhar|creme de leite', 30],
    'gelado': [60, 'ice cream|gelado|bola de gelado', 120],
    'bread-white': [30, 'bread|white bread|baguette|pao branco|baguete|fatia de pao', 60],
    'papo-seco': [55, 'roll|bread roll|pao|paes|paozinho|papo seco|carcaca|molete'],
    'bread-whole': [35, 'whole wheat bread|wholemeal bread|whole grain bread|brown bread|pao integral|pao de mistura', 70],
    'pao-forma': [28, 'toast|slice of toast|sliced bread|sandwich bread|torrada|pao de forma|pao torrado', 56],
    'pao-centeio': [35, 'rye bread|pao de centeio', 70],
    'broa': [60, 'cornbread|corn bread|broa|broa de milho'],
    'pao-hamburguer': [55, 'burger bun|hamburger bun|bun|pao de hamburguer'],
    'tortilha-trigo': [60, 'tortilla|wrap|tortilha'],
    'tostas': [8, 'crispbread|melba toast|tosta|tostas integrais', 32],
    'croissant': [60, 'croissant'],
    'oats': [40, 'oat|oatmeal|porridge|rolled oats|overnight oats|aveia|flocos de aveia|papas de aveia'],
    'corn-flakes': [30, 'cereal|corn flakes|cornflakes|cereais'],
    'muesli': [45, 'muesli'],
    'granola': [45, 'granola'],
    'farinha-trigo': [100, 'flour|farinha|farinha de trigo'],
    'bolacha-agua-sal': [6, 'cracker|water cracker|bolacha de agua e sal', 24],
    'bolacha-maria': [6, 'biscuit|maria biscuit|digestive|bolacha|bolacha maria', 24],
    'bolacha-chocolate': [12, 'cookie|chocolate chip cookie|bolacha de chocolate', 24],
    'rice-cooked': [150, 'rice|white rice|basmati|basmati rice|jasmine rice|arroz|arroz branco|arroz basmati|arroz agulha|arroz carolino'],
    'rice-brown-cooked': [150, 'brown rice|whole grain rice|arroz integral'],
    'arroz-cru': [60, 'raw rice|dry rice|uncooked rice|arroz cru'],
    'pasta-cooked': [180, 'pasta|spaghetti|macaroni|penne|fusilli|noodles|massa|esparguete|macarrao'],
    'massa-integral': [180, 'whole wheat pasta|wholemeal pasta|massa integral|esparguete integral'],
    'massa-crua': [80, 'raw pasta|dry pasta|uncooked pasta|massa crua'],
    'cuscuz': [150, 'couscous|cous cous|cuscuz'],
    'quinoa': [150, 'quinoa'],
    'potato-boiled': [130, 'potato|boiled potato|batata|batata cozida', 200],
    'batata-assada': [150, 'baked potato|roast potato|roasted potato|jacket potato|batata assada|batata a murro', 200],
    'batata-frita': [130, 'fries|french fries|chips|batata frita|batatas fritas'],
    'batata-pacote': [30, 'crisps|potato chips|batata frita de pacote|batata de pacote'],
    'pure-batata': [200, 'mash|mashed potato|pure|pure de batata'],
    'sweet-potato': [150, 'sweet potato|batata doce'],
    'chickpeas': [130, 'chickpea|chick pea|grao|grao de bico'],
    'lentils': [130, 'lentil|lentilha'],
    'beans-black': [130, 'black bean|feijao preto'],
    'feijao-encarnado': [130, 'bean|kidney bean|red bean|feijao|feijao encarnado|feijao vermelho'],
    'feijao-branco': [130, 'white bean|feijao branco'],
    'feijao-frade': [130, 'black eyed pea|black eyed bean|feijao frade'],
    'ervilhas': [100, 'pea|green pea|ervilha'],
    'favas': [100, 'broad bean|fava bean|fava'],
    'edamame': [100, 'edamame'],
    'tremocos': [2, 'lupin bean|lupini|tremoco', 50],
    'hummus': [30, 'hummus|houmous|humus'],
    'tofu': [125, 'tofu'],
    'soja-texturizada': [40, 'textured soy|soy chunks|tvp|soja|soja texturizada'],
    'broccoli': [100, 'broccoli|brocolo|brocolis'],
    'spinach': [60, 'spinach|espinafre'],
    'tomato': [120, 'tomato|tomate|cherry tomato*15|tomate cherry*15'],
    'lettuce': [50, 'lettuce|salad leaves|green salad|alface|salada verde|salada de alface'],
    'rucula': [30, 'rocket|arugula|rucula'],
    'carrot': [70, 'carrot|cenoura|baby carrot*10'],
    'onion': [100, 'onion|cebola'],
    'alho': [4, 'garlic|garlic clove|clove of garlic|alho|dente de alho'],
    'alho-frances': [100, 'leek|alho frances'],
    'couve-portuguesa': [100, 'couve|couve portuguesa'],
    'couve-galega': [100, 'kale|collard greens|couve galega'],
    'couve-flor': [100, 'cauliflower|couve flor'],
    'couve-bruxelas': [20, 'brussels sprout|couve de bruxelas', 100],
    'repolho': [100, 'cabbage|white cabbage|repolho|couve lombarda|couve coracao'],
    'grelos': [100, 'turnip greens|grelo|grelos'],
    'feijao-verde': [100, 'green bean|french bean|string bean|feijao verde'],
    'curgete': [150, 'zucchini|courgette|curgete'],
    'abobora': [100, 'pumpkin|squash|butternut squash|abobora'],
    'beringela': [150, 'eggplant|aubergine|beringela'],
    'pimento': [120, 'pepper|bell pepper|red pepper|green pepper|pimento|pimentao'],
    'pepino': [150, 'cucumber|pepino', 80],
    'cogumelos': [15, 'mushroom|cogumelo', 100],
    'beterraba': [80, 'beetroot|beet|beterraba'],
    'espargos': [16, 'asparagus|espargo', 100],
    'nabo': [100, 'turnip|nabo'],
    'milho-doce': [80, 'corn|sweetcorn|sweet corn|milho|milho doce'],
    'legumes-congelados': [150, 'vegetable|mixed vegetables|frozen vegetables|veg|veggie|veggies|legume|legumes|legumes salteados|vegetais'],
    'salada-mista': [150, 'salad|mixed salad|side salad|salada|salada mista'],
    'banana': [120, 'banana'],
    'apple': [180, 'apple|maca'],
    'pera': [180, 'pear|pera'],
    'orange': [150, 'orange|laranja'],
    'tangerina': [80, 'tangerine|mandarin|clementine|satsuma|tangerina|clementina'],
    'kiwi': [75, 'kiwi'],
    'morangos': [15, 'strawberry|morango', 150],
    'berries': [100, 'berry|mixed berries|red fruits|frozen berries|frutos vermelhos'],
    'mirtilos': [1.5, 'blueberry|mirtilo', 100],
    'framboesas': [4, 'raspberry|framboesa', 100],
    'uvas': [5, 'grape|uva', 125],
    'melancia': [280, 'watermelon|melancia'],
    'melao': [180, 'melon|cantaloupe|honeydew|melao|meloa'],
    'ananas': [85, 'pineapple|ananas|abacaxi', 150],
    'manga': [200, 'mango|manga'],
    'pessego': [150, 'peach|nectarine|pessego|nectarina'],
    'ameixa': [65, 'plum|ameixa'],
    'cerejas': [8, 'cherry|cereja', 120],
    'figos': [50, 'fig|figo'],
    'dioespiro': [170, 'persimmon|diospiro'],
    'roma': [150, 'pomegranate|roma'],
    'maracuja': [35, 'passion fruit|maracuja'],
    'limao': [60, 'lemon|limao'],
    'avocado': [140, 'avocado|avocado toast*60|abacate'],
    'passas': [0.6, 'raisin|sultana|passas|uvas passas', 30],
    'tamaras': [10, 'date|medjool date*22|tamara', 30],
    'ameixa-seca': [9, 'prune|ameixa seca', 36],
    'coco-ralado': [10, 'coconut|shredded coconut|desiccated coconut|coco|coco ralado'],
    'almonds': [1.2, 'almond|amendoa', 30],
    'walnuts': [5, 'walnut|noz|nozes', 30],
    'amendoins': [0.8, 'peanut|amendoim', 30],
    'cajus': [1.5, 'cashew|cashew nut|caju', 30],
    'avelas': [1.5, 'hazelnut|avela', 30],
    'pistacios': [0.7, 'pistachio|pistacio', 30],
    'castanhas': [9, 'chestnut|castanha|castanha assada', 80],
    'peanut-butter': [16, 'peanut butter|manteiga de amendoim'],
    'tahini': [15, 'tahini'],
    'chia': [12, 'chia|chia seed|sementes de chia'],
    'linhaca': [10, 'flax|flaxseed|linseed|linhaca|sementes de linhaca'],
    'girassol': [15, 'sunflower seed|sementes de girassol'],
    'sementes-abobora': [15, 'pumpkin seed|pevides|sementes de abobora'],
    'olive-oil': [13, 'olive oil|azeite|fio de azeite*5'],
    'oleo-vegetal': [13, 'oil|vegetable oil|sunflower oil|oleo|oleo vegetal'],
    'oleo-coco': [13, 'coconut oil|oleo de coco'],
    'butter': [10, 'butter|manteiga'],
    'margarina': [10, 'margarine|margarina'],
    'maionese': [15, 'mayonnaise|mayo|maionese'],
    'azeitonas': [4, 'olive|azeitona', 40],
    'ketchup': [15, 'ketchup'],
    'mostarda': [10, 'mustard|mostarda'],
    'polpa-tomate': [100, 'tomato sauce|passata|tomato puree|molho de tomate|polpa de tomate'],
    'molho-soja': [15, 'soy sauce|molho de soja'],
    'acucar': [4, 'sugar|acucar|pacote de acucar*6'],
    'honey': [20, 'honey|mel'],
    'compota': [20, 'jam|marmalade|compota|geleia|doce de morango'],
    'marmelada': [30, 'quince paste|marmelada'],
    'creme-cacau': [15, 'nutella|chocolate spread|nutela|creme de cacau'],
    'dark-chocolate': [10, 'dark chocolate|chocolate negro|chocolate preto', 20],
    'chocolate-leite': [10, 'chocolate|milk chocolate|chocolate de leite|chocolate bar*45|barra de chocolate*45', 25],
    'pastel-nata': [60, 'custard tart|pastel de nata|nata'],
    'bola-berlim': [100, 'berliner|doughnut|donut|bola de berlim'],
    'bolo-arroz': [90, 'rice muffin|bolo de arroz'],
    'pao-de-lo': [60, 'sponge cake|pao de lo'],
    'salame-chocolate': [40, 'chocolate salami|salame de chocolate'],
    'arroz-doce': [150, 'rice pudding|arroz doce'],
    'leite-creme': [150, 'creme brulee|leite creme'],
    'mousse-chocolate': [100, 'mousse|chocolate mousse|mousse de chocolate'],
    'gomas': [4, 'gummy|gummy bear|sweets|candy|goma', 30],
    'pipocas': [25, 'popcorn|pipoca'],
    'barra-cereais': [25, 'cereal bar|granola bar|muesli bar|barra de cereais|barrita de cereais'],
    'barra-proteica': [55, 'protein bar|barra proteica|barra de proteina|barrita proteica'],
    'whey': [30, 'whey|whey protein|protein|protein powder|protein shake|whey shake|proteina|proteina whey|proteina em po|batido|batido de proteina|batido proteico|shake de proteina|shake'],
    'soup-veg': [300, 'soup|vegetable soup|sopa|sopa de legumes|creme de legumes'],
    'caldo-verde': [300, 'kale soup|caldo verde'],
    'sopa-feijao': [300, 'bean soup|sopa de feijao'],
    'canja': [300, 'chicken soup|canja|canja de galinha'],
    'bacalhau-bras': [300, 'bacalhau a bras'],
    'bacalhau-natas': [300, 'bacalhau com natas'],
    'bacalhau-gomes-sa': [300, 'bacalhau a gomes de sa'],
    'pasteis-bacalhau': [40, 'cod fritter|codfish cake|pastel de bacalhau|pasteis de bacalhau|bolinho de bacalhau'],
    'rissois': [45, 'shrimp rissole|rissol|rissol de camarao'],
    'croquetes': [35, 'croquette|croquete|croquete de carne'],
    'francesinha': [600, 'francesinha'],
    'bifana': [180, 'pork sandwich|bifana'],
    'prego': [200, 'steak sandwich|prego|prego no pao'],
    'bitoque': [450, 'bitoque'],
    'cozido': [450, 'cozido a portuguesa'],
    'feijoada': [400, 'bean stew|feijoada'],
    'tripas': [400, 'tripe|tripas'],
    'porco-alentejana': [400, 'carne de porco a alentejana|porco a alentejana|carne a alentejana'],
    'arroz-pato': [350, 'duck rice|arroz de pato'],
    'arroz-marisco': [400, 'seafood rice|arroz de marisco'],
    'arroz-frango': [350, 'arroz de frango'],
    'polvo-lagareiro': [350, 'polvo a lagareiro'],
    'empadao': [300, 'shepherds pie|cottage pie|empadao'],
    'lasanha': [350, 'lasagna|lasagne|lasanha'],
    'bolonhesa': [350, 'bolognese|spaghetti bolognese|pasta bolognese|bolonhesa|esparguete a bolonhesa|massa a bolonhesa'],
    'caril-frango': [250, 'curry|chicken curry|caril|caril de frango'],
    'tosta-mista': [150, 'toastie|toasted sandwich|ham and cheese sandwich|ham and cheese toastie|ham and cheese toast|tosta mista|sandes mista'],
    'pizza': [350, 'pizza'],
    'hamburguer-pao': [220, 'burger|hamburger|cheeseburger|big mac|hamburguer|hamburguer no pao'],
    'cachorro': [150, 'hot dog|cachorro|cachorro quente'],
    'kebab': [350, 'kebab|doner|shawarma|durum'],
    'nuggets': [17, 'nugget|chicken nugget|nugget de frango', 100],
    'sushi': [25, 'sushi|maki|nigiri|peca de sushi', 250],
    'leitao': [200, 'suckling pig|roast suckling pig|leitao|leitao assado|leitao a bairrada|leitao da bairrada|porco bebe|bacoro'],
    'porco-rojoes': [200, 'rojoes|rojoes a minhota|rojao'],
    'porco-entremeada': [120, 'pork belly|entremeada|entremeadas|barriga de porco'],
    'orelha-porco': [100, 'pig ear|orelha de porco|orelheira'],
    'codorniz': [120, 'quail|codorniz|codornizes'],
    'moelas': [150, 'gizzards|moelas|moela|moelinhas'],
    'panado-frango': [120, 'breaded chicken|chicken schnitzel|panado|panados|panado de frango|escalope panado'],
    'cabrito-assado': [200, 'roast kid|goat|cabrito|cabrito assado'],
    'borrego-assado': [200, 'lamb|roast lamb|lamb chop*90|borrego|cordeiro|anho|anho assado|borrego assado|costeleta de borrego*90'],
    'chanfana': [250, 'chanfana'],
    'ensopado-borrego': [400, 'lamb stew|ensopado de borrego|ensopado'],
    'jardineira': [400, 'jardineira|jardineira de vitela|jardineira de carne|carne guisada com batatas'],
    'rancho': [400, 'rancho|rancho a moda de viseu'],
    'pica-pau': [200, 'pica pau'],
    'strogonoff': [250, 'stroganoff|beef stroganoff|strogonoff|estrogonofe|strogonoff de frango|strogonoff de vaca'],
    'frango-estufado': [250, 'chicken stew|stewed chicken|frango estufado|frango guisado|frango na pucara|frango de fricasse'],
    'cabidela': [400, 'arroz de cabidela|cabidela|pica no chao|arroz de pica no chao'],
    'arroz-tomate': [200, 'tomato rice|arroz de tomate'],
    'arroz-feijao': [200, 'rice and beans|bean rice|arroz de feijao'],
    'arroz-polvo': [400, 'octopus rice|arroz de polvo'],
    'arroz-tamboril': [400, 'monkfish rice|arroz de tamboril'],
    'arroz-sarrabulho': [400, 'arroz de sarrabulho|sarrabulho'],
    'papas-sarrabulho': [300, 'papas de sarrabulho'],
    'arroz-forno': [250, 'arroz de forno|arroz no forno'],
    'favas-chourico': [300, 'favas com chourico|favada|favas guisadas'],
    'ervilhas-ovos': [350, 'ervilhas com ovos|ervilhas com ovos escalfados|ervilhas guisadas'],
    'bacalhau-broa': [350, 'bacalhau com broa'],
    'bacalhau-lagareiro': [400, 'bacalhau a lagareiro|bacalhau assado|bacalhau no forno|bacalhau com batatas'],
    'bacalhau-espiritual': [300, 'bacalhau espiritual'],
    'bacalhau-ze-pipo': [350, 'bacalhau a ze do pipo|ze do pipo'],
    'bacalhau-consoada': [500, 'bacalhau da consoada|bacalhau com todos|bacalhau de natal'],
    'pataniscas': [60, 'patanisca|pataniscas|pataniscas de bacalhau'],
    'caldeirada': [450, 'fish stew|caldeirada|caldeirada de peixe|caldeirada de enguias'],
    'cataplana': [400, 'cataplana|cataplana de marisco|cataplana de peixe'],
    'massada-peixe': [400, 'massada|massada de peixe|massada de tamboril|massa de peixe'],
    'acorda': [350, 'acorda|acorda de marisco|acorda de camarao'],
    'acorda-alentejana': [400, 'acorda alentejana|sopa alentejana'],
    'migas': [200, 'migas|migas a alentejana|migas de broa|migas de couve'],
    'ameijoas-bulhao': [200, 'ameijoas a bulhao pato|bulhao pato'],
    'filetes-pescada': [120, 'fried fish fillet|filete de pescada|filetes de pescada|filete de peixe|filetes|filete|peixe frito'],
    'choco-frito': [200, 'fried cuttlefish|choco frito|lulas fritas|calamares|lulas a romana'],
    'polvo-salada': [150, 'octopus salad|salada de polvo'],
    'salada-russa': [200, 'russian salad|potato salad|salada russa'],
    'salada-atum': [350, 'tuna salad|salada de atum'],
    'salada-cesar': [300, 'caesar salad|salada cesar|salada caesar'],
    'caracois': [60, 'snails|caracol|caracois|caracoletas'],
    'peixinhos-horta': [150, 'peixinhos da horta'],
    'chamucas': [60, 'samosa|samosas|chamuca|chamucas'],
    'empada': [80, 'chicken pie|empada|empadas|empada de galinha|empada de frango'],
    'bola-carne': [100, 'bola de carne|bola de lamego|folar de chaves|folar de carne'],
    'pao-chourico': [130, 'chorizo bread|pao com chourico'],
    'folhado-misto': [110, 'folhado misto|folhado|folhado de carne|folhado de salsicha|napolitana mista'],
    'quiche': [150, 'quiche|quiche lorraine|tarte salgada'],
    'carbonara': [350, 'carbonara|spaghetti carbonara|esparguete a carbonara|massa carbonara|massa a carbonara'],
    'massa-atum': [350, 'tuna pasta|massa com atum|esparguete com atum'],
    'chili': [350, 'chili|chilli|chili con carne|chili com carne'],
    'poke': [450, 'poke|poke bowl|poke de salmao'],
    'burrito': [350, 'burrito|taco*100|tacos*200|quesadilla*200'],
    'ramen': [550, 'ramen|noodle soup'],
    'chop-suey': [250, 'fried rice|arroz chau chau|arroz chao chao'],
    'sopa-pedra': [400, 'sopa da pedra'],
    'sopa-peixe': [300, 'fish soup|sopa de peixe|sopa de marisco'],
    'gaspacho': [300, 'gazpacho|gaspacho'],
    'pudim-flan': [120, 'flan|creme caramel|pudim|pudim flan|pudim de ovos|pudim caseiro'],
    'pudim-abade': [100, 'pudim abade de priscos|abade de priscos'],
    'ovos-moles': [30, 'ovos moles|ovos moles de aveiro'],
    'queijada': [60, 'queijada|queijada de sintra|queijadas|queijada de leite'],
    'travesseiro': [90, 'travesseiro|travesseiro de sintra'],
    'pastel-tentugal': [70, 'pastel de tentugal|tentugal'],
    'jesuita': [90, 'jesuita'],
    'pao-deus': [90, 'pao de deus'],
    'rabanadas': [80, 'french toast|rabanada|rabanadas|fatias douradas'],
    'aletria': [150, 'aletria'],
    'filhos': [50, 'filhos de abobora|filho de natal|filhoses|filhos|coscoroes'],
    'sonhos': [40, 'sonho|sonhos|sonhos de natal|sonhos de abobora'],
    'bolo-rei': [100, 'king cake|bolo rei|bolo rainha|fatia de bolo rei'],
    'bolo-bolacha': [120, 'bolo de bolacha'],
    'bolo-chocolate': [100, 'chocolate cake|cake|brownie*60|bolo de chocolate|bolo|fatia de bolo'],
    'bolo-iogurte': [80, 'yogurt cake|plain cake|bolo de iogurte|bolo caseiro|bolo de laranja|bolo de cenoura|queque*70|muffin*110'],
    'cheesecake': [120, 'cheesecake|tarte de queijo'],
    'tarte-maca': [120, 'apple pie|apple tart|tarte de maca'],
    'tarte-amendoa': [80, 'almond tart|tarte de amendoa'],
    'serradura': [120, 'serradura'],
    'baba-camelo': [100, 'baba de camelo'],
    'gelatina': [120, 'jelly|jello|gelatina'],
    'brigadeiro': [20, 'brigadeiro|brigadeiros'],
    'panquecas': [50, 'pancake|pancakes|panqueca|panquecas|crepe*70|crepes*140'],
    'waffle': [80, 'waffle|waffles|gaufre'],
    'churros': [60, 'churro|churros|fartura*120|farturas*120'],
    'coffee-milk': [240, 'latte|galao'],
    'meia-de-leite': [200, 'cappuccino|flat white|coffee with milk|milky coffee|meia de leite|cafe com leite|capuccino'],
    'cafe': [40, 'coffee|black coffee|espresso|expresso|cafe|bica|cimbalino|americano*150|abatanado*150|cafe expresso'],
    'cha': [200, 'tea|green tea|black tea|cha|cha verde|infusao'],
    'orange-juice': [250, 'orange juice|juice|fresh juice|sumo|sumo de laranja|sumo natural'],
    'sumo-maca': [250, 'apple juice|sumo de maca'],
    'nectar': [200, 'nectar|fruit nectar|nectar de fruta|compal'],
    'refrigerante': [330, 'coke|cola|coca cola|pepsi|soda|soft drink|fanta|sprite|7up|sumol|refrigerante'],
    'refrigerante-zero': [330, 'coke zero|diet coke|cola zero|coca cola zero|pepsi max|diet soda|refrigerante zero|sumo zero'],
    'ice-tea': [330, 'ice tea|iced tea|cha gelado|ice tea de manga|ice tea de limao|ice tea de pessego'],
    'energetica': [250, 'energy drink|red bull|monster*500|bebida energetica'],
    'cerveja': [330, 'beer|lager|pint*500|pint of beer*500|cerveja|imperial*200|fino*200|mini*200|caneca de cerveja*500'],
    'cerveja-sem-alcool': [330, 'alcohol free beer|non alcoholic beer|cerveja sem alcool'],
    'vinho-tinto': [150, 'wine|red wine|vinho|vinho tinto'],
    'vinho-branco': [150, 'white wine|vinho branco'],
    'vinho-verde': [150, 'green wine|vinho verde'],
    'vinho-porto': [60, 'port|port wine|vinho do porto']
  };

  // Grams in one slice, where a slice is not the same as one whole.
  var SLICE = { 'pizza': 110, 'melao': 150, 'papo-seco': 30, 'bread-white': 30, 'pasta-cooked': 180, 'lasanha': 300, 'tomato': 20, 'mozzarella': 25, 'cheese-fresh': 25, 'butter': 10, 'chourico': 10, 'avocado': 20,
    'turkey-breast': 25, 'chicken-breast': 25, 'vaca-rosbife': 30, 'pork-loin': 60, 'apple': 25, 'orange': 25, 'onion': 15, 'pepino': 10, 'limao': 10 };

  /* ---------- words ---------- */

  // Small words and measures, which say nothing about which food it is.
  var FILLER = set('a an the of with and some my in on for de do da dos das com e o os as um uma uns umas em no na ao ' +
    'i had ate have having eaten drank comi comer comemos almocei jantei lanchei bebi tomei ' +
    'piece pieces slice slices portion portions serving servings bowl bowls plate plates glass glasses cup cups mug can cans tin bottle scoop scoops spoon spoons spoonful ' +
    'tablespoon tablespoons tbsp teaspoon teaspoons tsp handful square squares half ' +
    'fatia fatias pedaco pedacos dose doses porcao tigela taca prato pratinho copo copos chavena caneca lata garrafa medida medidas colher colheres punhado quadrado quadrados unidade unidades meio meia');
  // Cooking and size words: "grilled salmon" is still salmon.
  var HARMLESS = set('grilled baked roasted roast cooked boiled steamed homemade fresh plain natural organic big large small medium little hot warm cold lean skinless boneless white low free simple ' +
    'grelhado grelhada grelhados grelhadas assado assada assados assadas cozido cozida cozidos cozidas cozinhado cozinhada caseiro caseira fresco fresca simples grande pequeno pequena medio media quente frio fria magro magra branco branca biologico biologica vapor forno light');

  function set(s) { var o = Object.create(null); s.split(' ').forEach(function (w) { o[w] = true; }); return o; }
  function fold(s) {
    return String(s || '').normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase().replace(/[^a-z0-9%]+/g, ' ').trim();
  }
  // Singular and plural end up the same, in English and Portuguese: ovos/ovo, limões/limão, berries/berry.
  function stem(w) {
    return w.length < 4 ? w : w.replace(/zes$/, 'z').replace(/(ch|sh|ss)es$/, '$1').replace(/ies?$/, 'y')
      .replace(/ais$/, 'al').replace(/eis$/, 'el').replace(/ois$/, 'ol').replace(/(ao|oes|aos)$/, 'o').replace(/([^s])s$/, '$1');
  }
  function words(s, dropHarmless) {
    var list = fold(s).split(' ').filter(function (w) { return w && !FILLER[w]; });
    if (dropHarmless) {
      var kept = list.filter(function (w) { return !HARMLESS[w]; });
      if (kept.length) list = kept;
    }
    return list.map(stem);
  }
  function keyOf(list) { return list.slice().sort().join(' '); }
  // The whole phrase in order, so "leite com chocolate" and "chocolate de leite" stay apart.
  function spoken(s) { return fold(s).split(' ').map(stem).join(' '); }

  /* ---------- finding a food ---------- */

  var cache = null; // { foods, exact, loose }
  function index(foods) {
    if (cache && cache.foods === foods) return cache;
    var said = Object.create(null), exact = Object.create(null), loose = Object.create(null), all = [];
    function add(food, phrase, grams, own) {
      var w = words(phrase), hit = { food: food, grams: grams };
      all.push({ words: w, hit: hit });
      // Foods he added himself win over the built-in ones; otherwise the first name listed does.
      [[said, spoken(phrase)], [exact, keyOf(w)], [loose, keyOf(words(phrase, true))]].forEach(function (x) {
        if (x[1] && (own || !x[0][x[1]])) x[0][x[1]] = hit;
      });
    }
    foods.forEach(function (f) {
      var n = f.builtin && NAMES[f.id];
      if (n) n[1].split('|').forEach(function (p) { var q = p.split('*'); add(f, q[0], q[1] ? +q[1] : null); });
    });
    foods.forEach(function (f) { add(f, f.name.replace(/\(.*?\)/g, ' '), null, !f.builtin); });
    return (cache = { foods: foods, said: said, exact: exact, loose: loose, all: all });
  }

  /*
   * The food someone means by `text`: { food, grams } where grams is that name's own weight, or
   * null. Without one clear answer: { options: [foods that come close] }.
   */
  function find(text, foods, unit) {
    var ix = index(foods);
    var clean = tidy(text);
    if (!clean) return { options: [] };
    // "2 natas" are custard tarts; "50 g de natas" is cream.
    if (clean === 'natas' && unit && unit !== 'piece') clean = 'natas para cozinhar';
    var hit = ix.said[spoken(clean)] || ix.exact[keyOf(words(clean))] || ix.loose[keyOf(words(clean, true))];
    if (hit) return { food: hit.food, grams: hit.grams };
    // "francesina", "leitoa": a word that no food has, one letter away from one that does.
    var fixed = respell(clean, ix), again = fixed && (ix.said[spoken(fixed)] || ix.exact[keyOf(words(fixed))] || ix.loose[keyOf(words(fixed, true))]);
    if (again) return { food: again.food, grams: again.grams };
    // No name says exactly this: look for foods that share its words.
    var w = words(clean, true), close = [];
    if (!w.length) return { options: [] };
    ix.all.forEach(function (e) {
      var n = w.filter(function (x) { return e.words.indexOf(x) !== -1; }).length;
      if (n * 2 < w.length || !n) return;
      var old = close.filter(function (c) { return c.food === e.hit.food; })[0];
      var score = n / w.length + n / e.words.length;
      if (!old) close.push({ food: e.hit.food, score: score, full: n === w.length });
      else { old.score = Math.max(old.score, score); old.full = old.full || n === w.length; }
    });
    var full = close.filter(function (c) { return c.full; });
    if (full.length === 1) return { food: full[0].food, grams: null };
    close.sort(function (a, b) { return b.score - a.score; });
    return { options: close.slice(0, 3).map(function (c) { return c.food; }) };
  }
  /* Letters to add, drop, change or swap to get from a to b; 3 stands for "more than 2". */
  function distance(a, b) {
    if (Math.abs(a.length - b.length) > 2) return 3;
    var before = null, row = [], i, j;
    for (j = 0; j <= b.length; j++) row[j] = j;
    for (i = 1; i <= a.length; i++) {
      var next = [i];
      for (j = 1; j <= b.length; j++) {
        next[j] = Math.min(row[j] + 1, next[j - 1] + 1, row[j - 1] + (a[i - 1] === b[j - 1] ? 0 : 1));
        if (before && a[i - 1] === b[j - 2] && a[i - 2] === b[j - 1]) next[j] = Math.min(next[j], before[j - 2] + 1);
      }
      before = row; row = next;
    }
    return Math.min(3, row[b.length]);
  }
  /* The phrase with its unknown words spelled as in the list; null when nothing is that close, or two are. */
  function respell(phrase, ix) {
    if (!ix.known) { ix.known = Object.create(null); ix.all.forEach(function (e) { e.words.forEach(function (w) { ix.known[w] = true; }); }); }
    var changed = false, out = fold(phrase).split(' ').map(function (raw) {
      var w = stem(raw);
      if (w.length < 5 || ix.known[w] || FILLER[raw] || HARMLESS[raw]) return raw;
      var near = Object.keys(ix.known).filter(function (k) { return k.length > 3 && k[0] === w[0] && distance(w, k) === 1; });
      if (near.length !== 1) return raw;
      changed = true;
      return near[0];
    });
    return changed ? out.join(' ') : null;
  }
  /* The foods that a sentence names, such as "quantas calorias tem uma francesinha?": [{ food, grams }]. */
  function mentioned(text, foods) {
    var ix = index(foods), w = fold(text).split(' '), out = [];
    for (var i = 0; i < w.length; i++) {
      for (var n = Math.min(5, w.length - i); n; n--) {
        if (FILLER[w[i]] || FILLER[w[i + n - 1]]) continue;
        if (n === 1 && w[i] === 'passa') continue; // "passa o almoço para ontem" moves it: raisins are "passas"
        var hit = ix.said[w.slice(i, i + n).map(stem).join(' ')];
        if (!hit) continue;
        if (!out.some(function (o) { return o.food === hit.food; })) out.push({ food: hit.food, grams: hit.grams, text: w.slice(i, i + n).join(' ') });
        i += n - 1;
        break;
      }
    }
    return out;
  }
  // Without amounts, brackets, spoon measures and "without sugar".
  function tidy(text) {
    return fold(String(text || '').replace(/\(.*?\)/g, ' '))
      .replace(/\b(sem|without|no) (acucar|sugar|sal|salt|gordura|fat|molho|sauce)\b|\bcolher(es)? de (sopa|cha|sobremesa|cafe)\b/g, ' ')
      .replace(/ +/g, ' ').trim()
      .replace(/^((\d+|an?|one|two|three|four|five|six|um|uma|dois|duas|tres|quatro|cinco|seis) )+((g|gr|grams?|gramas?|ml) )?(?=\S)/, '');
  }
  /* The same for a phrase that may hold several foods: "toast with peanut butter", "bife com arroz". */
  function findAll(text, foods, unit) {
    var one = find(text, foods, unit);
    if (one.food) return [{ text: text, food: one.food, grams: one.grams }];
    var parts = String(text).split(/\s+(?:with|and|com|e|\+|&)\s+|\s*[,+&]\s*/i).filter(function (p) { return p.trim(); });
    if (parts.length < 2) return [{ text: text, options: one.options }];
    var found = parts.map(function (p) { var r = find(p, foods, unit); return { text: p.trim(), food: r.food, grams: r.grams, options: r.options }; });
    // If no part is a food either, it was one dish after all.
    return found.some(function (r) { return r.food; }) ? found : [{ text: text, options: one.options }];
  }
  function push(list, f) { if (list.indexOf(f) === -1) list.push(f); }

  /*
   * Grams for a counted amount: 2 eggs, 1 slice, a bowl. `before` is what he wrote just before
   * the food ("2 fatias de"), where the measure is; own is the weight find() gave for the name.
   * A saved meal brings its own weight in food.grams.
   */
  function gramsFor(food, count, before, own) {
    var n = food.builtin && NAMES[food.id];
    var one = own || food.grams || (n ? n[0] : 100), usual = own || (n && n[2]) || one;
    var b = ' ' + fold(before) + ' ';
    var each = null;
    if (/ (slice|slices|fatia|fatias) /.test(b)) each = SLICE[food.id] || one;
    else if (/ (teaspoons?|tsp|colher(es)? de cha) /.test(b)) each = 5;
    else if (/ (tablespoons?|tbsp|spoons?|spoonfuls?|colher(es)?) /.test(b)) each = one >= 10 && one <= 20 ? one : 15;
    else if (/ (cups?|mugs?|canecas?|chavenas?) /.test(b) && food.id === 'cafe') each = 150;
    else if (/ (handfuls?|punhados?) /.test(b)) each = usual;
    else if (/ (bottles?|garrafas?) /.test(b) && /^vinho/.test(food.id)) each = 750;
    // "some almonds" or "almonds" comes as 1: that is a serving, not a single nut.
    else each = count < 2 && one < usual && !/ (1|one|an?|uma?) $/.test(b) ? usual : one;
    if (count < 2 && one < 12 && usual > one && each === one && !/ (1|one) $/.test(b)) each = usual;
    return Math.round(each * count * 10) / 10;
  }

  root.MealFoodNames = { find: find, findAll: findAll, mentioned: mentioned, distance: distance, gramsFor: gramsFor, names: NAMES, fold: fold, stem: stem };
})(typeof window !== 'undefined' ? window : globalThis);
