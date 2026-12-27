#!/usr/bin/env python3
"""17.0.0. Exercise the installed debug Demo via real gestures and live Surface receipts."""
import argparse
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

    def page(n):
        data = wait_for(lambda d: int(d["page"]) == n and rendered(d), f"render page {n}")
        if data["engine"] != engine or (n > 0 and data["warm"] != "true"):
            raise RuntimeError(f"{model}: expected prepared item {data}")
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
    # An actual held gesture must affect the session only until release.
    with subprocess.Popen(base + ["shell", "input", "swipe", *map(str, [x, y, x, y, 2400])]) as hold:
        wait_for(lambda d: d["speed"] == "2.0", "long press", timeout=3)
        if hold.wait(timeout=4):
            raise RuntimeError(f"{model}: long press command failed")
    wait_for(lambda d: d["speed"] == "1.0" and rendered(d), "restore speed")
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
