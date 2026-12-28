#!/usr/bin/env python3
"""17.0.0. Run the installed Demo on physical phones with adb and host ffmpeg.

Receipts come from the real activity and in-memory screen samples. The cast
case starts discovery but never selects or sends a URL to a nearby receiver.
The fold case checks the current posture only. Entering system PiP is explicit.
"""
import argparse
import concurrent.futures
import re
import shutil
import statistics
import subprocess
import time
import xml.etree.ElementTree as ET

from device_pixels import sample_rgb

MAIN = "com.example.gsyvideoplayer.MainActivity"
LIBRARY = "com.example.gsyvideoplayer.session.library.LibraryActivity"
CAST = "com.example.gsyvideoplayer.session.cast.CastActivity"
ENGINES = ("MEDIA3", "SYSTEM", "IJK", "ALI")
MODES = ("cast", "playlist", "multi", "fold", "tv", "web", "popup")
ACTIONS = ["open_" + name for name in (
    "view", "compose", "engine", "widget", "gl", "danmaku", "ads", "cast", "source", "cache",
    "subtitles", "tracks", "codec", "playlist", "multi", "popup", "tv", "fold", "web",
    "compose_widgets", "list_detail", "toolkit")]


class LicenseBlocked(RuntimeError):
    pass


def rect(raw):
    box = tuple(map(int, re.findall(r"\d+", raw)))
    if len(box) != 4 or box[0] >= box[2] or box[1] >= box[3]:
        raise RuntimeError(f"Control or video not visible: {raw}")
    return box


def run(serial, package, engines, modes):
    base = ["adb", "-s", serial]

    def adb(*args):
        return subprocess.check_output(base + list(map(str, args)), text=True, timeout=25)

    def shell(*args):
        return adb("shell", *args)

    def focus(activity):
        deadline = time.monotonic() + 6
        while time.monotonic() < deadline:
            if any("mCurrentFocus" in row and package in row and activity in row
                   for row in shell("dumpsys", "window").splitlines()):
                return
            time.sleep(.15)
        raise RuntimeError(f"Missing Demo window {activity}")

    def hierarchy():
        # MIUI may report window focus before the accessibility root has moved
        # from the outgoing activity. Wait for this app's root without sending taps.
        deadline = time.monotonic() + 8
        while time.monotonic() < deadline:
            text = adb("exec-out", "uiautomator", "dump", "/dev/tty")
            if "<hierarchy" not in text or "</hierarchy>" not in text:
                time.sleep(.25)
                continue
            root = ET.fromstring(text[text.index("<hierarchy"):text.index("</hierarchy>") + len("</hierarchy>")])
            nodes = [n for n in root.iter("node") if n.get("package") == package and n.get("bounds")]
            if nodes:
                return nodes
            time.sleep(.25)
        raise RuntimeError("Demo controls unavailable after waiting for accessibility root")

    def tap(raw, fraction=.5):
        x, y, r, b = rect(raw)
        shell("input", "tap", int(x + fraction * (r - x)), (y + b) // 2)

    def home(action):
        for _ in range(6):
            focus(MAIN)
            nodes = hierarchy()
            ids = {}
            for n in nodes:
                name = n.get("resource-id", "").split("/")[-1]
                if name in ACTIONS and n.get("enabled") == "true":
                    ids[name] = n.get("bounds")
            if action in ids:
                top, bottom = rect(ids[action])[1::2]
                if bottom - top > 28:
                    tap(ids[action])
                    return
            if not ids:
                raise RuntimeError("No visible Demo actions")
            x, y, r, b = rect(nodes[0].get("bounds"))
            center = (x + r) // 2
            up = ACTIONS.index(action) >= min(ACTIONS.index(name) for name in ids)
            low, high = y + (b - y) * 4 // 5, y + (b - y) // 4
            start, end = (low, high) if up else (high, low)
            shell("input", "swipe", center, start, center, end, 360)
            time.sleep(.25)
        raise RuntimeError(f"Missing Demo action {action}")

    def launch():
        shell("am", "force-stop", package)
        shell("am", "start", "-W", "-a", "android.intent.action.MAIN", "-c",
              "android.intent.category.LAUNCHER", "-f", "0x10200000", "-n", package + "/" + MAIN)
        home("open_engine")
        rows = [n for n in hierarchy() if n.get("class") == "android.widget.CheckedTextView"]
        if len(rows) != len(ENGINES):
            raise RuntimeError("Missing engine choices")
        tap(rows[ENGINES.index(engine)].get("bounds"))
        if engine == "ALI":
            buttons = [n for n in hierarchy() if n.get("resource-id") == "android:id/button1"]
            if len(buttons) != 1:
                raise RuntimeError("Missing AliPlayer notice")
            tap(buttons[0].get("bounds"))

    def snapshot():
        flag, prefix = ("--gsy-cast", "GSYCast ") if mode == "cast" else ("--gsy-library", "GSYLibrary ")
        dump = shell("dumpsys", "activity", package + "/" + activity, flag)
        line = next((s.strip() for s in dump.splitlines() if s.strip().startswith(prefix)), "")
        state = dict(re.findall(r"(\w+)=([^ ]+)", line))
        if not state:
            return {}
        if state["engine"] != engine or state["mode"] != mode.upper():
            raise RuntimeError(f"Unexpected player {state}")
        if state["license"] != "0":
            raise LicenseBlocked(f"AliPlayer rejected license code={state['license']}")
        if state["error"] != "false" or state.get("failure2") == "true":
            raise RuntimeError(f"Playback failed {state}")
        return state

    def wait(predicate, action, timeout=12):
        deadline = time.monotonic() + timeout
        while True:
            data = snapshot()
            if data and predicate(data):
                return data
            if time.monotonic() >= deadline:
                raise RuntimeError(f"{action} failed {data}")
            time.sleep(.16)

    def frame(data, suffix=""):
        return (data["active" + suffix] == "true" and int(data["first" + suffix]) >= 0
                and int(data["position" + suffix]) > 550)

    def control(name, fraction=.5):
        focus(activity)
        data = snapshot()
        if data[name] == "hidden" and "sidebar" in data:
            a, b, c, d = rect(data["sidebar"])
            shell("input", "swipe", (a+c)//2, b + (d-b)*4//5, (a+c)//2, b + (d-b)//4, 350)
            # ScrollView can still be flinging as the target first becomes visible.
            # Require matching global bounds on two successive samples before tapping.
            previous = None
            def settled(state):
                nonlocal previous
                last, previous = previous, state[name]
                return previous != "hidden" and last == previous
            data = wait(settled, "scroll to " + name, 3)
        tap(data[name], fraction)

    def pixels(key="video"):
        # Exclude controls, borders and letterboxing. Never save the screenshot.
        focus(activity)
        a, b, c, d = rect(snapshot()[key])
        width, height = (c-a)//3, (d-b)//4
        x, y = (a+c-width)//2, (b+d-height)//2
        rgb = sample_rgb(base, x, y, width, height)
        if len(rgb) != 80 * 45 * 3 or statistics.pstdev(rgb) < 12:
            raise RuntimeError(f"Blank or flat {key}")

    def selected(index):
        return wait(lambda s: s["index"] == str(index) and frame(s), f"select episode {index + 1}")

    def exercise():
        start = wait(frame, "first frame and playback")
        pixels()
        wait(lambda s: frame(s) and int(s["position"]) > int(start["position"]) + 250, "progress")
        if mode == "cast":
            control("discover")
            found = wait(lambda s: s["discovered"] == s["discovering"] == "true", "DLNA discovery")
            if found["transport"] != "IDLE" or found["castWarning"] != "false":
                raise RuntimeError(f"Unexpected cast state {found}")
            return f"local playback + discovery, receivers={found['receivers']}, no remote selected"
        if mode == "playlist":
            control("episode2")
            selected(1)
            control("seek", .85)
            wait(lambda s: s["index"] == "1" and int(s["position"]) > 8000, "seek near episode end", 6)
            selected(2)
            return "manual selection + automatic next"
        if mode == "multi":
            wait(lambda s: frame(s) and frame(s, "2") and s["muted2"] == "true", "parallel playback")
            pixels("video2")
            control("primary")
            paused = wait(lambda s: s["active"] == "false" and frame(s, "2"), "pause primary only")
            wait(lambda s: int(s["position2"]) > int(paused["position2"]) + 450
                 and abs(int(s["position"]) - int(paused["position"])) < 300, "independent clocks")
            control("primary")
            control("switchAudio")
            wait(lambda s: frame(s) and frame(s, "2") and s["muted"] == "true" and s["muted2"] == "false",
                 "audio owner transfer")
            return "two surfaces + independent clocks + audio switch"
        if mode == "fold":
            a, b, c, d = rect(start["video"])
            u, v, w, h = rect(start["sidebar"])
            if min(c, w) > max(a, u) and min(d, h) > max(b, v):
                raise RuntimeError("Video overlaps controls")
            control("episode2")
            selected(1)
            return f"current layout + episode change, separating hinge={start['fold']}"
        if mode == "tv":
            def key(name):
                focus(LIBRARY)
                key_number = {"UP": 19, "DOWN": 20, "LEFT": 21, "RIGHT": 22, "CENTER": 23}[name]
                previous = int(snapshot()["commands"])
                shell("input", "dpad", "keyevent", key_number)
                wait(lambda s: int(s["commands"]) == previous + 1 and int(s["remoteKey"]) == key_number,
                     "dispatch " + name, 4)
            key("CENTER")
            before = wait(lambda s: s["requested"] == "false", "remote pause")
            key("RIGHT")
            wait(lambda s: int(s["position"]) > int(before["position"]) + 7000 and s["seekPending"] == "false",
                 "remote forward")
            key("LEFT")
            wait(lambda s: int(s["position"]) < int(before["position"]) + 2500 and s["seekPending"] == "false",
                 "remote rewind")
            key("CENTER")
            selected(0)
            key("DOWN")
            wait(lambda s: s["episodeFocus"] == "1", "move focus to episode button")
            shell("input", "dpad", "keyevent", 23)
            selected(1)
            key("UP")
            selected(0)
            return "remote play/pause, forward/rewind and next/previous"
        if mode == "web":
            wait(lambda s: s["web"] == "true", "page load")
            control("play")
            wait(lambda s: s["requested"] == "false", "pause before web click")
            # Some Android WebView providers omit DOM nodes from UiAutomator.
            # Use the template's fixed link row and require a WebViewClient navigation event.
            control("webLink")
            linked = selected(1)
            if linked["webSelections"] != "1":
                raise RuntimeError("Missing WebView navigation callback")
            return "web link to native session"
        control("mini")
        floating = wait(lambda s: s["floating"] == "true" and frame(s), "mini player")
        if rect(floating["video"])[2] - rect(floating["video"])[0] >= rect(start["video"])[2] - rect(start["video"])[0]:
            raise RuntimeError("Mini player has not shrunk")
        pixels()
        control("mini")
        wait(lambda s: s["floating"] == "false" and frame(s), "restore normal player")
        control("picture")
        pip = wait(lambda s: s["pip"] == "true" and frame(s), "system picture-in-picture")
        wait(lambda s: s["pip"] == "true" and s["selection"] == start["selection"] and frame(s)
             and int(s["position"]) > int(pip["position"]) + 500, "PiP continuation")
        return "mini player + restore + system PiP"

    model = shell("getprop", "ro.product.model").strip()
    failed = blocked = 0
    for engine in engines:
        restart = True
        for mode in modes:
            activity = CAST if mode == "cast" else LIBRARY
            try:
                if restart:
                    launch()
                    restart = False
                home("open_" + mode)
                focus(activity)
                result = exercise()
                if mode == "popup":
                    shell("am", "force-stop", package)
                    restart = True
                else:
                    focus(activity)
                    shell("input", "keyevent", "KEYCODE_BACK")
                    focus(MAIN)
                print(model, engine, mode, "PASS", result, flush=True)
            except LicenseBlocked as error:
                print(model, engine, mode, "BLOCKED", error, flush=True)
                blocked += 1
                restart = True
            except (RuntimeError, subprocess.SubprocessError, ValueError, ET.ParseError, KeyError) as error:
                print(model, engine, mode, "FAIL", error, flush=True)
                failed += 1
                restart = True
    return failed, blocked


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True, action="append")
    parser.add_argument("--package", default="com.example.gsyvideoplayer",
                        choices=("com.example.gsyvideoplayer", "com.shuyu.gsy.demo17",
                                 "com.example.gsyvideoplayer.v17.smoke", "com.shuyu.gsy.demo17.v17.smoke"))
    parser.add_argument("--engine", choices=ENGINES, action="append")
    parser.add_argument("--mode", choices=MODES, action="append")
    args = parser.parse_args()
    if len(set(args.serial)) != len(args.serial):
        parser.error("List each device once")
    if not shutil.which("adb") or not shutil.which("ffmpeg"):
        parser.error("Install adb and host ffmpeg first")
    engines, modes = args.engine or ENGINES, args.mode or MODES
    with concurrent.futures.ThreadPoolExecutor(len(args.serial)) as pool:
        tasks = [pool.submit(run, device, args.package, engines, modes) for device in args.serial]
        failed, blocked = map(sum, zip(*(task.result() for task in tasks)))
        passed = len(args.serial) * len(engines) * len(modes) - failed - blocked
        print(f"Library checks passed={passed} failed={failed} blocked={blocked}", flush=True)
        raise SystemExit(1 if failed else 2 if blocked else 0)
