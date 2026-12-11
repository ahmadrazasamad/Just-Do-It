# Build prompt: "JUST DO IT" — a personal Android to-do app

## Who I am and why this app exists

I used SplendApps' "To Do List" app for years. An update added a rule that **automatically deletes completed tasks after 30 days**, with no way to turn it off and no backup in my Google Drive. I lost years of completed tasks, many of them valuable.

So I'm building my own app, **JUST DO IT**, for **personal use only** (not for the Play Store). The single most important rule of this app:

> **Nothing is ever deleted unless I explicitly delete it. Completed tasks are kept forever. My data must survive uninstalls, phone changes and app updates.**

Every design decision should respect that rule.

## How we will work

- **You write all the code.** I use Android Studio only to open the project, build it, and run it on my phone.
- **Build in phases, not all at once.** Do exactly one phase, then stop. At the end of each phase:
  1. Build the project from the command line to make sure it compiles (`gradlew.bat assembleDebug`, with `JAVA_HOME` set to Android Studio's bundled JDK: `C:\Program Files\Android\Android Studio\jbr`), and run the unit tests if the phase has any. Fix any errors before handing over.
  2. Give me a short summary of what you built and a **test checklist** of what to try on my phone.
  3. **Don't commit or push.** I run every Git commit and push myself. Give me a ready-to-use **commit message** for the phase (a short subject line, a blank line, then a few bullet points). If the phase is big, you may suggest splitting it into several commits, each with its message and the files it covers.
  4. **Wait** until I confirm the phase works (or report bugs), and wait for me to say "continue" before starting the next phase.
- Never run `git commit`, `git push`, or anything that rewrites Git history. Reading Git (`git status`, `git diff`, `git log`) is fine.
- If anything in this prompt is unclear or a decision is mine to make, **ask me before starting** rather than guessing.
- Use current stable library versions. Check what my Android Studio / Gradle setup has instead of inventing version numbers.
- Explain things in plain language; I'm comfortable with Android Studio but I want to understand what changed.
- A second Claude chat reviews each phase for me. Keep commit messages and phase summaries clear enough that someone reading the Git history can follow what changed and why.
- **The repository is public**, to showcase the project. Never put secrets, passwords, signing files, personal data, or the Century Gothic font file in it.

## My environment

- Windows 10, **Android Studio 2026.2.3**, installed in `C:\Program Files\Android\Android Studio` (bundled JDK in `jbr`, Java 25).
- Android SDK: `C:\Users\hp\AppData\Local\Android\Sdk`.
- Phone: **Samsung Galaxy A16**, **One UI 9.0 (Android 17)**. Connected over USB with USB debugging.
- Project folder: `E:\MobileAppDevelopment\JustDoIT`, a Git repository on branch `master` with remote `origin` = `https://github.com/ahmadrazasamad/Just-Do-It.git` (**public** repository).
- Python 3.13 with OpenCV (`cv2`) is installed, if you need to inspect video frames.

## Tech stack (decided)

- **Kotlin**, **Jetpack Compose**, **Material 3** (themed with my brand colors; not the default Material look).
- Single-activity app, **Navigation Compose**, MVVM (ViewModel + StateFlow), Kotlin Coroutines/Flow.
- **Room** (on SQLite) for data, with **exported schemas** and **proper migrations**. **Never use destructive migration** (`fallbackToDestructiveMigration` is forbidden: it would wipe my data).
- **DataStore** for settings.
- **Hilt** for dependency injection, **KSP** for annotation processing, Gradle **version catalog**.
- **WorkManager** for background work (auto backup), **AlarmManager** for exact reminders.
- **`androidx.core:core-splashscreen`** plus Compose animation for the splash (no video player, no Lottie).
- **Jetpack Glance** for the home-screen widget.
- `minSdk 26`, `targetSdk`/`compileSdk` = latest stable available in my Android Studio.
- Package name: `com.justdoit.app`.

## Signing (set up in Phase 1, never changed afterwards)

Android only installs an update over an existing app if both are signed with the **same key**. If the key ever changes, the only way to install is to uninstall first, and **uninstalling deletes all my tasks**. So:

- In Phase 1, walk me through creating **one release keystore** with `keytool`. **I run the command and type the passwords myself**; you never see them.
- Store the keystore **outside the project folder**: `E:\MobileAppDevelopment\JustDoIT-signing\justdoit-release.jks`. The passwords go in `E:\MobileAppDevelopment\JustDoIT-signing\keystore.properties`, which I fill in myself and Gradle reads from there.
- Configure **both the debug and the release build** to sign with this key, so every build from day one can update the one before it. If the properties file is missing, the build must fail with a clear message, not silently fall back to the debug key.
- Make sure the keystore, `keystore.properties`, and any `*.jks` / `*.keystore` file can never be committed (`.gitignore`).
- Tell me to back up the keystore file and its passwords **off this PC** (e.g. a password manager plus a USB drive or cloud folder). Losing them means I can never update the app without uninstalling it.
- Warn me: if Android Studio ever offers to **uninstall the existing app** to install a build, I must say **no** and ask you first.

## Brand assets

Source folder: `E:\Graphics and Video(Completed)\Just Do It`

The light and dark SVG versions have **identical shapes**; only the color of the check mark and text differs. So the app uses **one file per shape**, and the colors come from the theme.

**Copy only these 2 files** into the project folder `design/logo/` (do not copy the Dark BG SVGs or any `.mp4`, `.mov`, `.aep`, `.ai` or PNG files). They're my own designs and are committed as the source of truth for the logo:

| File | Use |
|---|---|
| `logo_Icon - Light BG.svg` | The icon (ring + check mark): launcher icon, splash icon, in-app logo |
| `logo_Full Logo - Light BG.svg` | The full logo (icon + "JUST DO IT" text): splash, About screen, empty states |

**Logo colors** (class `.cls-1` = ring, `.cls-2` = check mark and text):

| Part | Light theme | Dark theme |
|---|---|---|
| Ring | `#00E5FF` | `#00E5FF` |
| Check mark and text | `#0A70FF` | `#FFFFFF` |

How to apply them:
- **XML drawables** (system splash, launcher icon, widget): convert each SVG to **one** VectorDrawable in `res/drawable`, with `fillColor` pointing to color resources (`@color/logo_ring`, `@color/logo_mark`) defined in `values/` and `values-night/`. Keep them as vectors, not PNGs.
- **Compose** (in-app logo, app splash): draw the logo from the same paths with colors taken from the app theme, so it always matches the theme the app is actually showing.
- **Manual theme override:** when I pick Light or Dark in Settings (instead of System), apply it app-wide (`AppCompatDelegate.setDefaultNightMode`, or `UiModeManager.setApplicationNightMode` where available), so `values-night` resources, the widget and the system splash follow my choice too, not just Compose.
- Icon canvas is 159.19 × 159.19; full logo canvas is 324.43 × 159.19.
- The launcher icon's **monochrome** layer and the **notification icon** are single-color silhouettes made from the same icon path.
- `Logo Animation.mp4` stays in the source folder as a **timing reference only** for the splash (see Phase 2). It is not part of the app.
- **Font:** the logo text uses **Century Gothic Bold**. Use it for **headings, screen titles and the app name**. Use the system default sans-serif for task text and body text, for readability.
  - It's a commercial font licensed with Windows, so it must **never be committed** to the public repository.
  - Don't put it in `src/`. Add a small Gradle task that, at build time, copies `C:\Windows\Fonts\GOTHICB.TTF` into a generated resource folder under `app/build/` (registered as an extra `res` source folder), as `res/font/century_gothic_bold.ttf`.
  - If the file isn't found, the build must fail with a clear message saying where to get it, not an obscure resource error.
  - Also add `*.ttf` / `*.otf` under the app's `res/font/` to `.gitignore` as a safety net.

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
- **Manual export** to a file I choose: **JSON** (full, restorable) and **CSV** (readable in Excel/Sheets). Includes lists, active, completed and trashed tasks. Write the CSV as **UTF-8 with a BOM** so Excel shows Urdu text and emojis correctly.
- **Manual import** from a JSON backup, with a choice of **Merge** or **Replace** (Replace needs a clear confirmation, and first makes an automatic safety backup of the current data).
- **Automatic daily backup** (WorkManager) to a folder **I pick once** via the system folder picker (Storage Access Framework, persistable permission), e.g. `Documents/JustDoIt Backups`. Files are named with the date.
  - The backup must go to a shared folder, **not** app-private storage, so it survives uninstalling the app.
  - **Skip the daily backup if nothing changed** since the last one, so identical copies don't push out older, different ones.
  - **Retention:** keep the last **14 daily** backups **plus the first backup of every month, forever** (monthly backups are never rotated out). A bug that silently damages data must not be able to overwrite every good backup within two weeks.
  - Show "Last backup: …" in Settings, and a **"Back up now"** button.
  - If the folder permission is lost (e.g. after reinstalling), show a clear warning in the app until I pick the folder again.
- **Getting backups off the phone:** the backup folder is on the phone, so it doesn't protect against losing or breaking the phone.
  - Add a **"Share latest backup"** button (Android share sheet), so I can send the JSON file to Google Drive, email or my PC in two taps.
  - Add an optional **monthly reminder notification** ("Copy your backup off the phone"), on by default, that opens the share action.
- Also enable Android's built-in **Auto Backup** (to my Google account) for the database and settings, as an extra safety net. Configure it correctly for Room (include the database files so a restore is consistent). Explain in Settings that this backup is invisible in Google Drive and only restores when the app is reinstalled or the phone is set up, so the backup folder and "Share latest backup" are the main backups.
- Add a **schema version** to backup files so future versions can still import old backups.

### Home-screen widget (Glance)
- Shows active tasks of a chosen list (or All tasks), grouped like the main screen.
- Tap a checkbox to complete a task directly from the widget; tap "+" to quick-add; tap a task to open it in the app.
- Matches light/dark theme and the brand palette. Resizable.

### Settings
- Theme (System / Light / Dark), default list, default reminder on/off, backup (folder, last backup, back up now, share latest backup, monthly reminder, export, import), battery optimization help, Trash, About (full logo, version).

## Splash screen

The whole splash is **drawn in code from the logo SVG shapes**, with the exact brand colors, in light and dark theme. **No video, no ExoPlayer, no Lottie.** Use the official SVG colors and positions, not the video's (its cyan drifted to about `#12F9F9` on export, and its text sits slightly higher and further left than in the SVG).

The animation recreates my original After Effects animation (`Logo Animation.mp4`, 30 fps). **Exact per-frame timings** measured from the video, and an HTML reference page that draws this from the SVG paths, are in **`docs/splash-reference/`** in this project. Read them before Phase 2. You can also inspect the video's frames yourself from the source folder.

The splash background is the theme background (`#F6F9FC` light, `#0B1220` dark), the same on the system splash and the app splash.

### 1. System splash (Android 12+, SplashScreen API, animated vector icon)

The icon is centered and recreates the ring and tick animation, frames 0–45 of the video (about 1.5 s):

- **0–0.17 s:** blank background.
- **Ring (frames 6–25):** a trim path that starts at the ring's bottom end (next to the tick) and goes around bottom → right → top to its upper-left end. Slow start, fastest in the last third, quick settle. Soft, motion-blurred leading edge.
- **Tick (frames 26–45):** a trim path from the top of the short arm, down its curve, around the corner, then up the long arm to the tip. Soft leading edge. At frame 33 the short arm and the corner are complete together; never show a half-drawn corner or a faint "ghost" corner ahead of the stroke.
- The tick is blue (`#0A70FF`) in light theme and white in dark theme, through the `@color/logo_mark` resource (see "Logo colors").
- 1 s is only Google's recommendation, not a hard limit. Keep the system splash on screen (`setKeepOnScreenCondition`) until the icon animation has fully played. Test it on my phone in Phase 2. If One UI cuts it short: first drop the 0.17 s blank lead; if it's still too long, speed ring + tick up about 25% to fit 1 s.

### 2. App splash (Compose)

- It starts on the **identical frame**: the icon at the same size and position as the system splash icon, centered on the **whole screen including the status bar area** (edge to edge), so nothing jumps at the handover.
- The icon **slides left** to its place in the full logo (about 0.6 s, ease-in-out).
- **"JUST DO IT" text:** each letter rises on its own from about one letter-height below, fading in and blurred (mostly vertical blur), and sharpens as it lands. Ease-out over about 8 frames (0.27 s). Letters start one frame (33 ms) apart in reading order; the space and the line break each count as one step (J U S T _ D O _ I T). The text starts as the slide finishes. (On Android versions without blur support, use the rise and fade only.)
- **Hold** about 0.7 s, then **fade** into the main screen.
- **Tap to skip.** Play it only on a **cold start**, not when returning to the app.
- Load the database in parallel so the main screen is ready when the splash ends.

### Android 8–11

A plain static icon on the system splash, then the app splash plays as normal.

## Launcher icon

- **Adaptive icon**: the logo icon as the foreground layer (scaled to fit the 66dp safe zone inside the 108dp canvas), a plain background layer (white in light style), and a **monochrome** layer so it works with Samsung/Android themed icons.
- App label: **JUST DO IT**.

## Quality rules

- **Data safety first:** Room migrations with tests, no destructive migrations, no code path that deletes data without my explicit action.
- Smooth with large data: before Phase 9 is done, test with **20,000+ tasks** (a debug-only button that generates fake tasks; never included in the release build, and never touching my real data without a confirmation).
- Unit tests for: the repeat-date calculation, backup export → import round trip, backup retention (which files are kept), and database migrations.
- Handle rotation, process death, and Android back gestures correctly.
- Accessibility: content descriptions, touch targets ≥ 48dp, readable contrast.

## Phases

**Phase 0: Me (manual setup, before you start).** I create a new project in Android Studio: *Empty Activity* (Compose), name **JUST DO IT**, package `com.justdoit.app`, language Kotlin, minimum SDK API 26, Kotlin DSL build files, in `E:\MobileAppDevelopment\JustDoIT`, and run it once on my phone to confirm the phone connection works. The folder already holds this prompt file, `docs/splash-reference/`, and the Git repository; keep them. When you start, inspect the project Android Studio generated before changing anything.

**Phase 1: Foundation.** `.gitignore` for Android (including signing files and the font), version catalog and dependencies, Hilt, the build-time font copy (see "Brand assets"), **release keystore and signing for debug + release builds** (see "Signing"), theme (palette, Century Gothic typography, shapes, light/dark), copy the brand assets, convert SVGs to vector drawables, adaptive launcher icon with monochrome layer, app name. A placeholder home screen showing the full logo, to check theme and fonts on my phone. Confirm with me that the installed app is signed with the new key.

**Phase 2: Splash.** System splash with the animated icon + Compose app splash, as described above. Compare against `docs/splash-reference/` and the video.

**Phase 3: Data layer, designed once for all of v1.** Design the **complete v1 database schema now**, even for features whose UI comes in later phases, so I don't need migrations while I'm already using the app. At minimum:
- Lists: name, sort order, default flag, created/updated timestamps, trashed state.
- Tasks: list, title (≤150), note (≤255), due date (stored as a date, not a timestamp, so it never shifts with time zones), optional due time, repeat rule (type, interval, weekdays, etc.) and a link between occurrences of the same repeating task, reminder on/off, snoozed-until, completed state and completion timestamp, trashed state and trashed timestamp, created/updated timestamps, sort order.
- FTS4 table for search over title and note.
- A cheap way to tell whether anything changed since the last backup (for "skip unchanged backups").

Then: DAOs, repository, schema export, migration test setup, seeded default list, unit tests. Show me the schema in plain language before building on it. No new UI except what's needed to verify.

**Phase 4: Core UI.** Main screen with grouping, list switcher, quick add, edit screen (title, note with 255-char counter, list), complete/un-complete with undo, delete to Trash with undo, list management.

**Phase 5: Dates, repeat and reminders.** Due date/time pickers, repeat rules, exact-alarm reminders with Done/Snooze actions, rescheduling after reboot, notification permission flow, Samsung battery help screen.

**Phase 6: Completed archive, Trash and search.**

**Phase 7: Backup and Settings.** Export JSON/CSV, import (merge/replace), automatic daily backup to a chosen folder with the retention rules, share latest backup, monthly reminder, Android Auto Backup, Settings screen.

**Phase 8: Widget.**

**Phase 9: Polish and release build.** Animations, empty states, accessibility pass, 20,000-task performance test, final bug sweep, and a **release APK** signed with the same key from Phase 1, installed as an update over the existing app (no uninstall). Also write a showcase **`README.md`** for the public repository: what the app is and why it exists, features, screenshots (light and dark), tech stack, architecture overview, and how to build it (including the font note).

Start by asking any questions you have, then wait for me to confirm Phase 0 is done.
