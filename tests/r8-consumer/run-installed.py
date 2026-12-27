"""Run an already installed, locally signed R8 test APK. No installs, setting changes or log clearing."""
import argparse
import os
import selectors
import subprocess
import time
import re
import statistics
import secrets

PACKAGE = "com.shuyu.gsy.fulltest"
TAG = "GSYReleaseSmoke"
ADB = ["adb"]


def adb(*args):
    return subprocess.check_output([*ADB, *args], text=True, timeout=15).strip()


def verify_compose(data):
    """17.0.0. No missing, replayed, empty, or recreated output may count as a handoff."""
    rows = re.findall(r"move (\d+)/(\d+) session=(\d+) attempt=(\d+) output=(\d+) starts=(\d+) "
                      r"pixels=(\d+) shot=(\d+) position=(\d+)->(\d+)", data)
    if [(int(row[0]), int(row[1])) for row in rows] != [(i, j) for i in range(3) for j in range(3)]:
        raise RuntimeError("Missing or reordered Compose output moves")
    previous = {}
    for row in rows:
        backend, move, session, attempt, output, starts, pixels, shot, before, after = map(int, row)
        if starts != 1 or min(pixels, shot) <= 32 or after < before + 400:
            raise RuntimeError(f"Missing frame, public screenshot or progress for {backend}/{move}")
        if move:
            old_session, old_attempt, old_output = previous[backend]
            if (session, attempt) != (old_session, old_attempt) or output <= old_output:
                raise RuntimeError(f"Session or output mismatch for {backend}/{move}")
        previous[backend] = (session, attempt, output)


def run_trial(compose=False, legacy=False, package=PACKAGE):
    tag = "GSYComposeSmoke" if compose else TAG
    # applicationId may have a test suffix. Component class names keep the original namespace.
    activity = PACKAGE + (".ComposeSmokeActivity" if compose else ".SmokeActivity")
    marker = secrets.randbelow(2000000000) + 1
    receipt = f"BEGIN {marker}"
    if legacy:
        tag, activity = "GSYOldHost", "probe.OldHost"
    stamp = adb("shell", "date '+%m-%d %H:%M:%S.000'")
    logs = subprocess.Popen([*ADB, "logcat", "-T", stamp, "-s", tag],
                            stdout=subprocess.PIPE, text=True)
    try:
        result = adb("shell", "am", "start", "-W", "-n", package + "/" + activity, "--ei", "run", str(marker))
        if "Status: ok" not in result or "Error:" in result:
            raise RuntimeError(f"Cannot start {package}/{activity}. Check application ID, declaration and permission")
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
            if not legacy:
                if receipt not in data:
                    continue
                data = data.split(receipt, 1)[1]
            if "FAIL " in data or "PASS all" in data:
                break
        data = "".join(lines)
        if not legacy:
            if data.count(receipt) != 1:
                raise RuntimeError("Missing or duplicated launch receipt from the 17.0.0 smoke host")
            data = data.split(receipt, 1)[1]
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
        if compose:
            verify_compose(data)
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
    parser.add_argument("--serial", help="Choose one authorized test device, or use ANDROID_SERIAL")
    parser.add_argument("--package", default=PACKAGE, help="Installed test application ID, including its optional suffix")
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--compose", action="store_true", help="Check the Compose R8 host and output handoff")
    mode.add_argument("--legacy", action="store_true", help="Check the independent AGP 8 / Kotlin 1.9 R8 host")
    args = parser.parse_args()
    if not re.fullmatch(r"[A-Za-z]\w*(?:\.[A-Za-z]\w*)+", args.package, re.ASCII):
        parser.error("Expected an Android application ID")
    if args.serial:
        ADB += ["-s", args.serial]
    repeats = args.runs
    if repeats < 1 or not adb("shell", "pm", "path", args.package).startswith("package:"):
        raise SystemExit("Install the locally signed test APK first and select at least one run.")
    trials = []
    for _ in range(repeats):
        trials.append(run_trial(args.compose, args.legacy, args.package))
        time.sleep(1.2)
    for name, samples in zip(("IJK", "Media3", "System"), zip(*trials)):
        print(name, "first frame ms", list(samples), "median", statistics.median(samples))
