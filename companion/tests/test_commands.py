from pixelbuddy.commands import CommandRouter
from pixelbuddy.keys import parse_combo
from pixelbuddy.macros import MacroBook
from conftest import FakeActuator, FakeForeground


def router(cfg, act, app="", title="", on_mic=None):
    return CommandRouter(cfg, act, FakeForeground(app, title), MacroBook(cfg["macros"]), on_mic=on_mic)


def test_media_and_volume_steps(cfg, actuator):
    r = router(cfg, actuator)
    assert r.handle("playpause", None) == "ok"
    assert r.handle("vol_up", None) == "ok"
    assert actuator.calls == [("media", "playpause", 1), ("media", "vol_up", 5)]


def test_launch_only_from_allowlist(cfg, actuator):
    r = router(cfg, actuator)
    assert r.handle("launch", "spotify") == "ok"
    assert r.handle("launch", "C:\\Windows\\System32\\cmd.exe") == "denied"
    assert r.handle("launch", None) == "denied"
    assert actuator.calls == [("launch", "spotify:")]


def test_macro_must_belong_to_foreground_layout(cfg, actuator):
    r = router(cfg, actuator, app="code.exe")
    assert r.handle("macro", "palette") == "ok"
    assert actuator.calls[-1] == ("send", tuple(parse_combo("ctrl+shift+p")))
    assert r.handle("macro", "export") == "denied"  # a Premiere id while VS Code is in front
    assert r.handle("macro", None) == "denied"


def test_slides(cfg, actuator):
    r = router(cfg, actuator)
    assert r.handle("slide_next", None) == "ok"
    assert actuator.calls[-1] == ("send", tuple(parse_combo("pagedown")))


def test_meeting_hotkeys_follow_foreground_app(cfg, actuator):
    assert router(cfg, actuator, app="zoom.exe").handle("meeting_camera", None) == "ok"
    assert actuator.calls[-1] == ("send", tuple(parse_combo("alt+v")))


def test_meeting_mute_without_meeting_app_toggles_system_mic(cfg):
    seen = []
    act = FakeActuator(mic=False)
    r = router(cfg, act, app="explorer.exe", on_mic=seen.append)
    assert r.handle("meeting_mute", None) == "ok"
    assert seen == [True]
    assert r.handle("meeting_camera", None) == "unsupported"


def test_mic_unsupported(cfg):
    assert router(cfg, FakeActuator(mic_supported=False)).handle("mic_mute", None) == "unsupported"


def test_smart_toggle_sets_session_flag(cfg, actuator):
    class S:
        smart = False
    s = S()
    r = router(cfg, actuator)
    assert r.handle("smart", "on", session=s) == "ok" and s.smart
    assert r.handle("smart", "maybe", session=s) == "denied"
    assert r.handle("smart", "off", session=s) == "ok" and not s.smart


def test_unknown_command_denied(cfg, actuator):
    assert router(cfg, actuator).handle("format_c", None) == "denied"
    assert actuator.calls == []
