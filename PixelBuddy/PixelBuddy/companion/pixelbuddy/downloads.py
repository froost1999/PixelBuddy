"""Notices when a new file lands in Downloads. Only the extension is ever reported."""
from __future__ import annotations

import os
from pathlib import Path
from typing import Callable, Dict, List, Optional

PARTIAL = (".crdownload", ".part", ".partial", ".download", ".tmp", ".opdownload", ".!ut")


def list_folder(folder: Path) -> Dict[str, int]:
    out: Dict[str, int] = {}
    try:
        with os.scandir(folder) as it:
            for e in it:
                if e.name.startswith(".") or not e.is_file():
                    continue
                try:
                    out[e.name] = e.stat().st_size
                except OSError:
                    pass
    except OSError:
        pass
    return out


def extension(name: str) -> str:
    ext = Path(name).suffix.lower().lstrip(".")
    return ext if ext.isalnum() and len(ext) <= 8 else "file"


class DownloadWatcher:
    """A file counts as finished once it has a final name and the same size on two polls."""

    def __init__(self, lister: Callable[[], Dict[str, int]]):
        self._list = lister
        self._seen = set(lister())
        self._pending: Dict[str, int] = {}

    def poll(self) -> List[str]:
        now = self._list()
        self._seen &= set(now)
        done: List[str] = []
        for name, size in now.items():
            if name in self._seen or name.lower().endswith(PARTIAL):
                continue
            if size > 0 and self._pending.get(name) == size:
                self._seen.add(name)
                self._pending.pop(name, None)
                done.append(extension(name))
            else:
                self._pending[name] = size
        for gone in set(self._pending) - set(now):
            self._pending.pop(gone, None)
        return done


def default_folder(configured: Optional[str]) -> Path:
    return Path(configured).expanduser() if configured else Path.home() / "Downloads"
