"""Pairing deep link + QR code. The link carries the pairing code, so treat the QR like
buddy_token.txt: it's for your screen only."""
from __future__ import annotations

from pathlib import Path
from typing import Optional
from urllib.parse import urlencode


def pairing_uri(host: str, port: int, token: str, tls: bool, fingerprint: Optional[str], name: str) -> str:
    q = {"host": host, "port": str(port), "token": token, "tls": "1" if tls else "0", "name": name[:40]}
    if tls and fingerprint:
        q["fp"] = fingerprint
    return "pixelbuddy://pair?" + urlencode(q)


def print_qr(uri: str) -> bool:
    try:
        import qrcode
    except ImportError:
        return False
    try:
        qr = qrcode.QRCode(border=1)
        qr.add_data(uri)
        qr.make(fit=True)
        qr.print_ascii(invert=True)
        return True
    except Exception:  # e.g. a console that can't print block characters
        return False


def save_qr_png(uri: str, path: Path) -> bool:
    try:
        import qrcode
        img = qrcode.make(uri)
        img.save(str(path))
        return True
    except Exception:
        return False
