#!/usr/bin/env python3
"""Run a single already installed minified lab build. Record only its dedicated log lines."""
import argparse
import re
import subprocess
import time
import secrets

PACKAGE = "com.shuyu.gsy.fulltest"
ADB = ["adb"]


def shell(*cmd):
    return subprocess.check_output([*ADB, "shell", *cmd], text=True, timeout=20).strip()


def run(mode, engine, count, seconds, cold=False, video_only=False, http_hook=False, loop_on_error=False, package=PACKAGE):
    if cold:
        shell("am", "force-stop", package)
    marker = secrets.randbelow(2000000000) + 1
    timeout = {"bench": 15 + 10 * count, "switch": seconds + 70, "loop": seconds + 60}.get(mode, 80)
    launch = shell("am", "start", "-W", "-n", package + "/" + PACKAGE + ".LabActivity",
                   "--es", "mode", mode, "--ei", "engine", str(engine),
                   "--ei", "run", str(marker), "--ei", "count", str(count),
                   "--ei", "seconds", str(seconds), "--ez", "videoOnly", str(video_only).lower(),
                   "--ez", "httpHook", str(http_hook).lower(),
                   "--ez", "loopOnError", str(loop_on_error).lower())
    if "Status: ok" not in launch:
        raise RuntimeError("Launch failed")
    print("HOST", marker, "cold" if cold else "reuse",
          next((s for s in launch.splitlines() if "TotalTime:" in s), "launch=unknown"), flush=True)
    deadline = time.monotonic() + timeout
    seen = []
    total = 0
    pid = None
    heartbeat = time.monotonic()
    while time.monotonic() < deadline:
        time.sleep(15 if mode in ("loop", "switch") and seconds >= 120 else 2)
        if time.monotonic() - heartbeat > 80:
            raise RuntimeError("No heartbeat from playback")
        running = shell("pidof", package).split()
        if not running or (pid is not None and pid not in running):
            raise RuntimeError("Playback process exited")
        content = shell("content", "read", "--uri", f"content://{package}.results/last")
        lines = [s for s in content.splitlines() if s.startswith(str(marker) + " ")]
        if lines[:len(seen)] != seen:
            raise RuntimeError("The measurement was replaced")
        for line in lines[len(seen):]:
            match = re.fullmatch(r"(\d+) (\d+) (\d+) (.*)", line)
            if not match:
                raise RuntimeError("Invalid measurement")
            if pid is None:
                expected = f"BEGIN mode={mode} engine={engine} seconds={seconds} count={count} videoOnly={str(video_only).lower()}"
                if match[4] != expected:
                    raise RuntimeError("Measurement does not match launch")
                pid = match[2]
            elif match[4].startswith("BEGIN "):
                raise RuntimeError("Duplicate launch")
            if pid != match[2] or pid not in running:
                raise RuntimeError("Unexpected process replacement")
            print(line, flush=True)
            heartbeat = time.monotonic()
            event = match[4]
            if event.startswith("SAMPLE "):
                if f"index={total} " not in event:
                    raise RuntimeError("Non-consecutive sample")
                total += 1
            if event.startswith("FAIL "):
                raise RuntimeError(event)
            if event.startswith("PASS all"):
                if line != lines[-1] or pid not in shell("pidof", package).split():
                    raise RuntimeError("Invalid terminal result")
                if mode == "bench" and total != count:
                    raise RuntimeError(f"Only {total}/{count} samples received")
                return
        seen = lines
    raise RuntimeError("No result before deadline")


if __name__ == "__main__":
    cli = argparse.ArgumentParser()
    cli.add_argument("--serial", help="Choose one authorized test device, or use ANDROID_SERIAL")
    cli.add_argument("--package", default=PACKAGE, help="Installed lab application ID")
    cli.add_argument("mode", choices=["bench", "switch", "loop", "slow", "broken", "hls", "dash", "rtsp", "redirect"])
    cli.add_argument("--engine", type=int, choices=[0, 1, 2], default=0)
    cli.add_argument("--seconds", type=int, default=120)
    cli.add_argument("--count", type=int, default=1)
    cli.add_argument("--cold", action="store_true", help="Stop only the installed GSY test package before launch")
    cli.add_argument("--video-only", action="store_true", help="Diagnostic IJK loop without audio decoding")
    cli.add_argument("--http-hook", action="store_true", help="Use the IJK HTTP retry hook for progressive MP4")
    cli.add_argument("--loop-on-error", action="store_true", help="Check that a broken IJK stream cannot restart as normal EOF")
    args = cli.parse_args()
    if not re.fullmatch(r"com\.shuyu\.gsy\.fulltest(?:\.[A-Za-z]\w*)*", args.package, re.ASCII):
        cli.error("Expected the test application ID, optionally followed by a test suffix")
    if args.serial:
        ADB += ["-s", args.serial]
    del args.serial
    if args.loop_on_error and (args.engine != 0 or args.mode != "broken"):
        cli.error("--loop-on-error requires broken mode with IJK")
    if args.http_hook and (args.engine != 0 or args.mode not in ("slow", "broken")):
        cli.error("--http-hook is only valid for slow/broken with IJK")
    if args.video_only and (args.mode != "loop" or args.engine != 0):
        cli.error("--video-only compares IJK loop runs only")
    if not 1 <= args.count <= 200 or not 10 <= args.seconds <= 43200:
        cli.error("Use 1..200 samples and 10..43200 seconds")
    run(**vars(args))
