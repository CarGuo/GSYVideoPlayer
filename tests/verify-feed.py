#!/usr/bin/env python3
"""17.0.0. Exercise the installed debug Demo via real gestures and live Surface receipts."""
import argparse
from device_pixels import sample_rgb
import concurrent.futures
import re
import subprocess
import time
import xml.etree.ElementTree as ET

MAIN = "com.example.gsyvideoplayer.MainActivity"
FEED = "com.example.gsyvideoplayer.compose.host.VerticalShortVideoComposeActivity"


ENGINES = ("MEDIA3", "SYSTEM", "IJK", "ALI")


class LicenseBlocked(RuntimeError):
    """The vendor explicitly rejected this package license."""


def check_phone(serial, package, engine):
    base = ["adb", "-s", serial]

    def adb(*args):
        return subprocess.check_output(base + list(map(str, args)), timeout=20, text=True)

    def shell(*args):
        return adb("shell", *args)

    def start():
        shell("am", "start", "-W", "-a", "android.intent.action.MAIN", "-c",
              "android.intent.category.LAUNCHER", "-f", "0x10200000", "-n", package + "/" + MAIN)

    def snapshot():
        dump = shell("dumpsys", "activity", package + "/" + FEED, "--gsy-feed")
        row = next((s for s in dump.splitlines() if s.startswith("GSYFeed ")), "")
        data = dict(re.findall(r"(\w+)=([^ ]+)", row))
        if data.get("engine") == "ALI" and data.get("failed") == "true" and data.get("license", "0") != "0":
            raise LicenseBlocked(f"{model}: AliPlayer rejected license code={data['license']}")
        if (data.get("engine") == "ALI" and data.get("failed") == "false" and
                data.get("preloadFailed") == "true" and data.get("candidateLicense", "0") != "0"):
            raise LicenseBlocked(f"{model}: AliPlayer preload rejected license code={data['candidateLicense']}")
        if data.get("failed") == "true" or data.get("preloadFailed") == "true":
            raise RuntimeError(f"{model}: playback failed {data}")
        return data

    def wait_for(predicate, action, timeout=12):
        until = time.monotonic() + timeout
        while True:
            data = snapshot()
            if data and predicate(data):
                return data
            if time.monotonic() >= until:
                raise RuntimeError(f"{model}: {action} failed, last debug snapshot {data}")
            time.sleep(.15)

    def rendered(d):
        return (d["active"] == "true" and int(d["textureMs"]) >= 0 and int(d["frameMs"]) >= 0)

    def page(n, require_warm=True):
        data = wait_for(lambda d: int(d["page"]) == n and rendered(d), f"render page {n}")
        if data["engine"] != engine or (require_warm and n > 0 and data["warm"] != "true"):
            raise RuntimeError(f"{model}: expected prepared item {data}")
        # Sample the unobstructed center, away from the title, controls and counters.
        pixels = sample_rgb(base, width * 3 // 8, height * 3 // 8, width // 4, height // 4)
        if max(pixels) - min(pixels) < 12 or sum(v > 20 for v in pixels) < len(pixels) // 10:
            raise RuntimeError(f"{model}: no visible video on page {n}")
        print(model, "render", n, "warm", data["warm"], "firstMs", data["frameMs"],
              "textureMs", data["textureMs"], flush=True)

    def swipe(start_y, end_y, duration):
        shell("input", "swipe", x, round(height * start_y), x, round(height * end_y), duration)

    def focus():
        # onResume can precede the window manager focus change on MIUI.
        deadline = time.monotonic() + 4
        while time.monotonic() < deadline:
            windows = shell("dumpsys", "window")
            if any("mCurrentFocus" in line and package in line and FEED in line for line in windows.splitlines()):
                return
            time.sleep(.15)
        raise RuntimeError(f"{model}: feed lost focus")

    def tap_control(tag):
        # A Compose dialog has its own semantics root. Inspect just the test
        # app while playback is paused so the accessibility tree can settle.
        for _ in range(3):
            text = adb("exec-out", "uiautomator", "dump", "/dev/tty")
            if "<hierarchy" not in text or "</hierarchy>" not in text:
                time.sleep(.2)
                continue
            root = ET.fromstring(text[text.index("<hierarchy"):text.index("</hierarchy>") + len("</hierarchy>")])
            for node in root.iter("node"):
                if node.get("package") != package or node.get("resource-id") not in (tag, package + ":id/" + tag):
                    continue
                a, b, c, e = map(int, re.findall(r"\d+", node.get("bounds")))
                if c <= a or e <= b:
                    continue
                _, _, width, height = map(int, re.findall(r"\d+", root.find("node").get("bounds")))
                shell("input", "tap", (a+c)//2, (b+e)//2)
                return width, height
            time.sleep(.2)
        raise RuntimeError(f"{model}: missing visible control {tag}. Check the installed Demo and screen lock.")

    def change(setting):
        tap_control("feed_settings")
        tap_control(setting)
        tap_control("feed_apply")

    model = shell("getprop", "ro.product.model").strip() + "/" + engine
    shell("am", "force-stop", package)
    start()
    time.sleep(.8)
    width, height = tap_control("short_feed")
    x, y = width // 2, height // 2
    initial = wait_for(lambda d: int(d["page"]) == 0 and rendered(d), "open feed")
    if initial["engine"] != engine:
        focus()
        shell("input", "tap", x, y)
        paused = wait_for(lambda d: d["requested"] == d["active"] == "false", "pause before switching engines")
        change("feed_engine_" + engine)
        restored = wait_for(lambda d: d["engine"] == engine and d["ready"] == "true" and d["seeking"] == "false",
                            "restore after engine change", timeout=20)
        if restored["page"] != paused["page"] or restored["muted"] != paused["muted"] or restored["requested"] != "false":
            raise RuntimeError(f"{model}: lost page, mute or paused state on engine switch {restored}")
        wait_for(lambda d: abs(int(d["position"]) - int(paused["position"])) <= 500, "restore offset")
        focus()
        shell("input", "tap", x, y)
    page(0)
    focus()
    shell("input", "tap", x, y)
    paused = wait_for(lambda d: d["requested"] == d["active"] == "false", "tap to pause")
    time.sleep(.65)
    if abs(int(snapshot()["position"]) - int(paused["position"])) > 300:
        raise RuntimeError(f"{model}: drift while paused")
    shell("input", "tap", x, y)
    wait_for(lambda d: rendered(d) and int(d["position"]) > int(paused["position"]) + 200, "resume")
    # v17.0.0: the native engine samples its clock periodically. Use multiple
    # on-device timestamps so neither USB latency nor one stale poll sets the rate.
    def measure_rate(expected, low, high, window_ms, first=None):
        if first is None:
            first = wait_for(lambda d: d["speed"] == expected and rendered(d), "speed " + expected, timeout=3)
        samples = []
        previous = int(first["position"])
        # 17.0.0: a command is not a playback-head receipt. The AAC fixture must
        # drain the previous SoundTouch rate within a bounded interval. Observe
        # the transition too, then use the first full window, without retries.
        output_reported = engine == "IJK" or first.get("appliedSpeed") not in (None, "NaN")
        applied_ms = None
        deadline = time.monotonic() + 3.4
        while time.monotonic() < deadline:
            d = snapshot()
            if (not d or d["selection"] != first["selection"] or d["speed"] != expected
                    or d["seeking"] != "false" or d["buffering"] != "false" or not rendered(d)):
                raise RuntimeError(f"{model}: interrupted {expected}x playback {d}")
            position = int(d["position"])
            if position < previous:
                raise RuntimeError(f"{model}: unexpected jump {previous} -> {position}")
            previous = position
            elapsed = int(d["timeMs"]) - int(first["timeMs"])
            if output_reported:
                if d.get("appliedSpeed") != expected:
                    if applied_ms is not None or elapsed >= 1200:
                        raise RuntimeError(f"{model}: output failed to sustain {expected}x after {elapsed}ms {d}")
                    time.sleep(.05)
                    continue
                if applied_ms is None:
                    if elapsed > 1200:
                        raise RuntimeError(f"{model}: late output rate {expected}x after {elapsed}ms")
                    applied_ms = elapsed
                    print(model, "output rate", expected, "observed after", elapsed, "ms", flush=True)
            if elapsed < 350:
                time.sleep(.05)
                continue
            samples.append((int(d["timeMs"]), position))
            if samples[-1][0] - samples[0][0] >= window_ms:
                break
            time.sleep(.12)
        if len(samples) < 5 or samples[-1][0] - samples[0][0] < window_ms:
            raise RuntimeError(f"{model}: insufficient samples {samples}")
        mean = sum(t for t, _ in samples) / len(samples)
        slope = sum((t - mean) * p for t, p in samples) / sum((t - mean)**2 for t, _ in samples)
        if not low <= slope <= high:
            raise RuntimeError(f"{model}: measured rate {slope:.2f}x for {expected}x {samples}")
        print(model, "measured rate", expected, round(slope, 2), flush=True)

    # Fit a continuous clock. System MediaPlayer reports the last timestamp
    # while a loop is seeking back to zero. Account for neither as 2x playback.
    def continuous_window(remaining_ms):
        wait_for(lambda d: rendered(d) and d["page"] == "0" and d["speed"] == "1.0"
                 and int(d["duration"]) - int(d["position"]) >= remaining_ms,
                 "uninterrupted sample window", timeout=18)

    # Reserve both measurements before pressing. Never wait through a loop
    # between releasing the gesture and observing the return to normal speed.
    continuous_window(11000)
    with subprocess.Popen(base + ["shell", "input", "swipe", *map(str, [x, y, x, y, 4400])]) as hold:
        measure_rate("2.0", 1.5, 2.5, 2200)
        if hold.wait(timeout=4):
            raise RuntimeError(f"{model}: long press command failed")
    restored = wait_for(lambda d: d["speed"] == "1.0" and rendered(d), "restore speed", timeout=3)
    measure_rate("1.0", .7, 1.3, 1400, restored)
    for n in range(1, 6):
        wait_for(lambda d: int(d["candidate"]) == n and d["loaded"] == "true", f"preload {n}")
        focus()
        swipe(.76, .24, 335)
        page(n)
    focus()
    # The queue selects only settled pages. On a slow phone a second swipe before
    # settling can legitimately cancel the first one and never exercise a switch.
    swipe(.76, .24, 160)
    forward = wait_for(lambda d: int(d["selection"]) > 6 and int(d["page"]) == 6, "forward switch")
    focus()
    swipe(.24, .76, 160)
    settled = wait_for(lambda d: rendered(d) and int(d["page"]) == 5
                       and int(d["selection"]) > int(forward["selection"]), "rapid reversal")
    wait_for(lambda d: rendered(d) and d["selection"] == settled["selection"]
             and int(d["position"]) > int(settled["position"]) + 300, "progress after reversal")
    # A reversal may be cold. It must present video and prepare in the new direction.
    page(5, require_warm=False)
    wait_for(lambda d: d["selection"] == settled["selection"] and d["candidate"] == "4"
             and d["loaded"] == "true", "reverse preload")
    focus()
    shell("input", "keyevent", "KEYCODE_HOME")
    wait_for(lambda d: d["active"] == "false" and d["foreground"] == "false"
             and d["candidate"] == "-1", "background cancellation")
    start()
    focus()
    resumed = wait_for(lambda d: d["foreground"] == "true" and d["page"] == settled["page"]
                       and d["selection"] == settled["selection"] and rendered(d), "resume same page")
    wait_for(lambda d: rendered(d) and int(d["position"]) > int(resumed["position"]) + 300,
             "playback after returning to foreground")
    focus()
    shell("input", "tap", x, y)
    wait_for(lambda d: d["requested"] == d["active"] == "false", "pause before changing preload policy")
    change("feed_preload_toggle")
    wait_for(lambda d: d["policy"] == "OFF" and d["foreground"] == "true", "disable preload")
    focus()
    shell("input", "tap", x, y)
    wait_for(lambda d: rendered(d) and d["policy"] == "OFF" and d["candidate"] == "-1", "resume with preload off")
    swipe(.76, .24, 335)
    cold = wait_for(lambda d: rendered(d) and int(d["page"]) == 6, "play without preload")
    if cold["engine"] != engine or cold["candidate"] != "-1" or cold["warm"] != "false" or cold["loaded"] != "false":
        raise RuntimeError(f"{model}: preload was not disabled {cold}")
    focus()
    shell("input", "keyevent", "KEYCODE_BACK")
    print(model, "PASS pause, resume, 2x hold, 5 warm handoffs, reversal, background and cold switch", flush=True)


def check_engines(serial, package, engines):
    failed = blocked = 0
    for engine in engines:
        try:
            check_phone(serial, package, engine)
        except LicenseBlocked as error:
            print("BLOCKED", error, flush=True)
            blocked += 1
        except (RuntimeError, subprocess.SubprocessError, ValueError, ET.ParseError) as error:
            print("FAIL", error, flush=True)
            failed += 1
    return failed, blocked


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True, action="append")
    parser.add_argument("--package", default="com.example.gsyvideoplayer",
                        choices=("com.example.gsyvideoplayer", "com.shuyu.gsy.demo17"))
    parser.add_argument("--engine", choices=ENGINES, action="append",
                        help="Repeat to select engines. Defaults to all four. AliPlayer needs a licensed Demo.")
    args = parser.parse_args()
    if len(set(args.serial)) != len(args.serial):
        parser.error("Each connected device must be listed only once.")
    with concurrent.futures.ThreadPoolExecutor(len(args.serial)) as pool:
        engines = args.engine or ENGINES
        tasks = [pool.submit(check_engines, device, args.package, engines) for device in args.serial]
        failures, blocked = map(sum, zip(*(task.result() for task in tasks)))
        passed = len(args.serial) * len(engines) - failures - blocked
        print(f"Feed checks passed={passed} failed={failures} blocked={blocked}", flush=True)
        raise SystemExit(1 if failures else 2 if blocked else 0)
