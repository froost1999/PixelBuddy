# Crash audit, v2.2.3 (17 Dec 2026)

Why: v2.2 crashed on launch on a Motorola edge 60 fusion (Android 17, API 37). The cause
was a regex that desktop Java accepts and Android's ICU engine rejects. The unit tests run
on desktop Java, so they couldn't catch it. This audit looked for the same *class* of bug:
anything that works in the JVM tests but can crash on a real phone.

## Found and fixed

| # | Where | Risk | Fix |
|---|---|---|---|
| 1 | `core/engine/MoodDirector.kt` (`Lines.VAR`) | `Regex("\\{(\\w+)}")`: bare `}` → `PatternSyntaxException` on Android, at start-up | Escaped (`\\}`) in v2.2.2. **`AndroidRegexTest`** now scans every `Regex("…")` literal for braces ICU rejects (confirmed it fails on the old code) |
| 2 | `BuddyApplication` / `Graph` | Engine loop started from inside the `Graph` constructor, before the app held the graph (widget/service could see "not ready") | `Graph.start()` runs after `graphOrNull` is set |
| 3 | `data/Stores.kt` `writeAtomic` | `IOException` (e.g. storage full) thrown inside a background coroutine = app crash. Used by needs, rules, skins, diary | Never throws; returns false. Rules editor warns if a save failed |
| 4 | `data/Stores.kt` start-up reads | A file that exists but can't be read (`readText`) threw during `Application.onCreate` | Wrapped: unreadable = defaults |
| 5 | `sense/PhoneSources.kt` calendar | Only `SecurityException` caught; any other provider error crashed a background coroutine | Catches all exceptions → "no meetings" |
| 6 | `ui/SettingsScreen.kt` import/export | Reading/writing a picked file had no error handling | Wrapped, with a toast |
| 7 | `ui/SettingsScreen.kt`, `ui/Panels.kt` | `startActivity` to a settings screen some phones don't have → `ActivityNotFoundException` | `openSystemScreen()` falls back to the app's settings page |
| 8 | `ui/Panels.kt` DND button | `setInterruptionFilter` can throw if access is revoked between check and call | Wrapped |
| 9 | `service/Services.kt` safe mode | Service started in the foreground but stopped without `startForeground()` → Android kills the app | Shows a plain notification first, then stops. Notification channel now created even in safe mode |
| 10 | `core/diary/DiaryWriter.kt` | `cats.first()` on a list that could be empty | `firstOrNull()` with a fallback |
| 11 | `ui/DiaryCharts.kt` y labels | A flat/empty axis divides by zero → `roundToInt()` on NaN throws | Label skipped if not finite |

## Checked, no change needed

- **Saved data and network input:** new **`CorruptDataTest`** feeds every parser used at
  start-up or from the network (settings, needs, PCs, rules, skins, diary pages, PC diary,
  all PC message fixtures, weather) raw garbage, plus a valid document with every field (and
  every field one level down) swapped for null, wrong types, huge/negative/fractional numbers
  and empty or junk lists. Nothing throws.
- **Manifest:** `INTERNET`, `VIBRATE`, `POST_NOTIFICATIONS`; `connectedDevice` FGS has its
  `FOREGROUND_SERVICE_CONNECTED_DEVICE` + `CHANGE_NETWORK_STATE` prerequisites; every
  component class exists; exported flags set.
- **PendingIntents** all `FLAG_IMMUTABLE`. **Receivers** registered with an export flag
  (`ContextCompat.registerReceiver`). No exact alarms. Tile uses the API 34 PendingIntent
  overload.
- **Main thread:** no network on the main thread (OkHttp/WebSocket on IO), toasts only from
  UI callbacks, permission/file launchers only from clicks.
- **Compose:** no nested vertical scrolling, `rememberSaveable` only holds strings/booleans,
  no negative sizes or paddings, Glance widget uses only Glance composables.
- **Vibration** amplitudes 1–255; **AudioTrack** failures are caught (Android 17 restricts
  background audio for all apps; a missed boop is fine).
- **Android 17 (API 37)** all-app changes: none crash an app that targets API 34. To watch
  when we raise `targetSdk` to 37: the local network permission (needed to reach the PC).

## How a future crash gets found

`CrashLog` + `CrashActivity` (v2.2.1): any crash is written to a file, and the next launch
shows it with Copy/Share instead of crashing again. Paste the report to fix it.
