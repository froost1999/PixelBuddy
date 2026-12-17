"""Opt-in smart mode: a small screenshot goes to a vision model, the buddy gets one line.

Privacy rules, all enforced here on the PC:
- Off unless config smart.enabled is true, ANTHROPIC_API_KEY is set, AND the phone asks.
- Skipped when a password manager or banking-looking window is in front (the title check
  happens locally; titles are never sent anywhere).
- The screenshot goes only to the model API, never to the phone. The phone gets the
  comment text, after digits, emails and links are stripped from it.
"""
from __future__ import annotations

import base64
import io
import json
import os
import re
import urllib.request
from typing import Optional, Tuple

from .macros import normalise_app

API_URL = "https://api.anthropic.com/v1/messages"
PROMPT = (
    "You are a tiny cute desk pet peeking at your human's screen. In at most 8 words, react "
    "to what KIND of activity this is (for example: 'ooh, spreadsheet time'). Be playful and "
    "kind. Never quote or repeat any text, names, numbers or personal details you can see. "
    "Reply with only the comment."
)
MAX_LEN = 80
_DIGITS = re.compile(r"\d{3,}")
_EMAIL = re.compile(r"\S+@\S+")
_URL = re.compile(r"(https?://|www\.)\S+", re.I)


def allowed(app: str, title: str, idle: int, cfg: dict) -> Tuple[bool, str]:
    if idle >= 120:
        return False, "idle"
    name = normalise_app(app)
    if not name:
        return False, "no app"
    if any(x in name for x in cfg.get("exclude_apps", [])):
        return False, "excluded app"
    t = (title or "").lower()
    if any(w in t for w in cfg.get("exclude_title_words", [])):
        return False, "excluded window"
    return True, "ok"


def sanitize(text: Optional[str]) -> Optional[str]:
    if not text:
        return None
    line = " ".join(text.strip().split())
    line = line.strip("\"'“”‘’ ")
    line = _URL.sub("", line)
    line = _EMAIL.sub("", line)
    line = _DIGITS.sub("", line)
    line = " ".join(line.split())
    if len(line) > MAX_LEN:
        line = line[:MAX_LEN - 1].rstrip() + "…"
    return line or None


def build_request(jpeg: bytes, model: str) -> dict:
    return {
        "model": model,
        "max_tokens": 40,
        "messages": [{
            "role": "user",
            "content": [
                {"type": "image", "source": {"type": "base64", "media_type": "image/jpeg",
                                             "data": base64.b64encode(jpeg).decode("ascii")}},
                {"type": "text", "text": PROMPT},
            ],
        }],
    }


def parse_response(body: dict) -> Optional[str]:
    for block in body.get("content", []) or []:
        if isinstance(block, dict) and block.get("type") == "text":
            return block.get("text")
    return None


def capture_jpeg(max_width: int = 512, quality: int = 60) -> Optional[bytes]:
    try:
        from PIL import ImageGrab
    except ImportError:
        return None
    try:
        img = ImageGrab.grab(all_screens=False)
    except Exception:
        return None
    if img.width > max_width:
        img = img.resize((max_width, max(1, int(img.height * max_width / img.width))))
    buf = io.BytesIO()
    img.convert("RGB").save(buf, "JPEG", quality=quality)
    return buf.getvalue()


def ask(jpeg: bytes, model: str, api_key: Optional[str] = None, timeout: float = 20.0) -> Optional[str]:
    key = api_key or os.environ.get("ANTHROPIC_API_KEY")
    if not key:
        return None
    req = urllib.request.Request(
        API_URL, data=json.dumps(build_request(jpeg, model)).encode("utf-8"), method="POST",
        headers={"x-api-key": key, "anthropic-version": "2023-06-01", "content-type": "application/json"},
    )
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        return sanitize(parse_response(json.loads(resp.read().decode("utf-8"))))


def key_present() -> bool:
    return bool(os.environ.get("ANTHROPIC_API_KEY"))


def available(cfg: dict) -> bool:
    return bool(cfg.get("enabled")) and key_present()
