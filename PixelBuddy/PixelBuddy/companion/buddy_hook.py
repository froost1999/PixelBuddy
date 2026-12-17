#!/usr/bin/env python3
"""Tell the buddy how your build went. No dependencies.

    python buddy_hook.py build pass
    python buddy_hook.py test fail --label api
    python buddy_hook.py run --kind build --label app -- gradlew assembleDebug

'run' executes the command, reports pass/fail from its exit code, and exits with the
same code, so you can drop it into an IDE "external tool", a VS Code task or a git hook.
"""
import argparse
import subprocess
import sys
import urllib.error
import urllib.parse
import urllib.request

KINDS = ("build", "test", "task", "ping")
STATUSES = ("pass", "fail", "done")


def hook_url(port: int, kind: str, status: str, label: str = None) -> str:
    q = {"kind": kind, "status": status}
    if label:
        q["label"] = label
    return f"http://127.0.0.1:{port}/hook?" + urllib.parse.urlencode(q)


def send(kind: str, status: str, label: str = None, port: int = 8766) -> bool:
    req = urllib.request.Request(hook_url(port, kind, status, label), headers={"X-PixelBuddy-Hook": "1"})
    opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))  # localhost: never via a proxy
    try:
        with opener.open(req, timeout=2) as r:
            return r.status == 200
    except (urllib.error.URLError, OSError):
        return False  # companion not running: never break the build over it


def main(argv=None) -> int:
    argv = list(sys.argv[1:] if argv is None else argv)
    if argv and argv[0] == "run":
        if "--" not in argv:
            print("usage: buddy_hook.py run [--kind build] [--label x] -- <command...>")
            return 2
        split = argv.index("--")
        p = argparse.ArgumentParser(prog="buddy_hook.py run")
        p.add_argument("--kind", default="build", choices=KINDS)
        p.add_argument("--label")
        p.add_argument("--port", type=int, default=8766)
        opts = p.parse_args(argv[1:split])
        cmd = argv[split + 1:]
        if not cmd:
            print("nothing to run")
            return 2
        rc = subprocess.call(cmd)
        send(opts.kind, "pass" if rc == 0 else "fail", opts.label, opts.port)
        return rc

    p = argparse.ArgumentParser(prog="buddy_hook.py")
    p.add_argument("kind", choices=KINDS)
    p.add_argument("status", choices=STATUSES, nargs="?", default="done")
    p.add_argument("--label")
    p.add_argument("--port", type=int, default=8766)
    a = p.parse_args(argv)
    ok = send(a.kind, a.status, a.label, a.port)
    if not ok:
        print("Pixel Buddy companion isn't reachable on this PC (that's fine).")
    return 0


if __name__ == "__main__":
    sys.exit(main())
