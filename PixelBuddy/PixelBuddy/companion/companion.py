#!/usr/bin/env python3
"""
Pixel Buddy - PC companion (v2).

    python companion.py            run in this console (prints address, code and a QR)
    python companion.py --tray     run as a tray icon (use pythonw to hide the console)

Settings: copy config.example.json to config.json and change only what you need.
Protocol: ../protocol/PROTOCOL.md
"""
import argparse
import asyncio
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))

from pixelbuddy.config import load_config  # noqa: E402


def main(argv=None) -> int:
    p = argparse.ArgumentParser(description="Pixel Buddy PC companion")
    p.add_argument("--tray", action="store_true", help="run as a system-tray icon")
    p.add_argument("--no-tls", action="store_true", help="plain ws:// (for phones on the old v1 build)")
    p.add_argument("--port", type=int, help="override the WebSocket port")
    p.add_argument("--smart", action="store_true", help="allow smart mode for this run")
    args = p.parse_args(argv)

    config_path = HERE / "config.json"
    cfg, warnings = load_config(config_path)
    for w in warnings:
        print("config:", w)
    if args.no_tls:
        cfg["tls"] = False
    if args.port:
        cfg["port"] = args.port
    if args.smart:
        cfg["smart"]["enabled"] = True

    if args.tray:
        from pixelbuddy.tray import run_tray
        run_tray(cfg, HERE, config_path, Path(__file__).resolve())
        return 0

    from pixelbuddy.server import run_server

    async def go():
        await run_server(cfg, HERE, asyncio.get_running_loop().create_future())

    try:
        asyncio.run(go())
    except KeyboardInterrupt:
        pass
    return 0


if __name__ == "__main__":
    sys.exit(main())
