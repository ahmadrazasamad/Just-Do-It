# Build prompt: "JUST DO IT" — a personal Android to-do app

## Who I am and why this app exists

I used SplendApps' "To Do List" app for years. An update added a rule that **automatically deletes completed tasks after 30 days**, with no way to turn it off and no backup in my Google Drive. I lost years of completed tasks, many of them valuable.

So I'm building my own app, **JUST DO IT**, for **personal use only** (not for the Play Store). The single most important rule of this app:

> **Nothing is ever deleted unless I explicitly delete it. Completed tasks are kept forever. My data must survive uninstalls, phone changes and app updates.**

Every design decision should respect that rule.

## How we will work

- **You write all the code.** I use Android Studio only to open the project, build it, and run it on my phone.
- **Build in phases, not all at once.** Do exactly one phase, then stop. At the end of each phase:
  1. Build the project from the command line to make sure it compiles (`gradlew.bat assembleDebug`, using the JDK bundled with Android Studio, usually `C:\Program Files\Android\Android Studio\jbr`), and run the unit tests if the phase has any. Fix any errors before handing over.
  2. Give me a short summary of what you built and a **test checklist** of what to try on my phone.
  3. Commit the phase to Git with a clear message.
  4. **Wait** until I confirm the phase works (or report bugs) before starting the next one.
- If anything in this prompt is unclear or a decision is mine to make, **ask me before starting** rather than guessing.
- Use current stable library versions. Check what my Android Studio / Gradle setup has instead of inventing version numbers.
- Explain things in plain language; I'm comfortable with Android Studio but I want to understand what changed.

## My environment

- Windows 10, Android Studio installed.
- Phone: **Samsung Galaxy A16**, **One UI 9.0 (Android 17)**. Connected over USB with USB debugging.
- Project folder: `E:\MobileAppDevelopment\JustDoIT` (a Git repository).

## Tech stack (decided)

- **Kotlin**, **Jetpack Compose**, **Material 3** (themed with my brand colors; not the default Material look).
- Single-activity app, **Navigation Compose**, MVVM (ViewModel + StateFlow), Kotlin Coroutines/Flow.
- **Room** (on SQLite) for data, with **exported schemas** and **proper migrations**. **Never use destructive migration** (`fallbackToDestructiveMigration` is forbidden: it would wipe my data).
- **DataStore** for settings.
- **Hilt** for dependency injection, **KSP** for annotation processing, Gradle **version catalog**.
- **WorkManager** for background work (auto backup), **AlarmManager** for exact reminders.
- **Media3 ExoPlayer** for the splash video.
- **Jetpack Glance** for the home-screen widget.
- `minSdk 26`, `targetSdk`/`compileSdk` = latest stable available in my Android Studio.
- Package name: `com.justdoit.app` (ask me if you'd prefer something else).

## Brand assets

Source folder: `E:\Graphics and Video(Completed)\Just Do It`

**Copy only these files** into the project (do not copy the `.mov`, `.aep`, `.ai` or PNG files):

| File | Use |
|---|---|
| `logo_Icon - Light BG.svg` | App icon (light), in-app logo on light theme |
| `logo_Icon - Dark BG.svg` | In-app logo on dark theme |
| `logo_Full Logo - Light BG.svg` | Full logo (icon + "JUST DO IT" text), light theme (e.g. About screen, empty states) |
| `logo_Full Logo - Dark BG.svg` | Full logo, dark theme |
| `Logo Animation.mp4` | Splash animation (see Phase 2) |

- Convert the SVGs to Android **VectorDrawable** XML (the paths are simple; the SVGs use CSS classes `.cls-1`/`.cls-2`, so map those to `fillColor`). Keep them as vectors, not PNGs.
- The icon is: a **cyan (#00E5FF) open ring** and a **blue (#0A70FF) check mark** (white check mark in the dark-BG version).
- **Font:** the logo text uses **Century Gothic Bold**. Copy it from `C:\Windows\Fonts\GOTHICB.TTF` into `res/font/` (personal use only). Use it for **headings, screen titles and the app name**. Use the system default sans-serif for task text and body text, for readability.

## Visual design

**Minimal**, like the logo: lots of white space, flat surfaces, no heavy shadows or gradients, rounded corners, thin dividers, the brand colors used as accents, not floods.

**Color palette**

| Role | Color | Notes |
|---|---|---|
| Brand cyan | `#00E5FF` | Accents only: checkbox fill on completion, ring motifs, highlights. **Never for text on light backgrounds** (too low contrast). |
| Brand blue | `#0A70FF` | Primary color: buttons, FAB, links, selected states, text accents. |
| Deep navy | `#0B1220` | Dark-theme background. |
| Off-white | `#F6F9FC` | Light-theme background. |
| Slate gray | `#5B6B82` | Secondary text, completed tasks, metadata (dates, list names). |
| Muted coral | `#FF5C6C` | **Sparingly**: overdue dates and destructive actions (delete) only. |

Derive surfaces from these (e.g. white cards on light, a slightly lighter navy like `#141C2E` on dark). Check text contrast meets accessibility standards in both themes.

- **Light and dark theme**, following the phone's system setting by default, with a manual override in Settings (System / Light / Dark).
- Turn **off Material You dynamic color**; the app must always use the brand palette.
- Use the logo motif: e.g. the checkbox can echo the ring and check mark when a task is completed.
- Subtle, quick animations (task completion, list changes). Nothing flashy.

## Features (version 1)

Familiar to SplendApps' To Do List, without its deletion rule.

**Not included (on purpose):** subtasks/checklists inside a task, priority levels.

### Lists
- Multiple lists (e.g. Personal, Work, Shopping). Create, rename, reorder, delete.
- An "All tasks" view across lists. A default list that can't be deleted.
- Deleting a list asks for confirmation and moves its tasks to Trash (never silently destroys them).

### Tasks
- **Title:** required, max **150 characters**.
- **Note:** optional, max **255 characters**. Show a live character counter; enforce the limit in the UI and in the data layer.
- **Due date** and optional **due time**.
- **Repeat:** none / daily / weekly (pick days) / monthly / yearly / every N days.
  - When a repeating task is completed, **keep the completed occurrence in the archive** and create the next occurrence with the next due date.
- **Reminder** notification at the due time (on by default when a time is set).
- Quick add (a minimal bottom sheet: type a title, press enter, done) plus a full edit screen for date, time, repeat, list, note.
- Tap the checkbox to complete, with a short **Undo** snackbar. Completed tasks can be un-completed.
- Main screen groups active tasks: **Overdue**, **Today**, **Tomorrow**, **Upcoming**, **No date**.

### Completed archive (the reason this app exists)
- Completed tasks are **kept forever**. No automatic cleanup of any kind, ever.
- A Completed screen grouped by completion date (newest first), filterable by list, with search. Use **Paging 3** so it stays smooth with tens of thousands of tasks.
- Each completed task shows its completion date. It can be restored (un-completed) or deleted.

### Trash
- Deleting any task moves it to **Trash** (with Undo). Trash is **never emptied automatically**; only by me, with a confirmation that says it's permanent. Tasks can be restored from Trash.

### Search
- Search titles and notes across active and completed tasks (use Room **FTS4** for speed). Highlight matches.

### Reminders and notifications
- Exact alarms (`AlarmManager.setExactAndAllowWhileIdle`, with `USE_EXACT_ALARM`; this is a reminder app for personal use).
- Request the notification permission (`POST_NOTIFICATIONS`) at a sensible moment, with an explanation; not on first launch.
- Notification actions: **Done** and **Snooze** (10 min).
- Reschedule all reminders after reboot, time/timezone change and app update.
- Samsung aggressively limits background apps: add a Settings item that explains this and opens the system screen where I can set the app's battery usage to **Unrestricted**.

### Backup and restore
- **Manual export** to a file I choose: **JSON** (full, restorable) and **CSV** (readable in Excel/Sheets). Includes lists, active, completed and trashed tasks.
- **Manual import** from a JSON backup, with a choice of **Merge** or **Replace** (Replace needs a clear confirmation).
- **Automatic daily backup** (WorkManager) to a folder **I pick once** via the system folder picker (Storage Access Framework, persistable permission), e.g. `Documents/JustDoIt Backups`. Keep the last **14** backups, named with the date. Show "Last backup: …" in Settings, and a "Back up now" button.
  - The backup must go to a shared folder, **not** app-private storage, so it survives uninstalling the app.
- Also enable Android's built-in **Auto Backup** (to my Google account) for the database and settings, as an extra safety net.
- Add a **schema version** to backup files so future versions can still import old backups.

### Home-screen widget (Glance)
- Shows active tasks of a chosen list (or All tasks), grouped like the main screen.
- Tap a checkbox to complete a task directly from the widget; tap "+" to quick-add; tap a task to open it in the app.
- Matches light/dark theme and the brand palette. Resizable.

### Settings
- Theme (System / Light / Dark), default list, default reminder on/off, backup (folder, last backup, back up now, export, import), battery optimization help, Trash, About (full logo, version).

## Splash screen

1. **System splash** (Android 12+ SplashScreen API via `androidx.core:core-splashscreen`): the **static icon** on a plain background. No animation needed here.
2. **In-app animated splash**, right after: play **`Logo Animation.mp4`** (from `res/raw`) with **Media3 ExoPlayer**, muted, no controls, fitted to the screen center.
   - The screen's background color must **exactly match the video's background color** so the handover from the system splash is invisible. Determine the video's background color precisely (e.g. read a decoded frame). If you can't, **ask me**. Use the same color for the system splash background.
   - Avoid the black flash ExoPlayer can show before the first frame: keep the view hidden or show a matching placeholder until the first frame is rendered.
   - The video is about 3 seconds. Let a tap skip it. Play it only on a **cold start**, not when returning to the app.
   - Load the database in parallel so the main screen is ready when the video ends.
   - **Don't use Lottie.** The Lottie files I generated are just embedded frame images converted from the video (no real vector animation), so they're not lighter and drop frames.

## Launcher icon

- **Adaptive icon**: the logo icon as the foreground layer (scaled to fit the 66dp safe zone inside the 108dp canvas), a plain background layer (white in light style), and a **monochrome** layer so it works with Samsung/Android themed icons.
- App label: **JUST DO IT**.

## Quality rules

- **Data safety first:** Room migrations with tests, no destructive migrations, no code path that deletes data without my explicit action.
- Smooth with large data: before Phase 9 is done, test with **20,000+ tasks** (a debug-only button that generates fake tasks; never included in the release build).
- Unit tests for: the repeat-date calculation, backup export → import round trip, and database migrations.
- Handle rotation, process death, and Android back gestures correctly.
- Accessibility: content descriptions, touch targets ≥ 48dp, readable contrast.

## Phases

**Phase 0: Me (manual setup, before you start).** I will create a new project in Android Studio: *Empty Activity* (Compose), name **JUST DO IT**, package `com.justdoit.app`, language Kotlin, minimum SDK API 26, in `E:\MobileAppDevelopment\JustDoIT`, and run it once on my phone to confirm the phone connection works. Then I'll tell you to begin. This prompt file (`JUST-DO-IT-build-prompt.md`) sits in the project root; keep it there and commit it with the project. If the folder already has a project when you start, inspect it first.

**Phase 1: Foundation.** Git setup (`.gitignore` for Android), version catalog and dependencies, Hilt, theme (palette, Century Gothic typography, shapes, light/dark), copy the brand assets, convert SVGs to vector drawables, adaptive launcher icon with monochrome layer, app name. A placeholder home screen showing the full logo, to check theme and fonts on my phone.

**Phase 2: Splash.** System splash + MP4 splash as described above.

**Phase 3: Data layer.** Room entities (lists, tasks, FTS table), DAOs, repository, schema export, migration test setup, seeded default list. Unit tests. No new UI except what's needed to verify.

**Phase 4: Core UI.** Main screen with grouping, list switcher, quick add, edit screen (title, note with 255-char counter, list), complete/un-complete with undo, delete to Trash with undo, list management.

**Phase 5: Dates, repeat and reminders.** Due date/time pickers, repeat rules, exact-alarm reminders with Done/Snooze actions, rescheduling after reboot, notification permission flow, Samsung battery help screen.

**Phase 6: Completed archive, Trash and search.**

**Phase 7: Backup and Settings.** Export JSON/CSV, import (merge/replace), automatic daily backup to a chosen folder, Android Auto Backup, Settings screen.

**Phase 8: Widget.**

**Phase 9: Polish and release build.** Animations, empty states, accessibility pass, 20,000-task performance test, final bug sweep, and a **signed release APK** for my phone (walk me through creating and safely storing the signing key; losing it means I can't install updates over the app without uninstalling).

Start by asking any questions you have, then wait for me to confirm Phase 0 is done.
