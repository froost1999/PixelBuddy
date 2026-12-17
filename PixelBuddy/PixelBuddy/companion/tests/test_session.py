import asyncio
import json

from pixelbuddy.commands import CommandRouter
from pixelbuddy.macros import MacroBook
from pixelbuddy.session import Hub, Session, TokenBucket
from conftest import FakeActuator, FakeForeground

END = object()
TOKEN = "abcd2345"


class FakeWS:
    def __init__(self):
        self.incoming: asyncio.Queue = asyncio.Queue()
        self.sent = []
        self.closed = None

    def feed(self, *frames):
        for f in frames:
            self.incoming.put_nowait(f if isinstance(f, str) or f is END else json.dumps(f))

    async def recv(self):
        item = await self.incoming.get()
        if item is END:
            raise ConnectionError("closed")
        return item

    async def send(self, text):
        self.sent.append(json.loads(text))

    async def close(self, code=1000, reason=""):
        self.closed = (code, reason)

    def __aiter__(self):
        return self

    async def __anext__(self):
        item = await self.incoming.get()
        if item is END:
            raise StopAsyncIteration
        return item


def make(cfg, app="code.exe", act=None):
    hub = Hub("KRUT-PC", ["state", "macros"], ["spotify"], clock=lambda: 100.0)
    act = act or FakeActuator()
    router = CommandRouter(cfg, act, FakeForeground(app), MacroBook(cfg["macros"]))
    return hub, act, router


async def start(hub, router, ws, **kw):
    s = Session(ws, hub, token=TOKEN, router=router, fail_delay=0, log=lambda _m: None, **kw)
    task = asyncio.ensure_future(s.run())
    await asyncio.sleep(0.01)
    return s, task


async def finish(ws, task):
    await asyncio.sleep(0.01)
    ws.feed(END)
    return await asyncio.wait_for(task, 1)


def run(coro):
    return asyncio.run(coro)


def test_wrong_token_closes_with_4001(cfg):
    async def go():
        hub, _, router = make(cfg)
        ws = FakeWS()
        ws.feed({"type": "auth", "token": "nope"})
        s, task = await start(hub, router, ws)
        assert await asyncio.wait_for(task, 1) is False
        assert ws.closed == (4001, "bad token") and ws.sent == [] and not hub.sessions
    run(go())


def test_garbage_or_non_ascii_token_is_rejected_not_crashing(cfg):
    async def go():
        for frame in ["not json", {"type": "cmd", "name": "lock"}, {"type": "auth", "token": "ключ"}]:
            hub, act, router = make(cfg)
            ws = FakeWS()
            ws.feed(frame)
            _, task = await start(hub, router, ws)
            assert await asyncio.wait_for(task, 1) is False
            assert ws.closed[0] == 4001 and act.calls == []
    run(go())


def test_auth_timeout(cfg):
    async def go():
        hub, _, router = make(cfg)
        ws = FakeWS()
        s = Session(ws, hub, token=TOKEN, router=router, auth_timeout=0.05, fail_delay=0, log=lambda _m: None)
        assert await asyncio.wait_for(s.run(), 1) is False
        assert ws.closed[0] == 4001
    run(go())


def test_v2_gets_hello_then_replay_then_live_events(cfg):
    async def go():
        hub, _, router = make(cfg)
        hub.publish("media", "now_playing", {"title": "A - B"})
        hub.publish("hook", "build", {"status": "pass"})  # one-shot: not replayed
        ws = FakeWS()
        ws.feed({"type": "auth", "token": TOKEN, "v": 2})
        s, task = await start(hub, router, ws)
        hub.publish("system", "state", {"app": "code.exe", "cpu": 1.0, "idle": 0})
        await finish(ws, task)
        types = [(m["type"], m.get("kind")) for m in ws.sent]
        assert types == [("hello", None), ("event", "now_playing"), ("event", "state")]
        assert ws.sent[0]["v"] == 2 and ws.sent[0]["launch"] == ["spotify"]
        assert not hub.sessions
    run(go())


def test_v1_phone_only_gets_legacy_state(cfg):
    async def go():
        hub, _, router = make(cfg)
        ws = FakeWS()
        ws.feed({"type": "auth", "token": TOKEN})
        s, task = await start(hub, router, ws)
        hub.publish("media", "now_playing", {"title": "A - B"})
        hub.publish("system", "state", {"app": "code.exe", "cpu": 3.0, "idle": 1})
        hub.publish("system", "download", {"ext": "zip"})
        await finish(ws, task)
        assert ws.sent[0]["type"] == "hello"
        assert ws.sent[1:] == [{"type": "state", "app": "code.exe", "cpu": 3.0, "idle": 1, "now_playing": "A - B"}]
    run(go())


def test_topic_streams_need_subscription(cfg):
    async def go():
        hub, _, router = make(cfg)
        ws = FakeWS()
        ws.feed({"type": "auth", "token": TOKEN, "v": 2})
        s, task = await start(hub, router, ws)
        hub.publish("input", "cursor", {"x": 0, "y": 0}, topic="cursor")
        assert not hub.wants("cursor")
        ws.feed({"type": "subscribe", "topics": ["cursor"]})
        await asyncio.sleep(0.01)
        assert hub.wants("cursor")
        hub.publish("input", "cursor", {"x": 0.5, "y": 0}, topic="cursor")
        await finish(ws, task)
        cursors = [m["payload"]["x"] for m in ws.sent if m.get("kind") == "cursor"]
        assert cursors == [0.5]
    run(go())


def test_commands_are_rate_limited_and_bad_frames_ignored(cfg):
    async def go():
        hub, act, router = make(cfg)
        ws = FakeWS()
        ws.feed({"type": "auth", "token": TOKEN, "v": 2})
        s, task = await start(hub, router, ws)
        ws.feed("{bad json", {"type": "cmd", "name": "shutdown"})
        ws.feed(*[{"type": "cmd", "name": "next"} for _ in range(50)])
        await finish(ws, task)
        assert len(act.calls) == 20
    run(go())


def test_router_exception_does_not_drop_connection(cfg):
    class Boom(FakeActuator):
        def media(self, name, times=1):
            raise RuntimeError("driver hiccup")

    async def go():
        hub, act, router = make(cfg, act=Boom())
        ws = FakeWS()
        ws.feed({"type": "auth", "token": TOKEN, "v": 2})
        s, task = await start(hub, router, ws)
        ws.feed({"type": "cmd", "name": "next"}, {"type": "cmd", "name": "lock"})
        await finish(ws, task)
        assert act.calls == [("lock",)]
    run(go())


def test_smart_request_is_per_session(cfg):
    async def go():
        hub, _, router = make(cfg)
        ws = FakeWS()
        ws.feed({"type": "auth", "token": TOKEN, "v": 2})
        s, task = await start(hub, router, ws)
        assert not hub.smart_wanted()
        ws.feed({"type": "cmd", "name": "smart", "arg": "on"})
        await asyncio.sleep(0.01)
        assert hub.smart_wanted()
        await finish(ws, task)
        assert not hub.smart_wanted()
    run(go())


def test_slow_phone_queue_drops_oldest(cfg):
    async def go():
        hub, _, router = make(cfg)
        s = Session(FakeWS(), hub, token=TOKEN, router=router)
        s.v = 2
        for i in range(Session.QUEUE_MAX + 10):
            s.offer({"source": "system", "kind": "state", "payload": {"i": i}}, None)
        assert s.queue.qsize() == Session.QUEUE_MAX and s.dropped == 10
        assert s.queue.get_nowait()["payload"]["i"] == 10
    run(go())


def test_token_bucket_refills():
    t = [0.0]
    b = TokenBucket(rate=2, burst=2, clock=lambda: t[0])
    assert b.take() and b.take() and not b.take()
    t[0] = 0.5
    assert b.take() and not b.take()
