"""Parse key combos like "ctrl+shift+p" or VS Code chords like "ctrl+k ctrl+s".

Combos only ever come from the PC's own config file. The phone sends a macro id, and
the PC looks the combo up itself.
"""
from __future__ import annotations

from dataclasses import dataclass
from typing import List, Tuple

MODIFIERS = {"ctrl": 0x11, "control": 0x11, "shift": 0x10, "alt": 0x12, "win": 0x5B, "cmd": 0x5B}
NAMED = {
    "enter": 0x0D, "return": 0x0D, "esc": 0x1B, "escape": 0x1B, "tab": 0x09, "space": 0x20,
    "backspace": 0x08, "delete": 0x2E, "del": 0x2E, "insert": 0x2D, "home": 0x24, "end": 0x23,
    "pageup": 0x21, "pgup": 0x21, "pagedown": 0x22, "pgdn": 0x22,
    "up": 0x26, "down": 0x28, "left": 0x25, "right": 0x27, "printscreen": 0x2C,
    "plus": 0xBB, "minus": 0xBD,
}
PUNCT = {"`": 0xC0, "-": 0xBD, "=": 0xBB, "[": 0xDB, "]": 0xDD, "\\": 0xDC,
         ";": 0xBA, "'": 0xDE, ",": 0xBC, ".": 0xBE, "/": 0xBF}
# Keys that need KEYEVENTF_EXTENDEDKEY, or Windows treats them as numpad keys.
EXTENDED = frozenset({0x21, 0x22, 0x23, 0x24, 0x25, 0x26, 0x27, 0x28, 0x2D, 0x2E, 0x2C, 0x5B})
MAX_STEPS = 4


class KeyComboError(ValueError):
    pass


@dataclass(frozen=True)
class Stroke:
    mods: Tuple[int, ...]
    key: int


def _vk(name: str) -> int:
    if name in NAMED:
        return NAMED[name]
    if name in PUNCT:
        return PUNCT[name]
    if len(name) == 1 and ("a" <= name <= "z" or "0" <= name <= "9"):
        return ord(name.upper())
    if name.startswith("f") and name[1:].isdigit() and 1 <= int(name[1:]) <= 24:
        return 0x70 + int(name[1:]) - 1
    raise KeyComboError(f"unknown key '{name}'")


def _parse_step(step: str) -> Stroke:
    # Split on '+', but keep a literal '+' that is the final key ("ctrl++" is not allowed;
    # use "ctrl+plus").
    parts = [p.strip().lower() for p in step.split("+")]
    if any(p == "" for p in parts):
        raise KeyComboError(f"empty key in '{step}' (use 'plus' for the + key)")
    mods: List[int] = []
    key = None
    for p in parts:
        if p in MODIFIERS:
            vk = MODIFIERS[p]
            if vk in mods:
                raise KeyComboError(f"modifier repeated in '{step}'")
            mods.append(vk)
        else:
            if key is not None:
                raise KeyComboError(f"more than one key in '{step}'")
            key = _vk(p)
    if key is None:
        raise KeyComboError(f"no key in '{step}'")
    return Stroke(tuple(mods), key)


def parse_combo(text: str) -> List[Stroke]:
    if not isinstance(text, str) or not text.strip():
        raise KeyComboError("empty combo")
    steps = text.split()
    if len(steps) > MAX_STEPS:
        raise KeyComboError(f"at most {MAX_STEPS} steps")
    return [_parse_step(s) for s in steps]
