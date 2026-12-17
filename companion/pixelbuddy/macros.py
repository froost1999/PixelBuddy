"""Per-app macro layouts. The phone sees ids and labels; combos stay on the PC."""
from __future__ import annotations

import re
from dataclasses import dataclass
from typing import Dict, List, Optional, Tuple

from .keys import KeyComboError, Stroke, parse_combo

ID_RE = re.compile(r"^[a-z0-9_]{1,24}$")
MAX_BUTTONS = 16


@dataclass(frozen=True)
class Macro:
    id: str
    label: str
    strokes: Tuple[Stroke, ...]


@dataclass(frozen=True)
class Layout:
    key: str            # "default" or the first match keyword, e.g. "code"
    title: str
    macros: Tuple[Macro, ...]

    def find(self, macro_id: str) -> Optional[Macro]:
        return next((m for m in self.macros if m.id == macro_id), None)

    def payload(self) -> dict:
        return {"app": self.key, "title": self.title,
                "buttons": [{"id": m.id, "label": m.label} for m in self.macros]}


def normalise_app(app: str) -> str:
    app = (app or "").lower()
    return app[:-4] if app.endswith(".exe") else app


def _layout(key: str, spec: dict, warnings: List[str]) -> Layout:
    title = str(spec.get("title") or key)[:32]
    out: List[Macro] = []
    seen = set()
    for b in (spec.get("buttons") or [])[:MAX_BUTTONS]:
        if not isinstance(b, dict):
            continue
        mid, label, keys = b.get("id"), b.get("label"), b.get("keys")
        if not isinstance(mid, str) or not ID_RE.match(mid) or mid in seen:
            warnings.append(f"macros[{title}]: bad or duplicate id {mid!r}, skipped")
            continue
        try:
            strokes = tuple(parse_combo(keys))
        except KeyComboError as e:
            warnings.append(f"macros[{title}].{mid}: {e}, skipped")
            continue
        seen.add(mid)
        out.append(Macro(mid, str(label or mid)[:24], strokes))
    return Layout(key, title, tuple(out))


class MacroBook:
    def __init__(self, cfg: dict):
        self.warnings: List[str] = []
        self.default = _layout("default", cfg.get("default") or {}, self.warnings)
        self.apps: List[Tuple[Tuple[str, ...], Layout]] = []
        # "extra_apps" (from your config.json) are checked before the built-in "apps".
        for spec in list(cfg.get("extra_apps") or []) + list(cfg.get("apps") or []):
            match = tuple(m.lower() for m in spec.get("match", []) if isinstance(m, str) and m)
            if not match:
                self.warnings.append("macros: an app layout has no 'match' list, skipped")
                continue
            self.apps.append((match, _layout(match[0], spec, self.warnings)))

    def layout_for(self, app: str) -> Layout:
        name = normalise_app(app)
        if name:
            for match, layout in self.apps:
                if any(m in name for m in match):
                    return layout
        return self.default


def meeting_profile(meeting_cfg: list, app: str, title: str) -> Optional[Dict]:
    name = normalise_app(app)
    t = (title or "").lower()
    for p in meeting_cfg or []:
        if any(m in name for m in p.get("match", [])):
            need = p.get("title")
            if need and need.lower() not in t:
                continue
            return p
    return None
