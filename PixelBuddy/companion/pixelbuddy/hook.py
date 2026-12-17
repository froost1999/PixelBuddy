"""Tiny localhost-only HTTP endpoint for IDE/build hooks (see buddy_hook.py).

GET  /hook?kind=build&status=pass&label=app
POST /hook  {"kind": "test", "status": "fail"}
Both need the header 'X-PixelBuddy-Hook: 1', so a random web page can't fire it.
"""
from __future__ import annotations

import asyncio
import json
import re
from typing import Callable, Dict, Optional, Tuple
from urllib.parse import parse_qs, urlsplit

HOOK_KINDS = frozenset({"build", "test", "task", "ping"})
STATUSES = frozenset({"pass", "fail", "done"})
LABEL_RE = re.compile(r"^[A-Za-z0-9 _.\-]{1,24}$")
HEADER = "x-pixelbuddy-hook"
MAX_REQUEST = 4096


class HookError(ValueError):
    pass


def parse_hook(fields: Dict[str, str]) -> Tuple[str, dict]:
    kind = fields.get("kind")
    if kind not in HOOK_KINDS:
        raise HookError(f"kind must be one of {sorted(HOOK_KINDS)}")
    status = fields.get("status") or "done"
    if status not in STATUSES:
        raise HookError(f"status must be one of {sorted(STATUSES)}")
    payload = {"status": status}
    label = fields.get("label")
    if label:
        if not LABEL_RE.match(label):
            raise HookError("label: up to 24 of A-Z a-z 0-9 space _ . -")
        payload["label"] = label
    return kind, payload


def parse_http(data: bytes) -> Tuple[str, str, Dict[str, str], Dict[str, str], bytes]:
    head, _, body = data.partition(b"\r\n\r\n")
    lines = head.decode("latin-1").split("\r\n")
    try:
        method, target, _version = lines[0].split(" ", 2)
    except ValueError as e:
        raise HookError("bad request line") from e
    headers: Dict[str, str] = {}
    for line in lines[1:]:
        k, sep, v = line.partition(":")
        if sep:
            headers[k.strip().lower()] = v.strip()
    parts = urlsplit(target)
    query = {k: v[0] for k, v in parse_qs(parts.query).items() if v}
    return method.upper(), parts.path, query, headers, body


def handle_request(data: bytes) -> Tuple[int, str, Optional[Tuple[str, dict]]]:
    """Returns (status code, message, event or None). Pure, so it's easy to test."""
    try:
        method, path, query, headers, body = parse_http(data)
    except HookError as e:
        return 400, str(e), None
    if path != "/hook":
        return 404, "not found", None
    if headers.get(HEADER) != "1":
        return 403, f"missing header {HEADER}: 1", None
    if method == "GET":
        fields = query
    elif method == "POST":
        try:
            obj = json.loads(body.decode("utf-8") or "{}")
        except (ValueError, UnicodeDecodeError):
            return 400, "body must be JSON", None
        if not isinstance(obj, dict):
            return 400, "body must be a JSON object", None
        fields = {k: v for k, v in obj.items() if isinstance(v, str)}
    else:
        return 405, "use GET or POST", None
    try:
        return 200, "ok", parse_hook(fields)
    except HookError as e:
        return 400, str(e), None


async def _read_request(reader: asyncio.StreamReader) -> bytes:
    data = await asyncio.wait_for(reader.readuntil(b"\r\n\r\n"), timeout=3)
    m = re.search(rb"(?im)^content-length:\s*(\d+)", data)
    if m:
        n = int(m.group(1))
        if n > MAX_REQUEST:
            raise HookError("too large")
        data += await asyncio.wait_for(reader.readexactly(n), timeout=3)
    return data


async def serve_hook(port: int, on_event: Callable[[str, dict], None]) -> asyncio.AbstractServer:
    async def conn(reader: asyncio.StreamReader, writer: asyncio.StreamWriter) -> None:
        code, msg = 400, "bad request"
        try:
            data = await _read_request(reader)
            code, msg, event = handle_request(data)
            if event:
                on_event(*event)
        except (asyncio.TimeoutError, asyncio.IncompleteReadError, asyncio.LimitOverrunError, HookError):
            pass
        body = msg.encode()
        writer.write(b"HTTP/1.1 %d %s\r\nContent-Type: text/plain\r\nContent-Length: %d\r\n"
                     b"Connection: close\r\n\r\n%s" % (code, b"OK" if code == 200 else b"ERR", len(body), body))
        try:
            await writer.drain()
        finally:
            writer.close()

    return await asyncio.start_server(conn, "127.0.0.1", port, limit=MAX_REQUEST)
