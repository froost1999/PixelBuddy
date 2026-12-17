# Pixel Buddy v2.4 – verification checklist

Run the automated checks first, then the on-device checks on a Pixel + Windows PC on the
same Wi-Fi. Tick each box; anything that fails goes back as a bug with the step ID.

## A. Automated (every change)
- [ ] A1 `cd companion && python -m pytest` → all pass
- [ ] A2 `cd android && ./gradlew test` → all pass
- [ ] A3 `./gradlew assembleDebug` → builds with no errors (first full build of v2: fix any compile error here before device tests)
- [ ] A4 Changed `protocol/fixtures/messages.json`? Both A1 and A2 still pass

## B. Pairing & connection
- [ ] B1 Fresh install opens on "Find your PC". Upgrading from v1 keeps the old PC (as plain ws://)
- [ ] B2 `python companion.py` prints address, code, "wss:// (pinned certificate)" and a QR
- [ ] B3 Scan QR in the app → "Paired with …", top bar turns green, PC console shows `[+] phone connected`
- [ ] B4 Scan the same QR with the Pixel camera app → opens Pixel Buddy and pairs
- [ ] B5 With zeroconf installed, the PC appears under "Pick it from your Wi-Fi"; pairing with the code works
- [ ] B6 Wrong pairing code → red "Wrong pairing code" under the status
- [ ] B7 Delete `buddy_cert.pem`, restart companion → phone shows "certificate changed"; re-scan QR fixes it
- [ ] B8 Two PCs saved → switching in Setup connects to the chosen one
- [ ] B9 Old v1 phone build + `python companion.py --no-tls` still works (legacy protocol)
- [ ] B10 Tray: `--tray` shows the icon; Show pairing QR opens the PNG; Start with Windows survives a reboot; Quit stops it

## C. Moods from the PC
- [ ] C1 VS Code in front → glasses; Chrome → eyes scan; Spotify playing → dances with notes
- [ ] C2 Teams/Zoom → headset; a game → controller; Word/Obsidian → writing
- [ ] C3 Type fast (>300 keys/min) in any app → excited with sparkles
- [ ] C4 CPU stress ≥90% → sweating/shaking; 5 min idle → sleeps
- [ ] C5 Mouse moves on the PC → buddy's eyes follow (Eyes follow your PC mouse on)
- [ ] C6 Music with beat-sync on (pycaw installed) → bounce follows the loudness
- [ ] C7 Laptop on battery below 15% → "almost out" mood
- [ ] C8 With nvidia-smi or LHM: HUD shows temps; CPU ≥90 °C → hot mood with steam
- [ ] C9 A file finishes downloading in ~/Downloads → "Download done 📦" (partial .crdownload ignored)
- [ ] C10 `python buddy_hook.py build fail` → oops reaction + buzz; `build pass` → proud
- [ ] C11 Stop the companion → buddy lonely within ~20 s; restart → reconnects by itself

## D. Phone sensors & notifications
- [ ] D1 Plug in the charger → "Yum, electricity ⚡"; phone battery <15% unplugged → asks to charge
- [ ] D2 Cover the light sensor / dark room → sleeps; lights on → wakes
- [ ] D3 Shake the phone → dizzy with stars (cooldown: one reaction per shake)
- [ ] D4 Put the phone face down for ~1 s → hiding
- [ ] D5 Tilt left/right (PC mouse still) → eyes slide; works in landscape too
- [ ] D6 Grant notification access → a Discord/WhatsApp message makes it perk up with the app name (never the text)
- [ ] D7 Calendar on → event starting in ≤5 min → "Meeting in N min ⏰" once per event

## E. Modes
- [ ] E1 Focus: Start → ring counts down; distraction app (e.g. Discord) in front → side-eye; session end → chime, 🍅, XP
- [ ] E2 Meeting: buddy wears a sleep mask; Mute/Camera trigger the meeting app's hotkeys; DND button asks for access then toggles phone DND
- [ ] E3 Macros: layout title changes when switching VS Code ↔ Chrome ↔ Premiere; buttons fire the right shortcuts
- [ ] E4 Slides: Next/Prev work in PowerPoint and Google Slides; volume keys act as clicker only in this mode
- [ ] E5 HUD: gauges update; shows the hint when no temperature source is available
- [ ] E6 (removed in v2.3) There is no Play mode anywhere: not in the rail, Home, or Settings
- [ ] E7 Desk: big clock, weather, now playing; dims after 2 min / at night; content shifts slightly each minute
- [ ] E8 Bedside: very dim red clock, sleep sound plays and fades at the timer; alarm at the set time brightens the screen, chimes and vibrates; Snooze and "I'm up" work
- [ ] E9 Charging + landscape with "Desk mode when docked" on → switches to Desk; unplug → back to Home

## F. Pixel extras
- [ ] F1 The app always opens in landscape and stays there when you turn the phone (it flips between the two landscape sides)
- [ ] F2 Screensaver: Settings > Display > Screen saver > Pixel Buddy → shows desk clock + buddy while charging
- [ ] F3 Widget: add it; shows mood emoji, line and stat bars; tap opens the app; updates within ~15 min when closed
- [ ] F4 Quick Settings tile: shows mood + name, active when connected; tap opens the app
- [ ] F5 "Stay connected in the background" on → notification appears, buddy keeps reacting with the app closed; Stop action turns it off

## G. Buddy life
- [ ] G1 Tap head / ears / cheeks / nose / tummy / tail → six different answers (see O3); head and cheek purr (haptics on)
- [ ] G2 Leave it alone in a calm mood → it grooms, cleans an ear, stands up to look around, loafs, yawns or dozes off (see O1)
- [ ] G3 Tap a snack → tummy meter fills, it munches it; level-up → binky and celebrate; new coat/outfit/furniture/snack unlock announced
- [ ] G4 Locked coats/outfits show 🔒 with their level; December + Outfit "Seasonal" → Santa hat
- [ ] G5 Rename + change personality → lines change (e.g. Sassy) and persist after restart
- [ ] G6 Stats drift with the app closed for a few hours (hungrier, sleepier at night); "I missed you" after 6 h away

## H. Data-driven rules & skins
- [ ] H1 Rules editor: add a keyword to a group (e.g. `notepad` to coding) → mood changes immediately, no rebuild
- [ ] H2 Raw JSON with a typo → Check shows the error; Save refuses; Reset restores defaults
- [ ] H3 Export rules → re-import the file → same behaviour
- [ ] H4 Import a skin JSON with a new bunny coat → appears under Coat (with its unlock level)

## I. Smart mode & privacy
- [ ] I1 Smart off by default on both sides; phone toggle says "Your PC doesn't offer this" without ANTHROPIC_API_KEY
- [ ] I2 With key + tray toggle + phone toggle → a short comment every ~90 s
- [ ] I3 Bitwarden/1Password or a "NetBanking" browser tab in front → no screenshot taken (no comment)
- [ ] I4 Phone never receives window titles (spot-check PC console / protocol: only process names)

## J. Robustness
- [ ] J1 Wi-Fi off/on on the phone → reconnects without restarting the app
- [ ] J2 Corrupt `config.json` → companion starts with defaults and prints a warning
- [ ] J3 Kill the app from recents while "Stay connected" is on → service restarts; no crash loop

## K. Cuteness, naming & voice (v2.1)
Compare against `PixelBuddy-v2.1-preview.png` (rendered from the same drawing code).
- [ ] K1 First launch (or first launch after updating) shows "Hi! I'm new here 🥺👉👈"; picking a name shows heart eyes + "{name}? I LOVE it!!"; "Keep Mochi" closes it for good
- [ ] K2 Settings › Your bunny › Name: typing renames it; 🎲 picks a random cute name; emoji and Hindi names work; 16-character limit
- [ ] K3 Long-pressing the bunny or tapping its name pill does NOT rename it; a tap still pets
- [ ] K4 New name appears in the speech lines, widget, Quick Settings tile and the background notification
- [ ] K5 Face: big glossy eyes set low and wide, tiny ω mouth, pink cheeks, soft outline, belly patch, toe lines on the feet
- [ ] K6 Paws: waves when you open the app, cheers when petted/celebrating, covers its eyes when the phone is face down, holds the controller when gaming
- [ ] K7 Petting: stretch on the hop, squish on landing, hearts burst above the head; head pats → heart eyes; ears → "> <"; cheeks → purr
- [ ] K8 Life: occasional double blinks and ear twitches; idle blep and little waves in calm moods
- [ ] K9 Chirpy voice: reactions are babbled once (no overlapping chatter); mood changes speak at most every 20 s; "Chirpy voice" off or Sounds off = silent; pets don't boop *and* babble
- [ ] K10 Bunny, bear, frog and fox stay pastel in every mood (no muddy greys)

## L. Daily diary (v2.2)
Compare against `PixelBuddy-v2.2-diary-preview.png` (rendered from the same chart code with sample data).
- [ ] L1 Update the PC companion too; the console shows the `diary` capability in hello, and `companion/diary/YYYY-MM-DD.json` appears within a minute of using the PC (and is rewritten at least every 60 s)
- [ ] L2 Open 📔 from the top bar: Day page shows today's entry in the buddy's words, with the face it wore most today
- [ ] L3 Tiles for today say "so far today"; go back a day with ◀ and they say "+/− … vs 7-day avg"; ▶ is disabled on today
- [ ] L4 Hours chart: tap a column → "10:00–11:00 · 46 min · mostly VS Code", others turn pale; tap again clears
- [ ] L5 "What we did" colours match the week chart's colours for the same kind (coding is always blue, etc.); editing a rule group re-sorts old days
- [ ] L6 Pick a mood face and type a note, leave and reopen the app → both kept for that day; tapping the same face clears it
- [ ] L7 Pet, feed, finish a focus session, get a 20-20-20 nudge, a notification ping and a build hook → each shows under "Little things" (and in the entry)
- [ ] L8 Bedside mode for 20+ minutes then exit (or "I'm up") → sleep shows on the day you woke up; under 20 minutes → not counted
- [ ] L9 Week / Month: streak tiles, stacked "Time together, by kind" with legend in rows, focus columns with a dashed average, mood line (no area fill, dots at 1 and 5 not clipped), sleep, keys
- [ ] L10 "📋 Show numbers" lists the same values as the charts; TalkBack reads each chart's description
- [ ] L11 ⬇️ CSV saves a file that opens in Excel/Sheets with one row per day
- [ ] L12 Turn the PC off for a day, then reconnect → past days fill in from the PC's diary (first connect fetches ~4 months); with the phone offline the diary still shows the cached days
- [ ] L13 With an older (2.1) companion, the diary still fills from what the phone saw while connected, and the hint says so
- [ ] L14 After 20:00 with 30+ min together, opening the app shows the recap line once ("We did 2 h 40 min together today!…"); not again that day
- [ ] L15 `features.diary: false` in `config.json` → no diary folder, no `diary` capability; the phone falls back to its own counting
- [ ] L16 Midnight while the app is open: new day starts on both sides; yesterday's page is complete

## M. Crash report (v2.2.1)
- [ ] M1 If the app crashes, opening it again shows "Pixel Buddy crashed" with the full error, instead of crashing again
- [ ] M2 Copy puts the report on the clipboard; Share opens the share sheet with it
- [ ] M3 "Clear and close", then open the app: it starts normally (no report screen)
- [ ] M4 While the report is showing, the widget says "Open Pixel Buddy 🐾", and the tile, screensaver and background service stay idle (no second crash)
- [ ] M5 (regression, v2.2.2) The app opens past start-up on Android 17; `AndroidRegexTest` passes in CI (it fails if any `Regex("…")` has a brace Android's ICU engine rejects)
- [ ] M6 (v2.2.3) CI runs `CorruptDataTest` (no parser throws on damaged saved data or PC messages) and `AndroidRegexTest`; see `docs/audit.md` for what was checked

## N. The bunny and the landscape redesign (v2.3)
Compare against `PixelBuddy-v2.3-preview.png` (bunny and layout drawn with the app's own drawing code).
- [ ] N1 First launch: the naming card; after it, Home shows the rail on the left (Home, Focus, Meeting, PC, Diary, Settings at the bottom), the bunny's stage, and the side panel
- [ ] N2 The bunny looks soft and 3D (no outlines), with glossy eyes; it blinks, double-blinks, twitches an ear, hops with squash-and-stretch when petted
- [ ] N3 Ears follow the mood: perky when happy, relaxed when calm, one flopped when curious (raised brows), flat when "oops", drooping when sleepy or lonely
- [ ] N4 Settings › Your bunny › Coat: Snow and Honey free, Lop at Lv 3 (ears hang down), Mocha at Lv 5, Cloud at Lv 7
- [ ] N5 Each outfit draws in place without covering the eyes: bow, star clip, sprout, flower crown, beanie (ears come through), strawberry hat, scarf (paws in front of it), crown, wizard, Santa, party, witch
- [ ] N6 Stage background and the glow behind the bunny change colour with the mood; the fur stays its coat colour
- [ ] N7 Rail: the current destination is highlighted; Focus / Meeting / PC also switch the bunny's mode; Back returns to Home; PC remembers the last tab (Shortcuts, Slides, Stats)
- [ ] N8 Home side panel: Today together (time, focus, pets) with "Diary →", Your PC (app, CPU, now playing, media keys), Clock (Desk clock / Bedside full screen)
- [ ] N9 Settings is list-detail: tapping a section on the left shows it on the right; nothing needs a long scroll
- [ ] N10 Pairing shows two columns (QR + Wi-Fi on the left, typing it in + your PCs on the right); "Later" lets you use the app without a PC
- [ ] N11 Diary: Day page in two columns (entry, mood, note, tiles | charts); Week/Month in two columns
- [ ] N12 Every button and toggle is easy to hit (at least 48 dp); whole settings rows toggle their switch; TalkBack reads the meters and the bunny ("Mochi, feeling chill. Tap to pet.")
- [ ] N13 A phone with a camera cut-out in landscape: nothing is hidden under it

## O. A bunny that feels alive, habits and diary extras (v2.4)
Compare against `PixelBuddy-v2.4-preview.png` (room, bunny and actions drawn with the app's own drawing code; the cards around it are a mock-up).
- [ ] O1 Idle on Home in a calm mood (chill, coding…): over a few minutes it does several of: wash face, clean an ear, stand up and look around, loaf, sniff, ear shake, stretch, yawn; never the same one twice in a row; the bubble sometimes says what it's doing ("*washes face* 🫧")
- [ ] O2 Love above ~75%: binkies (jump with a twist), zoomies and flops appear; tired or late at night: loafs and dozing; untouched 10+ min: it comes close and nudges ("notice me? 🥺")
- [ ] O3 Touch: forehead → eyes close, ears back (bliss); cheek → chin rub; ears → flatten then shake; nose → sniff or sneeze; tail → flick or a startled jump; tummy → grumpy thump with a little dust puff and "Hey! Not the tummy! 😤"
- [ ] O4 Five head/cheek pets within ~12 s (love 40%+) → it flops onto its side with drifting flowers, "*FLOP*… I trust you completely"; stroking its head for ~4 s does the same; the diary counts the flop
- [ ] O5 Its nose twitches in bursts while awake, fast when sniffing or eating, and stops when its eyes are closed; every 6–15 s one ear swivels to the side and back
- [ ] O6 Home in Home mode: every 10–20 s it may hop to a new spot (1–4 hops, leaning the way it goes); tap the floor beside it → it hops over; tapping still pets the right spot after it moved; it stays put in Focus, Meeting and when sleepy
- [ ] O7 The room: window sky matches the time (day blue with sun, dusk orange, night with moon and stars); with weather set, clouds/rain/snow/fog show in the window; at night the room dims and fairy lights and the lamp glow
- [ ] O8 Furniture unlocks at Lv 2 rug, 3 plant, 4 bed, 5 lights, 6 shelf, 7 hay rack, 8 castle, 10 lamp; Settings › Room & snacks turns each on/off, changes wallpaper, and "Show the room" off brings back the plain mood gradient; with the bed, a cushion appears under it when it loafs or sleeps
- [ ] O9 Snacks: hay, romaine, carrot, strawberry at Lv 1; locked ones show 🔒 Lv N and can't be tapped; feeding shows it holding the snack and chewing; a 4th fruit/carrot in a day → "Treats are for sometimes! Hay? 🌾" and an ear shake; when full → "I'm stuffed 🥺"
- [ ] O10 Favourite: one snack makes heart eyes and a binky; after the 3rd time it announces "I think … is my favourite!!", the tile gets a ⭐, Settings shows it; one other snack gets a polite "meh"
- [ ] O11 Events move its body: notification or meeting soon → it stands up; build/test pass, level up, focus done, habit goal → binky; build/test fail → thump; morning greeting → stretch
- [ ] O12 Lines: over a long session the bubble rarely repeats; morning/evening/night, Monday/Friday/weekend, rain and hot/cold days get their own lines; no line ever shows "{…}" or a double space
- [ ] O13 Habits on Home: water / stretch / walk counts with a progress bar; tapping logs one (+2 XP, "Yay! 💧 Water 3 of 8 ✨"); reaching the goal → "goal done for today!!" and a binky
- [ ] O14 With the app open, a due habit shows on the stage with ✓ Done and Later (Later = again in 15 min); not during focus work, Meeting or Bedside; only between your hours
- [ ] O15 Android 13+: "Also remind me when the app is closed" asks for notification permission; with the app closed, a reminder arrives within ~15 min of being due with ✓ Done and "In 15 min", which work without opening the app
- [ ] O16 Settings › Habits: each habit on/off, interval, daily goal, from/until hours; Settings › Wellness no longer has a separate hydration nudge
- [ ] O17 Focus tags: chips above the timer (📚 Study, 💻 Work…), ✏️ Edit adds/removes tags (at least one stays); start → finish 25 min → today's tag total appears under the timer and in the Day page "Focus by tag"; Stop after 5+ min → "Logged 12 min of 📚 Study 📝"
- [ ] O18 Diary › Week/Month: "🏷️ Focus by tag" stacked chart, tags keep their colour across weeks, tap a day for the split
- [ ] O19 Diary › Year: 12 rows of day squares; switch My mood / Focus / Together / Habits; legend matches; tap a square → that day's summary and "Open that day" jumps to its page; ◀ ▶ changes year (not into the future)
- [ ] O20 Diary › Badges: grid of 22, earned first with "Earned ✨", the rest faded with "x / y" progress; badges for older days appear straight away
- [ ] O21 Diary › Week › 📸 Card: the preview shows dates, headline, six tiles, seven mood squares, the bunny; Share opens the share sheet (e.g. WhatsApp gets the picture); Save image writes a PNG you can open
- [ ] O22 CSV export has water, stretch, walk, snacks, focus_tags, binkies, flops columns, and note is still last
- [ ] O23 Old data: a v2.3 phone updated to 2.4 keeps its diary, level, name, coat and outfit; edited mood rules from before still work and still get the new reactions (snacks, flop, habits)
- [ ] O24 TalkBack: snack tiles ("Feed Strawberry, a treat, its favourite"), habit buttons ("Water: 3 of 8 today"), the year grid and badges are all read out
