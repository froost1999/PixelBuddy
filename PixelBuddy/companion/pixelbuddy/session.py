"""Connection handling, independent of the WebSocket library so it can be tested with a
fake socket. `ws` needs: async recv(), async send(str), async close(code, reason), and
async iteration over incoming frames."""
from __future__ import annotations

import asyncio
import json
import secrets
import time
from typing import Callable, Dict, List, Optional, Set, Tuple

from .protocol import STICKY, legacy_state, make_event, make_hello, parse_client_message

CMD_RATE = 20  # per second, per connection


class TokenBucket:
    def __init__(self, rate: float, burst: float, clock: Callable[[], float] = time.monotonic):
        self.rate, self.burst, self.clock = rate, burst, clock
        self.tokens, self.last = burst, clock()

    def take(self) -> bool:
        now = self.clock()
        self.tokens = min(self.burst, self.tokens + (now - self.last) * self.rate)
        self.last = now
        if self.tokens >= 1:
            self.tokens -= 1
            return True
        return False


class Hub:
    """Fans events out to every connected phone and remembers the latest of each."""

    def __init__(self, host: str, caps: List[str], launch: List[str], clock: Callable[[], float] = time.time):
        self.host, self.caps, self.launch, self.clock = host, caps, launch, clock
        self.sessions: Set["Session"] = set()
        self.latest: Dict[Tuple[str, str], dict] = {}
        self.diary = None  # DiaryRecorder, if the diary is on

    def hello(self) -> dict:
        return make_hello(self.host, self.caps, self.launch)

    def publish(self, source: str, kind: str, payload: dict, topic: Optional[str] = None) -> dict:
        ev = make_event(source, kind, payload, ts=self.clock())
        if (source, kind) in STICKY:
            self.latest[(source, kind)] = ev
        for s in list(self.sessions):
            s.offer(ev, topic)
        return ev

    def wants(self, topic: str) -> bool:
        return any(topic in s.topics for s in self.sessions)

    def smart_wanted(self) -> bool:
        return any(s.smart for s in self.sessions)

    def now_playing(self) -> Optional[str]:
        ev = self.latest.get(("media", "now_playing"))
        return ev["payload"].get("title") if ev else None

    def attach(self, s: "Session") -> None:
        self.sessions.add(s)

    def detach(self, s: "Session") -> None:
        self.sessions.discard(s)


class Session:
    QUEUE_MAX = 256

    def __init__(self, ws, hub: Hub, *, token: str, router, auth_timeout: float = 5.0,
                 fail_delay: float = 1.0, clock: Callable[[], float] = time.monotonic,
                 log: Callable[[str], None] = print, on_ready: Optional[Callable[[], None]] = None):
        self.ws, self.hub, self.token, self.router = ws, hub, token, router
        self.auth_timeout, self.fail_delay, self.log, self.on_ready = auth_timeout, fail_delay, log, on_ready
        self.v = 0                      # 0 = not authenticated, 1 = legacy phone, 2+ = events
        self.topics: Set[str] = set()
        self.smart = False
        self.bucket = TokenBucket(CMD_RATE, CMD_RATE, clock)
        self.queue: asyncio.Queue = asyncio.Queue(maxsize=self.QUEUE_MAX)
        self.dropped = 0

    # -- outgoing -------------------------------------------------------------------
    def offer(self, ev: dict, topic: Optional[str]) -> None:
        if self.v == 0:
            return
        if self.v == 1:
            if (ev["source"], ev["kind"]) != ("system", "state"):
                return
            msg = legacy_state(ev["payload"], self.hub.now_playing())
        else:
            if topic and topic not in self.topics:
                return
            msg = ev
        if self.queue.full():  # slow phone: drop the oldest frame rather than buffer forever
            try:
                self.queue.get_nowait()
                self.dropped += 1
            except asyncio.QueueEmpty:
                pass
        self.queue.put_nowait(msg)

    async def _sender(self) -> None:
        while True:
            msg = await self.queue.get()
            await self.ws.send(json.dumps(msg))

    # -- incoming -------------------------------------------------------------------
    async def _auth(self) -> bool:
        msg = None
        try:
            raw = await asyncio.wait_for(self.ws.recv(), timeout=self.auth_timeout)
            msg = parse_client_message(raw)
            ok = (msg is not None and msg["type"] == "auth"
                  and secrets.compare_digest(msg["token"].encode("utf-8"), self.token.encode("utf-8")))
        except Exception:
            ok = False
        if not ok:
            await asyncio.sleep(self.fail_delay)  # slow down guessing
            try:
                await self.ws.close(4001, "bad token")
            except Exception:
                pass
            return False
        self.v = 1 if msg["v"] < 2 else msg["v"]
        return True

    async def _reader(self) -> None:
        async for raw in self.ws:
            msg = parse_client_message(raw)
            if msg is None:
                continue
            if msg["type"] == "cmd":
                if not self.bucket.take():
                    continue
                try:
                    result = self.router.handle(msg["name"], msg["arg"], session=self)
                except Exception as e:  # one bad command must not drop the connection
                    result = f"error: {e}"
                if result != "ok":
                    self.log(f"cmd {msg['name']}: {result}")
            elif msg["type"] == "subscribe":
                self.topics = set(msg["topics"])
            elif msg["type"] == "diary" and self.hub.diary is not None:
                days = self.hub.diary.days(msg["since"], msg["limit"])
                self.offer(make_event("diary", "days", {"days": days}, ts=self.hub.clock()), None)

    async def run(self) -> bool:
        if not await self._auth():
            return False
        await self.ws.send(json.dumps(self.hub.hello()))
        self.hub.attach(self)
        if self.on_ready:
            self.on_ready()
        if self.v >= 2:
            for ev in list(self.hub.latest.values()):
                self.offer(ev, None)
        sender = asyncio.ensure_future(self._sender())
        try:
            await self._reader()
        except Exception:
            pass  # connection closed or broken
        finally:
            sender.cancel()
            self.hub.detach(self)
        return True
