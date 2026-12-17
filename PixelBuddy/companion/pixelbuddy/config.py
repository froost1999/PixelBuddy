"""Companion settings. Defaults live here; anything in config.json overrides them.

config.json only needs the keys you want to change, e.g.
    {"smart": {"enabled": true}, "launch": {"obsidian": "obsidian:"}}
Dicts are merged key by key; lists replace the default list.
"""
from __future__ import annotations

import copy
import json
from pathlib import Path
from typing import Any, List, Tuple

DEFAULTS: dict = {
    "port": 8765,
    "hook_port": 8766,
    "tls": True,
    "discovery": True,
    # Buttons the phone may trigger. The phone only ever picks a KEY from this dict.
    "launch": {
        "browser": "https://www.google.com",
        "youtube": "https://www.youtube.com",
        "spotify": "spotify:",
        "calc": "calc.exe",
        "notepad": "notepad.exe",
    },
    "features": {
        "typing": True,      # keystroke COUNT only (never which keys)
        "cursor": True,
        "audio": True,
        "downloads": True,
        "temps": True,
        "battery": True,
        "diary": True,       # daily log in companion/diary/ (app time per hour, keys count, songs)
    },
    "downloads_dir": None,   # None = ~/Downloads
    "lhm_url": None,         # e.g. "http://127.0.0.1:8085/data.json" (LibreHardwareMonitor web server)
    "smart": {
        "enabled": False,    # master switch on the PC; the phone must ALSO turn it on
        "interval_sec": 90,
        "model": "claude-haiku-5-5",
        "max_width": 512,
        "exclude_apps": [
            "1password", "bitwarden", "keepass", "keepassxc", "lastpass", "dashlane", "enpass",
            "nordpass", "roboform", "authy", "keeper",
        ],
        "exclude_title_words": [
            "bank", "banking", "netbanking", "password", "passwords", "login", "log in", "sign in",
            "signin", "otp", "2fa", "paypal", "upi", "wallet", "credit card", "payment", "checkout",
            "incognito", "inprivate", "private browsing",
        ],
    },
    "slides": {
        "slide_next": "pagedown", "slide_prev": "pageup", "slide_start": "f5",
        "slide_end": "esc", "slide_black": "b",
    },
    # Meeting hotkeys, chosen by the foreground app. "title" is checked locally on the PC
    # and is never sent to the phone.
    "meeting": [
        {"name": "Teams", "match": ["teams", "ms-teams"], "mute": "ctrl+shift+m", "camera": "ctrl+shift+o"},
        {"name": "Zoom", "match": ["zoom"], "mute": "alt+a", "camera": "alt+v"},
        {"name": "Webex", "match": ["webex", "ciscocollabhost"], "mute": "ctrl+m", "camera": "ctrl+shift+v"},
        {"name": "Meet", "match": ["chrome", "msedge", "firefox", "brave"], "title": "meet",
         "mute": "ctrl+d", "camera": "ctrl+e"},
    ],
    "macros": {
        "default": {"title": "Shortcuts", "buttons": [
            {"id": "copy", "label": "Copy", "keys": "ctrl+c"},
            {"id": "paste", "label": "Paste", "keys": "ctrl+v"},
            {"id": "undo", "label": "Undo", "keys": "ctrl+z"},
            {"id": "redo", "label": "Redo", "keys": "ctrl+y"},
            {"id": "save", "label": "Save", "keys": "ctrl+s"},
            {"id": "find", "label": "Find", "keys": "ctrl+f"},
            {"id": "snip", "label": "Snip", "keys": "win+shift+s"},
            {"id": "desktop", "label": "Desktop", "keys": "win+d"},
            {"id": "taskview", "label": "Task view", "keys": "win+tab"},
        ]},
        "apps": [
            {"match": ["code", "cursor"], "title": "VS Code", "buttons": [
                {"id": "palette", "label": "Palette", "keys": "ctrl+shift+p"},
                {"id": "open", "label": "Quick open", "keys": "ctrl+p"},
                {"id": "term", "label": "Terminal", "keys": "ctrl+`"},
                {"id": "sidebar", "label": "Sidebar", "keys": "ctrl+b"},
                {"id": "search", "label": "Search files", "keys": "ctrl+shift+f"},
                {"id": "comment", "label": "Comment", "keys": "ctrl+/"},
                {"id": "format", "label": "Format", "keys": "shift+alt+f"},
                {"id": "debug", "label": "Run/Debug", "keys": "f5"},
                {"id": "saveall", "label": "Save all", "keys": "ctrl+k s"},
            ]},
            {"match": ["studio64", "idea", "pycharm", "webstorm", "rider", "clion", "goland"],
             "title": "JetBrains", "buttons": [
                {"id": "action", "label": "Find action", "keys": "ctrl+shift+a"},
                {"id": "run", "label": "Run", "keys": "shift+f10"},
                {"id": "debug", "label": "Debug", "keys": "shift+f9"},
                {"id": "build", "label": "Build", "keys": "ctrl+f9"},
                {"id": "reformat", "label": "Reformat", "keys": "ctrl+alt+l"},
                {"id": "rename", "label": "Rename", "keys": "shift+f6"},
                {"id": "term", "label": "Terminal", "keys": "alt+f12"},
            ]},
            {"match": ["premiere"], "title": "Premiere Pro", "buttons": [
                {"id": "play", "label": "Play", "keys": "space"},
                {"id": "cut", "label": "Cut at playhead", "keys": "ctrl+k"},
                {"id": "in", "label": "Mark in", "keys": "i"},
                {"id": "out", "label": "Mark out", "keys": "o"},
                {"id": "razor", "label": "Razor", "keys": "c"},
                {"id": "select", "label": "Select", "keys": "v"},
                {"id": "zoomin", "label": "Zoom +", "keys": "="},
                {"id": "zoomout", "label": "Zoom −", "keys": "-"},
                {"id": "undo", "label": "Undo", "keys": "ctrl+z"},
                {"id": "export", "label": "Export", "keys": "ctrl+m"},
            ]},
            {"match": ["resolve"], "title": "DaVinci Resolve", "buttons": [
                {"id": "play", "label": "Play", "keys": "space"},
                {"id": "split", "label": "Split", "keys": "ctrl+b"},
                {"id": "blade", "label": "Blade", "keys": "b"},
                {"id": "select", "label": "Select", "keys": "a"},
                {"id": "in", "label": "Mark in", "keys": "i"},
                {"id": "out", "label": "Mark out", "keys": "o"},
                {"id": "undo", "label": "Undo", "keys": "ctrl+z"},
                {"id": "redo", "label": "Redo", "keys": "ctrl+shift+z"},
            ]},
            {"match": ["photoshop"], "title": "Photoshop", "buttons": [
                {"id": "brush", "label": "Brush", "keys": "b"},
                {"id": "eraser", "label": "Eraser", "keys": "e"},
                {"id": "back", "label": "Step back", "keys": "ctrl+alt+z"},
                {"id": "zoomin", "label": "Zoom +", "keys": "ctrl+plus"},
                {"id": "zoomout", "label": "Zoom −", "keys": "ctrl+minus"},
                {"id": "fit", "label": "Fit", "keys": "ctrl+0"},
                {"id": "save", "label": "Save", "keys": "ctrl+s"},
            ]},
            {"match": ["figma"], "title": "Figma", "buttons": [
                {"id": "frame", "label": "Frame", "keys": "f"},
                {"id": "text", "label": "Text", "keys": "t"},
                {"id": "rect", "label": "Rectangle", "keys": "r"},
                {"id": "pen", "label": "Pen", "keys": "p"},
                {"id": "fit", "label": "Zoom to fit", "keys": "shift+1"},
                {"id": "dup", "label": "Duplicate", "keys": "ctrl+d"},
                {"id": "undo", "label": "Undo", "keys": "ctrl+z"},
            ]},
            {"match": ["excel"], "title": "Excel", "buttons": [
                {"id": "sum", "label": "AutoSum", "keys": "alt+="},
                {"id": "filter", "label": "Filter", "keys": "ctrl+shift+l"},
                {"id": "filldown", "label": "Fill down", "keys": "ctrl+d"},
                {"id": "format", "label": "Format cells", "keys": "ctrl+1"},
                {"id": "sheet", "label": "New sheet", "keys": "shift+f11"},
                {"id": "save", "label": "Save", "keys": "ctrl+s"},
            ]},
            {"match": ["chrome", "msedge", "firefox", "brave", "opera", "vivaldi"], "title": "Browser",
             "buttons": [
                {"id": "newtab", "label": "New tab", "keys": "ctrl+t"},
                {"id": "close", "label": "Close tab", "keys": "ctrl+w"},
                {"id": "reopen", "label": "Reopen tab", "keys": "ctrl+shift+t"},
                {"id": "next", "label": "Next tab", "keys": "ctrl+tab"},
                {"id": "prev", "label": "Prev tab", "keys": "ctrl+shift+tab"},
                {"id": "back", "label": "Back", "keys": "alt+left"},
                {"id": "reload", "label": "Reload", "keys": "f5"},
                {"id": "full", "label": "Fullscreen", "keys": "f11"},
            ]},
        ],
    },
}


def deep_merge(base: dict, override: dict) -> dict:
    out = copy.deepcopy(base)
    for k, v in override.items():
        if isinstance(v, dict) and isinstance(out.get(k), dict):
            out[k] = deep_merge(out[k], v)
        else:
            out[k] = copy.deepcopy(v)
    return out


def load_config(path: Path) -> Tuple[dict, List[str]]:
    """Returns (config, warnings). A broken config.json never stops the companion."""
    warnings: List[str] = []
    user: Any = {}
    if path.exists():
        try:
            user = json.loads(path.read_text(encoding="utf-8") or "{}")
        except ValueError as e:
            warnings.append(f"{path.name} is not valid JSON ({e}); using defaults")
            user = {}
        if not isinstance(user, dict):
            warnings.append(f"{path.name} must contain a JSON object; using defaults")
            user = {}
    cfg = deep_merge(DEFAULTS, user)

    port = cfg.get("port")
    if not isinstance(port, int) or not 1 <= port <= 65535:
        warnings.append(f"bad port {port!r}; using {DEFAULTS['port']}")
        cfg["port"] = DEFAULTS["port"]
    if not isinstance(cfg.get("launch"), dict):
        warnings.append("'launch' must be an object; using defaults")
        cfg["launch"] = copy.deepcopy(DEFAULTS["launch"])
    interval = cfg["smart"].get("interval_sec")
    if not isinstance(interval, (int, float)) or interval < 30:
        cfg["smart"]["interval_sec"] = 30
    return cfg, warnings


def update_user_config(path: Path, dotted_key: str, value: Any) -> None:
    """Set one key in config.json without writing out every default."""
    data: dict = {}
    if path.exists():
        try:
            data = json.loads(path.read_text(encoding="utf-8") or "{}")
        except ValueError:
            data = {}
        if not isinstance(data, dict):
            data = {}
    node = data
    keys = dotted_key.split(".")
    for k in keys[:-1]:
        if not isinstance(node.get(k), dict):
            node[k] = {}
        node = node[k]
    node[keys[-1]] = value
    path.write_text(json.dumps(data, indent=2), encoding="utf-8")
