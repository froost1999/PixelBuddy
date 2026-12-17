import json

import pytest

from pixelbuddy import protocol
from pixelbuddy.protocol import legacy_state, make_event, make_hello, parse_client_message
from pixelbuddy.tls import fingerprint_pem
from conftest import ROOT


# ---------------------------------------------------------------- shared contract
def test_diary_request_parsing():
    ok = parse_client_message('{"type":"diary","since":"2026-12-01","limit":30}')
    assert ok == {"type": "diary", "since": "2026-12-01", "limit": 30}
    assert parse_client_message('{"type":"diary"}') == {"type": "diary", "since": None, "limit": 60}
    assert parse_client_message('{"type":"diary","limit":99999}')["limit"] == protocol.DIARY_MAX_DAYS
    assert parse_client_message('{"type":"diary","limit":0}')["limit"] == 1
    for bad in ['{"type":"diary","since":"../../etc"}', '{"type":"diary","since":"2026/12/01"}',
                '{"type":"diary","limit":true}', '{"type":"diary","limit":"5"}']:
        assert parse_client_message(bad) is None, bad


def test_every_pc_event_fixture_is_what_the_companion_builds(fixtures):
    for f in fixtures["pc_to_phone"]:
        msg = f["msg"]
        if msg["type"] == "event" and msg["v"] == protocol.VERSION:
            assert make_event(msg["source"], msg["kind"], msg["payload"], ts=msg["ts"]) == msg, f["name"]


def test_hello_fixture_matches_builder(fixtures):
    hello = next(f["msg"] for f in fixtures["pc_to_phone"] if f["name"] == "hello")
    assert make_hello(hello["host"], hello["caps"], hello["launch"]) == hello


def test_legacy_fixture_matches_builder(fixtures):
    legacy = next(f["msg"] for f in fixtures["pc_to_phone"] if f["name"] == "legacy_state")
    assert legacy_state({"app": "code.exe", "cpu": 12.5, "idle": 3}, "Artist - Song") == legacy


def test_every_phone_fixture_parses(fixtures):
    for f in fixtures["phone_to_pc"]:
        parsed = parse_client_message(json.dumps(f["msg"]))
        assert parsed is not None, f["name"]
        assert parsed["type"] == f["msg"]["type"]


def test_v1_auth_fixture_is_treated_as_v1(fixtures):
    v1 = next(f["msg"] for f in fixtures["phone_to_pc"] if f["name"] == "auth_v1")
    assert parse_client_message(json.dumps(v1))["v"] == 1


def test_fixture_cert_fingerprint_matches_kotlin_expectation(fixtures):
    pem = (ROOT / "protocol" / "fixtures" / "test_cert.pem").read_bytes()
    assert fingerprint_pem(pem) == fixtures["cert_fingerprint"]


def test_fixture_kinds_are_all_documented_sticky_or_one_shot(fixtures):
    one_shot = {("input", "cursor"), ("audio", "level"), ("system", "download"), ("hook", "build"),
                ("smart", "comment"), ("diary", "days")}
    for f in fixtures["pc_to_phone"]:
        m = f["msg"]
        if m["type"] == "event" and m["v"] == 2:
            assert (m["source"], m["kind"]) in protocol.STICKY | one_shot, f["name"]


# ---------------------------------------------------------------- parser hardening
@pytest.mark.parametrize("raw", [
    "", "null", "[]", "42", "{", '{"type":"nope"}', '{"type":"auth"}', '{"type":"auth","token":5}',
    '{"type":"cmd","name":"rm -rf"}', '{"type":"cmd","name":"launch","arg":5}',
    '{"type":"cmd","name":"launch","arg":""}', '{"type":"subscribe","topics":"cursor"}',
    "x" * (protocol.MAX_FRAME + 1), b"\xff\xfe",
])
def test_bad_frames_are_dropped(raw):
    assert parse_client_message(raw) is None


def test_long_arg_rejected():
    assert parse_client_message(json.dumps({"type": "cmd", "name": "macro", "arg": "a" * 65})) is None


def test_subscribe_keeps_only_known_topics():
    m = parse_client_message('{"type":"subscribe","topics":["cursor","keylogger","audio","cursor"]}')
    assert m == {"type": "subscribe", "topics": ["audio", "cursor"]}


def test_auth_version_and_caps_normalised():
    m = parse_client_message('{"type":"auth","token":"t","v":true,"caps":["a",1,"b"]}')
    assert m["v"] == 1 and m["caps"] == ["a", "b"]
    assert parse_client_message('{"type":"auth","token":"t","v":3}')["v"] == 3


def test_bytes_frames_are_decoded():
    assert parse_client_message(b'{"type":"cmd","name":"ping"}') == {"type": "cmd", "name": "ping", "arg": None}


def test_event_has_version_and_rounded_ts():
    ev = make_event("system", "state", {}, ts=1.23456)
    assert ev["v"] == 2 and ev["ts"] == 1.235 and ev["type"] == "event"
