import json
import sys
from pathlib import Path

import pytest

COMPANION = Path(__file__).resolve().parents[1]
ROOT = COMPANION.parent
sys.path.insert(0, str(COMPANION))

from pixelbuddy.commands import Actuator, Foreground  # noqa: E402
from pixelbuddy.config import DEFAULTS, deep_merge  # noqa: E402


@pytest.fixture
def fixtures():
    return json.loads((ROOT / "protocol" / "fixtures" / "messages.json").read_text(encoding="utf-8"))


@pytest.fixture
def cfg():
    return deep_merge(DEFAULTS, {})


class FakeActuator(Actuator):
    def __init__(self, mic=False, mic_supported=True):
        self.calls = []
        self.mic = mic
        self.mic_supported = mic_supported

    def media(self, name, times=1):
        self.calls.append(("media", name, times))
        return True

    def send(self, strokes):
        self.calls.append(("send", tuple(strokes)))
        return True

    def lock(self):
        self.calls.append(("lock",))
        return True

    def launch(self, target):
        self.calls.append(("launch", target))
        return True

    def toggle_mic(self):
        if not self.mic_supported:
            return None
        self.mic = not self.mic
        self.calls.append(("mic", self.mic))
        return self.mic


class FakeForeground(Foreground):
    def __init__(self, app="", title=""):
        self._app, self._title = app, title

    def app(self):
        return self._app

    def title(self):
        return self._title


@pytest.fixture
def actuator():
    return FakeActuator()
