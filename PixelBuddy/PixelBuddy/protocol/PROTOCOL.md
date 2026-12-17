# Pixel Buddy wire protocol, v2

JSON text frames over one WebSocket. By default the companion serves `wss://` on port
8765 with a self-signed certificate; the phone pins its SHA-256 fingerprint.
`protocol/fixtures/messages.json` holds one example of every message. The Python and
Kotlin test suites both read it, so a change here that breaks either side fails a test.

## Rules that keep old builds working
- Every message has a `type`. A receiver ignores any `type` it doesn't know.
- PC events are `{"type":"event","v":2,"source":...,"kind":...,"ts":...,"payload":{...}}`.
  A receiver ignores any `source`/`kind` pair it doesn't know, and any payload field it
  doesn't know. New features add new kinds; they never change existing ones.
- A phone that sends `auth` without `v` is treated as v1. It gets the old
  `{"type":"state",...}` message once a second and nothing else.
- `hello.caps` lists what this PC can actually do (it depends on OS and installed
  extras), so the phone hides buttons the PC can't serve.

## Handshake
1. Phone opens the socket and sends
   `{"type":"auth","token":"<pairing code>","v":2,"client":"android","caps":[...]}`
   within 5 s.
2. A wrong code gets close code **4001** after a 1 s delay.
3. The PC replies with `hello`: `{"type":"hello","v":2,"host":"<pc name>","caps":[...],"launch":[...]}`,
   then sends the latest value of every event it has (state, now playing, macros...).

## PC → phone events
| source | kind | payload | rate |
|---|---|---|---|
| system | state | `app` (process name), `cpu` %, `idle` s | 1 Hz |
| media | now_playing | `title` ("Artist - Song") or null | on change |
| input | typing | `cpm` keystrokes/min (count only, never keys) | on change |
| input | cursor | `x`,`y` in -1..1 across all monitors | ≤10 Hz, topic `cursor` |
| audio | level | `level` 0..1 output peak | ≤15 Hz, topic `audio` |
| audio | mic | `muted` | on change |
| system | battery | `percent`, `plugged` | 30 s |
| system | temps | `cpu`, `gpu`, `gpu_load` (null if unknown) | 5 s, topic `temps` |
| system | download | `ext` (file extension only) | on new file |
| hook | build / test / task / ping | `status` pass\|fail\|done, optional `label` | from IDE hook |
| macros | layout | `app`, `title`, `buttons:[{id,label}]` | on foreground app change |
| smart | comment | `text` (one short line) | opt-in, ≥30 s apart |
| diary | days | `days:[{date, apps:{app:sec}, hours:[24×{app:sec}], keys, songs, plays, top_songs, artists, music_sec, hooks, downloads, first, last}]` | only in reply to a `diary` request |

## Phone → PC
- `{"type":"cmd","name":...,"arg":...}`. `name` must be one of: `playpause next prev mute
  vol_up vol_down lock launch mic_mute meeting_mute meeting_camera slide_next slide_prev
  slide_start slide_end slide_black macro smart ping`. `launch` and `macro` take an `arg`
  that must be a key the PC already lists. The phone can never send a key combo, path,
  URL or command line.
- `{"type":"diary","since":"YYYY-MM-DD","limit":60}` asks for daily diary summaries
  (since that date, newest last, at most 400). Only the asking phone gets the reply.
  `first`/`last` are minutes after midnight; app names are lowercase process names.
- `{"type":"subscribe","topics":["cursor","audio","temps"]}` replaces the set of
  high-rate streams the phone wants.
- Commands are limited to 20 per second per connection; extras are dropped.

## Pairing QR / deep link
`pixelbuddy://pair?host=<ip or name>&port=8765&token=<code>&tls=1&fp=<sha256 hex>&name=<pc name>`

`fp` is the lowercase hex SHA-256 of the certificate's DER bytes. Without `fp` (manual
entry or mDNS discovery) the phone trusts the first certificate it sees and pins it
(trust on first use). After that, a different certificate is refused until you re-pair.

## mDNS
Service type `_pixelbuddy._tcp`, TXT records `v=2`, `tls=1|0`, `name=<pc name>`.

## IDE hook (localhost only)
`GET http://127.0.0.1:8766/hook?kind=build&status=pass&label=app`, or
`POST /hook` with the same fields as JSON. `kind` ∈ build, test, task, ping;
`status` ∈ pass, fail, done; `label` ≤ 24 chars of `[A-Za-z0-9 _.-]`.
