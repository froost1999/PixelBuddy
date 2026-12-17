"""Turns an already-validated phone command into an action on the PC.

The router never takes a key combo, path or URL from the phone: launch targets, macro
combos, slide keys and meeting hotkeys all come from the PC's config.
"""
from __future__ import annotations

from typing import Callable, Dict, List, Optional

from .keys import KeyComboError, Stroke, parse_combo
from .macros import MacroBook, meeting_profile

MEDIA = {"playpause": 1, "next": 1, "prev": 1, "mute": 1, "vol_up": 5, "vol_down": 5}
SLIDES = ("slide_next", "slide_prev", "slide_start", "slide_end", "slide_black")


class Actuator:
    """Does the actual key presses. The Windows version lives in winapi.py."""

    def media(self, name: str, times: int = 1) -> bool:
        return False

    def send(self, strokes: List[Stroke]) -> bool:
        return False

    def lock(self) -> bool:
        return False

    def launch(self, target: str) -> bool:
        return False

    def toggle_mic(self) -> Optional[bool]:
        """Returns the new muted state, or None when there's no mic control."""
        return None

    def mic_muted(self) -> Optional[bool]:
        return None


class Foreground:
    """What's in front on the PC. title() is used only locally, never sent."""

    def app(self) -> str:
        return ""

    def title(self) -> str:
        return ""


class CommandRouter:
    def __init__(self, cfg: dict, actuator: Actuator, foreground: Foreground, macros: MacroBook,
                 on_mic: Optional[Callable[[bool], None]] = None):
        self.cfg = cfg
        self.act = actuator
        self.fg = foreground
        self.macros = macros
        self.on_mic = on_mic
        self.warnings: List[str] = []
        self.slides: Dict[str, List[Stroke]] = {}
        for name in SLIDES:
            combo = (cfg.get("slides") or {}).get(name)
            try:
                self.slides[name] = parse_combo(combo)
            except KeyComboError as e:
                self.warnings.append(f"slides.{name}: {e}")

    def _mic(self) -> str:
        state = self.act.toggle_mic()
        if state is None:
            return "unsupported"
        if self.on_mic:
            self.on_mic(state)
        return "ok"

    def _meeting(self, which: str) -> str:
        prof = meeting_profile(self.cfg.get("meeting") or [], self.fg.app(), self.fg.title())
        if prof and prof.get(which):
            try:
                return "ok" if self.act.send(parse_combo(prof[which])) else "unsupported"
            except KeyComboError:
                return "error"
        if which == "mute":
            return self._mic()  # no meeting app in front: mute the system mic instead
        return "unsupported"

    def handle(self, name: str, arg: Optional[str], session=None) -> str:
        if name in MEDIA:
            return "ok" if self.act.media(name, MEDIA[name]) else "unsupported"
        if name == "lock":
            return "ok" if self.act.lock() else "unsupported"
        if name == "launch":
            target = (self.cfg.get("launch") or {}).get(arg) if arg else None
            if not isinstance(target, str):
                return "denied"
            return "ok" if self.act.launch(target) else "error"
        if name == "mic_mute":
            return self._mic()
        if name == "meeting_mute":
            return self._meeting("mute")
        if name == "meeting_camera":
            return self._meeting("camera")
        if name in SLIDES:
            strokes = self.slides.get(name)
            if not strokes:
                return "unsupported"
            return "ok" if self.act.send(strokes) else "unsupported"
        if name == "macro":
            layout = self.macros.layout_for(self.fg.app())
            macro = layout.find(arg) if arg else None
            if macro is None:
                return "denied"  # only ids from the layout currently in front
            return "ok" if self.act.send(list(macro.strokes)) else "unsupported"
        if name == "smart":
            if session is None or arg not in ("on", "off"):
                return "denied"
            session.smart = arg == "on"
            return "ok"
        if name == "ping":
            return "ok"
        return "denied"
