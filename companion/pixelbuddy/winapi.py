"""Windows signals and actions via ctypes (plus pycaw for audio, if installed).

Privacy: the foreground window title is read only to decide things locally (Spotify's
"Artist - Song", Google Meet hotkeys, smart-mode exclusions). It is never sent.
The keyboard hook counts key-downs; it never looks at which key was pressed.
"""
from __future__ import annotations

import ctypes
import os
import threading
import webbrowser
from ctypes import wintypes
from typing import List, Optional, Tuple

import psutil

from .commands import Actuator
from .keys import EXTENDED, Stroke
from .signals import KeyRate, Sources, normalize_cursor

user32 = ctypes.WinDLL("user32", use_last_error=True)
kernel32 = ctypes.WinDLL("kernel32", use_last_error=True)

LRESULT = ctypes.c_ssize_t
HOOKPROC = ctypes.WINFUNCTYPE(LRESULT, ctypes.c_int, wintypes.WPARAM, wintypes.LPARAM)
ENUMPROC = ctypes.WINFUNCTYPE(wintypes.BOOL, wintypes.HWND, wintypes.LPARAM)

kernel32.GetTickCount.restype = wintypes.DWORD
kernel32.GetModuleHandleW.restype = wintypes.HMODULE
kernel32.GetModuleHandleW.argtypes = [wintypes.LPCWSTR]
user32.GetForegroundWindow.restype = wintypes.HWND
user32.GetWindowThreadProcessId.argtypes = [wintypes.HWND, ctypes.POINTER(wintypes.DWORD)]
user32.GetWindowTextLengthW.argtypes = [wintypes.HWND]
user32.GetWindowTextW.argtypes = [wintypes.HWND, wintypes.LPWSTR, ctypes.c_int]
user32.EnumWindows.argtypes = [ENUMPROC, wintypes.LPARAM]
user32.GetSystemMetrics.argtypes = [ctypes.c_int]
user32.GetCursorPos.argtypes = [ctypes.POINTER(wintypes.POINT)]
user32.SetWindowsHookExW.argtypes = [ctypes.c_int, HOOKPROC, wintypes.HINSTANCE, wintypes.DWORD]
user32.SetWindowsHookExW.restype = wintypes.HHOOK
user32.CallNextHookEx.argtypes = [wintypes.HHOOK, ctypes.c_int, wintypes.WPARAM, wintypes.LPARAM]
user32.CallNextHookEx.restype = LRESULT
user32.GetMessageW.argtypes = [ctypes.POINTER(wintypes.MSG), wintypes.HWND, wintypes.UINT, wintypes.UINT]
user32.keybd_event.argtypes = [wintypes.BYTE, wintypes.BYTE, wintypes.DWORD, ctypes.c_size_t]

KEYEVENTF_EXTENDEDKEY, KEYEVENTF_KEYUP = 0x1, 0x2
WH_KEYBOARD_LL, WM_KEYDOWN, WM_SYSKEYDOWN = 13, 0x0100, 0x0104
VK_MEDIA = {"playpause": 0xB3, "next": 0xB0, "prev": 0xB1, "mute": 0xAD, "vol_down": 0xAE, "vol_up": 0xAF}


class LASTINPUTINFO(ctypes.Structure):
    _fields_ = [("cbSize", wintypes.UINT), ("dwTime", wintypes.DWORD)]


def _proc_name(hwnd) -> str:
    pid = wintypes.DWORD()
    user32.GetWindowThreadProcessId(hwnd, ctypes.byref(pid))
    try:
        return psutil.Process(pid.value).name().lower()
    except Exception:
        return ""


def _title(hwnd) -> str:
    n = user32.GetWindowTextLengthW(hwnd)
    if n <= 0:
        return ""
    buf = ctypes.create_unicode_buffer(n + 1)
    user32.GetWindowTextW(hwnd, buf, n + 1)
    return buf.value


class _KeyboardCounter(threading.Thread):
    """Low-level keyboard hook on its own thread with a message loop. Counts only."""

    def __init__(self, rate: KeyRate):
        super().__init__(daemon=True, name="buddy-keys")
        self.rate = rate
        self.ok = threading.Event()
        self._proc = HOOKPROC(self._on_key)  # keep a reference or it gets garbage-collected

    def _on_key(self, n_code, w_param, l_param):
        if n_code == 0 and w_param in (WM_KEYDOWN, WM_SYSKEYDOWN):
            self.rate.hit()
        return user32.CallNextHookEx(None, n_code, w_param, l_param)

    def run(self) -> None:
        hook = user32.SetWindowsHookExW(WH_KEYBOARD_LL, self._proc, kernel32.GetModuleHandleW(None), 0)
        if not hook:
            return
        self.ok.set()
        msg = wintypes.MSG()
        while user32.GetMessageW(ctypes.byref(msg), None, 0, 0) > 0:
            user32.TranslateMessage(ctypes.byref(msg))
            user32.DispatchMessageW(ctypes.byref(msg))


def _pycaw_endpoint(output: bool):
    import comtypes
    from pycaw.pycaw import AudioUtilities
    try:
        comtypes.CoInitialize()
    except OSError:
        pass
    dev = AudioUtilities.GetSpeakers() if output else AudioUtilities.GetMicrophone()
    if dev is None:
        raise RuntimeError("no device")
    return getattr(dev, "_dev", dev)  # newer pycaw wraps IMMDevice in AudioDevice


class _Audio:
    def __init__(self):
        self.meter = None
        self.mic = None
        try:
            from comtypes import CLSCTX_ALL
            from pycaw.pycaw import IAudioMeterInformation
            dev = _pycaw_endpoint(True)
            self.meter = ctypes.cast(dev.Activate(IAudioMeterInformation._iid_, CLSCTX_ALL, None),
                                     ctypes.POINTER(IAudioMeterInformation))
        except Exception:
            self.meter = None
        try:
            from comtypes import CLSCTX_ALL
            from pycaw.pycaw import IAudioEndpointVolume
            dev = _pycaw_endpoint(False)
            self.mic = ctypes.cast(dev.Activate(IAudioEndpointVolume._iid_, CLSCTX_ALL, None),
                                   ctypes.POINTER(IAudioEndpointVolume))
        except Exception:
            self.mic = None


class WindowsSources(Sources):
    def __init__(self, cfg: dict):
        super().__init__(cfg)
        self.caps |= {"media", "meeting", "slides"}
        f = cfg["features"]
        self.keys = KeyRate()
        if f.get("typing"):
            counter = _KeyboardCounter(self.keys)
            counter.start()
            if counter.ok.wait(1.0):
                self.caps.add("typing")
        if f.get("cursor"):
            self.caps.add("cursor")
        self.audio = _Audio() if f.get("audio") else None
        if self.audio and self.audio.meter:
            self.caps.add("audio")
        if self.audio and self.audio.mic:
            self.caps.add("mic")

    # foreground
    def _hwnd(self):
        return user32.GetForegroundWindow()

    def app(self) -> str:
        h = self._hwnd()
        return _proc_name(h) if h else ""

    def title(self) -> str:
        h = self._hwnd()
        return _title(h) if h else ""

    def idle(self) -> int:
        info = LASTINPUTINFO()
        info.cbSize = ctypes.sizeof(info)
        if not user32.GetLastInputInfo(ctypes.byref(info)):
            return 0
        return max(0, int((kernel32.GetTickCount() - info.dwTime) & 0xFFFFFFFF) // 1000)

    def now_playing(self) -> Optional[str]:
        found: List[str] = []

        def cb(hwnd, _lparam):
            t = _title(hwnd)
            if " - " in t and _proc_name(hwnd) == "spotify.exe":
                found.append(t)
                return False
            return True

        user32.EnumWindows(ENUMPROC(cb), 0)
        return found[0][:120] if found else None

    def cursor(self) -> Optional[Tuple[float, float]]:
        pt = wintypes.POINT()
        if not user32.GetCursorPos(ctypes.byref(pt)):
            return None
        return normalize_cursor(pt.x, pt.y, user32.GetSystemMetrics(76), user32.GetSystemMetrics(77),
                                user32.GetSystemMetrics(78), user32.GetSystemMetrics(79))

    def typing_cpm(self) -> Optional[int]:
        return self.keys.cpm() if "typing" in self.caps else None

    def keys_total(self) -> Optional[int]:
        return self.keys.total if "typing" in self.caps else None

    def audio_level(self) -> Optional[float]:
        if not (self.audio and self.audio.meter):
            return None
        try:
            return round(float(self.audio.meter.GetPeakValue()), 3)
        except Exception:
            return None

    def mic_muted(self) -> Optional[bool]:
        if not (self.audio and self.audio.mic):
            return None
        try:
            return bool(self.audio.mic.GetMute())
        except Exception:
            return None


class WindowsActuator(Actuator):
    def __init__(self, sources: WindowsSources):
        self.src = sources

    @staticmethod
    def _key(vk: int, up: bool) -> None:
        flags = (KEYEVENTF_EXTENDEDKEY if vk in EXTENDED else 0) | (KEYEVENTF_KEYUP if up else 0)
        user32.keybd_event(vk, 0, flags, 0)

    def media(self, name: str, times: int = 1) -> bool:
        vk = VK_MEDIA.get(name)
        if vk is None:
            return False
        for _ in range(times):
            user32.keybd_event(vk, 0, 0, 0)
            user32.keybd_event(vk, 0, KEYEVENTF_KEYUP, 0)
        return True

    def send(self, strokes: List[Stroke]) -> bool:
        for s in strokes:
            for m in s.mods:
                self._key(m, False)
            self._key(s.key, False)
            self._key(s.key, True)
            for m in reversed(s.mods):
                self._key(m, True)
        return True

    def lock(self) -> bool:
        return bool(user32.LockWorkStation())

    def launch(self, target: str) -> bool:
        if target.startswith(("http://", "https://")):
            webbrowser.open(target)
        else:
            os.startfile(target)  # noqa: S606 - target comes from the PC's own allowlist
        return True

    def toggle_mic(self) -> Optional[bool]:
        mic = self.src.audio.mic if self.src.audio else None
        if mic is None:
            return None
        muted = not bool(mic.GetMute())
        mic.SetMute(int(muted), None)
        return muted

    def mic_muted(self) -> Optional[bool]:
        return self.src.mic_muted()
