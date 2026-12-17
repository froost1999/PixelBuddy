"""Boots run_server end to end with a stand-in 'websockets' module, then drives one
connection through the real handler. Catches wiring mistakes the unit tests can't."""
import asyncio
import json
import sys
import types

from pixelbuddy.config import DEFAULTS, deep_merge
from pixelbuddy.server import Status, run_server
from test_session import END, FakeWS


def test_run_server_boots_and_serves_one_phone(tmp_path, monkeypatch):
    captured = {}

    class _Serve:
        def __init__(self, handler, host, port, **kw):
            captured.update(handler=handler, host=host, port=port, kw=kw)

        async def __aenter__(self):
            return self

        async def __aexit__(self, *exc):
            return False

    monkeypatch.setitem(sys.modules, "websockets", types.SimpleNamespace(serve=_Serve))
    monkeypatch.delenv("BUDDY_TOKEN", raising=False)
    cfg = deep_merge(DEFAULTS, {"hook_port": 0, "discovery": False, "downloads_dir": str(tmp_path)})

    async def go():
        stop = asyncio.get_running_loop().create_future()
        status = Status()
        server = asyncio.ensure_future(run_server(cfg, tmp_path, stop, status, quiet=True))
        await asyncio.sleep(0.2)

        token = (tmp_path / "buddy_token.txt").read_text().strip()
        ws = FakeWS()
        ws.remote_address = ("10.0.0.2", 5555)
        ws.feed({"type": "auth", "token": token, "v": 2, "caps": []})
        conn = asyncio.ensure_future(captured["handler"](ws))
        await asyncio.sleep(1.3)  # let the sampler publish at least one state event
        phones = status.phones
        ws.feed(END)
        await asyncio.wait_for(conn, 2)
        stop.set_result(None)
        await asyncio.wait_for(server, 2)
        return status, ws, phones

    status, ws, phones = asyncio.run(go())
    assert captured["host"] == "0.0.0.0" and captured["port"] == 8765
    assert captured["kw"]["ssl"] is not None and status.tls and len(status.fingerprint) == 64
    assert status.uri.startswith("pixelbuddy://pair?") and f"fp={status.fingerprint}" in status.uri
    assert phones == 1 and status.phones == 0
    kinds = [(m["type"], m.get("kind")) for m in ws.sent]
    assert kinds[0] == ("hello", None)
    assert ("event", "state") in kinds and ("event", "layout") in kinds
    assert json.dumps(ws.sent).count('"secret') == 0
    assert (tmp_path / "buddy_cert.pem").exists() and (tmp_path / "buddy_key.pem").exists()
    assert "diary" in ws.sent[0]["caps"]
    assert list((tmp_path / "diary").glob("*.json")), "diary saved on shutdown"
