# Pixel Buddy 🐰 v2.4

A cute 3D-style bunny on your phone that reacts to what you're doing on your PC, keeps
you company on your desk or bedside, and doubles as a macro pad, meeting panel and
presentation remote.

```
PixelBuddy/
  companion/   Python PC companion (console or tray app)
  android/     Android Studio project (Kotlin + Jetpack Compose)
  protocol/    Wire protocol spec + fixtures shared by both test suites
  docs/        verification-checklist.md (on-device test plan)
```

## 1. PC side (Windows-first)
```
cd companion
pip install -r requirements.txt
python companion.py            # console: prints address, code and a QR
pythonw companion.py --tray    # tray icon, no console
```
- Allow Python through the firewall on *Private* networks (port 8765).
- Tray menu: **Show pairing QR**, **Smart mode**, **Start with Windows**, **Open companion folder**, **Quit**.
- Settings: copy `config.example.json` to `config.json` and keep only what you change
  (launch buttons, macro layouts, features, smart mode). Defaults live in `pixelbuddy/config.py`.
- Files it creates next to itself: `buddy_token.txt` (pairing code), `buddy_cert.pem` /
  `buddy_key.pem` (wss certificate), `pairing_qr.png`. Keep them private.
- Every extra is optional: without `zeroconf` there's no auto-discovery, without `pycaw`
  no beat-sync or mic control, without `cryptography` it falls back to plain `ws://`.
- macOS/Linux: it runs with CPU, battery, temperatures, downloads, hooks and macros
  layouts, but app detection, typing, cursor and key sending are Windows-only for now.

## 2. Phone side
1. Open `android/` in Android Studio, let Gradle sync, plug in your Pixel, press Run.
   Build setup: **JDK 17** (21 also works; not 22+ with this Gradle), **Android SDK
   Platform 34** + Build-Tools 34, Gradle 8.7 (downloaded by the wrapper), AGP 8.5.2,
   Kotlin 1.9.24. In Android Studio: Settings > Build, Execution, Deployment > Build Tools >
   Gradle > Gradle JDK = 17 (or 21). Decline the "upgrade AGP" prompt for now.
   From a terminal: `./gradlew assembleDebug` (Windows: `gradlew.bat assembleDebug`).
   **No PC? Build on GitHub:** put this folder in a (private) GitHub repo with `.github/`,
   `android/` and `companion/` at the top. The *Build APK* workflow runs both test suites and
   builds on every push to `main` (or Actions › Build APK › Run workflow), in about 10 minutes.
   On the phone, sign in to GitHub in the browser, open the repo's **Releases › Latest build**
   and install `PixelBuddy.apk`. The debug key is fixed (`android/app/debug.keystore`, the
   standard "android" password, fine for a personal app), so each new build installs over the
   old one and keeps your diary and settings.
2. Pair one of three ways:
   - **Scan QR** (recommended). This also pins the PC's certificate. Scanning the QR with
     the normal camera app works too (it opens `pixelbuddy://pair…`).
   - **Pick it from your Wi-Fi** (mDNS), then type the pairing code.
   - **Type it in**. Turn off *Secure* only for the old v1 companion.
3. You can save several PCs and switch between them in Settings > Pair / switch PC.
4. Away from home: install Tailscale on both, then enter the PC's `100.x.y.z` address or
   MagicDNS name manually.

## What's in v2
| Area | What you get |
|---|---|
| Future-proofing | Mood rules as editable JSON (in-app editor, import/export), event protocol with version + capabilities, mDNS discovery, QR pairing, `wss://` with a pinned certificate, tray app with start-with-Windows, multiple PCs, skins as data files |
| Moods & reactions | Needs & stats (energy, hunger, happiness, XP/levels) that drift even when the app is closed; time of day, weather (rain = umbrella), seasonal outfits (Santa hat in December); typing speed, downloads, PC battery, CPU/GPU heat, build pass/fail via IDE hook; eyes follow your PC mouse; real beat-sync; phone battery/charging, dark room, shake, face-down, tilt; Discord/WhatsApp pings; 20-20-20, hydration, posture and "meeting in 5 min" |
| Modes | Focus/Pomodoro (side-eye on distractions), Desk dock clock (drift + dimming), Bedside (sleep sounds + sunrise alarm), Meeting (mute, camera, phone DND), PC stats, per-app shortcut pad, Presentation remote (volume keys work as clicker) |
| Phone extras | Landscape-only layout with a navigation rail, desk clock when charging, screensaver (DreamService), home-screen widget, Quick Settings tile, foreground service to stay connected |
| Extra cute | Bunny coats, outfits, room furniture and snacks unlocked by level; real rabbit behaviours (grooming, loaf, flop, binky, zoomies, periscope); pet zones (head, ears, cheeks, nose, tummy, tail) and stroking; a tooth-purr vibration; name + personality |
| Smart mode | Opt-in screen comments from a vision model, with banking/password windows skipped |

## A bunny that feels alive (v2.4)
- **Real rabbit body language**, all drawn by the app: washing its face with its paws,
  pulling an ear down to clean it, standing up on its hind legs to look around (a
  "periscope"), sitting as a round loaf, the trusting flop onto its side, joyful binkies
  (a jump with a twist), zoomies, sniffing, ear shakes, a nose that twitches when it's
  awake (and stops when it's blissed out), and one ear that swivels toward sounds.
- **Touch answers like a rabbit**: forehead pats close its eyes and lay its ears back
  (bliss), cheek rubs get a chin rub back, ear strokes flatten its ears then a shake, a nose
  boop gets a sniff or a tiny sneeze, the tail gets a flick, and the tummy gets a grumpy
  back-foot thump (most rabbits don't like belly rubs). Drag across its head to **stroke**
  it; keep petting or stroking and it **melts into a flop**.
- **It hops around its room** by itself now and then, and hops over when you tap the floor.
- **Its room**: a window with the real sky (the sun or moon moves with the time; clouds,
  rain, snow, fog or a storm from your weather), a wooden floor, and furniture unlocked by
  level: rug (2), plant (3), bunny bed (4, a cushion appears when it naps), fairy lights (5),
  shelf (6), hay rack (7), cardboard castle (8), floor lamp (10). The room dims at night and
  the lights glow. Settings › Room & snacks: wallpaper colour and which pieces to show.
- **Snacks** (tap to feed): hay, romaine, carrot, strawberry, parsley (Lv 2), apple (3),
  blueberries (4), banana (6), dandelion (8). Like a real rabbit's diet, hay and greens are
  everyday food and carrots and fruit are treats, three a day. It has a **secret favourite**
  (extra excited, then a binky; it tells you after a few times) and one it finds "meh".
- **Body language for events**: a binky for good news (level up, build passed, focus done,
  habit goal), standing up for a notification or a meeting soon, a thump at a failed build.
- **Many more lines** (over 500): extra lines for the time of day, the weekday, rain, snow,
  heat and cold; word pools so the same line comes out a little different; lines for what it's
  doing by itself ("*washes face* 🫧"); and shuffled decks so a line never repeats before the
  others have had a turn. New faces: wink, tiny shocked eyes, sobbing, smug, pout, chewing,
  smirk; new emotes: ? … a cute anger vein, a lightbulb, drifting flowers, a twinkle, dust puffs.

## Habits, focus tags and diary extras (v2.4)
- **Habit reminders**: water (every hour, 8 a day), stretch (every 1.5 h, 5 a day) and a
  walk (every 2 h, 3 a day), between 9:00 and 21:00 by default, all adjustable in Settings ›
  Habits. They wait while you focus, are in a meeting or at bedside. With the app open the
  bunny reminds you with Done / Later on the stage; with it closed you get one notification
  with Done and "In 15 min" (allow notifications on Android 13+). The home screen shows
  today's counts; tap one to log it.
- **Focus tags**: choose what a session is for (📚 Study, 💻 Work, 📖 Reading, ✍️ Writing, or your
  own, like 🧠 GRE) on the Focus screen. Stopping early after 5+ minutes still logs those
  minutes. The diary shows focus by tag per day and as a stacked chart over the week and month.
- **Year in Pixels** (Diary › Year): every day of the year as a square, coloured by your mood,
  focus, time together or habits. Tap a square for that day, then open its page.
- **Badges** (Diary › Badges): 22 to collect, from "First pet" to "Unstoppable" (focus 7 days
  in a row), "Hydration hero", "Snack explorer" and "Trust flop". Worked out from the diary,
  so earlier days count too.
- **Week card** (Diary › Week › 📸 Card): a picture of your week (time together, focus, top tag,
  mood pixels, pets, water, the bunny) to save or share.
- CSV export gains water, stretch, walk, snacks, focus by tag, binkies and flops.

## The bunny and the landscape redesign (v2.3)
- **Look**: a fluffy bunny with a soft 3D style made only of lighting (no outlines): one
  key light from the top left, warm shadows, a glow of reflected light around the edges,
  soft contact shadows, glossy eyes with two catchlights, a jellybean nose and little
  teeth when it grins. Five coats (Snow, Honey, Lop, Mocha, Cloud), unlocked by level.
- **Ears show the mood**: perky when happy, relaxed when calm, one flopped when curious,
  flat when scared, drooping when sad or sleepy. Lop buns' ears hang down.
- **Outfits** redrawn with shading: satin bow, star clip, little sprout, flower crown, cosy
  beanie, strawberry hat, knit scarf, tiny crown, wizard hat, plus seasonal Santa, party
  and witch hats.
- **Layout**: always landscape. A navigation rail on the left (Home, Focus, Meeting, PC,
  Diary, Settings). Home puts the bunny on a stage that glows in the mood's colour, with its
  name, the connection, what it's saying and its needs beside it, and a side panel with
  today's summary, your PC and the clock modes. Settings is list-detail; pairing and the
  diary use two columns. Touch targets are at least 48 dp.
- **Name**: set it on first launch, change it any time in Settings › Your bunny (🎲 for a
  random cute name). There's no long-press rename any more.
- The Play mini-game is gone.
- **Voice**: an Animal-Crossing-style babble says its lines (Settings > Chirpy voice).
  Pitch follows personality (shy = squeakier, sleepy = slower) and mood.

## Daily diary (v2.2)
Tap 📔 at the top of the main screen.
- **Day**: a page written by the buddy in its own words, with the face it wore most that
  day. Rate the day with a face and add a note. Tiles for time at the PC, focus sessions,
  keys and songs (compared with your 7-day average; today just says "so far"), minutes
  per hour (tap a bar for the main app of that hour), what you did by kind (coding,
  browsing, writing, meetings, gaming, music), top apps, music and artists, how the buddy
  felt, and the little things (pets, feeds, games, nudges, pings, builds, sleep, XP, weather).
- **Week / Month**: streaks, time together by kind, focus sessions and sleep with a dashed
  average, your mood line, keys. "📋 Show numbers" lists the same values as a table.
- **⬇️ CSV** exports every day, one row per day, for Excel or Sheets.
- The PC keeps its own all-day log in `companion/diary/YYYY-MM-DD.json` (set
  `"features": {"diary": false}` in `config.json` to turn it off). The phone fetches it on
  connect and every few minutes while open, and caches it, so trends work offline. With an
  older companion the phone counts what it sees while connected instead.
- "By kind" uses the same app groups as the mood rules, so editing a group re-sorts old days.
- After 8 pm, if you spent 30+ minutes together, the buddy tells you once and points you to the diary.
- Sleep is counted from Bedside mode (20 minutes to 16 hours, on the day you wake up).

## The mood rules file
`android/app/src/main/assets/buddy/rules.json` is the default; your edited copy lives in
the app (Settings > Mood rules). It has:
- `groups`: process-name keywords, e.g. `"coding": ["code", "studio64"]`.
- `rules`: checked top to bottom, **first match wins**. Each has a `mood` and an `if` with
  any of: `online`, `idleAtLeast`, `cpuAtLeast`, `appAny`, `appGroup`, `nowPlaying`,
  `typingAtLeast`, `pcBatteryBelow`, `cpuTempAtLeast`, `gpuTempAtLeast`, `hourIn` (`[from,to]`,
  wraps midnight), `monthIn`, `phoneBatteryBelow`, `phoneCharging`, `dark`, `faceDown`,
  `energyBelow`, `hungerAbove`, `happinessBelow`, `weatherAny`, `modeAny`, `distracted`.
  A condition the app doesn't know makes that rule not match (so newer files don't break older apps).
- `moods`: colour plus drawing parts. `eyes`: normal happy sleepy wide closed side dizzy sparkle heart teary squeeze ·
  `mouth`: smile grin open flat frown o sleepy wavy cat blep · `brows`: none determined worried raised ·
  `accessory`: none glasses headset controller sweat tear umbrella sleepmask stars exclaim bowl
  battery thermometer · `motion`: breathe bounce shake hide stretch wiggle spin tilt hop ·
  `fx`: zzz notes sparkles rain steam hearts · `paws`: rest wave cheer cover hold · `blush`: soft lines none · plus `look`, `scan`, `speed`, `calm` (idle behaviours allowed),
  `beat` (bounce to music), `lines` and `linesBy` (per personality). `{name}` and `{app}` work in lines.
- `reactions`: short overrides for events (pets, shake, notifications, builds, wellness…).
- `notifyApps`: which phone apps' notifications make it perk up.

## Skins
Import a JSON file in Settings > Mood rules & skins > Import file. Same format as
`assets/buddy/skins.json`: `species` are bunny coats (ears `bunny` or `lop`, tail `puff`
or `none`, a `tint` fur colour, inner-ear and nose colours, unlock level) and `outfits`
(bow, clip, sprout, flower, beanie, strawberry, scarf, crown, wizard, santa, party, witch;
optional `season`).

## IDE / build hook
```
python companion/buddy_hook.py build pass
python companion/buddy_hook.py run --kind test -- pytest        # reports pass/fail from the exit code
```
Use it as an IDE "external tool", a VS Code task or a git hook. It talks to
`127.0.0.1:8766` only and never fails your build if the companion isn't running.

## Temperatures
GPU temperature/load come from `nvidia-smi`. For CPU temperature on Windows, run
LibreHardwareMonitor with its *Remote Web Server* on, and set
`"lhm_url": "http://127.0.0.1:8085/data.json"` in `config.json`.

## Smart mode (opt-in, costs a little per call)
Needs all three: `ANTHROPIC_API_KEY` set on the PC, Smart mode on in the tray (or
`--smart`), and Smart mode on in the phone's Settings. Every 90 s (minimum 30 s) it sends
a 512-px screenshot to the model and the buddy says one short line. It skips password
managers, banking/login/payment/private windows (title checked on the PC only) and idle
time. The screenshot never goes to the phone, and digits, emails and links are stripped
from the comment.

## Privacy and security
- Window titles never leave the PC; the phone gets the process name, CPU, idle time and
  the Spotify "Artist - Song". Typing speed is a keystroke **count**; keys aren't recorded.
- The phone can only pick commands from a fixed list, and launch/macro **ids** the PC
  already offers. It can't send key combos, paths, URLs or command lines. Commands are
  rate-limited (20/s).
- `wss://` with the certificate pinned from the QR (or trusted on first use for manual
  pairing; after that, a changed certificate is refused until you re-pair).
- Phone notifications: only the app's package name is read. Calendar: start times only.
- Diary: the PC's log holds process names, seconds per app and hour, the keystroke
  **count**, Spotify titles, build/test results and the number of downloads. No window
  titles, no keys. It stays in `companion/diary/` and on the phone (app storage), and only
  goes elsewhere if you export the CSV.
- Don't expose ports 8765/8766 to the internet; use Tailscale for remote access.

## Tests
```
cd companion && python -m pytest          # 114 tests, incl. a server boot test with a fake socket
cd android && ./gradlew test              # 108 Kotlin unit tests (rules, every line fills, behaviours, snacks, habits, badges, diary, corrupt data…)
```
Both suites read `protocol/fixtures/`, so the PC and phone can't drift apart silently.
The on-device test plan is `docs/verification-checklist.md`.

## Known limits
- With the app closed, habit reminders come from Android's background scheduler, so they can
  be up to about 15 minutes late (with the app open they're on time).
- The bedside alarm rings from the open app (keep it on the charger in Bedside mode); it
  isn't a system alarm.
- Lock-screen placement of the widget depends on your Android version supporting it.
- Rive animations are not in this version; the buddy is still drawn with Canvas.
- If the app ever crashes, opening it again shows the error with Copy and Share buttons
  (nothing else starts until you tap "Clear and close"), so you can send it without a PC.
- Sleep in progress is kept in memory: if Android kills the app overnight in Bedside mode,
  that night isn't counted.
- Diary pages are kept until you clear the app's data (about 5 KB a day, so a couple of MB a year).
