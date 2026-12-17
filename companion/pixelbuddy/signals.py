"""What the PC is doing. Cross-platform parts and pure helpers live here; the Windows
specifics are in winapi.py."""
from __future__ import annotations

import json
import shutil
import subprocess
import sys
import threading
import time
import urllib.request
import webbrowser
from collections import deque
from typing import Deque, Dict, List, Optional, Set, Tuple

from .commands import Actuator, Foreground

try:
    import psutil
except ImportError:  # tests and minimal installs
    psutil = None

IS_WIN = sys.platform == "win32"


# ------------------------------------------------------------------ pure helpers
class KeyRate:
    """Keystrokes per minute over a sliding window. Stores timestamps only, never keys."""

    def __init__(self, window: float = 10.0):
        self.window = window
        self._hits: Deque[float] = deque()
        self._lock = threading.Lock()
        self.total = 0

    def hit(self, now: Optional[float] = None) -> None:
        with self._lock:
            self.total += 1
            self._hits.append(time.monotonic() if now is None else now)
            if len(self._hits) > 4000:
                self._hits.popleft()

    def cpm(self, now: Optional[float] = None) -> int:
        now = time.monotonic() if now is None else now
        with self._lock:
            while self._hits and self._hits[0] < now - self.window:
                self._hits.popleft()
            return int(round(len(self._hits) * 60.0 / self.window))


def normalize_cursor(x: int, y: int, left: int, top: int, width: int, height: int) -> Tuple[float, float]:
    if width <= 0 or height <= 0:
        return 0.0, 0.0
    nx = (x - left) / width * 2 - 1
    ny = (y - top) / height * 2 - 1
    return round(max(-1.0, min(1.0, nx)), 3), round(max(-1.0, min(1.0, ny)), 3)


def parse_nvidia_smi(text: str) -> Tuple[Optional[float], Optional[float]]:
    for line in (text or "").splitlines():
        parts = [p.strip() for p in line.split(",")]
        if len(parts) >= 2:
            try:
                return float(parts[0]), float(parts[1])
            except ValueError:
                return None, None
    return None, None


def parse_lhm(node: dict) -> Optional[float]:
    """CPU package temperature from LibreHardwareMonitor's data.json tree."""
    best: Optional[float] = None
    wanted = ("cpu package", "core (tctl/tdie)", "tctl", "core max", "cpu core")

    def walk(n: dict, in_temps: bool) -> None:
        nonlocal best
        text = str(n.get("Text", "")).lower()
        here = in_temps or text == "temperatures"
        if here and any(text.startswith(w) for w in wanted):
            raw = str(n.get("Value", "")).split()[0].replace(",", ".") if n.get("Value") else ""
            try:
                v = float(raw)
                best = v if best is None else max(best, v)
            except ValueError:
                pass
        for c in n.get("Children", []) or []:
            if isinstance(c, dict):
                walk(c, here)

    if isinstance(node, dict):
        walk(node, False)
    return best


# ------------------------------------------------------------------ generic sources
class Sources(Foreground):
    """Base/cross-platform signals. Subclasses add what their OS can do."""

    def __init__(self, cfg: dict):
        self.cfg = cfg
        self.caps: Set[str] = {"state", "download", "hook", "macros"}
        self._nvsmi = shutil.which("nvidia-smi") if cfg["features"].get("temps") else None
        if psutil is not None:
            psutil.cpu_percent(interval=None)  # prime the counter
            if cfg["features"].get("battery") and self.battery() is not None:
                self.caps.add("battery")
        if cfg["features"].get("temps") and (self._nvsmi or cfg.get("lhm_url") or self._linux_temp() is not None):
            self.caps.add("temps")

    def idle(self) -> int:
        return 0

    def cpu(self) -> float:
        return float(psutil.cpu_percent(interval=None)) if psutil else 0.0

    def now_playing(self) -> Optional[str]:
        return None

    def battery(self) -> Optional[Tuple[int, bool]]:
        if psutil is None or not hasattr(psutil, "sensors_battery"):
            return None
        try:
            b = psutil.sensors_battery()
        except Exception:
            return None
        if b is None:
            return None
        return int(round(b.percent)), bool(b.power_plugged)

    def _linux_temp(self) -> Optional[float]:
        if psutil is None or not hasattr(psutil, "sensors_temperatures"):
            return None
        try:
            temps = psutil.sensors_temperatures() or {}
        except Exception:
            return None
        vals: List[float] = []
        for key in ("coretemp", "k10temp", "zenpower", "cpu_thermal", "acpitz"):
            vals += [t.current for t in temps.get(key, []) if t.current]
        return max(vals) if vals else None

    def temps(self) -> Dict[str, Optional[float]]:
        """Blocking (spawns nvidia-smi): call from a worker thread."""
        cpu = self._linux_temp()
        gpu = load = None
        if self._nvsmi:
            try:
                flags = 0x08000000 if IS_WIN else 0  # CREATE_NO_WINDOW
                out = subprocess.run(
                    [self._nvsmi, "--query-gpu=temperature.gpu,utilization.gpu", "--format=csv,noheader,nounits"],
                    capture_output=True, text=True, timeout=3, creationflags=flags).stdout
                gpu, load = parse_nvidia_smi(out)
            except (OSError, subprocess.SubprocessError):
                pass
        url = self.cfg.get("lhm_url")
        if cpu is None and url and url.startswith("http://127.0.0.1"):
            try:
                opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))
                with opener.open(url, timeout=2) as r:
                    cpu = parse_lhm(json.loads(r.read().decode("utf-8")))
            except Exception:
                pass
        return {"cpu": cpu, "gpu": gpu, "gpu_load": load}

    def cursor(self) -> Optional[Tuple[float, float]]:
        return None

    def typing_cpm(self) -> Optional[int]:
        return None

    def keys_total(self) -> Optional[int]:
        return None

    def audio_level(self) -> Optional[float]:
        return None

    def mic_muted(self) -> Optional[bool]:
        return None


class GenericActuator(Actuator):
    def launch(self, target: str) -> bool:
        if target.startswith(("http://", "https://")):
            webbrowser.open(target)
        elif sys.platform == "darwin":
            subprocess.Popen(["open", target])
        else:
            subprocess.Popen(["xdg-open", target])
        return True


def create(cfg: dict) -> Tuple[Sources, Actuator]:
    if IS_WIN:
        from .winapi import WindowsActuator, WindowsSources
        src = WindowsSources(cfg)
        return src, WindowsActuator(src)
    return Sources(cfg), GenericActuator()
