"""Message builders and the parser for what the phone sends.

Everything the phone can make the PC do goes through parse_client_message(), so this
is the one place that decides what is allowed on the wire.
"""
from __future__ import annotations

import json
import time
from typing import Any, Optional

VERSION = 2
MAX_FRAME = 4096

COMMANDS = frozenset({
    "playpause", "next", "prev", "mute", "vol_up", "vol_down", "lock", "launch",
    "mic_mute", "meeting_mute", "meeting_camera",
    "slide_next", "slide_prev", "slide_start", "slide_end", "slide_black",
    "macro", "smart", "ping",
})
TOPICS = frozenset({"cursor", "audio", "temps"})
DIARY_MAX_DAYS = 400

# Kinds whose latest value is replayed to a phone right after it connects.
STICKY = frozenset({
    ("system", "state"), ("media", "now_playing"), ("input", "typing"), ("audio", "mic"),
    ("system", "battery"), ("system", "temps"), ("macros", "layout"),
})


def make_event(source: str, kind: str, payload: dict, ts: Optional[float] = None) -> dict:
    return {
        "type": "event", "v": VERSION, "source": source, "kind": kind,
        "ts": round(time.time() if ts is None else ts, 3), "payload": payload,
    }


def make_hello(host: str, caps: list, launch: list) -> dict:
    return {"type": "hello", "v": VERSION, "host": host, "caps": list(caps), "launch": list(launch)}


def legacy_state(state_payload: dict, now_playing: Optional[str]) -> dict:
    """The v1 'state' message, for phones still running the first build."""
    return {
        "type": "state",
        "app": state_payload.get("app", ""),
        "cpu": state_payload.get("cpu", 0.0),
        "idle": state_payload.get("idle", 0),
        "now_playing": now_playing,
    }


def _short_str(v: Any, limit: int = 64) -> Optional[str]:
    if isinstance(v, str) and 0 < len(v) <= limit:
        return v
    return None


def parse_client_message(raw: Any) -> Optional[dict]:
    """Validate one frame from the phone. Returns a normalised dict, or None to drop it."""
    if isinstance(raw, bytes):
        try:
            raw = raw.decode("utf-8")
        except UnicodeDecodeError:
            return None
    if not isinstance(raw, str) or len(raw) > MAX_FRAME:
        return None
    try:
        msg = json.loads(raw)
    except (ValueError, RecursionError):
        return None
    if not isinstance(msg, dict):
        return None

    kind = msg.get("type")
    if kind == "auth":
        token = msg.get("token")
        if not isinstance(token, str):
            return None
        v = msg.get("v", 1)
        v = v if isinstance(v, int) and not isinstance(v, bool) and v >= 1 else 1
        caps = msg.get("caps", [])
        caps = [c for c in caps if isinstance(c, str)][:32] if isinstance(caps, list) else []
        return {"type": "auth", "token": token, "v": v, "caps": caps}

    if kind == "cmd":
        name = msg.get("name")
        if name not in COMMANDS:
            return None
        arg = msg.get("arg")
        if arg is not None:
            arg = _short_str(arg)
            if arg is None:
                return None
        return {"type": "cmd", "name": name, "arg": arg}

    if kind == "diary":
        since = msg.get("since")
        if since is not None and not (isinstance(since, str) and len(since) == 10 and since[4] == "-" and since[7] == "-"
                                      and since.replace("-", "").isdigit()):
            return None
        limit = msg.get("limit", 60)
        if not isinstance(limit, int) or isinstance(limit, bool):
            return None
        return {"type": "diary", "since": since, "limit": max(1, min(DIARY_MAX_DAYS, limit))}

    if kind == "subscribe":
        topics = msg.get("topics")
        if not isinstance(topics, list):
            return None
        return {"type": "subscribe", "topics": sorted({t for t in topics if t in TOPICS})}

    return None
