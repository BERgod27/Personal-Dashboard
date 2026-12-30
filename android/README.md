# Bernardo's Day for Android

A native app in Kotlin and Jetpack Compose. It uses the same account, server and data as the website, so a change on the phone shows up on the computer and the other way around.

<img src="../docs/screenshots/android.png" alt="Today, Uni, Workouts, Refeições and News on a phone" width="100%">

**All five pages are native,** with the website's words, numbers and rules:

- **Today:** the day's schedule, tasks, quick add in English and Portuguese, nutrition with one-tap water, notes, and creating or editing items.
- **Uni:** timetable, exams, deadlines, course units and fees. Moodle, SIGARRA or a typed timetable can be set up in the app.
- **Workouts:** logging sets with a rest timer that vibrates, routines and templates, history, progress, and the CSV and backup files.
- **Refeições:** the day, the week's plan with its shopping list, foods and saved meals, body and goals.
- **News:** top stories, topics, sources, search and the globe. An article opens in the browser.

The Ask tutor, and Data and backup, are still only on the website.

- **Works offline.** Everything is saved on the phone first and sent when the server answers, even if the app is closed by then. If another device changed the same data meanwhile, the two versions are merged item by item. The last timetable and news stay readable.
- **Same look.** Colours, type sizes and spacing are those of `css/tokens.css`, in `Theme.kt`. The bars blur the page behind them from Android 12 on.
- Android 8 or later. The app never asks for a permission: it uses the internet connection, and vibrates when a rest is over.

## How it is put together

| | |
|---|---|
| `core/` | Plain Kotlin without Android: what each page shows and what a tap changes. `Dashboard.kt` holds the account's data, saves it and talks to the server (`Api.kt`, `Merge.kt`). Documents stay JSON trees, so fields this app doesn't know survive an edit. |
| `app/` | The screens. `DayScreen.kt` is the frame with the tabs; `TodayPage.kt`, `UniPage.kt`, `WorkoutsPage.kt`, `MealsPage.kt` and `NewsPage.kt` are the pages; `Components.kt`, `Fields.kt` and `Pages.kt` are the parts they share. |
| `tools/web-fixtures.mjs` | Runs the website's own code (one file per page in `tools/fixtures/`) and writes down its answers, which the tests compare with. |

The exercise library and the globe's map are the website's own files, copied in when the app is built. The list of foods is written by `web-fixtures.mjs`.

## Build and try it

Open this folder in Android Studio, or use JDK 21 and the Android SDK (platform 37.2):

```bash
./gradlew installDebug                          # onto the emulator or a connected phone
```

A debug build talks to a server on your own computer (`http://10.0.2.2:8080`, which is how the emulator sees it; [how to start one](../README.md#run-it-locally)). For another one, add `-Pserver=https://<your-app>.onrender.com`.

## Tests

```bash
./gradlew :core:test :app:testDebugUnitTest
```

- They start the real server from `server/`, so run `npm install` there first (Node 22.13+). Without it those tests are skipped.
- The app's tests use every page by touch, against that server, and check the result on a second device. They need no phone, and leave pictures of the screens in `app/build/screens/`.
- After a change to the website's quick add, schedule, uni, workouts, meals or news code, run `node android/tools/web-fixtures.mjs` from the repo root and then the tests. They fail where the app now differs.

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
