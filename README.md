# Tasks

An Android to-do app for Obsidian Tasks plugin checklists. It reads and writes
your master task list markdown file directly in your Obsidian vault on the
phone. It finds the vault by itself (with "All files access") or through the
Storage Access Framework as a fallback.

Built with Kotlin + Jetpack Compose (Material 3).

## What it does

- Finds your vault and task file on its own: with "All files access" it scans
  storage for a folder containing `.obsidian`, reads the Tasks plugin global
  filter from `.obsidian/plugins/obsidian-tasks-plugin/data.json`, and picks the
  markdown file with the most matching tasks (preferring a "Master Task List").
  No manual setup, no file picker.
- Manual fallback: pick a vault folder and task file through the system picker
  if auto-discovery is not what you want.
- Browse tasks with filters (All, Inbox, Today, Upcoming, Overdue, Done) with
  live counts, free-text search, and project-tag chips derived from your tags.
- Nested subtasks keep their indentation in the list.
- Calendar view: month grid with per-day task counts; tap a day to see it.
- Quick-add tasks (they land at the end of the file with your default tag).
- Tick a task done: writes `[x]` and appends `✅ YYYY-MM-DD`; recurring tasks are
  reopened for their next occurrence (dates shifted forward). Un-tick removes
  the completion date.
- Edit a task in a bottom sheet: title, due / scheduled / start dates, priority,
  plus share.
- Delete a task (with confirmation).
- Home screen widget: today/overdue/open counts and the next few tasks.

## Safety model

- Every line that is not edited stays byte-for-byte identical.
- Edits are applied to the file content re-read right before writing, so
  changes made meanwhile by Obsidian or Obsidian Sync are not clobbered. If the
  target task can no longer be found, the edit is aborted instead of guessed.
- The previous content is backed up to the app's private storage before every
  write (last 10 versions kept).

## Supported Tasks syntax

`- [ ]` / `- [x]` / `- [-]`, nested indentation, and the metadata emojis
`📅 due`, `⏳ scheduled`, `🛫 start`, `✅ done`, `❌ cancelled`, `➕ created`,
`🔁 recurrence`, `🆔 block id`, priorities `🔺⏫🔼🔽⏬`, and `#tags`.

Not implemented yet: reminders/notifications, aggregating several task files
at once, and sync-conflict merging beyond the abort-and-retry behavior above.

## Build

```bash
./gradlew test assembleDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk`

Requirements: JDK 17, Android SDK (compileSdk 34). `local.properties` points at
the SDK install on this machine.

## Install on the phone

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

or copy the APK to the phone and open it (allow install from unknown sources).

## Layout

```
app/src/main/java/dev/parth/tasks/
  MainActivity.kt
  TasksViewModel.kt        state, filters, search, actions
  data/Task.kt             task model, priority, date kinds
  data/TasksParser.kt      Obsidian Tasks markdown parser
  data/TasksEditor.kt      pure line-level edits, recurrence
  data/VaultDiscovery.kt   finds vault + task file from Obsidian's settings
  data/VaultRepository.kt  file access, conflict-safe writes, backups
  ui/TasksApp.kt           main screen, settings, file picker
  ui/TaskCalendar.kt       month calendar view
  ui/TaskDetailSheet.kt    edit sheet with date pickers, share
  ui/theme/Theme.kt
  widget/TasksWidgetProvider.kt   home screen widget
app/src/test/java/...      JVM unit tests for parser, editor, recurrence, discovery
```
