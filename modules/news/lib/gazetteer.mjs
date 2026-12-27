// Places the news globe can put a story on: every country, and the cities and regions that turn up
// in headlines. Names are in English and Portuguese, because the feeds are.
//
// COUNTRIES  code | lat lon | other names | words for its people (English; Portuguese)
//            The country's own English and Portuguese names come from Intl.DisplayNames.
// CITIES     country code | lat lon | names, the first one is shown (cities, regions, landmarks)
// A name with "?" is also a common first name, surname or word, so it only counts after a word such
// as "in", "of" or "em"; with "!" only after "in" or "em" (Montenegro is also Portugal's prime minister).

export const COUNTRIES = `
AF|34 66|Afeganistao|Afghan;afegao
AL|41 20||Albanian;albanes
DZ|28 3||Algerian;argelino
AD|42.55 1.57||Andorran;andorrano
AO|-12.5 17.5||Angolan;angolano
AG|17.08 -61.8||
AR|-35 -65||Argentine,Argentinian;argentino
AM|40.2 45||Armenian;armenio
AU|-25 134||Australian,Aussie;australiano
AT|47.4 13.6||Austrian;austriaco
AZ|40.3 47.7||Azerbaijani;azeri
BS|24.7 -77.9|Bahamas|
BH|26.05 50.54|Barem|Bahraini;
BD|24 90||Bangladeshi;
BB|13.18 -59.55||
BY|53.5 28|Bielorrussia|Belarusian;bielorrusso
BE|50.6 4.6||Belgian;belga
BZ|17.2 -88.7||
BJ|9.5 2.3|Benim|
BT|27.4 90.4||
BO|-17 -65||Bolivian;boliviano
BA|44.2 17.8|Bosnia,Bosnia-Herzegovina|Bosnian;bosnio
BW|-22 24|Botsuana|
BR|-10 -53||Brazilian;brasileiro
BN|4.5 114.6||
BG|42.7 25.3||Bulgarian;bulgaro
BF|12.3 -1.7|Burquina Faso|
BI|-3.4 29.9||
KH|12.7 105||Cambodian;cambojano
CM|5.5 12.5||Cameroonian;camarones
CA|58 -104||Canadian;canadiano
CV|15.1 -23.6|Cape Verde,Cabo Verde|Cape Verdean;cabo-verdiano
CF|6.6 20.7|Central African Republic|
TD|15 18.8|Chad?,Chade|Chadian;chadiano
CL|-33 -71||Chilean;chileno
CN|35 103||Chinese;chines
CO|4 -73||Colombian;colombiano
KM|-11.65 43.33||
CG|-0.8 15.5|Congo-Brazzaville,Republic of Congo|
CD|-3 23.5|DR Congo,DRC,Congo,RD Congo,RDCongo,Democratic Republic of Congo,Democratic Republic of the Congo,Republica Democratica do Congo|Congolese;congoles
CR|10 -84.1||Costa Rican;costa-riquenho
CI|7.5 -5.5|Ivory Coast,Costa do Marfim|Ivorian;marfinense
HR|45.6 16.4||Croatian,Croat;croata
CU|21.8 -78.8||Cuban;cubano
CY|35 33||Cypriot;cipriota
CZ|49.8 15.5|Czech Republic,Republica Checa,Chequia|Czech;checo
DK|56 9.3||Danish;dinamarques
DJ|11.7 42.5|Djibuti|
DM|15.4 -61.35||
DO|19 -70.7|Dominican Republic,Republica Dominicana|
EC|-1.5 -78.5||Ecuadorian,Ecuadorean;equatoriano
EG|27 30||Egyptian;egipcio
SV|13.7 -88.9||Salvadoran;salvadorenho
GQ|1.6 10.4||
ER|15.6 38.5||Eritrean;eritreu
EE|58.7 25.7||Estonian;estonio
SZ|-26.5 31.5||
ET|9 39.5||Ethiopian;etiope
FJ|-17.8 178||Fijian;
FI|63 26.5||Finnish;finlandes
FR|46.6 2.5||French;frances
GA|-0.7 11.7||Gabonese;gabones
GM|13.45 -15.4|Gambia|
GE|42 43.5|Georgia?|Georgian;georgiano
DE|51 10||German;alemao
GH|7.8 -1.1||Ghanaian;ganes
GR|39.3 22||Greek;grego
GL|72 -41||Greenlandic,Greenlander;gronelandes
GD|12.12 -61.68||
GT|15.6 -90.3||Guatemalan;guatemalteco
GN|10.5 -10.8||
GW|12.1 -15|Guinea-Bissau|guineense;guineense
GY|5 -59||
HT|18.95 -72.5||Haitian;haitiano
HN|14.8 -86.5||Honduran;hondurenho
HK|22.35 114.15|Hong Kong|
HU|47.1 19.3||Hungarian;hungaro
IS|65 -18.5||Icelandic;islandes
IN|22 79||Indian;indiano
ID|-2 113.5||Indonesian;indonesio
IR|32.5 54|Irao|Iranian;iraniano
IQ|33 43.5||Iraqi;iraquiano
IE|53.2 -8|Republic of Ireland,Republica da Irlanda|Irish;irlandes
IL|30.9 34.9||Israeli;israelita,israelense
IT|42.8 12.6||Italian;italiano
JM|18.1 -77.3||Jamaican;jamaicano
JP|36.3 138.5||Japanese;japones
JO|31.2 36.5|Jordan?|Jordanian;jordano
KZ|48 67||Kazakh;cazaque
KE|0.5 38||Kenyan;queniano
KW|29.3 47.6||Kuwaiti;
KG|41.5 74.7||Kyrgyz;
XK|42.6 20.9||Kosovan,Kosovar;kosovar
LA|19 102.8|Laos|
LV|56.9 25.5||Latvian;letao
LB|33.9 35.9||Lebanese;libanes
LS|-29.6 28.3||
LR|6.4 -9.3||Liberian;liberiano
LY|27 17.5||Libyan;libio
LI|47.15 9.55||
LT|55.3 23.9||Lithuanian;lituano
LU|49.75 6.1||Luxembourgish;luxemburgues
MG|-19 46.7||
MW|-13.5 34||
MY|4 102.2||Malaysian;malaio
MV|3.2 73.2||Maldivian;
ML|17.5 -3.5||Malian;maliano
MT|35.9 14.4||Maltese;maltes
MR|20 -10.5||
MU|-20.25 57.55||
MX|23.5 -102||Mexican;mexicano
MD|47.2 28.6||Moldovan;moldavo
MC|43.74 7.41||
MN|46.8 103||Mongolian;mongol
ME|42.8 19.2|Montenegro!|Montenegrin;montenegrino
MA|32 -6.3||Moroccan;marroquino
MZ|-17.5 36||Mozambican;mocambicano
MM|21.5 96|Myanmar,Mianmar,Burma,Birmania|Burmese;birmanes
NA|-22 17||Namibian;namibiano
NP|28.2 84||Nepali,Nepalese;nepales
NL|52.3 5.6|Holland,Holanda,Paises Baixos|Dutch;neerlandes,holandes
NZ|-42 172.5||New Zealander,Kiwi;neozelandes
NI|12.9 -85||Nicaraguan;nicaraguense
NE|17.5 9.5|Niger|Nigerien;
NG|9.5 8||Nigerian;nigeriano
KP|40.2 127|North Korea,Coreia do Norte|North Korean;norte-coreano
MK|41.6 21.7|North Macedonia,Macedonia do Norte|
NO|62 10||Norwegian;noruegues
OM|21 57||Omani;
PK|30 69.5||Pakistani;paquistanes
PS|31.95 35.25|Palestine,Palestina,West Bank,Cisjordania|Palestinian;palestiniano,palestino
PA|8.5 -80.1||Panamanian;panamiano
PG|-6.5 145||
PY|-23.3 -58.3||Paraguayan;paraguaio
PE|-10 -75.5||Peruvian;peruano
PH|15.5 121||Filipino,Philippine;filipino
PL|52.1 19.3||Polish,Pole;polaco
PT|39.7 -8||Portuguese;portugues
PR|18.2 -66.4||Puerto Rican;porto-riquenho
QA|25.3 51.2|Catar|Qatari;
RO|45.9 25||Romanian;romeno
RU|60 60|Russian Federation|Russian;russo
RW|-2 29.9||Rwandan;ruandes
SA|24 45|Arabia Saudita|Saudi;saudita
SN|14.5 -14.5||Senegalese;senegales
RS|44.2 20.8||Serbian,Serb;servio
SL|8.5 -11.8||
SG|1.35 103.82||Singaporean;
SK|48.7 19.5||Slovak,Slovakian;eslovaco
SI|46.1 14.8||Slovenian,Slovene;esloveno
SO|5 46||Somali;somali
ZA|-30 24.5||South African;sul-africano
KR|36.3 128|South Korea,Coreia do Sul|South Korean;sul-coreano
SS|7.5 30.2||South Sudanese;sul-sudanes
ES|40.2 -3.6||Spanish,Spaniard;espanhol
LK|7.6 80.7||Sri Lankan;
SD|16 30||Sudanese;sudanes
SR|4.2 -56||
SE|62 15.5||Swedish,Swede;sueco
CH|46.8 8.2||Swiss;suico
SY|35 38.5||Syrian;sirio
TW|23.7 121||Taiwanese;taiwanes
TJ|38.6 71||
TZ|-6.3 35||Tanzanian;tanzaniano
TH|15.5 101||Thai;tailandes
TL|-8.8 125.8|East Timor,Timor-Leste|Timorese;timorense
TG|8.6 1||
TO|-21.18 -175.2||
TT|10.45 -61.25|Trinidad|
TN|34.5 9.5||Tunisian;tunisino
TR|39 35|Turkey,Turkiye,Turquia|Turkish,Turk;turco
TM|39.5 59||
UG|1.4 32.4||Ugandan;ugandes
UA|49 32||Ukrainian;ucraniano
AE|24 54.3|UAE,Emirates,EAU,Emirados|Emirati;
GB|53 -1.5|UK,U.K.,Britain,Great Britain,Gra-Bretanha,England,Inglaterra|British,Briton,Brit;britanico
US|39.5 -98.5|US,U.S.,USA,U.S.A.,EUA,America|American;norte-americano,americano,estado-unidense
UY|-32.8 -56||Uruguayan;uruguaio
UZ|41.5 64||Uzbek;
VU|-15.4 166.9||
VA|41.9 12.45|Vatican,Vaticano,Holy See,Santa Se|
VE|7 -66||Venezuelan;venezuelano
VN|16 107.8|Vietnam,Vietna,Vietname|Vietnamese;vietnamita
YE|15.5 47.5|Yemen,Iemen|Yemeni,Houthi;iemenita
ZM|-13.5 27.8||Zambian;
ZW|-19 29.8|Zimbabue|Zimbabwean;
EH|24.5 -13.5|Western Sahara,Sara Ocidental,Saara Ocidental|
`;

export const CITIES = `
PT|38.72 -9.14|Lisbon,Lisboa
PT|41.15 -8.61|Porto,Oporto
PT|41.55 -8.42|Braga
PT|41.44 -8.29|Guimarães?
PT|40.21 -8.43|Coimbra
PT|40.64 -8.65|Aveiro
PT|37.02 -7.93|Faro
PT|37.2 -8.2|Algarve
PT|38.57 -7.91|Évora
PT|38.52 -8.89|Setúbal
PT|39.74 -8.81|Leiria
PT|39.6 -8.4|Fátima?
PT|40.66 -7.91|Viseu
PT|41.3 -7.74|Vila Real
PT|41.81 -6.76|Bragança!
PT|41.69 -8.83|Viana do Castelo
PT|39.24 -8.69|Santarém
PT|39.82 -7.49|Castelo Branco?
PT|39.29 -7.43|Portalegre
PT|38.02 -7.86|Beja
PT|37.96 -8.87|Sines
PT|38.0 -8.0|Alentejo
PT|38.8 -9.38|Sintra
PT|38.7 -9.42|Cascais
PT|38.68 -9.16|Almada
PT|38.76 -9.23|Amadora
PT|38.69 -9.31|Oeiras
PT|41.12 -8.61|Vila Nova de Gaia,Gaia?
PT|41.18 -8.69|Matosinhos
PT|41.38 -8.76|Póvoa de Varzim
PT|41.35 -8.74|Vila do Conde
PT|41.53 -8.62|Barcelos
PT|41.41 -8.52|Famalicão
PT|40.93 -8.25|Arouca
PT|40.15 -8.86|Figueira da Foz
PT|39.6 -9.07|Nazaré?
PT|40.28 -7.5|Covilhã
PT|40.32 -7.61|Serra da Estrela
PT|32.75 -16.98|Madeira?,Funchal
PT|33.06 -16.34|Porto Santo
PT|37.78 -25.5|Azores,Acores,Ponta Delgada
PT|41.16 -7.6|Douro
ES|40.42 -3.7|Madrid
ES|41.39 2.17|Barcelona,Catalonia,Catalunha
ES|39.47 -0.38|Valencia
ES|37.39 -5.99|Seville,Sevilha,Sevilla
ES|36.72 -4.42|Málaga
ES|43.26 -2.93|Bilbao
ES|42.6 -8.0|Galicia,Galiza
ES|42.23 -8.72|Vigo
ES|37.4 -4.7|Andalusia,Andaluzia
ES|28.3 -15.6|Canary Islands,Canarias,Ilhas Canarias
ES|39.6 2.95|Mallorca,Majorca,Maiorca
FR|48.86 2.35|Paris,Elysee,Eliseu
FR|43.3 5.4|Marseille,Marselha
FR|45.76 4.84|Lyon
FR|43.6 1.44|Toulouse
FR|44.84 -0.58|Bordeaux,Bordeus
FR|50.63 3.06|Lille
FR|48.57 7.75|Strasbourg,Estrasburgo
FR|42.1 9.1|Corsica,Corsega
FR|50.95 1.86|Calais
GB|51.51 -0.13|London,Londres,Downing Street,Westminster,Wembley
GB|53.48 -2.24|Manchester
GB|52.48 -1.9|Birmingham
GB|53.41 -2.98|Liverpool
GB|53.8 -1.55|Leeds
GB|53.38 -1.47|Sheffield
GB|51.45 -2.59|Bristol
GB|54.97 -1.61|Newcastle
GB|52.95 -1.15|Nottingham
GB|53.74 -0.34|Hull?
GB|54.91 -1.38|Sunderland
GB|50.82 -0.14|Brighton
GB|50.72 -1.88|Bournemouth
GB|50.9 -1.4|Southampton
GB|52.63 -1.13|Leicester
GB|56.6 -4.2|Scotland,Escocia
GB|55.95 -3.19|Edinburgh,Edimburgo
GB|55.86 -4.25|Glasgow
GB|52.3 -3.7|Wales,Pais de Gales
GB|51.48 -3.18|Cardiff
GB|54.65 -6.7|Northern Ireland,Irlanda do Norte
GB|54.6 -5.93|Belfast
IE|53.35 -6.26|Dublin
DE|52.52 13.4|Berlin,Berlim
DE|48.14 11.58|Munich,Munique
DE|53.55 9.99|Hamburg,Hamburgo
DE|50.11 8.68|Frankfurt
DE|50.94 6.96|Cologne
DE|51.05 13.74|Dresden
DE|48.8 11.6|Bavaria,Baviera
BE|50.85 4.35|Brussels,Bruxelas
BE|51.22 4.4|Antwerp,Antuerpia
NL|52.37 4.9|Amsterdam,Amesterdao
NL|52.08 4.31|The Hague,Hague,Haia
NL|51.92 4.48|Rotterdam,Roterdao
LU|49.61 6.13|Luxembourg City
CH|46.2 6.15|Geneva,Genebra
CH|47.38 8.54|Zurich,Zurique
CH|46.8 9.84|Davos
CH|46.31 7.48|Crans-Montana
AT|48.21 16.37|Vienna,Viena
IT|41.9 12.5|Rome,Roma?
IT|45.46 9.19|Milan,Milao
IT|40.85 14.27|Naples,Napoles
IT|45.07 7.69|Turin,Turim
IT|45.44 12.33|Venice,Veneza
IT|43.77 11.26|Florence?,Florenca
IT|37.6 14.2|Sicily,Sicilia
IT|40 9.1|Sardinia,Sardenha
IT|46.54 12.14|Cortina,Cortina d'Ampezzo
IT|35.51 12.6|Lampedusa
GR|37.98 23.73|Athens,Atenas
GR|35.2 24.9|Crete
GR|39.1 26.3|Lesbos
CY|35.17 33.36|Nicosia
DK|55.68 12.57|Copenhagen,Copenhaga
SE|59.33 18.07|Stockholm,Estocolmo
NO|59.91 10.75|Oslo
FI|60.17 24.94|Helsinki,Helsinquia
IS|64.15 -21.94|Reykjavik
EE|59.44 24.75|Tallinn
LV|56.95 24.11|Riga
LT|54.69 25.28|Vilnius
PL|52.23 21.01|Warsaw,Varsovia
PL|50.06 19.94|Krakow,Cracovia
PL|54.35 18.65|Gdansk
CZ|50.08 14.44|Prague,Praga
SK|48.15 17.11|Bratislava
HU|47.5 19.04|Budapest,Budapeste
RO|44.43 26.1|Bucharest,Bucareste
BG|42.7 23.32|Sofia?
RS|44.79 20.45|Belgrade,Belgrado
HR|45.81 15.98|Zagreb
BA|43.86 18.41|Sarajevo
XK|42.66 21.17|Pristina
AL|41.33 19.82|Tirana
MK|42 21.43|Skopje
SI|46.06 14.51|Ljubljana
MD|47.01 28.86|Chisinau
UA|50.45 30.52|Kyiv,Kiev
UA|49.99 36.23|Kharkiv
UA|46.48 30.73|Odesa,Odessa
UA|49.84 24.03|Lviv
UA|48.47 35.04|Dnipro
UA|47.84 35.14|Zaporizhzhia,Zaporijia
UA|46.64 32.62|Kherson
UA|48.02 37.8|Donetsk,Donbas,Donbass
UA|48.28 37.18|Pokrovsk
UA|45.3 34.4|Crimea,Crimeia
RU|55.76 37.62|Moscow,Moscovo,Kremlin
RU|59.94 30.31|St Petersburg,St. Petersburg,Sao Petersburgo
RU|54.71 20.51|Kaliningrad
RU|51.73 36.19|Kursk
RU|50.6 36.59|Belgorod
RU|43.32 45.69|Chechnya,Chechenia
RU|62 105|Siberia
BY|53.9 27.57|Minsk
GE|41.72 44.79|Tbilisi
AM|40.18 44.51|Yerevan
AZ|40.41 49.87|Baku
TR|41.01 28.96|Istanbul,Istambul
TR|39.93 32.86|Ankara,Ancara
IL|31.78 35.22|Jerusalem
IL|32.08 34.78|Tel Aviv,Telavive
IL|32.79 34.99|Haifa
PS|31.42 34.36|Gaza,Gaza Strip,Faixa de Gaza,Gaza City
PS|31.28 34.25|Rafah
PS|31.53 35.1|Hebron
PS|32.46 35.3|Jenin
LB|33.89 35.5|Beirut,Beirute
SY|33.51 36.29|Damascus,Damasco
SY|36.2 37.16|Aleppo,Alepo
JO|31.95 35.93|Amman
IQ|33.31 44.37|Baghdad,Bagdade
IQ|36.19 44.01|Erbil
IQ|30.51 47.78|Basra
IR|35.69 51.39|Tehran,Teerao
IR|32.65 51.67|Isfahan
IR|26.6 56.3|Strait of Hormuz,Estreito de Ormuz,Hormuz,Ormuz
SA|24.71 46.68|Riyadh,Riade
SA|21.49 39.19|Jeddah
SA|21.39 39.86|Mecca,Meca
AE|25.2 55.27|Dubai
AE|24.45 54.38|Abu Dhabi
QA|25.29 51.53|Doha
YE|15.37 44.19|Sanaa,Sana'a
YE|13.58 44.02|Taiz
YE|12.79 45.02|Aden
YE|14.8 42.95|Hodeidah
EG|30.04 31.24|Cairo
EG|30.6 32.27|Suez,Suez Canal,Canal do Suez
EG|29.5 33.8|Sinai
LY|32.89 13.19|Tripoli
LY|32.12 20.07|Benghazi
TN|36.81 10.18|Tunis
DZ|36.75 3.06|Algiers,Argel
MA|33.97 -6.85|Rabat
MA|33.57 -7.59|Casablanca
MA|31.63 -7.99|Marrakech,Marrakesh,Marraquexe
SD|15.5 32.56|Khartoum,Cartum
SD|13.63 25.35|Darfur,El Fasher
ET|9.03 38.74|Addis Ababa,Adis Abeba
ET|13.8 38.9|Tigray
SO|2.05 45.32|Mogadishu,Mogadiscio
KE|-1.29 36.82|Nairobi
UG|0.35 32.58|Kampala
RW|-1.94 30.06|Kigali
CD|-1.67 29.22|Goma
CD|-4.32 15.31|Kinshasa
NG|9.06 7.49|Abuja
NG|6.52 3.38|Lagos
NG|11.83 13.15|Maiduguri,Borno
GH|5.56 -0.2|Accra
CI|5.36 -4.01|Abidjan
SN|14.72 -17.47|Dakar,Dacar
ML|12.64 -8|Bamako
BF|12.37 -1.52|Ouagadougou
NE|13.51 2.11|Niamey
GW|11.86 -15.6|Bissau
CV|14.93 -23.51|Praia?,Cidade da Praia
AO|-8.84 13.23|Luanda
AO|-5.55 12.2|Cabinda
MZ|-25.97 32.57|Maputo
MZ|-12.6 39.6|Cabo Delgado
MZ|-19.84 34.84|Beira?
ZA|-26.2 28.05|Johannesburg,Joanesburgo
ZA|-33.92 18.42|Cape Town,Cidade do Cabo
ZA|-25.75 28.19|Pretoria
ZW|-17.83 31.05|Harare
AF|34.53 69.17|Kabul,Cabul
AF|31.61 65.71|Kandahar
PK|33.69 73.05|Islamabad
PK|24.86 67.01|Karachi
PK|31.55 74.34|Lahore
PK|34.01 71.58|Peshawar
IN|28.61 77.21|New Delhi,Nova Deli,Delhi,Deli
IN|19.08 72.88|Mumbai,Bombaim
IN|12.97 77.59|Bangalore,Bengaluru
IN|22.57 88.36|Kolkata,Calcuta
IN|13.08 80.27|Chennai
IN|34 75|Kashmir,Caxemira
IN|15.35 74.05|Goa
BD|23.81 90.41|Dhaka,Daca
NP|27.72 85.32|Kathmandu,Catmandu
LK|6.93 79.86|Colombo?
MM|16.87 96.2|Yangon
TH|13.76 100.5|Bangkok,Banguecoque
VN|21.03 105.85|Hanoi
VN|10.82 106.63|Ho Chi Minh City
KH|11.56 104.92|Phnom Penh
MY|3.14 101.69|Kuala Lumpur
ID|-6.21 106.85|Jakarta,Jacarta
ID|-8.4 115.2|Bali
ID|-0.5 101.5|Sumatra
PH|14.6 120.98|Manila
CN|39.9 116.4|Beijing,Pequim
CN|31.23 121.47|Shanghai,Xangai
CN|22.54 114.06|Shenzhen
CN|30.59 114.31|Wuhan
CN|42 86|Xinjiang
CN|31 88.5|Tibet,Tibete
MO|22.16 113.56|Macau,Macao
TW|25.03 121.56|Taipei
JP|35.68 139.69|Tokyo,Toquio
JP|34.69 135.5|Osaka
JP|34.39 132.46|Hiroshima
JP|37.75 140.47|Fukushima
JP|43 142.8|Hokkaido
KR|37.57 126.98|Seoul,Seul
KP|39.03 125.75|Pyongyang
MN|47.89 106.91|Ulaanbaatar
AU|-33.87 151.21|Sydney?,Bondi,Bondi Beach
AU|-37.81 144.96|Melbourne
AU|-27.47 153.03|Brisbane
AU|-31.95 115.86|Perth
AU|-32 147|New South Wales,Nova Gales do Sul
AU|-35.28 149.13|Canberra
AU|-22.5 144.5|Queensland
AU|-42.2 146.6|Tasmania
AU|-42.88 147.33|Hobart
NZ|-36.85 174.76|Auckland
NZ|-41.29 174.78|Wellington?
US|38.9 -77.04|Washington?,Washington DC,Washington D.C.,White House,Casa Branca,Pentagon,Pentagono,Capitol Hill,Capitolio
US|40.71 -74.01|New York,New York City,Nova Iorque,Nova York,Manhattan,Brooklyn,Wall Street
US|34.05 -118.24|Los Angeles,Hollywood
US|37.77 -122.42|San Francisco,Sao Francisco,Silicon Valley
US|37 -120|California
US|41.88 -87.63|Chicago
US|29.76 -95.37|Houston?
US|32.78 -96.8|Dallas
US|31 -99.5|Texas
US|28.3 -81.7|Florida
US|25.76 -80.19|Miami
US|26.68 -80.04|Mar-a-Lago
US|33.75 -84.39|Atlanta
US|42.36 -71.06|Boston
US|39.95 -75.17|Philadelphia,Filadelfia
US|47.61 -122.33|Seattle
US|36.17 -115.14|Las Vegas
US|39.74 -104.99|Denver?
US|42.33 -83.05|Detroit
US|44.98 -93.27|Minneapolis,Minnesota
US|29.95 -90.07|New Orleans,Nova Orleaes
US|45.52 -122.68|Portland
US|41.82 -71.41|Rhode Island
US|64.5 -152|Alaska,Alasca
US|19.6 -155.5|Hawaii,Havai
US|34.2 -111.7|Arizona
US|40.2 -82.7|Ohio
US|37.5 -78.8|Virginia?
US|34.4 -106.1|New Mexico,Novo Mexico
US|28.57 -80.65|Cape Canaveral,Cabo Canaveral,Kennedy Space Center
CA|45.42 -75.7|Ottawa
CA|43.65 -79.38|Toronto
CA|45.5 -73.57|Montreal
CA|49.28 -123.12|Vancouver
CA|52.5 -72|Quebec
CA|54.5 -115|Alberta
MX|19.43 -99.13|Mexico City,Cidade do Mexico
MX|25 -107.5|Sinaloa
CU|23.11 -82.37|Havana
CU|19.98 -75.15|Guantanamo
HT|18.54 -72.34|Port-au-Prince
VE|10.48 -66.9|Caracas
CO|4.71 -74.07|Bogotá
CO|6.24 -75.58|Medellín
EC|-0.18 -78.47|Quito
EC|-2.17 -79.92|Guayaquil
PE|-12.05 -77.04|Lima?
BO|-16.5 -68.15|La Paz
CL|-33.45 -70.67|Santiago?,Santiago do Chile
AR|-34.6 -58.38|Buenos Aires
UY|-34.9 -56.16|Montevideo,Montevideu
PY|-25.26 -57.58|Asunción,Assuncao?
BR|-15.79 -47.88|Brasília
BR|-23.55 -46.63|São Paulo
BR|-22.91 -43.17|Rio de Janeiro
BR|-12.97 -38.5|Salvador?,Bahia,Baia?
BR|-4 -62|Amazon rainforest,Amazonia
FK|-51.7 -59|Falkland Islands,Falklands,Malvinas
PA|9.1 -79.7|Panama Canal,Canal do Panama
AQ|-80 20|Antarctica,Antartida
`;

// Phrases that contain a place's name without being about the place: newspapers, airlines, seas,
// competitions. They are skipped. (A longer place name such as "New Mexico" needs no entry when it
// is a place above: the longest name always wins.)
export const NOT_PLACES = `
New York Times,Washington Post,Los Angeles Times,Boston Globe,Chicago Tribune,Wall Street Journal,Jerusalem Post
Times of Israel,Times of India,China Daily,Moscow Times,Kyiv Independent,Kyiv Post,Texas Instruments
Bank of America,Bank of England,Air France,Air India,Air Canada,British Airways,American Airlines,Turkish Airlines
Qatar Airways,Indian Ocean,South China Sea,Mar da China,Gulf of Mexico,Golfo do Mexico,Gulf of America
American Express,American Football,American football,Paris Saint-Germain,Paris Agreement,Acordo de Paris
Latin America,America Latina,South America,North America,Central America,America do Sul,America do Norte
America Central,Copa America,Captain America,Miss America,New England,Rei de Inglaterra,Emirates Stadium
Emirates Cup,Porto Alegre,Porto Seguro,Porto de,Berlin Wall,Muro de Berlim,Jordan Peele,Georgia Meloni
`;
