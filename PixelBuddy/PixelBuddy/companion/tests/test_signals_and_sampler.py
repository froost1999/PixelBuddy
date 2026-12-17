from pixelbuddy.downloads import DownloadWatcher, extension
from pixelbuddy.macros import MacroBook
from pixelbuddy.server import Sampler
from pixelbuddy.session import Hub
from pixelbuddy.signals import KeyRate, normalize_cursor, parse_lhm, parse_nvidia_smi


# ---------------------------------------------------------------- pure helpers
def test_key_rate_window():
    k = KeyRate(window=10)
    for i in range(50):
        k.hit(now=100 + i * 0.1)
    assert k.cpm(now=105) == 300
    assert k.cpm(now=200) == 0


def test_cursor_normalisation_across_monitors():
    # two 1920px monitors, the left one at x=-1920
    assert normalize_cursor(-1920, 0, -1920, 0, 3840, 1080) == (-1.0, -1.0)
    assert normalize_cursor(0, 540, -1920, 0, 3840, 1080) == (0.0, 0.0)
    assert normalize_cursor(5000, 5000, -1920, 0, 3840, 1080) == (1.0, 1.0)
    assert normalize_cursor(1, 1, 0, 0, 0, 0) == (0.0, 0.0)


def test_nvidia_smi_parsing():
    assert parse_nvidia_smi("64, 38\n") == (64.0, 38.0)
    assert parse_nvidia_smi("[N/A], 3") == (None, None)
    assert parse_nvidia_smi("") == (None, None)


def test_lhm_tree_parsing():
    tree = {"Text": "Sensor", "Children": [{"Text": "PC", "Children": [{"Text": "Intel Core i7", "Children": [
        {"Text": "Clocks", "Children": [{"Text": "CPU Core #1", "Value": "4200 MHz"}]},
        {"Text": "Temperatures", "Children": [
            {"Text": "CPU Core #1", "Value": "61,0 °C"},
            {"Text": "CPU Package", "Value": "67.0 °C"}]}]}]}]}
    assert parse_lhm(tree) == 67.0
    assert parse_lhm({"Text": "x"}) is None


# ---------------------------------------------------------------- downloads
def test_download_needs_final_name_and_stable_size():
    files = {"old.pdf": 10}
    w = DownloadWatcher(lambda: dict(files))
    files["movie.mp4.crdownload"] = 100
    assert w.poll() == []
    del files["movie.mp4.crdownload"]
    files["movie.mp4"] = 200
    assert w.poll() == []          # first sighting
    files["movie.mp4"] = 300
    assert w.poll() == []          # still growing
    assert w.poll() == ["mp4"]     # stable
    assert w.poll() == []          # reported once


def test_download_extension_is_sanitised():
    assert extension("a.ZIP") == "zip"
    assert extension("noext") == "file"
    assert extension("weird.t@r") == "file"


# ---------------------------------------------------------------- sampler
class FakeSources:
    def __init__(self):
        self.caps = {"state", "macros", "typing", "cursor", "battery", "mic"}
        self._app, self._np, self._cpm, self._cursor, self._mic = "code.exe", None, 0, (0.0, 0.0), False

    def app(self): return self._app
    def title(self): return "secret window title"
    def cpu(self): return 12.345
    def idle(self): return 2
    def now_playing(self): return self._np
    def typing_cpm(self): return self._cpm
    def cursor(self): return self._cursor
    def audio_level(self): return None
    def mic_muted(self): return self._mic
    def battery(self): return (80, True)


class FakeSession:
    def __init__(self, topics=()):
        self.topics, self.smart, self.got = set(topics), False, []

    def offer(self, ev, topic):
        if topic and topic not in self.topics:
            return
        self.got.append((ev["source"], ev["kind"], ev["payload"]))


def setup(cfg, topics=()):
    hub = Hub("PC", [], [], clock=lambda: 1.0)
    sess = FakeSession(topics)
    hub.attach(sess)
    src = FakeSources()
    return Sampler(hub, src, MacroBook(cfg["macros"]), None), src, sess


def test_first_second_publishes_full_picture(cfg):
    s, src, sess = setup(cfg)
    s.tick_second()
    kinds = [(a, b) for a, b, _ in sess.got]
    assert kinds == [("system", "state"), ("macros", "layout"), ("media", "now_playing"),
                     ("input", "typing"), ("audio", "mic"), ("system", "battery")]
    assert sess.got[0][2] == {"app": "code.exe", "cpu": 12.3, "idle": 2}
    assert "secret" not in repr(sess.got)  # titles never leave the PC


def test_only_changes_are_republished(cfg):
    s, src, sess = setup(cfg)
    s.tick_second()
    sess.got.clear()
    src._cpm = 5           # below threshold of 10, but crosses zero -> publish
    s.tick_second()
    src._cpm = 9           # small change -> skip
    src._app = "chrome.exe"
    s.tick_second()
    kinds = [(a, b) for a, b, _ in sess.got]
    assert kinds.count(("system", "state")) == 2
    assert kinds.count(("input", "typing")) == 1
    assert ("macros", "layout") in kinds
    assert next(p for a, b, p in sess.got if b == "layout")["title"] == "Browser"


def test_cursor_only_when_subscribed_and_moved(cfg):
    s, src, sess = setup(cfg)
    s.tick_fast()
    assert sess.got == []
    s2, src2, sess2 = setup(cfg, topics=["cursor"])
    s2.tick_fast()
    src2._cursor = (0.005, 0.0)
    s2.tick_fast()          # tiny jitter ignored
    src2._cursor = (0.5, 0.0)
    s2.tick_fast()
    assert [p for _, k, p in sess2.got if k == "cursor"] == [{"x": 0.0, "y": 0.0}, {"x": 0.5, "y": 0.0}]
