<p align="center">
  <img src="design/logo/logo_Full%20Logo%20-%20Light%20BG.svg" alt="JUST DO IT" width="280">
</p>

<p align="center"><b>A personal Android to-do app that never throws your history away.</b></p>

---

## Why this app exists

For years I kept my to-do list in a popular to-do app. Then an update started **deleting completed
tasks automatically after 30 days**, with no way to turn it off and no backup, and years of finished
tasks were gone.

JUST DO IT is my replacement, built for my own phone. It follows one rule:

> **Nothing is deleted unless I delete it.** Completed tasks are kept forever, and the data survives
> uninstalls, phone changes and app updates.

## Features

**Tasks and lists**
- Lists (Personal, Work, Shopping…) plus an **All Tasks** view, with a default list for quick adds.
- Every task has a **due date and time**; the main screen groups them into Overdue, Today, Tomorrow
  and Upcoming.
- **Quick add** from a bottom sheet, or a full edit screen with a note (with a live character count),
  list, date, time and repeat.
- **Repeats**: daily, weekly (chosen days), monthly or yearly, every N days/weeks/months/years.
  Month-end dates stay correct (the 31st falls on the 30th in shorter months, then goes back), and
  each repeat chooses what happens after missed occurrences: **skip** to the next one, or **catch up**
  on each one.

**Nothing gets lost**
- **Completed** keeps every finished task forever, each occurrence of a repeat as its own entry,
  showing both the due date and the day it was done when it was late. Searchable, filterable by list,
  and smooth with tens of thousands of entries.
- **Trash** for everything you delete, with Undo, restore, and a per-item countdown. Deleting a list
  keeps its tasks together, so "Restore list" brings everything back. Trash empties itself after
  30 days (or never, if you choose).
- **Backups**: a daily automatic backup (JSON) to a folder you pick, skipped when nothing changed,
  keeping the last 14 days plus the first backup of every month forever. Plus manual export to
  JSON or CSV (opens in Excel, Urdu and emoji included), import by **Merge** or **Replace**,
  one-tap **Share latest backup**, and a monthly reminder to copy a backup off the phone.

**Reminders**
- An exact-time notification for every task, with **Done** and **Snooze**, and a **daily summary**
  of today's and overdue tasks at the time you choose.
- **Read aloud** (on by default, can be turned off): the phone says the reminder, but it waits for
  other apps' sound to stop first, so it never talks over an alarm or a call.
- Reminders come back after a reboot or a time-zone change; a help screen explains Samsung's
  battery settings.

**Everything else**
- **Search** across titles and notes (Urdu and accented letters too), with status and list filters.
- A resizable **home-screen widget** with your tasks, down to 2 cells wide.
- Light and dark themes in the app's own palette, an animated splash screen, and accessibility
  labels, large touch targets and readable contrast throughout.

## Screenshots

| Light | Dark |
|:---:|:---:|
| <img src="docs/screenshots/light-main.png" width="260" alt="Main screen, light theme"> | <img src="docs/screenshots/dark-main.png" width="260" alt="Main screen, dark theme"> |
| <img src="docs/screenshots/light-edit.png" width="260" alt="Editing a task, light theme"> | <img src="docs/screenshots/dark-edit.png" width="260" alt="Editing a task, dark theme"> |
| <img src="docs/screenshots/light-completed.png" width="260" alt="Completed tasks, light theme"> | <img src="docs/screenshots/dark-completed.png" width="260" alt="Completed tasks, dark theme"> |
| <img src="docs/screenshots/light-search.png" width="260" alt="Search, light theme"> | <img src="docs/screenshots/dark-search.png" width="260" alt="Search, dark theme"> |

*The tasks in the screenshots are made-up samples.*

## Tech stack

| | |
|---|---|
| Language and UI | Kotlin, Jetpack Compose, Material 3 (brand theme, no dynamic colour) |
| Architecture | Single activity, Navigation Compose, MVVM (ViewModel + StateFlow), coroutines and Flow |
| Data | Room on SQLite (exported schemas, migration tests, FTS4 search), Paging 3, DataStore |
| Background work | WorkManager (backups, Trash), AlarmManager exact alarms (reminders) |
| Other | Hilt + KSP, Jetpack Glance (widget), SplashScreen API, Android Text-to-Speech |
| Tests | JUnit and Robolectric unit tests on the JVM |
| Build | Gradle (Kotlin DSL, version catalog), AGP 9, minSdk 26, targetSdk 37 |

## Architecture

```
app/src/main/java/com/justdoit/app/
├── data/        Room database (entities, DAOs, triggers), TaskRepository, settings (DataStore)
├── reminders/   Alarm scheduling, notifications, the daily summary, Done/Snooze actions
├── speech/      Reading reminders aloud without talking over other sounds
├── backup/      JSON and CSV formats, import (Merge/Replace), daily backup worker, retention
├── trash/       The daily job that empties Trash after 30 days
├── widget/      The Glance home-screen widget
├── ui/          Compose screens (main, edit, Completed, Trash, search, settings…), navigation, theme
└── devtools/    A hook for debug-only test-data tools (the code itself is in app/src/debug)
```

- **One source of truth.** Screens observe the database through Flows, so every change (from a
  screen, a notification action, an import or the widget) shows up everywhere at once.
- **Rules live in the data layer.** Text limits, blank-title checks, repeat calculations and
  "deleting a list moves its tasks to Trash together" are enforced in `TaskRepository` and the
  database itself, not only in the UI.
- **Safe by design.** No destructive migrations, no cascading deletes, and a database change counter
  (kept by SQLite triggers) so unchanged days don't produce duplicate backups. The only automatic
  deletion is emptying Trash, which never touches active or completed tasks.
- **Fast with lots of data.** Indexed queries for every screen, paging for Completed, and full-text
  search. Tested on a real phone with 20,000 tasks.

## Building it yourself

**You need:** Android Studio 2026.2.3 or newer, with its bundled JDK 25 (the Gradle daemon is set to
JDK 25, and AGP 9.5 with compileSdk 37 needs a recent Android Studio), and an Android phone or
emulator running Android 8.0 or newer.

**1. Add the brand font.** The app's headings use **Century Gothic Bold**, a commercial font that
can't be shared in this repository. Copy your licensed copy (TrueType) to

```
app/src/main/res/font/century_gothic_bold.ttf
```

The file name must be exactly that: lowercase, with underscores. Git ignores it.

- **Windows:** it's usually installed as `C:\Windows\Fonts\GOTHICB.TTF`. Copy it and rename it.
- **macOS:** it comes with Microsoft Office. Look in Font Book for *Century Gothic Bold*, then
  right-click it and choose *Show in Finder*.
- **Linux:** it isn't installed by default. Copy the TrueType file from a licensed source.

If the font is missing, the build stops with a message that says where to put it.

**2. Set up signing.** Debug and release builds are both signed with one key, so any build can be
installed as an update without uninstalling (which would delete the app's data). Create your own key
with `keytool`, then a `keystore.properties` file next to it:

```properties
storeFile=justdoit-release.jks
storePassword=...
keyAlias=...
keyPassword=...
```

By default the build looks for `../JustDoIT-signing/keystore.properties` (a folder next to the
project). To keep it elsewhere, add `justdoit.signing.properties=<path>` to the `gradle.properties`
file in your Gradle user home. Keep the key and its passwords out of the repository.

**3. Build and test.**

```
./gradlew testDebugUnitTest      # unit tests (Robolectric, on your computer)
./gradlew assembleDebug          # debug APK, with developer test-data tools in Settings
./gradlew assembleRelease        # release APK (R8 shrinks the AndroidX and Kotlin libraries)
```

On Windows, use `gradlew.bat`. The APKs are in `app/build/outputs/apk/`.

## How it was built

I did AI-assisted development for building and testing this app.
