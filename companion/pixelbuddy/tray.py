"""System-tray app: runs the server in the background, starts with Windows if you want.
Needs 'pystray' and 'Pillow'."""
from __future__ import annotations

import asyncio
import os
import subprocess
import sys
import threading
from pathlib import Path

from .config import update_user_config
from .pairing import save_qr_png
from .server import Status, run_server

IS_WIN = sys.platform == "win32"
RUN_KEY = r"Software\Microsoft\Windows\CurrentVersion\Run"
RUN_NAME = "PixelBuddy"


def startup_command(python_exe: str, script: Path) -> str:
    exe = Path(python_exe)
    windowless = exe.with_name("pythonw.exe")
    use = windowless if windowless.exists() else exe
    return f'"{use}" "{script}" --tray'


def startup_enabled() -> bool:
    if not IS_WIN:
        return False
    import winreg
    try:
        with winreg.OpenKey(winreg.HKEY_CURRENT_USER, RUN_KEY) as k:
            winreg.QueryValueEx(k, RUN_NAME)
            return True
    except OSError:
        return False


def set_startup(enabled: bool, script: Path) -> None:
    import winreg
    with winreg.OpenKey(winreg.HKEY_CURRENT_USER, RUN_KEY, 0, winreg.KEY_SET_VALUE) as k:
        if enabled:
            winreg.SetValueEx(k, RUN_NAME, 0, winreg.REG_SZ, startup_command(sys.executable, script))
        else:
            try:
                winreg.DeleteValue(k, RUN_NAME)
            except OSError:
                pass


def _icon_image():
    from PIL import Image, ImageDraw
    img = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    pink, ink = (255, 200, 221, 255), (59, 47, 64, 255)
    d.polygon([(10, 22), (18, 4), (28, 18)], fill=pink)
    d.polygon([(54, 22), (46, 4), (36, 18)], fill=pink)
    d.rounded_rectangle([6, 14, 58, 58], radius=22, fill=pink)
    d.ellipse([19, 30, 25, 37], fill=ink)
    d.ellipse([39, 30, 45, 37], fill=ink)
    d.arc([27, 36, 37, 44], 20, 160, fill=ink, width=2)
    return img


def _open(path: Path) -> None:
    if IS_WIN:
        os.startfile(str(path))  # noqa: S606
    elif sys.platform == "darwin":
        subprocess.Popen(["open", str(path)])
    else:
        subprocess.Popen(["xdg-open", str(path)])


def run_tray(cfg: dict, folder: Path, config_path: Path, script: Path) -> None:
    try:
        import pystray
    except ImportError:
        print("Tray mode needs: pip install pystray Pillow")
        sys.exit(1)

    status = Status()
    loop = asyncio.new_event_loop()
    stop = loop.create_future()

    def serve() -> None:
        asyncio.set_event_loop(loop)
        try:
            loop.run_until_complete(run_server(cfg, folder, stop, status, quiet=True))
        except Exception as e:  # surface it in the tray instead of dying silently
            status.notes.append(f"server stopped: {e}")

    threading.Thread(target=serve, daemon=True, name="buddy-server").start()

    def show_qr(icon, _item):
        path = folder / "pairing_qr.png"
        if status.uri and save_qr_png(status.uri, path):
            _open(path)
        else:
            icon.notify(f"Address {status.ip}, code {status.token} (pip install qrcode for a QR)", "Pixel Buddy")

    def toggle_smart(_icon, _item):
        cfg["smart"]["enabled"] = not cfg["smart"]["enabled"]
        update_user_config(config_path, "smart.enabled", cfg["smart"]["enabled"])

    def toggle_startup(_icon, _item):
        set_startup(not startup_enabled(), script)

    def quit_app(icon, _item):
        loop.call_soon_threadsafe(lambda: stop.done() or stop.set_result(None))
        icon.stop()

    menu = pystray.Menu(
        pystray.MenuItem(lambda _i: f"Phones connected: {status.phones}", None, enabled=False),
        pystray.MenuItem("Show pairing QR", show_qr, default=True),
        pystray.MenuItem("Smart mode (screen comments)", toggle_smart,
                         checked=lambda _i: bool(cfg["smart"]["enabled"])),
        pystray.MenuItem("Start with Windows", toggle_startup, checked=lambda _i: startup_enabled(),
                         visible=IS_WIN),
        pystray.MenuItem("Open companion folder", lambda _i, _it: _open(folder)),
        pystray.Menu.SEPARATOR,
        pystray.MenuItem("Quit", quit_app),
    )
    pystray.Icon("PixelBuddy", _icon_image(), "Pixel Buddy", menu).run()
