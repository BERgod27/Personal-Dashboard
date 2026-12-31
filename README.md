# Bernardo's Day

**A full-stack personal dashboard for university life: timetable and deadlines synced from the university's systems, a gym log, a nutrition tracker and a news page that groups headlines into stories and maps them on a globe. I designed, built, secured and deployed it on my own, with no framework and no build step.**

![Today view: schedule, tasks and nutrition on one screen](docs/screenshots/today-dark.png)

| | |
|---|---|
| **Scope** | 5 product areas, about 16,000 lines of JavaScript, CSS, HTML and Python |
| **Stack** | Vanilla JS front end, Node.js 22 server, Postgres or SQLite, Python scripts |
| **Quality** | 106 automated tests (Node test runner and Python `unittest`), all passing |
| **Shipped** | Deployed on Render + Neon Postgres from a one-file Blueprint; installable on a phone |
| **Built** | October to December 2026, about 70 commits merged through pull requests |

## What this project shows

- **Building for a real user.** I made it for my own life as an engineering student at FEUP (University of Porto), and it grew one need at a time: a planner, then university sync, then workouts, meals and news.
- **Integrating with a system that has no API.** The University of Porto's student system (SIGARRA) has no public API. The server signs in and reads its pages the same way the university's own open-source app does, and a fake SIGARRA in the test suite lets the integration be tested offline.
- **Security for real credentials.** The app stores university logins, so it has scrypt password hashing, encrypted secrets, a strict Content Security Policy, same-origin checks and rate limits. See [Security](#security).
- **Algorithms where they matter.** News headlines are grouped into stories by TF-IDF similarity in English and Portuguese, places are read from headlines to pin stories on a globe, and the nutrition goal calculator switches to the user's *measured* energy burn from their weight trend.
- **Front-end craft without a framework.** A module system, a design-token theme, a hand-drawn canvas globe and an SVG muscle map, all in plain JavaScript that the browser runs as written.

## Features

### Today: one screen for the whole day
- Timeline, tasks (overdue, due today, anytime) and notes, with a week strip.
- **Natural-language quick add** in English and Portuguese: `Calculus 9:00-10:30 #uni weekly` creates a weekly class, `gym 18h tomorrow` an event, `buy oats` a task. Words like *hoje*, *amanhã*, *seg* and *às 13h* work too.
- Every module feeds the day: classes and exams appear on the schedule, Moodle deadlines become tasks, logged workouts show up, and a card tracks calories, macros and water.
- Keyboard first: `←`/`→` change day, `t` today, `/` quick add, `1`–`5` switch tabs.

### Uni: timetable, exams and deadlines, synced
![Uni tab: a week of classes](docs/screenshots/uni.png)

- Weekly timetable, upcoming exams and the next 14 days of deadlines.
- Deadlines from **Moodle**; timetable, exams, course units, fees and print balance from **SIGARRA**.
- When the university's bot protection blocks the server, a **local sync tool** runs the same sign-in on the student's own computer and pushes the result with a revocable key, so the password never leaves their machine.
- Each source fails on its own: a broken sync keeps the last good data and shows the error, and a typed-in timetable always works.

### Workouts: a complete gym log
![Workout progress: training calendar, muscle map and weekly totals](docs/screenshots/workouts-progress.png)

- Log sets next to last session's numbers, with a rest timer and warm-up sets; a workout in progress survives a reload.
- About 1,300 exercises with muscle and equipment filters and instructions, plus Push/Pull/Legs, Upper/Lower and 5×5 templates.
- Progress: streaks, training calendar, personal records, best set per rep range, estimated 1RM (Epley), muscle recovery and a front/back muscle map in inline SVG.
- Imports history from **Strong**, **Hevy** and **FitNotes** CSV exports (matched by column headers, safe to run twice).

### Meals: nutrition tracking
![Meals tab: daily log with macros, water and weight trend](docs/screenshots/meals.png)

- About 300 built-in foods (including Portuguese dishes), custom foods and saved recipes; a weekly plan with a shopping list.
- Weight trend smoothed with an exponential moving average, so daily water swings don't hide the direction.
- A goal calculator that starts from Mifflin-St Jeor and, after two weeks of logs, switches to the user's measured burn: average intake minus the energy implied by the weight trend.

### Ask: say it, and it is filled in
- A chat on every tab turns a sentence in English or Portuguese into entries: *2 eggs and 80 g of oats for breakfast*, *supino 4x8 com 70 kg*, *dentist on Friday at 15:30*. It fills in meals, water, weight, workouts, tasks and events, each with an Undo, and answers *what do I have tomorrow?* from what is saved.
- It runs on a small open model (Gemma 4 E2B) **on the device**, on its graphics chip through WebGPU: no API key, no cost, and what you type is not sent anywhere. It needs Chrome or Edge and one 2 GB download per device, which survives a pause, a lost connection or a closed tab.
- **The model only picks the action.** Days, times, distances and amounts are read from the sentence by plain code, foods and exercises are looked up in the app's own lists, and what doesn't add up waits for a tap. Of 144 sentences it had never seen, 133 came out right the first time and 2 saved something they shouldn't have (the same model, run in llama.cpp). Of 50 longer ones that list several things, 43 did (run in LiteRT-LM); for most of the rest, the chat asked or said what was missing.

### News: stories, topics and a globe
![News globe: the top stories pinned where they happened](docs/screenshots/news-globe.png)

- About 40 feeds from Portuguese and international outlets, grouped like Google News: the same event from several outlets becomes one story with a lead, related coverage and a full-coverage list.
- Stories are ranked by how many outlets cover them and how fresh they are, and filed under eight topics.
- The **Globe** tab pins the top stories where they happened, reading place names from the headlines with a small gazetteer, and draws the world on a 2D canvas you can turn and zoom.
- A dependency-free RSS/Atom parser, with fallback addresses for outlets that refuse requests from hosting providers.

<sub>Screenshots use demo data: the app's example items, a sample uni file and generated workout and meal logs. The globe shows public headlines.</sub>

### On a phone
<img src="docs/screenshots/phone.png" alt="Today and workout progress on a phone" width="520">

Works from 375 px wide, with a bottom tab bar, and installs to the home screen. The hosted app opens at once and without a connection: a service worker (`sw.js`) keeps its files, the timetable and the last headlines on the device, and changes made offline are sent when the connection is back.

A native **Android app** (Kotlin, Jetpack Compose) has the same five pages, shares the account and works offline: [`android/`](android/README.md).

## Architecture

```
            Browser (index.html)
  ┌──────────────────────────────────────────────┐
  │ Shell: store.js · core.js · app.js · tabs.js │
  │   module registry ── quick-add parser        │
  │ Modules (each also runs standalone):         │
  │   uni · workouts · meals · news              │
  │ Ask tutor: model in a worker (WebGPU)        │
  │ localStorage  ◄── online.js (hosted mode)    │
  └────────────────────────┬─────────────────────┘
                           │ JSON over HTTPS, same origin
  ┌────────────────────────▼─────────────────────┐
  │ server/server.mjs (Node, no framework)       │
  │   auth + sessions ─ security.mjs             │
  │   synced documents ─ db.mjs ─► Postgres / SQLite
  │   uni sync ─ uni.mjs, sigarra.mjs ─► Moodle, SIGARRA
  │   news ─ modules/news ─► RSS / Atom feeds    │
  └──────────────────────────────────────────────┘
```

- **Local-first.** Everything works in the browser alone, with data in `localStorage`. The server is an add-on for sign-in, sync across devices and server-side data fetching.
- **Module registry.** `Dashboard.registerModule({...})` lets a module draw its panel, add items to the schedule and add tasks. Each module also works as a standalone page.
- **Sync without a sync engine.** Each `localStorage` key is one versioned JSON document on the server. `online.js` loads them before the app starts (a device that has signed in before starts from its own copy and catches up right after), saves each change within a second and reloads when another device saved something newer, so the front end doesn't need to know whether it's online. If two devices changed the same document, nothing is overwritten: a notice asks which version to keep.
- **One data contract.** The Python script and the server both write the same `uni/1` JSON, so the Uni panel doesn't care where its data came from.

## Tech stack

| Layer | What |
|---|---|
| Front end | Vanilla JavaScript (IIFEs, ES modules, a Web Component with shadow DOM), HTML, CSS custom properties. No framework, bundler or transpiler. |
| Design | One token file for colour, type, spacing and motion; frosted-glass surfaces with a solid fallback for browsers without blur or with reduced transparency; self-hosted Inter. |
| On-device AI | Gemma 4 E2B on [LiteRT-LM](vendor/litert-lm-0.21.0/README.md) (WebGPU and WebAssembly) in a Web Worker, kept in the browser's private file storage. |
| Server | Node.js 22 (`node:http`, `node:crypto`, built-in `node:sqlite`, `node:test`) and a handful of dependencies: `pg` and an HTML parser for SIGARRA's pages. |
| Data | `localStorage`; Postgres (Neon) or SQLite on the server. |
| Scripts | Python 3, standard library only, for the local uni sync and the exercise-data build. |
| Hosting | Render Blueprint (`render.yaml`) or any container host (`Dockerfile`). |

## Security

- Passwords hashed with scrypt; sign-in rate limited and constant-time for unknown usernames.
- Random session tokens in an HttpOnly, SameSite=Lax, Secure cookie, stored only as SHA-256 hashes; "sign out on all devices".
- State-changing requests must come from the same origin.
- Strict Content Security Policy (only the site's own scripts, no CDNs, no framing; only the tutor's worker may run WebAssembly and reach the host of its model) plus HSTS, `nosniff`, `Referrer-Policy`, `Permissions-Policy`, CORP and COOP.
- Only front-end files are served; server code and data are refused under any spelling of their names (case, trailing dot, backslash).
- The Moodle link and a remembered SIGARRA password are encrypted with AES-256-GCM under a key derived (HKDF) from a secret that lives only in the host's environment. A password SIGARRA rejects is deleted at once, so background refreshes can't lock the account.
- The SIGARRA client only talks to `*.up.pt` and refuses redirects elsewhere; news feeds may only redirect to public https addresses and are capped at 5 MB.
- Sign-up needs a setup code, and only one account exists unless the host allows more.

## Engineering decisions

- **No framework, no build step.** The browser runs the files as written. The app loads fast, reads easily and won't need a toolchain upgrade to keep working.
- **Graceful degradation everywhere.** Each data source fails on its own and says so; the panels explain what to run when data is missing.
- **Tested against fakes of the outside world.** The SIGARRA tests run against a fake server built from the real app's requests, and the news tests run the real fetch and grouping code against local sample feeds.
- **Licences respected.** The exercise dataset is MIT and keeps its notice. Ideas taken from non-commercial or AGPL projects were reimplemented from scratch from published formulas, and the module READMEs credit them.

## Run it locally

**Front end only** (no install):

```bash
git clone https://github.com/BERgod27/Personal-Dashboard.git
cd Personal-Dashboard
python3 -m http.server 8000      # open http://localhost:8000
```

On the Uni tab, **Show example data** loads a sample timetable. For live headlines, run `node server.mjs` in `modules/news` ([README](modules/news/README.md)).

**With the server** (Node 22.13+):

```bash
cd server && npm install
APP_SECRET=$(openssl rand -base64 36) SIGNUP_CODE=pick-one npm start
# open http://localhost:8080 and sign up with your SIGNUP_CODE
```

Without `DATABASE_URL` it uses a local SQLite file.

**Tests:**

```bash
cd server && npm test                                     # server: 66 tests
node --test modules/news/test/*.test.mjs                  # news: 32 tests (from the repo root)
cd modules/uni && python3 -m unittest discover -s tests   # uni sync: 8 tests
cd android && ./gradlew :core:test :app:testDebugUnitTest # Android app: 63 tests (needs the Android SDK)
```

## Deploy

- **Render + Neon (free):** `render.yaml` is a Render Blueprint. Create a Neon Postgres, choose **New → Blueprint** on Render, paste `DATABASE_URL` and pick a `SIGNUP_CODE`; the other secrets are generated for you. Health check at `/api/health`.
- **Any container host:** the `Dockerfile` runs the server on Node 22 Alpine with SQLite on a `/data` volume, or Postgres if `DATABASE_URL` is set.

Full steps and every environment variable: [server/README.md](server/README.md).

## Project layout

```
index.html, login.html   page shells
sw.js                    service worker: the hosted app opens offline
css/                     tokens.css (design tokens), app.css, online.css
js/                      shell: store, module registry, daily view, tabs; online.js for hosted mode; tutor*.js for Ask
modules/uni/             uni panel + Python sync script
modules/workouts/        workout tracker, exercise library, insights, CSV import/export
modules/meals/           meal planner and nutrition tracker
modules/news/            feed parser, story grouping, globe, <news-panel> component
vendor/                  LiteRT-LM, the engine that runs the tutor's model
server/                  Node server: auth, sync, SIGARRA/Moodle, news, tests
android/                 native Android app for the same account (Kotlin, Jetpack Compose)
```

Each module has its own README with its data format and how to mount it elsewhere.

## Roadmap

- Per-field merging when two devices edit at once (today one whole version is kept, and the app asks which).
- A public demo mode so visitors can try the hosted version without an account.
- Continuous integration running all three test suites on every push.

## License

MIT, see [LICENSE](LICENSE). The Inter font is under the SIL Open Font License (`fonts/OFL.txt`); the exercise data in `modules/workouts/exercises.js` and `exercise-howto.js` is MIT, with its notice in those files.
