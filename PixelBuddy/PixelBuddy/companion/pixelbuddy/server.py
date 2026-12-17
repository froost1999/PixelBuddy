"""Wires everything together: WebSocket server, signal sampler, hook endpoint, mDNS."""
from __future__ import annotations

import asyncio
import os
import platform
import secrets
import socket
import time
from dataclasses import dataclass, field
from pathlib import Path
from typing import Callable, List, Optional

from . import smart
from .commands import CommandRouter
from .downloads import DownloadWatcher, default_folder, list_folder
from .macros import MacroBook
from .pairing import pairing_uri, print_qr
from .session import Hub, Session

_UNSET = object()


@dataclass
class Status:
    ip: str = ""
    port: int = 0
    token: str = ""
    tls: bool = False
    fingerprint: Optional[str] = None
    uri: str = ""
    phones: int = 0
    notes: List[str] = field(default_factory=list)


def load_token(folder: Path) -> str:
    env = os.environ.get("BUDDY_TOKEN")
    if env:
        return env
    f = folder / "buddy_token.txt"
    if f.exists():
        t = f.read_text().strip()
        if t:
            return t
    alphabet = "abcdefghjkmnpqrstuvwxyz23456789"
    t = "".join(secrets.choice(alphabet) for _ in range(8))
    f.write_text(t)
    return t


def local_ip() -> str:
    s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    try:
        s.connect(("10.255.255.255", 1))
        return s.getsockname()[0]
    except OSError:
        return "127.0.0.1"
    finally:
        s.close()


class Sampler:
    """Polls the PC and publishes only what changed. tick_* are sync so tests can call them."""

    def __init__(self, hub: Hub, sources, macros: MacroBook, downloads: Optional[DownloadWatcher], diary=None):
        self.hub, self.src, self.macros, self.downloads, self.diary = hub, sources, macros, downloads, diary
        self.n = 0
        self._last: dict = {}

    def _changed(self, key: str, value, same: Optional[Callable] = None) -> bool:
        old = self._last.get(key, _UNSET)
        if old is not _UNSET and (same(old, value) if same else old == value):
            return False
        self._last[key] = value
        return True

    def tick_fast(self) -> None:
        caps = self.src.caps
        if "cursor" in caps and self.hub.wants("cursor"):
            c = self.src.cursor()
            if c and self._changed("cursor", c, lambda a, b: abs(a[0] - b[0]) < 0.01 and abs(a[1] - b[1]) < 0.01):
                self.hub.publish("input", "cursor", {"x": c[0], "y": c[1]}, topic="cursor")
        if "audio" in caps and self.hub.wants("audio"):
            lvl = self.src.audio_level()
            if lvl is not None and self._changed("audio", lvl, lambda a, b: abs(a - b) < 0.02 and (a == 0) == (b == 0)):
                self.hub.publish("audio", "level", {"level": lvl}, topic="audio")

    def tick_second(self) -> None:
        n = self.n
        self.n += 1
        app = self.src.app()
        idle = self.src.idle()
        self.hub.publish("system", "state", {"app": app, "cpu": round(self.src.cpu(), 1), "idle": idle})

        layout = self.macros.layout_for(app)
        if self._changed("layout", layout.key):
            self.hub.publish("macros", "layout", layout.payload())

        if n % 2 == 0:
            np = self.src.now_playing()
            if self._changed("np", np):
                self.hub.publish("media", "now_playing", {"title": np})

        cpm = self.src.typing_cpm()
        if cpm is not None and self._changed("cpm", cpm, lambda a, b: abs(a - b) < 10 and (a == 0) == (b == 0)):
            self.hub.publish("input", "typing", {"cpm": cpm})

        mic = self.src.mic_muted()
        if mic is not None and self._changed("mic", mic):
            self.hub.publish("audio", "mic", {"muted": mic})

        if n % 30 == 0 and "battery" in self.src.caps:
            b = self.src.battery()
            if b and self._changed("battery", b):
                self.hub.publish("system", "battery", {"percent": b[0], "plugged": b[1]})

        if n % 3 == 0 and self.downloads:
            for ext in self.downloads.poll():
                self.hub.publish("system", "download", {"ext": ext})
                if self.diary:
                    self.diary.download()

        if self.diary:
            np = self._last.get("np")
            keys = getattr(self.src, "keys_total", lambda: None)()
            self.diary.tick(app, idle, keys, np if isinstance(np, str) else None, 1.0)


async def _sampler_loop(s: Sampler) -> None:
    next_second = time.monotonic()
    while True:
        try:
            s.tick_fast()
            if time.monotonic() >= next_second:
                next_second += 1.0
                s.tick_second()
        except Exception as e:  # a flaky sensor must never kill the server
            print("sampler:", e)
        await asyncio.sleep(0.1)


async def _temps_loop(hub: Hub, src) -> None:
    last = None
    while True:
        await asyncio.sleep(5)
        if "temps" not in src.caps or not hub.sessions:
            continue
        t = await asyncio.to_thread(src.temps)
        if t != last:
            last = t
            hub.publish("system", "temps", t, topic=None)


async def _smart_loop(hub: Hub, src, cfg: dict) -> None:
    while True:
        await asyncio.sleep(max(30, cfg["smart"]["interval_sec"]))
        if not (smart.available(cfg["smart"]) and hub.smart_wanted()):
            continue
        ok, _why = smart.allowed(src.app(), src.title(), src.idle(), cfg["smart"])
        if not ok:
            continue
        jpeg = await asyncio.to_thread(smart.capture_jpeg, cfg["smart"]["max_width"])
        if not jpeg:
            continue
        try:
            text = await asyncio.to_thread(smart.ask, jpeg, cfg["smart"]["model"])
        except Exception as e:
            print("smart mode:", e)
            continue
        if text:
            hub.publish("smart", "comment", {"text": text})


async def run_server(cfg: dict, folder: Path, stop: "asyncio.Future", status: Optional[Status] = None,
                     quiet: bool = False) -> None:
    import websockets  # imported here so the rest of the package works without it

    from . import signals
    from .diary import DiaryRecorder
    from .discovery import Advertiser
    from .hook import serve_hook
    from .tls import TLSUnavailable, ensure_cert, server_context

    status = status or Status()
    host = platform.node() or "PC"
    token = load_token(folder)
    sources, actuator = signals.create(cfg)
    macros = MacroBook(cfg["macros"])
    status.notes += macros.warnings

    ctx, info = None, None
    if cfg.get("tls", True):
        try:
            info = ensure_cert(folder, f"PixelBuddy {host}")
            ctx = server_context(info)
        except TLSUnavailable as e:
            status.notes.append(f"TLS off: {e}")

    caps = set(sources.caps)
    diary = DiaryRecorder(folder / "diary") if cfg["features"].get("diary", True) else None
    if diary:
        caps.add("diary")
    if smart.key_present():  # the phone shows the toggle; the PC switch still has to be on
        caps.add("smart")
    hub = Hub(host, sorted(caps), list(cfg["launch"].keys()))
    hub.diary = diary
    router = CommandRouter(cfg, actuator, sources, macros,
                           on_mic=lambda m: hub.publish("audio", "mic", {"muted": m}))
    status.notes += router.warnings

    async def handler(ws, *_):
        peer = (getattr(ws, "remote_address", None) or ("?",))[0]

        def ready():
            status.phones = len(hub.sessions)
            print(f"[+] phone connected: {peer}")

        session = Session(ws, hub, token=token, router=router, on_ready=ready)
        if await session.run():
            print(f"[-] phone disconnected: {peer}")
        status.phones = len(hub.sessions)

    status.ip, status.port, status.token = local_ip(), cfg["port"], token
    status.tls, status.fingerprint = ctx is not None, info.fingerprint if info else None
    status.uri = pairing_uri(status.ip, status.port, token, status.tls, status.fingerprint, host)

    downloads = None
    if cfg["features"].get("downloads"):
        folder_dl = default_folder(cfg.get("downloads_dir"))
        if folder_dl.is_dir():
            downloads = DownloadWatcher(lambda: list_folder(folder_dl))

    async with websockets.serve(handler, "0.0.0.0", cfg["port"], ssl=ctx, max_size=1 << 16):
        hook_srv = None
        try:
            def on_hook(kind: str, payload: dict) -> None:
                hub.publish("hook", kind, payload)
                if diary:
                    diary.hook(kind, payload.get("status", "done"))

            hook_srv = await serve_hook(cfg["hook_port"], on_hook)
        except OSError as e:
            status.notes.append(f"IDE hook off (port {cfg['hook_port']}): {e}")
        adv = Advertiser()
        if cfg.get("discovery", True):
            why = await adv.start(status.ip, cfg["port"], host, status.tls)
            if why:
                status.notes.append(why)

        if not quiet:
            print("=" * 52)
            print(" Pixel Buddy companion is running")
            print(f"  PC address  : {status.ip}   port {status.port}")
            print(f"  Pairing code: {token}")
            print(f"  Security    : {'wss:// (pinned certificate)' if status.tls else 'ws:// (plain, LAN only)'}")
            print(f"  Signals     : {', '.join(sorted(caps))}")
            for note in status.notes:
                print(f"  note: {note}")
            print("  Scan this with the Pixel Buddy app (Pair > Scan QR):")
            if not print_qr(status.uri):
                print(f"  {status.uri}\n  (pip install qrcode to show a QR here)")
            print("=" * 52)

        sampler = Sampler(hub, sources, macros, downloads, diary)
        tasks = [asyncio.ensure_future(_sampler_loop(sampler)),
                 asyncio.ensure_future(_temps_loop(hub, sources)),
                 asyncio.ensure_future(_smart_loop(hub, sources, cfg))]
        try:
            await stop
        finally:
            for t in tasks:
                t.cancel()
            if hook_srv:
                hook_srv.close()
            await adv.stop()
            if diary:
                diary.save(force=True)
