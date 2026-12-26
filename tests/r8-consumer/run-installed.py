"""Run an already installed, locally signed R8 test APK. No installs, setting changes or log clearing."""
import argparse
import os
import selectors
import subprocess
import time
import re
import statistics

PACKAGE = "com.shuyu.gsy.fulltest"
TAG = "GSYReleaseSmoke"


def adb(*args):
    return subprocess.check_output(["adb", *args], text=True, timeout=15).strip()


def run_trial(compose=False, legacy=False):
    tag = "GSYComposeSmoke" if compose else TAG
    activity = ".ComposeSmokeActivity" if compose else ".SmokeActivity"
    if legacy:
        tag, activity = "GSYOldHost", "probe.OldHost"
    stamp = adb("shell", "date '+%m-%d %H:%M:%S.000'")
    logs = subprocess.Popen(["adb", "logcat", "-T", stamp, "-s", tag],
                            stdout=subprocess.PIPE, text=True)
    try:
        result = adb("shell", "am", "start", "-W", "-n", PACKAGE + "/" + activity)
        if "Status: ok" not in result:
            raise RuntimeError("SmokeActivity launch failed")
        deadline = time.monotonic() + 70
        lines = []
        reader = selectors.DefaultSelector()
        reader.register(logs.stdout, selectors.EVENT_READ)
        while time.monotonic() < deadline:
            if not reader.select(timeout=1):
                if logs.poll() is not None:
                    break
                continue
            # Several results can share one pipe read, particularly the last Compose handoff.
            chunk = os.read(logs.stdout.fileno(), 4096)
            if not chunk:
                break
            lines.append(chunk.decode("utf-8", errors="replace"))
            data = "".join(lines)
            if "FAIL " in data or "PASS all" in data:
                break
        data = "".join(lines)
        for line in data.splitlines():
            if tag in line:
                print(line, flush=True)
        if "FAIL " in data:
            raise RuntimeError("Playback failed")
        if "PASS all" not in data or re.findall(r"PASS backend (\d+)", data) != ["0", "1", "2"]:
            raise RuntimeError("Missing completion or backend")
        if legacy:
            jumps = re.findall(r"PASS backend \d+ before=(\d+) position=(\d+) elapsed=(\d+)", data)
            if len(jumps) != 3 or any(int(p) - int(b) <= int(t) + 1000 for b, p, t in jumps):
                raise RuntimeError("Missing seek jump on the legacy host")
        if compose or legacy:
            return []
        rows = re.findall(r"playing (\d+) preparedMs=(\d+) firstFrameMs=(\d+)", data)
        if [row[0] for row in rows] != ["0", "1", "2"]:
            raise RuntimeError("Missing first frame")
        return [int(row[2]) for row in rows]
    finally:
        logs.terminate()
        logs.wait(timeout=5)


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--runs", type=int, default=1)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--compose", action="store_true", help="Check the Compose R8 host and output handoff")
    mode.add_argument("--legacy", action="store_true", help="Check the independent AGP 8 / Kotlin 1.9 R8 host")
    args = parser.parse_args()
    repeats = args.runs
    if repeats < 1 or adb("shell", "pm", "path", PACKAGE).startswith("package:") is False:
        raise SystemExit("Install the locally signed test APK first and select at least one run.")
    trials = []
    for _ in range(repeats):
        trials.append(run_trial(args.compose, args.legacy))
        time.sleep(1.2)
    for name, samples in zip(("IJK", "Media3", "System"), zip(*trials)):
        print(name, "first frame ms", list(samples), "median", statistics.median(samples))
