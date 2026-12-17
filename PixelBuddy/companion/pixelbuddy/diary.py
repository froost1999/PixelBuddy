"""The PC side of the daily diary: what you did at the PC, saved per day.

Runs all day with the companion, whether or not the phone is connected. One small JSON
file per day in companion/diary/. What's kept: seconds active per app (process names,
like the phone already sees), the same per hour, keystroke COUNT, Spotify song titles you
played, build/test results from the IDE hook, and how many downloads finished.
Window titles are never stored. Delete the folder any time to wipe it.
"""
from __future__ import annotations

import json
import os
import re
import time
from pathlib import Path
from typing import Callable, Dict, List, Optional

from .macros import normalise_app

VERSION = 1
ACTIVE_IDLE_S = 60          # a second counts as "at the PC" if there was input in the last minute
MAX_APPS_SENT = 30
MAX_APPS_PER_HOUR = 6
TOP_N = 10
DATE_RE = re.compile(r"^\d{4}-\d{2}-\d{2}$")


def _empty(date: str) -> dict:
    return {"v": VERSION, "date": date, "apps": {}, "hours": [{} for _ in range(24)], "keys": 0,
            "music": {}, "music_sec": 0.0, "hooks": {}, "downloads": 0, "first": None, "last": None}


def artist_of(title: str) -> str:
    return title.split(" - ", 1)[0].strip() if " - " in title else title.strip()


def summarize(day: dict) -> dict:
    """What the phone gets for one day: compact, rounded, top-N lists."""
    apps = sorted(day["apps"].items(), key=lambda kv: -kv[1])
    hours = []
    for h in day["hours"]:
        top = sorted(h.items(), key=lambda kv: -kv[1])[:MAX_APPS_PER_HOUR]
        hours.append({k: int(round(v)) for k, v in top if v >= 1})
    music = day["music"]
    artists: Dict[str, int] = {}
    for title, plays in music.items():
        a = artist_of(title)
        artists[a] = artists.get(a, 0) + plays
    return {
        "date": day["date"],
        "apps": {k: int(round(v)) for k, v in apps[:MAX_APPS_SENT] if v >= 1},
        "hours": hours,
        "keys": int(day["keys"]),
        "songs": len(music),
        "plays": int(sum(music.values())),
        "top_songs": [[t, p] for t, p in sorted(music.items(), key=lambda kv: -kv[1])[:TOP_N]],
        "artists": [[a, p] for a, p in sorted(artists.items(), key=lambda kv: -kv[1])[:TOP_N]],
        "music_sec": int(round(day["music_sec"])),
        "hooks": day["hooks"],
        "downloads": int(day["downloads"]),
        "first": day["first"],
        "last": day["last"],
    }


class DiaryRecorder:
    def __init__(self, folder: Path, clock: Callable[[], float] = time.time,
                 local: Callable[[float], time.struct_time] = time.localtime):
        self.folder = folder
        self.clock, self.local = clock, local
        self.folder.mkdir(parents=True, exist_ok=True)
        self.day = self._load(self._today()) or _empty(self._today())
        self._last_keys: Optional[int] = None
        self._last_song: Optional[str] = None
        self._dirty = False
        self._last_save = clock()

    # -- dates & files ------------------------------------------------------------
    def _today(self) -> str:
        return time.strftime("%Y-%m-%d", self.local(self.clock()))

    def _path(self, date: str) -> Path:
        return self.folder / f"{date}.json"

    def _load(self, date: str) -> Optional[dict]:
        p = self._path(date)
        if not p.exists():
            return None
        try:
            d = json.loads(p.read_text(encoding="utf-8"))
        except (ValueError, OSError):
            return None
        base = _empty(date)
        if isinstance(d, dict):
            base.update({k: v for k, v in d.items() if k in base})
        if not isinstance(base["hours"], list) or len(base["hours"]) != 24:
            base["hours"] = [{} for _ in range(24)]
        return base

    def save(self, force: bool = False) -> None:
        now = self.clock()
        if not (self._dirty or force) or (not force and now - self._last_save < 60):
            return
        tmp = self._path(self.day["date"]).with_suffix(".tmp")
        tmp.write_text(json.dumps(self.day, ensure_ascii=False), encoding="utf-8")
        os.replace(tmp, self._path(self.day["date"]))
        self._dirty = False
        self._last_save = now

    def _roll(self) -> None:
        today = self._today()
        if today != self.day["date"]:
            self.save(force=True)
            self.day = self._load(today) or _empty(today)
            self._last_song = None

    # -- recording -----------------------------------------------------------------
    def tick(self, app: str, idle: int, keys_total: Optional[int], now_playing: Optional[str], dt: float = 1.0) -> None:
        self._roll()
        t = self.local(self.clock())
        d = self.day
        name = normalise_app(app)
        if idle < ACTIVE_IDLE_S and name:
            d["apps"][name] = d["apps"].get(name, 0.0) + dt
            h = d["hours"][t.tm_hour]
            h[name] = h.get(name, 0.0) + dt
            minute = t.tm_hour * 60 + t.tm_min
            if d["first"] is None:
                d["first"] = minute
            d["last"] = minute
        if keys_total is not None:
            if self._last_keys is not None and keys_total > self._last_keys:
                d["keys"] += keys_total - self._last_keys
            self._last_keys = keys_total
        if now_playing:
            d["music_sec"] += dt
            if now_playing != self._last_song:
                d["music"][now_playing] = d["music"].get(now_playing, 0) + 1
        self._last_song = now_playing
        self._dirty = True
        self.save()

    def hook(self, kind: str, status: str) -> None:
        self._roll()
        k = self.day["hooks"].setdefault(kind, {})
        k[status] = k.get(status, 0) + 1
        self._dirty = True

    def download(self) -> None:
        self._roll()
        self.day["downloads"] += 1
        self._dirty = True

    # -- reading -------------------------------------------------------------------
    def days(self, since: Optional[str], limit: int) -> List[dict]:
        """Summaries from `since` (inclusive) up to today, newest last, at most `limit`."""
        self._roll()
        dates = sorted(p.stem for p in self.folder.glob("*.json") if DATE_RE.match(p.stem))
        if self.day["date"] not in dates:
            dates.append(self.day["date"])
        if since:
            dates = [x for x in dates if x >= since]
        out = []
        for date in dates[-limit:]:
            day = self.day if date == self.day["date"] else self._load(date)
            if day:
                out.append(summarize(day))
        return out
