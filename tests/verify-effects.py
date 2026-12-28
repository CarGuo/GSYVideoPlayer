#!/usr/bin/env python3
"""Exercise an installed 17 Demo on physical devices. Requires adb and host ffmpeg.
All gestures target the Demo. GL screenshots are sampled in memory, never stored.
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
EFFECTS = "com.example.gsyvideoplayer.session.effects.EffectsActivity"
ENGINES = ("MEDIA3", "SYSTEM", "IJK", "ALI")
MODES = ("gl", "danmaku", "ads")


class LicenseBlocked(RuntimeError):
    pass


def check(serial, package, engine, modes):
    base = ["adb", "-s", serial]

    def adb(*args):
        return subprocess.check_output(base + list(map(str, args)), timeout=20, text=True)

    def shell(*args):
        return adb("shell", *args)

    def focus(activity):
        until = time.monotonic() + 5
        while time.monotonic() < until:
            if any("mCurrentFocus" in s and package in s and activity in s
                   for s in shell("dumpsys", "window").splitlines()):
                return
            time.sleep(.15)
        raise RuntimeError(f"Demo did not receive focus in {activity}")

    def hierarchy():
        for _ in range(3):
            text = adb("exec-out", "uiautomator", "dump", "/dev/tty")
            if "<hierarchy" not in text or "</hierarchy>" not in text:
                continue
            root = ET.fromstring(text[text.index("<hierarchy"):text.index("</hierarchy>") + 12])
            nodes = [n for n in root.iter("node") if n.get("package") == package and n.get("bounds")]
            if nodes:
                return nodes
        raise RuntimeError("Demo controls unavailable")

    def bounds(text):
        return tuple(map(int, re.findall(r"\d+", text)))

    def tap(rect, fraction=.5):
        if len(rect) != 4 or rect[2] <= rect[0] or rect[3] <= rect[1]:
            raise RuntimeError(f"Demo control is not visible {rect}")
        a, b, c, d = rect
        shell("input", "tap", int(a + fraction * (c - a)), (b + d) // 2)

    def home_button(name):
        for attempt in range(5):
            focus(MAIN)
            nodes = hierarchy()
            x0, y0, x1, y1 = bounds(nodes[0].get("bounds"))
            for node in nodes:
                if node.get("resource-id", "").endswith(":id/" + name):
                    rect = bounds(node.get("bounds"))
                    if rect[3] - rect[1] > 28:
                        tap(rect)
                        return
            mid = (x0 + x1) // 2
            low, high = y0 + (y1 - y0) * 4 // 5, y0 + (y1 - y0) // 4
            start, end = (high, low) if attempt == 0 else (low, high)
            shell("input", "swipe", mid, start, mid, end, 320)
        raise RuntimeError(f"Home action missing {name}")

    def choose_engine():
        home_button("open_engine")
        for _ in range(3):
            rows = [n for n in hierarchy() if n.get("class") == "android.widget.CheckedTextView"]
            if len(rows) == len(ENGINES):
                tap(bounds(rows[ENGINES.index(engine)].get("bounds")))
                if engine == "ALI":
                    notice = [n for n in hierarchy() if n.get("resource-id") == "android:id/button1"]
                    if len(notice) != 1:
                        raise RuntimeError("AliPlayer license notice missing")
                    tap(bounds(notice[0].get("bounds")))
                return
        raise RuntimeError("Cannot identify the four engine choices")

    def snapshot(expected=None):
        dump = shell("dumpsys", "activity", package + "/" + EFFECTS, "--gsy-effects")
        line = next((s.strip() for s in dump.splitlines() if s.strip().startswith("GSYEffects ")), "")
        state = dict(re.findall(r"(\w+)=([^ ]+)", line))
        if not state:
            return state
        if state["engine"] != engine or state["mode"] != (expected or mode).upper():
            raise RuntimeError(f"Wrong mode/engine {state}")
        if state["license"] != "0":
            raise LicenseBlocked(f"AliPlayer rejected package license {state['license']}")
        if state["error"] != "false" or int(state["adFailures"]):
            raise RuntimeError(f"Rendering or media failed {state}")
        return state

    def wait(predicate, action, timeout=12):
        deadline = time.monotonic() + timeout
        while True:
            current = snapshot()
            if current and predicate(current):
                return current
            if time.monotonic() >= deadline:
                raise RuntimeError(f"{action} failed {current}")
            time.sleep(.12)

    def control(name, fraction=.5):
        focus(EFFECTS)
        tap(bounds(snapshot()[name]), fraction)

    def paused():
        control("play")
        state = wait(lambda d: d["active"] == d["requested"] == "false", "pause")
        time.sleep(.45)
        if abs(int(snapshot()["position"]) - int(state["position"])) > 300:
            raise RuntimeError("Playback drifted while paused")
        return state

    def channels(rect):
        # A paused decoder makes this a same-frame comparison. Crop the center
        # to exclude the title, letterbox bars, transport and system decorations.
        focus(EFFECTS)
        left, top, right, bottom = bounds(rect)
        width, height = (right - left) // 2, (bottom - top) // 4
        x, y = (left + right - width) // 2, (top + bottom - height) // 2
        rgb = sample_rgb(base, x, y, width, height)
        if len(rgb) != 80 * 45 * 3 or statistics.pstdev(rgb) < 12:
            raise RuntimeError("Blank or flat video texture")
        return statistics.mean(abs(r - b) for r, b in zip(rgb[::3], rgb[2::3]))

    def tab(name):
        focus(EFFECTS)
        choices = [n for n in hierarchy() if n.get("resource-id", "").endswith(":id/effect_" + name)]
        if len(choices) != 1:
            raise RuntimeError("Missing effects tab " + name)
        tap(bounds(choices[0].get("bounds")))
        time.sleep(.4)
        return snapshot(name)

    def gl():
        wait(lambda s: s["filter"] == "MONO" and int(s["glFrames"]) > 3 and int(s["position"]) > 700,
             "GLES external texture")
        before = paused()
        mono = channels(before["video"])
        control("action")
        frame = wait(lambda s: s["filter"] == "WARM" and s["active"] == "false", "paused GPU redraw")
        time.sleep(.2)
        warm = channels(frame["video"])
        if mono > 4 or warm - mono < 8 or before["selection"] != frame["selection"]:
            raise RuntimeError(f"Filter did not change the same paused frame {mono=:.2f} {warm=:.2f}")
        # 17.0.0. Native decoders may emit no new image until resume. Switching
        # away and back must keep the sampled texture, selection and play intent.
        comments = tab("danmaku")
        channels(comments["video"])
        restored = tab("gl")
        if (restored["filter"] != "WARM" or restored["requested"] != "false"
                or restored["selection"] != frame["selection"] or channels(restored["video"]) < 8):
            raise RuntimeError("Lost the paused texture during a tab switch")
        control("play")
        resumed = wait(lambda s: int(s["glFrames"]) > int(frame["glFrames"]) + 3 and
                       int(s["position"]) - int(frame["position"]) > 300, "resume decoder output")
        content = paused()
        point = int(content["position"])
        transferred = tab("ads")
        if (transferred["requested"] != "false" or transferred["ad"] != "false"
                or abs(int(transferred["contentMs"]) - point) > 350):
            raise RuntimeError(f"Lost paused content at {point} when entering ads: {transferred}")
        return f"frames={resumed['glFrames']} monoDelta={mono:.2f} warmDelta={warm:.2f} adsAt={point}"

    def danmaku():
        def synchronized(d):
            return int(d["cues"]) > 0 and abs(int(d["commentsMs"]) - int(d["position"])) < 350

        wait(lambda s: int(s["position"]) > 750 and synchronized(s), "timed comments")
        before = paused()
        frozen = wait(synchronized, "pause comments")
        control("seek", .56)
        after = wait(lambda s: s["seeking"] == "false" and s["requested"] == "false"
                     and int(s["position"]) > int(before["position"]) + 2500 and synchronized(s),
                     "seek while paused")
        control("play")
        resumed = wait(lambda s: int(s["commentsMs"]) > int(after["commentsMs"]) + 500 and synchronized(s),
                       "resume comments")
        return f"paused={frozen['commentsMs']} seek={after['commentsMs']} resumed={resumed['commentsMs']}"

    def ads():
        wait(lambda s: s["ad"] == "true" and s["slot"] == "0" and s["skip"] == "false", "locked pre-roll")
        wait(lambda s: s["skip"] == "true" and 2000 <= int(s["position"]) < 6000, "skippable pre-roll")
        control("action")
        wait(lambda s: s["ad"] == "false" and s["slot"] == "1" and 250 <= int(s["position"]) < 4000,
             "return from skipped pre-roll", timeout=4)
        mid = wait(lambda s: s["ad"] == "true" and s["slot"] == "1" and int(s["first"]) >= 0
                   and int(s["contentMs"]) >= 8000, "real mid-roll")
        wait(lambda s: s["ad"] == "true" and int(s["position"]) >= 4100, "play through mid-roll")
        back = wait(lambda s: s["ad"] == "false" and s["slot"] == "2" and s["seeking"] == "false"
                    and int(s["first"]) >= 0 and abs(int(s["position"]) - int(mid["contentMs"])) < 1500,
                    "restore interrupted content")
        wait(lambda s: int(s["position"]) > int(back["position"]) + 500 and s["ad"] == "false",
             "continue content")
        return f"interrupted={mid['contentMs']} restored={back['position']}"

    model = shell("getprop", "ro.product.model").strip()
    shell("am", "force-stop", package)
    shell("am", "start", "-W", "-a", "android.intent.action.MAIN", "-c",
          "android.intent.category.LAUNCHER", "-f", "0x10200000", "-n", package + "/" + MAIN)
    choose_engine()
    failures = blocked = 0
    for mode in modes:
        try:
            home_button("open_" + mode)
            focus(EFFECTS)
            result = {"gl": gl, "danmaku": danmaku, "ads": ads}[mode]()
            print(model, engine, mode, "PASS", result, flush=True)
        except LicenseBlocked as error:
            print(model, engine, mode, "BLOCKED", error, flush=True)
            blocked += 1
        except (RuntimeError, ValueError, KeyError, ET.ParseError, subprocess.SubprocessError) as error:
            print(model, engine, mode, "FAIL", error, flush=True)
            failures += 1
        if any("mCurrentFocus" in s and package in s and EFFECTS in s
               for s in shell("dumpsys", "window").splitlines()):
            shell("input", "keyevent", "KEYCODE_BACK")
    return failures, blocked


def run(serial, package, engines, modes):
    failures = blocked = 0
    for engine in engines:
        try:
            failed, unavailable = check(serial, package, engine, modes)
            failures += failed
            blocked += unavailable
        except (RuntimeError, ValueError, KeyError, ET.ParseError, subprocess.SubprocessError) as error:
            print(serial, engine, "FAIL", error, flush=True)
            failures += len(modes)
    return failures, blocked


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True, action="append")
    parser.add_argument("--package", default="com.example.gsyvideoplayer",
                        choices=("com.example.gsyvideoplayer", "com.shuyu.gsy.demo17"))
    parser.add_argument("--engine", choices=ENGINES, action="append",
                        help="Defaults to Media3, system and IJK. Use ALI with a licensed Demo.")
    parser.add_argument("--mode", choices=MODES, action="append")
    args = parser.parse_args()
    engines = args.engine or ENGINES[:3]
    modes = args.mode or MODES
    if len(set(args.serial)) != len(args.serial):
        parser.error("List each physical device once.")
    if "gl" in modes and not shutil.which("ffmpeg"):
        parser.error("The GPU pixel comparison requires ffmpeg on PATH.")
    with concurrent.futures.ThreadPoolExecutor(len(args.serial)) as pool:
        tasks = [pool.submit(run, serial, args.package, engines, modes) for serial in args.serial]
        failures, blocked = map(sum, zip(*(task.result() for task in tasks)))
        passed = len(args.serial) * len(engines) * len(modes) - failures - blocked
        print(f"Effects checks passed={passed} failed={failures} blocked={blocked}", flush=True)
        raise SystemExit(1 if failures else 2 if blocked else 0)
