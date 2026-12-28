#!/usr/bin/env python3
"""17.0.0. Device acceptance for the five media examples. No paid services required."""
import argparse
import concurrent.futures
import contextlib
import http.server
from pathlib import Path
import re
import statistics
import subprocess
import sys
import threading
import time
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parent
sys.path.insert(0, str(ROOT / "session-consumer" / "fixtures"))
from origin import Request
from device_pixels import sample_rgb

MAIN = "com.example.gsyvideoplayer.MainActivity"
MEDIA = "com.example.gsyvideoplayer.session.media.MediaActivity"
MODES = ("source", "subtitles", "tracks", "codec", "cache")
ENGINES = ("MEDIA3", "SYSTEM", "IJK", "ALI")


class LicenseBlocked(RuntimeError):
    pass


@contextlib.contextmanager
def local_movie(adb):
    # Only the test movie is served, on loopback and a fresh reverse port.
    with http.server.ThreadingHTTPServer(("127.0.0.1", 0), Request) as server:
        server.movie = ROOT.parent / "app/src/main/res/raw/test.mp4"
        server.root = ROOT / "session-consumer" / "fixtures"
        thread = threading.Thread(target=server.serve_forever, daemon=True)
        thread.start()
        port = adb("reverse", "tcp:0", "tcp:" + str(server.server_port)).strip()
        if not port.isdigit():
            server.shutdown()
            raise RuntimeError("adb reverse did not allocate a port")
        try:
            yield f"http://127.0.0.1:{port}/test.mp4"
        finally:
            adb("reverse", "--remove", "tcp:" + port)
            server.shutdown()
            thread.join(timeout=2)


def check(serial, package, mode, engine):
    def adb(*args):
        return subprocess.check_output(["adb", "-s", serial, *map(str, args)], text=True, timeout=20)

    def shell(*args):
        return adb("shell", *args)

    model = shell("getprop", "ro.product.model").strip() + "/" + engine + "/" + mode
    width, height = map(int, re.findall(r"(\d+)x(\d+)", shell("wm", "size"))[-1])

    def tree():
        for _ in range(3):
            data = adb("exec-out", "uiautomator", "dump", "/dev/tty")
            if "<hierarchy" in data and "</hierarchy>" in data:
                root = ET.fromstring(data[data.index("<hierarchy"):data.index("</hierarchy>") + len("</hierarchy>")])
                return [n for n in root.iter("node") if n.get("package") == package]
            time.sleep(.25)
        raise RuntimeError("No application controls visible")

    def tap(x, y):
        shell("input", "tap", x, y)
        time.sleep(.25)

    def choose(tag, index=0, scroll=False):
        for _ in range(6 if scroll else 2):
            items = [n for n in tree() if n.get("resource-id") in (package + ":id/" + tag, "android:id/" + tag)
                     or n.get("class") == tag]
            if len(items) > index:
                a, b, c, e = map(int, re.findall(r"\d+", items[index].get("bounds")))
                if e - b >= 24:
                    tap((a+c)//2, (b+e)//2)
                    return
            if scroll:
                shell("input", "swipe", width//2, height*3//4, width//2, height//4, 320)
                time.sleep(.5)
        raise RuntimeError(f"Missing control {tag} at {index}")

    def snapshot():
        raw = shell("dumpsys", "activity", package + "/" + MEDIA, "--gsy-media")
        line = next((s for s in raw.splitlines() if s.startswith("GSYMedia ")), "")
        d = dict(re.findall(r"(\w+)=([^ ]+)", line))
        if d.get("license", "0") != "0":
            raise LicenseBlocked(f"{model} rejected license {d['license']}")
        if d.get("failed") == "true" or d.get("storageFailed") == "true":
            raise RuntimeError(f"{model} {d}")
        return d, dict((id_, (int(x), int(y))) for id_, x, y in re.findall(r"GSYButton media_(\w+) (\d+) (\d+)", raw))

    def wait(condition, label, timeout=15):
        until = time.monotonic() + timeout
        while True:
            d, _ = snapshot()
            if d and d["mode"] == mode.upper() and d["engine"] == engine and condition(d):
                return d
            if time.monotonic() > until:
                raise RuntimeError(f"{label} timed out {d}")
            time.sleep(.15)

    def press(name):
        # Wait for the activity transition, insets and asynchronous status text to settle.
        # A tap during the launch animation may be dropped or land on the next row.
        last = None
        for i in range(8):
            d, controls = snapshot()
            if name in controls and controls[name] == last:
                return tap(*last)
            last = controls.get(name)
            if i == 2 and last is None:
                shell("input", "swipe", width//2, height*4//5, width//2, height//2, 240)
            time.sleep(.35)
        raise RuntimeError(f"Missing or disabled button {name}, visible {list(controls)} {d}")

    def pixels(data):
        rect = [int(n) for n in data['pixels'].split(',') if n.isdigit()]
        if len(rect) != 4:
            raise RuntimeError('Video output not visible')
        l, t, r, b = rect
        w, h = (r-l)//3, min((b-t)//4, (r-l)//6)
        frame = sample_rgb(["adb", "-s", serial], (l+r-w)//2, (t+b-h)//2, w, h)
        if len(frame) != 80 * 45 * 3 or statistics.pstdev(frame) < 10:
            raise RuntimeError('No visible video pixels')

    def playing(d):
        return d["active"] == d["ready"] == "true" and int(d["frameMs"]) >= 0

    shell("am", "force-stop", package)
    shell("am", "start", "-W", "-n", package + "/" + MAIN)
    if engine != "MEDIA3":
        choose("open_engine", scroll=True)
        choose("android.widget.CheckedTextView", ENGINES.index(engine))
        if engine == "ALI":
            choose("button1")
    choose("open_" + mode, scroll=True)
    first = wait(lambda d: mode == "cache" or playing(d), "launch")
    if mode != "cache":
        pixels(wait(lambda d: playing(d) and int(d["position"]) > 450, "visible first frame"))
    if mode == "source":
        before = wait(lambda d: int(d["position"]) > 900, "advance before switching")
        press("samples")
        choose("text1", 1)
        after = wait(lambda d: d["session"] != first["session"] and playing(d)
                     and d["seeking"] == "false", "switch sample")
        if int(after["position"]) < int(before["position"]) - 500:
            raise RuntimeError(f"Offset lost {before} {after}")
    elif mode == "subtitles":
        wait(lambda d: d["captions"] == "VTT" and int(d["cues"]) > 0, "WebVTT")
        press("srt")
        wait(lambda d: d["captions"] == "SRT" and int(d["cues"]) > 0, "SRT")
        press("caption_toggle")
        wait(lambda d: d["cues"] == "0", "disable captions")
        press("caption_toggle")
        wait(lambda d: int(d["cues"]) > 0 and playing(d), "restore captions")
    elif mode == "tracks":
        initial = wait(lambda d: int(d["audio"]) >= 2 and int(d["selected"]) >= 0, "two audio tracks")
        if initial["muted"] != "false":
            raise RuntimeError("Audio track sample unexpectedly muted")
        other = 1 if initial["selected"] == "0" else 0
        press("audio")
        choose("android.widget.CheckedTextView", other)
        wait(lambda d: int(d["selected"]) == other and playing(d), "confirm selected audio")
    elif mode == "codec":
        if engine == "SYSTEM":
            if "decoder" in snapshot()[1] or first["codec"] != "DEFAULT":
                raise RuntimeError("Unexpected manual codec control")
        else:
            for i, name in [(2, "PREFER_SOFTWARE"), (1, "PREFER_HARDWARE"), (2, "PREFER_SOFTWARE")]:
                press("decoder")
                choose("android.widget.CheckedTextView", i)
                # Observe the chosen codec and active session atomically. Screenshot
                # encoding can outlast the final frames of the local test clip.
                first = wait(lambda d: d["codec"] == name and d["session"] != first["session"]
                             and d.get("decoderName", "pending") != "pending" and playing(d),
                             "actual video decoder for " + name)
                pixels(first)
                decoder = first["decoderName"].lower()
                # IJK reports "MediaCodec, <component>" as two fields. A
                # MediaCodec backed by c2.android is still a software decoder.
                component = decoder.rsplit("/", 1)[-1].lstrip("_ ")
                software = ("avcodec" in decoder or "ffmpeg" in decoder or
                            component.startswith(("c2.android.", "omx.google.", "c2.google.")))
                if not software and not component.startswith(("c2.", "omx.")):
                    raise RuntimeError(f"No verified decoder component for {name}: {decoder}")
                if software != (name == "PREFER_SOFTWARE"):
                    raise RuntimeError(f"{name} opened {decoder}")
                print(model, name, decoder, flush=True)
    else:
        with local_movie(adb) as url:
            press("url")
            choose("android.widget.EditText")
            shell("input", "text", url)
            choose("button1")
            press("download")
            wait(lambda d: d["storage"] == "READY" and d["operation"] == "null", "download", timeout=45)
            print(model, "download confirmed", flush=True)
        # No server and no route from this point. A fallback to the network must fail.
        press("inspect")
        wait(lambda d: d["storage"] == "READY" and d["operation"] == "null", "offline verification")
        press("offline")
        pixels(wait(lambda d: d["offline"] == "true" and playing(d) and int(d["position"]) > 700, "offline playback"))
        print(model, "origin stopped, offline playback confirmed", flush=True)
        press("remove")
        choose("button1")
        wait(lambda d: d["storage"] == "MISSING" and d["operation"] == "null", "remove test movie")
    shell("input", "keyevent", "KEYCODE_BACK")
    print(model, "PASS", flush=True)


def run(serial, args):
    failed = blocked = 0
    for engine in args.engine or ENGINES:
        for mode in args.mode or MODES:
            try:
                check(serial, args.package, mode, engine)
            except LicenseBlocked as exc:
                print("BLOCKED", exc, flush=True)
                blocked += 1
            except (RuntimeError, subprocess.SubprocessError, ET.ParseError, ValueError) as exc:
                print(engine, mode, "FAIL", exc, flush=True)
                failed += 1
    return failed, blocked


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", action="append", required=True)
    parser.add_argument("--package", default="com.example.gsyvideoplayer",
                        choices=("com.example.gsyvideoplayer", "com.shuyu.gsy.demo17"))
    parser.add_argument("--engine", action="append", choices=ENGINES)
    parser.add_argument("--mode", action="append", choices=MODES)
    args = parser.parse_args()
    if len(set(args.serial)) != len(args.serial):
        parser.error("Each serial must be unique.")
    with concurrent.futures.ThreadPoolExecutor(len(args.serial)) as pool:
        results = [pool.submit(run, serial, args) for serial in args.serial]
        failures, blocks = map(sum, zip(*(f.result() for f in results)))
        print(f"Media checks failed={failures} blocked={blocks}")
        raise SystemExit(1 if failures else 2 if blocks else 0)
