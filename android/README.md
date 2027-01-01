# Bernardo's Day for Android

A native app in Kotlin and Jetpack Compose. It uses the same account, server and data as the website, so a change on the phone shows up on the computer and the other way around.

<img src="../docs/screenshots/android.png" alt="Today, Uni, Workouts, Refeições, News and the tutor on a phone" width="100%">

**It does everything the website does,** with the same words, numbers and rules:

- **Today:** the day's schedule, tasks, quick add in English and Portuguese, nutrition with one-tap water, notes, and creating or editing items.
- **Uni:** timetable, exams, deadlines, course units and fees. Moodle, SIGARRA or a typed timetable can be set up in the app.
- **Workouts:** logging sets with a rest timer that vibrates, routines and templates, history, progress, and the CSV and backup files.
- **Refeições:** the day, the week's plan with its shopping list, foods and saved meals, body and goals.
- **News:** top stories, topics, sources, search and the globe. An article opens in the browser.
- **Ask tutor:** an assistant that knows what is in the app. Say what you did, ate or have to do and it is filled in; tell it to move, copy, change or delete what is there (“passa a comida de hoje para ontem”); or ask it something (“what can I still eat today?”). It answers in its own words, in English or Portuguese, remembers the conversation, and everything it does has an Undo. It runs on the phone, after [one download](#ask-tutor).
- **Data and backup:** in the account menu. Copy or save everything, put a backup back, or start over.

- **Works offline.** Everything is saved on the phone first and sent when the server answers, even if the app is closed by then. If another device changed the same data meanwhile, the two versions are merged item by item. The last timetable and news stay readable.
- **Same look.** Colours, type sizes and spacing are those of `css/tokens.css`, in `Theme.kt`. The bars blur the page behind them from Android 12 on.
- Android 8 or later. The app never asks for a permission: it uses the internet connection, and vibrates when a rest is over.

## How it is put together

| | |
|---|---|
| `core/` | Plain Kotlin without Android: what each page shows and what a tap changes. `Dashboard.kt` holds the account's data, saves it and talks to the server (`Api.kt`, `Merge.kt`). Documents stay JSON trees, so fields this app doesn't know survive an edit. |
| `app/` | The screens. `DayScreen.kt` is the frame with the tabs; `TodayPage.kt`, `UniPage.kt`, `WorkoutsPage.kt`, `MealsPage.kt` and `NewsPage.kt` are the pages, and `TutorScreen.kt` the chat; `Components.kt`, `Fields.kt` and `Pages.kt` are the parts they share. |
| `tools/web-fixtures.mjs` | Runs the website's own code (one file per page in `tools/fixtures/`) and writes down its answers, which the tests compare with. |

The exercise library, the globe's map and the tutor's checks are the website's own files, copied in when the app is built. The list of foods is written by `web-fixtures.mjs`.

## Ask tutor

A small language model, [Gemma 4 E2B](https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm), works on the phone. It does one thing well at a time, so a message takes up to three short steps (`js/tutor-assistant.js`): what does it want, then the actions, then the answer, with the data of the day in front of it.

What it picks is checked before it is saved. Days and amounts come from the words that were typed, a thing that isn't in the app can't be changed, and what is doubtful waits for a tap. New entries go through the website's own checks (`js/tutor-actions.js`), so they do the same on both. What it says is never taken for something that was done, and a sentence that claims so is left out. It is a small model all the same: it can get an answer about the day wrong, and knows less than a big one. A food that is in no list gets its estimate, marked as a guess, to tap. On the website, Ask tutor still only fills in and looks up.

- **The model is one download of 2.5 GB,** by Android's download manager: over Wi-Fi unless told otherwise, and it goes on with the app closed. `LocalModel.kt` pins the file by commit, size and SHA-256, and anything else that arrives is thrown away. It needs about 3.7 GB free. “Remove it” in an empty chat deletes it.
- **What it learned from examples of this app** (`tools/train`) comes with the app and goes behind what is in that file (`Lesson.kt`), so a new lesson needs no new download. `app/src/main/assets/tutor-lesson.bin` is not in the repository: 34 MB. Without it the model works as Google made it.
- **It runs on the graphics chip,** in Google's [LiteRT-LM](https://github.com/google-ai-edge/LiteRT-LM) (`Gemma.kt`). The first time it has to get one message right there. If it can't, or the phone's driver takes the app down, the processor does the work from then on. An empty chat says which one it was, and how long the last answer took.
- **It leaves the memory** five minutes after the last message, or a few seconds after the app leaves the screen.
- The chat stays on the phone and goes at sign-out.

## Build and try it

Open this folder in Android Studio, or use JDK 21 and the Android SDK (platform 37.2):

```bash
./gradlew installDebug                          # onto the emulator or a connected phone
```

An emulator has another kind of processor than a phone, so add `-Pabi=x86_64` for a release build in one. Debug builds have both.

A debug build talks to a server on your own computer (`http://10.0.2.2:8080`, which is how the emulator sees it; [how to start one](../README.md#run-it-locally)). For another one, add `-Pserver=https://<your-app>.onrender.com`.

## Tests

```bash
./gradlew :core:test :app:testDebugUnitTest
```

- They start the real server from `server/`, so run `npm install` there first (Node 22.13+). Without it those tests are skipped.
- The app's tests use every page by touch, against that server, and check the result on a second device. They need no phone, and leave pictures of the screens in `app/build/screens/`.
- After a change to the website's quick add, schedule, uni, workouts, meals, news, tutor or backup code, run `node android/tools/web-fixtures.mjs` from the repo root and then the tests. They fail where the app now differs.
- No test runs the language model. What it picked for each new entry is kept in `tools/fixtures/tutor-answers.json`; after a change to its instructions in `js/tutor-actions.js`, those answers have to be made again. After a change to the ones in `js/tutor-assistant.js`, talk to the real model.

## Release

The website's address and the signing key are not in this repository. They go in `android/release.properties`, which git ignores:

```properties
server=https://<your-app>.onrender.com
storeFile=/path/to/day.p12
storePassword=...
keyAlias=day
```

Create a key once with `keytool -genkeypair -keystore day.p12 -storetype PKCS12 -alias day -keyalg RSA -keysize 3072 -validity 10950`, and keep it: Android only installs an update that is signed with the same key.

For each release, raise `versionCode` (and `versionName`) in `app/build.gradle.kts`, then:

```bash
./gradlew :app:assembleRelease                  # app/build/outputs/apk/release/app-release.apk
```

Copy the file to the phone and open it there. Samsung phones refuse apps from outside a store until **Settings > Security and privacy > Auto Blocker** is off; it can go back on afterwards.

## Other people's work in it

[Gemma 4](https://ai.google.dev/gemma) and [LiteRT-LM](https://github.com/google-ai-edge/LiteRT-LM) are Google's, under the Apache License 2.0. [Rhino](https://github.com/mozilla/rhino), which runs the website's JavaScript, is Mozilla's, under the Mozilla Public License 2.0. Inter is under the SIL Open Font License.
