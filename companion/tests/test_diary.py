import asyncio
import json
import time

from pixelbuddy.diary import DiaryRecorder, artist_of, summarize
from pixelbuddy.session import Hub
from conftest import FakeActuator
from test_commands import router
from test_session import TOKEN, FakeWS, finish, start


class Clock:
    """Fake wall clock; local time is UTC so dates are predictable."""

    def __init__(self, t):
        self.t = t

    def __call__(self):
        return self.t

    @staticmethod
    def local(t):
        return time.gmtime(t)


DAY1_0930 = 1765877400.0  # 2025-12-16 09:30 UTC


def recorder(tmp_path, t=DAY1_0930):
    c = Clock(t)
    return DiaryRecorder(tmp_path / "diary", clock=c, local=Clock.local), c


def test_active_time_counts_per_app_and_hour(tmp_path):
    d, c = recorder(tmp_path)
    for _ in range(90):
        d.tick("Code.exe", idle=2, keys_total=None, now_playing=None)
        c.t += 1
    for _ in range(30):
        d.tick("chrome.exe", idle=600, keys_total=None, now_playing=None)  # away: not counted
        c.t += 1
    day = d.day
    assert day["apps"] == {"code": 90.0}
    assert day["hours"][9] == {"code": 90.0}
    assert day["first"] == 9 * 60 + 30 and day["last"] == 9 * 60 + 31
    assert day["date"] == "2025-12-16"


def test_keys_are_counted_from_deltas_and_survive_counter_resets(tmp_path):
    d, _ = recorder(tmp_path)
    for total in [100, 160, 160, 10, 40]:  # companion restarted between 160 and 10
        d.tick("code", 0, total, None)
    assert d.day["keys"] == 60 + 30


def test_songs_plays_and_artists(tmp_path):
    d, _ = recorder(tmp_path)
    for title in ["A - One", "A - One", "B - Two", None, "A - One", "A - Three"]:
        d.tick("spotify", 0, None, title)
    s = summarize(d.day)
    assert s["songs"] == 3 and s["plays"] == 4
    assert s["top_songs"][0] == ["A - One", 2]
    assert s["artists"][0] == ["A", 3]
    assert s["music_sec"] == 5
    assert artist_of("Solo") == "Solo"


def test_day_rolls_over_at_midnight_and_reloads(tmp_path):
    d, c = recorder(tmp_path, t=DAY1_0930 + 14 * 3600 + 29 * 60)  # 23:59
    d.tick("code", 0, None, None)
    d.hook("build", "pass")
    d.download()
    c.t += 120  # 00:01 next day
    d.tick("code", 0, None, None)
    assert d.day["date"] == "2025-12-17"
    saved = json.loads((tmp_path / "diary" / "2025-12-16.json").read_text())
    assert saved["hooks"] == {"build": {"pass": 1}} and saved["downloads"] == 1
    d.save(force=True)
    again, _ = recorder(tmp_path, t=c.t)
    assert again.day["apps"] == {"code": 1.0}


def test_days_since_and_limit(tmp_path):
    d, c = recorder(tmp_path)
    for _ in range(4):
        d.tick("code", 0, None, None)
        c.t += 86400
    d.tick("code", 0, None, None)
    dates = [x["date"] for x in d.days(None, 400)]
    assert dates == ["2025-12-16", "2025-12-17", "2025-12-18", "2025-12-19", "2025-12-20"]
    assert [x["date"] for x in d.days("2025-12-19", 400)] == ["2025-12-19", "2025-12-20"]
    assert [x["date"] for x in d.days(None, 2)] == ["2025-12-19", "2025-12-20"]


def test_broken_or_foreign_files_are_ignored(tmp_path):
    folder = tmp_path / "diary"
    folder.mkdir()
    (folder / "2025-12-15.json").write_text("{not json")
    (folder / "notes.json").write_text("{}")
    (folder / "2025-12-14.json").write_text(json.dumps({"apps": {"code": 5}, "hours": "nope"}))
    d, _ = recorder(tmp_path)
    days = d.days(None, 400)
    assert [x["date"] for x in days] == ["2025-12-14", "2025-12-16"]
    assert days[0]["apps"] == {"code": 5} and len(days[0]["hours"]) == 24


def test_summary_is_compact(tmp_path):
    d, _ = recorder(tmp_path)
    for i in range(50):
        d.tick(f"app{i}", 0, None, None)
    s = summarize(d.day)
    assert len(s["apps"]) == 30 and len(s["hours"][9]) == 6
    assert "secret" not in json.dumps(s)


def test_phone_gets_diary_only_when_it_asks(tmp_path, cfg):
    async def go():
        hub = Hub("PC", ["diary"], [])
        hub.diary, _ = recorder(tmp_path)
        hub.diary.tick("code", 0, None, None)
        r = router(cfg, FakeActuator())
        asker, other = FakeWS(), FakeWS()
        for ws in (asker, other):
            ws.feed({"type": "auth", "token": TOKEN, "v": 2})
        _, t1 = await start(hub, r, asker)
        _, t2 = await start(hub, r, other)
        asker.feed({"type": "diary", "since": "2025-12-01"})
        await finish(asker, t1)
        await finish(other, t2)
        got = [m for m in asker.sent if m.get("source") == "diary"]
        assert len(got) == 1 and got[0]["payload"]["days"][0]["apps"] == {"code": 1}
        assert not [m for m in other.sent if m.get("source") == "diary"]

    asyncio.run(go())


def test_no_diary_means_request_is_ignored(cfg):
    async def go():
        hub = Hub("PC", [], [])
        ws = FakeWS()
        ws.feed({"type": "auth", "token": TOKEN, "v": 2})
        _, t = await start(hub, router(cfg, FakeActuator()), ws)
        ws.feed({"type": "diary"})
        await finish(ws, t)
        assert not [m for m in ws.sent if m.get("source") == "diary"]

    asyncio.run(go())
