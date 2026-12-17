import asyncio
import base64
import re
import ssl
from pathlib import Path
from urllib.parse import parse_qs, urlsplit

import pytest

import buddy_hook
from pixelbuddy import smart
from pixelbuddy.discovery import instance_name, txt_properties
from pixelbuddy.hook import handle_request, serve_hook
from pixelbuddy.pairing import pairing_uri
from pixelbuddy.tls import ensure_cert, server_context
from pixelbuddy.tray import startup_command


# ---------------------------------------------------------------- smart mode privacy
@pytest.mark.parametrize("app,title,idle,ok", [
    ("excel.exe", "Budget.xlsx - Excel", 0, True),
    ("1Password.exe", "1Password", 0, False),
    ("chrome.exe", "HDFC NetBanking - Google Chrome", 0, False),
    ("chrome.exe", "Sign in – Google Accounts", 0, False),
    ("msedge.exe", "New InPrivate tab", 0, False),
    ("code.exe", "main.py", 500, False),
    ("", "", 0, False),
])
def test_smart_exclusions(cfg, app, title, idle, ok):
    assert smart.allowed(app, title, idle, cfg["smart"])[0] is ok


def test_smart_comment_is_scrubbed():
    assert smart.sanitize('  "ooh, spreadsheet\ntime"  ') == "ooh, spreadsheet time"
    assert smart.sanitize("call 9876543210 or mail a@b.com at https://x.io now") == "call or mail at now"
    assert smart.sanitize("") is None and smart.sanitize("123456") is None
    assert len(smart.sanitize("a" * 300)) == smart.MAX_LEN


def test_smart_request_shape():
    req = smart.build_request(b"\xff\xd8jpeg", "claude-haiku-5-5")
    img, txt = req["messages"][0]["content"]
    assert req["model"] == "claude-haiku-5-5" and req["max_tokens"] <= 60
    assert img["source"]["media_type"] == "image/jpeg"
    assert base64.b64decode(img["source"]["data"]) == b"\xff\xd8jpeg"
    assert "Never quote" in txt["text"]
    assert smart.parse_response({"content": [{"type": "text", "text": "hi"}]}) == "hi"
    assert smart.parse_response({}) is None


def test_smart_needs_switch_and_key(cfg, monkeypatch):
    monkeypatch.delenv("ANTHROPIC_API_KEY", raising=False)
    assert not smart.available({"enabled": True})
    monkeypatch.setenv("ANTHROPIC_API_KEY", "k")
    assert smart.available({"enabled": True}) and not smart.available({"enabled": False})
    monkeypatch.delenv("ANTHROPIC_API_KEY")
    assert smart.ask(b"x", "m") is None  # no key: returns before any network call


# ---------------------------------------------------------------- TLS
def test_cert_is_created_once_and_loads(tmp_path):
    a = ensure_cert(tmp_path)
    b = ensure_cert(tmp_path)
    assert re.fullmatch(r"[0-9a-f]{64}", a.fingerprint) and a.fingerprint == b.fingerprint
    ctx = server_context(a)
    assert ctx.minimum_version == ssl.TLSVersion.TLSv1_2


# ---------------------------------------------------------------- hook endpoint
def req(line, headers=("X-PixelBuddy-Hook: 1",), body=b""):
    head = "\r\n".join([line, *headers, f"Content-Length: {len(body)}"]).encode()
    return head + b"\r\n\r\n" + body


def test_hook_get_and_post():
    assert handle_request(req("GET /hook?kind=build&status=fail&label=app HTTP/1.1")) == \
        (200, "ok", ("build", {"status": "fail", "label": "app"}))
    assert handle_request(req("POST /hook HTTP/1.1", body=b'{"kind":"test","status":"pass"}'))[2] == \
        ("test", {"status": "pass"})


@pytest.mark.parametrize("data,code", [
    (req("GET /hook?kind=build HTTP/1.1", headers=()), 403),
    (req("GET /hook?kind=rm HTTP/1.1"), 400),
    (req("GET /hook?kind=build&status=meh HTTP/1.1"), 400),
    (req("GET /hook?kind=build&label=%3Cscript%3E HTTP/1.1"), 400),
    (req("GET /other HTTP/1.1"), 404),
    (req("DELETE /hook HTTP/1.1"), 405),
    (req("POST /hook HTTP/1.1", body=b"[1]"), 400),
    (b"garbage\r\n\r\n", 400),
])
def test_hook_rejects(data, code):
    assert handle_request(data)[0] == code


def test_hook_server_and_cli_end_to_end():
    async def go():
        got = []
        srv = await serve_hook(0, lambda k, p: got.append((k, p)))
        port = srv.sockets[0].getsockname()[1]
        ok = await asyncio.to_thread(buddy_hook.send, "build", "pass", "app", port)
        r, w = await asyncio.open_connection("127.0.0.1", port)
        w.write(req("GET /hook?kind=ping HTTP/1.1", headers=()))
        await w.drain()
        resp = await r.read()
        srv.close()
        await srv.wait_closed()
        return ok, got, resp

    ok, got, resp = asyncio.run(go())
    assert ok and got == [("build", {"status": "pass", "label": "app"})]
    assert resp.startswith(b"HTTP/1.1 403")


def test_hook_cli_never_fails_the_build_when_companion_is_down():
    assert buddy_hook.send("build", "pass", port=1) is False
    assert buddy_hook.main(["build", "pass", "--port", "1"]) == 0


def test_hook_cli_run_reports_exit_code(monkeypatch):
    sent = []
    monkeypatch.setattr(buddy_hook, "send", lambda *a: sent.append(a) or True)
    monkeypatch.setattr(buddy_hook.subprocess, "call", lambda cmd: 3)
    assert buddy_hook.main(["run", "--label", "app", "--", "make"]) == 3
    assert sent == [("build", "fail", "app", 8766)]


# ---------------------------------------------------------------- pairing, discovery, tray
def test_pairing_uri_round_trip():
    uri = pairing_uri("192.168.1.5", 8765, "abcd2345", True, "ab" * 32, "KRUT-PC")
    parts = urlsplit(uri)
    q = {k: v[0] for k, v in parse_qs(parts.query).items()}
    assert parts.scheme == "pixelbuddy" and parts.netloc == "pair"
    assert q == {"host": "192.168.1.5", "port": "8765", "token": "abcd2345", "tls": "1",
                 "name": "KRUT-PC", "fp": "ab" * 32}
    assert "fp=" not in pairing_uri("h", 1, "t", False, "ab" * 32, "n")


def test_discovery_names():
    assert instance_name("KRUT's PC (home)!") == "KRUTs PC home"
    assert instance_name("$$$") == "PC"
    assert txt_properties("x", True) == {"v": "2", "tls": "1", "name": "x"}


def test_startup_prefers_pythonw(tmp_path):
    exe = tmp_path / "python.exe"
    exe.write_text("")
    script = Path("C:/buddy/companion.py")
    assert startup_command(str(exe), script) == f'"{exe}" "{script}" --tray'
    (tmp_path / "pythonw.exe").write_text("")
    assert startup_command(str(exe), script).startswith(f'"{tmp_path / "pythonw.exe"}"')
