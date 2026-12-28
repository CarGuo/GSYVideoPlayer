#!/usr/bin/env python3
"""17.0.0. Exercise the installed Debug Demo. Samples and Demo exports stay in memory."""
import argparse
import concurrent.futures
import re
import shutil
import statistics
import subprocess
import time
import xml.etree.ElementTree as ET

from device_pixels import sample_rgb

BASE = "com.example.gsyvideoplayer"
MAIN = BASE + ".MainActivity"
ENGINES = ("MEDIA3", "SYSTEM", "IJK", "ALI")
PAGES = {
    "widget": ("open_widget", "WidgetActivity"),
    "list": ("open_list_detail", "ListDetailActivity"),
    "compose": ("open_compose_widgets", "ComposeWidgetsActivity"),
    "toolkit": ("open_toolkit", "ToolkitActivity"),
}
PIXELS = 80 * 45 * 3


class LicenseBlocked(RuntimeError):
    pass


def rect(bounds):
    points = tuple(map(int, re.findall(r"-?\d+", bounds)))
    if len(points) != 4 or points[2] <= points[0] or points[3] <= points[1]:
        raise RuntimeError(f"Control or video not visible: {bounds}")
    return points


def inspect_export(data, animated):
    if not data.startswith((b"GIF87a", b"GIF89a") if animated else b"\xff\xd8\xff"):
        raise RuntimeError("Missing export or unexpected format. Use the installed Debug Demo.")
    frames = subprocess.run(["ffmpeg", "-v", "error", "-xerror", "-ignore_loop", "1",
                             "-f", "gif", "-i", "pipe:0", "-frames:v", "60", "-vsync", "0",
                             "-vf", "scale=80:45", "-pix_fmt", "rgb24", "-f", "rawvideo", "pipe:1"]
                            if animated else
                            ["ffmpeg", "-v", "error", "-xerror", "-i", "pipe:0", "-frames:v", "1",
                             "-vf", "scale=80:45", "-pix_fmt", "rgb24", "-f", "rawvideo", "pipe:1"],
                            input=data, stdout=subprocess.PIPE, check=True, timeout=15).stdout
    count, rem = divmod(len(frames), PIXELS)
    if rem or count < (3 if animated else 1) or statistics.pstdev(frames[:PIXELS]) < 10:
        raise RuntimeError(f"Flat or incomplete export, decoded frames={count}")
    if animated and len({frames[i:i+PIXELS] for i in range(0, len(frames), PIXELS)}) < 3:
        raise RuntimeError("GIF contains too few distinct frames")
    return count


class Phone:
    def __init__(self, serial, package):
        self.package = package
        self.adb = ["adb", "-s", serial]
        self.model = self.shell("getprop", "ro.product.model").strip()
        self.activity = MAIN

    def shell(self, *args):
        return subprocess.check_output(self.adb + ["shell", *map(str, args)], text=True, timeout=20)

    def focus(self):
        deadline = time.monotonic() + 5
        while time.monotonic() < deadline:
            if any("mCurrentFocus" in x and self.package in x and self.activity in x
                   for x in self.shell("dumpsys", "window").splitlines()):
                return
            time.sleep(.15)
        raise RuntimeError("Demo window not focused: " + self.activity)

    def nodes(self):
        deadline = time.monotonic() + 7
        while time.monotonic() < deadline:
            data = subprocess.check_output(self.adb + ["exec-out", "uiautomator", "dump", "/dev/tty"],
                                           text=True, timeout=15)
            match = re.search(r"<hierarchy\b.*?</hierarchy>", data, re.S)
            if match:
                nodes = [n.attrib for n in ET.fromstring(match[0]).iter("node")
                         if n.get("package") == self.package and n.get("bounds")]
                if nodes:
                    return nodes
            time.sleep(.16)
        raise RuntimeError("No Demo UI nodes")

    def tap(self, bounds):
        a, b, c, d = rect(bounds)
        self.shell("input", "tap", (a+c)//2, (b+d)//2)

    def home(self, action):
        for _ in range(7):
            self.focus()
            nodes = self.nodes()
            for node in nodes:
                if node.get("resource-id", "").endswith(":id/" + action) and node.get("enabled") == "true":
                    _, t, _, b = rect(node["bounds"])
                    if b - t > 42:
                        self.tap(node["bounds"])
                        return
            a, b, c, d = rect(nodes[0]["bounds"])
            self.shell("input", "swipe", (a+c)//2, b+(d-b)*4//5, (a+c)//2, b+(d-b)//4, 380)
            time.sleep(.38)
        raise RuntimeError("Missing Demo action " + action)

    def choice(self, index):
        rows = [node for node in self.nodes() if node.get("class") == "android.widget.CheckedTextView"]
        if len(rows) <= index:
            raise RuntimeError(f"Missing choice {index} in {len(rows)} visible rows")
        self.tap(rows[index]["bounds"])

    def start(self, engine, mode):
        self.activity = MAIN
        self.engine, self.mode = engine, mode
        self.shell("am", "force-stop", self.package)
        self.shell("am", "start", "-W", "-a", "android.intent.action.MAIN",
                   "-c", "android.intent.category.LAUNCHER", "-f", "0x10200000",
                   "-n", self.package + "/" + MAIN)
        if engine != "MEDIA3":
            self.home("open_engine")
            self.choice(ENGINES.index(engine))
            if engine == "ALI":
                confirm = [n for n in self.nodes() if n.get("resource-id") == "android:id/button1"]
                if len(confirm) != 1:
                    raise RuntimeError("Missing AliPlayer notice")
                self.tap(confirm[0]["bounds"])
        action, activity = PAGES[mode]
        self.home(action)
        self.activity = BASE + ".session." + activity
        self.focus()

    def state(self):
        flag, prefix = ("--gsy-list-detail", "GSYListDetail ") if self.mode == "list" else (
            "--gsy-showcase", "GSYShowcase ")
        raw = self.shell("dumpsys", "activity", self.package + "/" + self.activity, flag)
        row = next((line.strip() for line in raw.splitlines() if line.strip().startswith(prefix)), "")
        state = dict(re.findall(r"(\w+)=([^ ]+)", row))
        if state:
            if state.get("engine") != self.engine:
                raise RuntimeError("Wrong playback engine " + row)
            if state.get("license", "0") != "0":
                raise LicenseBlocked("AliPlayer license code " + state["license"])
            if state.get("error") == "true":
                raise RuntimeError("Playback failed " + row)
        return state

    def wait(self, check, label, timeout=10):
        deadline = time.monotonic() + timeout
        while True:
            state = self.state()
            if state and check(state):
                return state
            if time.monotonic() > deadline:
                raise RuntimeError(f"{label} timed out {state}")
            time.sleep(.13)

    @staticmethod
    def playing(state):
        return (int(state["position"]) > 400 and int(state["first"]) >= 0
                and state.get("active", "true") == "true" and state["video"] != "hidden")

    def pixels(self, state, raw=False):
        self.focus()
        a, b, c, d = rect(state["video"])
        w, h = (c-a)//3, min((d-b)//4, (c-a)//5)
        # Keep the centered pause icon out of the shader comparison.
        if raw:
            w = (c-a)//6
        x = a+(c-a)//4-w//2 if raw else (a+c-w)//2
        frame = sample_rgb(self.adb, x, (b+d-h)//2, w, h)
        if len(frame) != PIXELS or statistics.pstdev(frame) < 10:
            raise RuntimeError(f"Blank video in {self.mode} {state}")
        return frame if raw else statistics.mean(frame)

    def progress(self, state):
        self.pixels(state)
        return self.wait(lambda s: self.playing(s) and int(s["position"]) > int(state["position"]) + 280,
                         "playback progress")

    def check_list(self, pip):
        start = self.progress(self.wait(self.playing, "first row"))
        if start["index"] != "0":
            raise RuntimeError("Lost initial row")
        a, b, c, d = rect(start.get("viewport", start["video"]))
        x = a + (c-a)//3
        self.shell("input", "swipe", x, b+(d-b)*3//4, x, b+(d-b)*2//5, 550)
        switched = self.wait(lambda s: self.playing(s) and s["index"] != start["index"]
                             and s["selection"] != start["selection"] and s["link"] != "hidden", "scroll autoplay")
        before = self.progress(switched)
        self.tap(before["link"])
        detail = self.wait(lambda s: s["detail"] == "true" and self.playing(s), "open details")
        after = self.progress(detail)
        self.tap(after["back"])
        returned = self.wait(lambda s: s["detail"] == "false" and self.playing(s), "return to list")
        last = self.progress(returned)
        for state in (detail, after, returned, last):
            if any(state[k] != before[k] for k in ("index", "session", "selection", "first")):
                raise RuntimeError(f"Recreated playback across pages {before} -> {state}")
        if int(returned["position"]) + 180 < int(after["position"]) or int(detail["position"]) + 180 < int(before["position"]):
            raise RuntimeError("Playhead reset during navigation")
        if pip:
            # The final row exposes stale pre-draw restoration: a short PiP
            # layout can clamp the previous offset to the top of the list.
            for _ in range(6):
                if last["index"] == "4":
                    break
                self.shell("input", "swipe", x, b+(d-b)*4//5, x, b+(d-b)//6, 420)
                time.sleep(.65)
                last = self.wait(self.playing, "scroll to last row")
            if last["index"] != "4":
                raise RuntimeError("Unable to reach the last video")
            self.tap(last["picture"])
            picture = self.wait(lambda s: s["pip"] == "true" and self.playing(s), "system PiP")
            advanced = self.wait(lambda s: s["pip"] == "true" and self.playing(s)
                                 and int(s["position"]) > int(picture["position"]) + 450, "playing in PiP")
            if advanced["session"] != last["session"] or advanced["selection"] != last["selection"]:
                raise RuntimeError("PiP replaced the active player")
            self.expand_picture()
            restored = self.wait(lambda s: s["pip"] == "false" and self.playing(s)
                                 and s["link"] != "hidden", "return to final row")
            self.progress(restored)
            if any(restored[k] != last[k] for k in ("index", "session", "selection", "first")):
                raise RuntimeError(f"PiP changed the active item {last} -> {restored}")
        return f"row={last['index']} selection={last['selection']} session={last['session']} pip={pip}"

    def expand_picture(self):
        # The Demo reports window-relative bounds. Find its pinned window, never
        # guess a screen coordinate from a device model or tap another Activity.
        def pinned_bounds():
            if self.state().get("pip") != "true":
                return None
            raw = self.shell("dumpsys", "window", "windows")
            for window in re.split(r"Window #\d+ Window", raw):
                if self.package + "/" + self.activity not in window[:180]:
                    continue
                match = re.search(r"\bframe=(\[\d+,\d+\]\[\d+,\d+\])", window)
                if match:
                    return match[1]
            raise RuntimeError("Demo PiP window not found")

        bounds = pinned_bounds()
        if bounds is None:
            raise RuntimeError("Demo left PiP before expansion")
        self.tap(bounds)
        time.sleep(.5)
        bounds = pinned_bounds()
        if bounds is not None:
            if "PipMenu" not in self.shell("dumpsys", "window", "windows"):
                raise RuntimeError("System PiP expand menu unavailable")
            self.tap(bounds)

    def check_compose(self):
        for wrapped, label in (("false", None), ("true", "GSYVideoPlayerView"), ("false", "GSYComposePlayer")):
            if label:
                self.focus()
                button = self.wait(lambda s: s["wrapped"] != wrapped and s.get(label, "hidden") != "hidden",
                                   "visible Compose control " + label)
                self.tap(button[label])
            state = self.wait(lambda s: s["wrapped"] == wrapped and self.playing(s), "Compose " + wrapped)
            self.progress(state)
        return "GSYComposePlayer -> GSYVideoPlayerView -> GSYComposePlayer"

    def export(self, control, filename, animated):
        state = self.wait(lambda s: self.playing(s) and s[control] != "hidden", control)
        self.tap(state[control])
        self.wait(lambda s: s["saved"] == filename and s["exporting"] == "false", filename, 20)
        # Only files created by this run in the Debug Demo cache. No host files are written.
        data = subprocess.check_output(self.adb + ["exec-out", "run-as", self.package, "cat", "cache/" + filename],
                                       timeout=15)
        return inspect_export(data, animated)

    def scrub(self, state):
        # Observe the real thumbnail window during the gesture, before ACTION_UP.
        if state["seek"] == "hidden":
            a, b, c, d = rect(state["video"])
            self.shell("input", "tap", a+(c-a)//4, (b+d)//2)
            state = self.wait(lambda s: s["seek"] != "hidden", "timeline controls", 3)
        a, b, c, d = rect(state["seek"])
        y = (b+d)//2
        gesture = ["shell", "input", "swipe", a+(c-a)*3//5, y, a+(c-a)//6, y, 1800]
        with subprocess.Popen(self.adb + list(map(str, gesture))) as drag:
            self.wait(lambda s: s["previewVisible"] == "true", "WebVTT preview", 2.5)
            if drag.wait(timeout=5) != 0:
                raise RuntimeError("Timeline gesture failed")
        return self.wait(lambda s: s["previewVisible"] == "false" and self.playing(s), "return from preview")

    def check_toolkit(self):
        state = self.wait(lambda s: self.playing(s) and s["caption"] == "0" and s["cueVisible"] == "true",
                          "WebVTT cue")
        self.pixels(state)
        self.tap(state["captions"])
        self.choice(1)
        srt = self.wait(lambda s: s["caption"] == "1" and s["cueVisible"] == "true", "SRT cue")
        self.tap(srt["captions"])
        self.choice(2)
        off = self.wait(lambda s: s["caption"] == "2" and s["cueVisible"] == "false", "caption removal")
        off = self.scrub(off)
        def toggle(state, requested):
            # The timeline and play button have independent visibility during
            # a seek gesture. Re-read the controls after the tap animation settles.
            for _ in range(3):
                state = self.state()
                if state.get("play", "hidden") != "hidden":
                    break
                a, b, c, d = rect(state["video"])
                self.shell("input", "tap", a+(c-a)//4, (b+d)//2)
                time.sleep(.45)
            state = self.wait(lambda s: s["play"] != "hidden", "play/pause control", 3)
            self.tap(state["play"])
            return self.wait(lambda s: s["requested"] == requested, "play/pause")

        toggle(off, "false")
        time.sleep(.35)
        frozen = self.state()
        original = self.pixels(frozen, raw=True)
        self.tap(frozen["filter"])
        self.choice(5)  # InvertColorsEffect in the toolkit menu.
        filtered = self.wait(lambda s: s["effect"] == "5" and s["requested"] == "false", "paused negative")
        time.sleep(.35)
        filtered = self.state()
        if abs(int(filtered["position"]) - int(frozen["position"])) > 100:
            raise RuntimeError("Movie advanced while checking the paused filter")
        inverted = self.pixels(filtered, raw=True)
        # Check channel complements of the same frame, independent of scene brightness.
        residual = statistics.mean(abs(a+b-255) for a, b in zip(original, inverted))
        unchanged = statistics.mean(abs(a-b) for a, b in zip(original, inverted))
        if residual > 24 or residual >= unchanged:
            raise RuntimeError(f"Incorrect negative filter, residual={residual:.1f}, unchanged={unchanged:.1f}")
        toggle(filtered, "true")
        self.progress(self.wait(self.playing, "resume after filter"))
        self.export("frame", "toolkit-shot.jpg", False)
        count = self.export("record", "toolkit-loop.gif", True)
        return f"WebVTT/SRT/off preview=true negativeError={residual:.1f} jpeg=1 gifFrames={count}"


def run(serial, options):
    phone = Phone(serial, options.package)
    failures = blocked = passed = 0
    for engine in options.engine or ENGINES:
        for mode in options.mode or PAGES:
            try:
                phone.start(engine, mode)
                if mode == "widget":
                    state = phone.progress(phone.wait(phone.playing, "Builder widget first frame"))
                    result = f"Builder widget position={state['position']}"
                elif mode == "list":
                    result = phone.check_list(options.pip)
                elif mode == "compose":
                    result = phone.check_compose()
                else:
                    result = phone.check_toolkit()
                print(phone.model, engine, mode, "PASS", result, flush=True)
                passed += 1
            except LicenseBlocked as error:
                blocked += 1
                print(phone.model, engine, mode, "BLOCKED", error, flush=True)
            except (RuntimeError, subprocess.SubprocessError, ValueError, KeyError, ET.ParseError) as error:
                failures += 1
                print(phone.model, engine, mode, "FAIL", error, flush=True)
            finally:
                phone.shell("am", "force-stop", options.package)
    return passed, failures, blocked


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", action="append", required=True)
    parser.add_argument("--engine", action="append", choices=ENGINES)
    parser.add_argument("--mode", action="append", choices=PAGES)
    parser.add_argument("--pip", action="store_true", help="Also verify system picture-in-picture")
    parser.add_argument("--package", default=BASE, choices=(BASE, "com.shuyu.gsy.demo17", BASE + ".v17.smoke",
                                                          "com.shuyu.gsy.demo17.v17.smoke"))
    args = parser.parse_args()
    if len(set(args.serial)) != len(args.serial):
        parser.error("Specify each test device once")
    if not shutil.which("adb") or not shutil.which("ffmpeg"):
        parser.error("adb and host ffmpeg are required")
    with concurrent.futures.ThreadPoolExecutor(len(args.serial)) as pool:
        summary = list(pool.map(lambda serial: run(serial, args), args.serial))
    passed, failed, blocked = map(sum, zip(*summary))
    print(f"Showcase passed={passed} failed={failed} blocked={blocked}", flush=True)
    raise SystemExit(1 if failed else 2 if blocked else 0)
