import json

import pytest

from pixelbuddy.config import DEFAULTS, deep_merge, load_config, update_user_config
from pixelbuddy.keys import KeyComboError, Stroke, parse_combo
from pixelbuddy.macros import MacroBook, meeting_profile


# ---------------------------------------------------------------- keys
def test_simple_and_modifier_combos():
    assert parse_combo("ctrl+shift+p") == [Stroke((0x11, 0x10), 0x50)]
    assert parse_combo("F5") == [Stroke((), 0x74)]
    assert parse_combo("ctrl+`") == [Stroke((0x11,), 0xC0)]
    assert parse_combo("alt+=") == [Stroke((0x12,), 0xBB)]
    assert parse_combo("ctrl+plus") == [Stroke((0x11,), 0xBB)]


def test_chords():
    assert parse_combo("ctrl+k s") == [Stroke((0x11,), 0x4B), Stroke((), 0x53)]


@pytest.mark.parametrize("bad", ["", "   ", "ctrl", "ctrl+ctrl+a", "a+b", "ctrl++", "f25", "hyper+a",
                                 "a b c d e", None])
def test_bad_combos(bad):
    with pytest.raises(KeyComboError):
        parse_combo(bad)


def test_every_default_macro_and_slide_key_parses():
    book = MacroBook(DEFAULTS["macros"])
    assert book.warnings == []
    for combo in DEFAULTS["slides"].values():
        parse_combo(combo)
    for prof in DEFAULTS["meeting"]:
        parse_combo(prof["mute"])
        parse_combo(prof["camera"])


# ---------------------------------------------------------------- macros
def test_layout_matches_by_process_name():
    book = MacroBook(DEFAULTS["macros"])
    assert book.layout_for("Code.exe").title == "VS Code"
    assert book.layout_for("studio64.exe").title == "JetBrains"
    assert book.layout_for("Adobe Premiere Pro.exe").title == "Premiere Pro"
    assert book.layout_for("explorer.exe").key == "default"
    assert book.layout_for("").key == "default"


def test_extra_apps_win_over_builtins():
    cfg = deep_merge(DEFAULTS["macros"], {"extra_apps": [
        {"match": ["code"], "title": "Mine", "buttons": [{"id": "x", "label": "X", "keys": "f1"}]}]})
    assert MacroBook(cfg).layout_for("code.exe").title == "Mine"


def test_bad_macros_are_skipped_with_warnings():
    book = MacroBook({"default": {"buttons": [
        {"id": "ok", "label": "OK", "keys": "ctrl+c"},
        {"id": "ok", "label": "dup", "keys": "ctrl+v"},
        {"id": "Bad Id", "keys": "ctrl+v"},
        {"id": "nokey", "keys": "ctrl+nope"},
        "not a dict",
    ]}, "apps": [{"title": "no match"}]})
    assert [m.id for m in book.default.macros] == ["ok"]
    assert len(book.warnings) == 4


def test_layout_payload_never_contains_combos():
    payload = MacroBook(DEFAULTS["macros"]).layout_for("code.exe").payload()
    assert "keys" not in json.dumps(payload)
    assert {"id", "label"} == set(payload["buttons"][0])


def test_meeting_profile_title_rule():
    meetings = DEFAULTS["meeting"]
    assert meeting_profile(meetings, "ms-teams.exe", "")["name"] == "Teams"
    assert meeting_profile(meetings, "chrome.exe", "Docs - Google Chrome") is None
    assert meeting_profile(meetings, "chrome.exe", "Meet - abc-defg-hij")["name"] == "Meet"


# ---------------------------------------------------------------- config
def test_deep_merge_keeps_unrelated_defaults():
    merged = deep_merge(DEFAULTS, {"smart": {"enabled": True}})
    assert merged["smart"]["enabled"] is True
    assert merged["smart"]["exclude_apps"] == DEFAULTS["smart"]["exclude_apps"]
    assert DEFAULTS["smart"]["enabled"] is False  # defaults not mutated


def test_broken_config_falls_back(tmp_path):
    p = tmp_path / "config.json"
    p.write_text("{oops")
    cfg, warnings = load_config(p)
    assert cfg["port"] == 8765 and warnings


def test_bad_values_are_corrected(tmp_path):
    p = tmp_path / "config.json"
    p.write_text(json.dumps({"port": 99999, "launch": [], "smart": {"interval_sec": 5}}))
    cfg, warnings = load_config(p)
    assert cfg["port"] == 8765 and isinstance(cfg["launch"], dict) and cfg["smart"]["interval_sec"] == 30
    assert len(warnings) == 2


def test_update_user_config_writes_only_the_key(tmp_path):
    p = tmp_path / "config.json"
    p.write_text(json.dumps({"launch": {"x": "y"}}))
    update_user_config(p, "smart.enabled", True)
    assert json.loads(p.read_text()) == {"launch": {"x": "y"}, "smart": {"enabled": True}}
