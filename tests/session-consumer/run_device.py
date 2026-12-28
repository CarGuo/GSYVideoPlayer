#!/usr/bin/env python3
"""17.0.0: replay a standalone R8 build on one or more named, connected devices."""
import argparse
import concurrent.futures
import contextlib
import csv
from pathlib import Path
import re
import secrets
import subprocess
import sys
import time

HERE = Path(__file__).resolve().parent
PACKAGE = "com.shuyu.gsy.sessioncheck"
ACTIVITY = PACKAGE + "/.CheckActivity"
COMMON = ("local", "cancel", "mp4", "redirect", "cache", "hls", "live", "tracks", "offline")
MATRIX = {
    "system": COMMON + ("rtsp_udp",),
    "ijk": COMMON + ("rtsp", "rtmp"),
    "media3": COMMON + ("rtsp", "dash", "rtmp"),
    "ali": COMMON + ("rtsp", "rtmp"),
}
PORTS = {"rtsp": 18745, "rtmp": 18746}
DEVICE_ONLY = {"local", "tracks", "rtsp_udp"}


@contextlib.contextmanager
def fixtures(scenarios):
    needed = {PORTS.get(name, 18747) for name in scenarios if name not in DEVICE_ONLY}
    if not needed:
        yield {}
        return
    # Each invocation owns its host ports. The Android package has fixed loopback URLs.
    command = [sys.executable, "-B", str(HERE / "fixtures/serve.py"),
               "--http-port", "0", "--rtmp-port", "0", "--rtsp-port", "0"]
    with subprocess.Popen(command, text=True, stdout=subprocess.PIPE) as process:
        try:
            line = process.stdout.readline()
            ready = re.match(r"READY http://127\.0\.0\.1:(\d+)/ rtmp://127\.0\.0\.1:(\d+)/live/test "
                             r"RTSP host port (\d+) ", line)
            if not ready:
                raise RuntimeError("Local media fixtures did not start")
            ports = dict(zip((18747, 18746, 18745), ready.groups()))
            yield {n: ports[n] for n in needed}
            if process.poll() is not None:
                raise RuntimeError("Local media fixtures stopped during playback")
        finally:
            if process.poll() is None:
                process.terminate()
                process.wait(timeout=15)


def read_results(dump, run, backend, scenario):
    """Read only our Activity's fixed-format receipt, never arbitrary logcat or headers."""
    prefix = f"GSY17Check {run} {backend} {scenario} "
    rows = [line[len(prefix):] for line in dump.splitlines() if line.startswith(prefix)]
    if not rows or rows[0] != "BEGIN":
        return None
    result = rows[-1]
    if result.startswith("FAIL "):
        if backend == "ali" and result.endswith(" code=1342242816"):
            return "BLOCKED", "LICENSE_ERROR_INVALID 1342242816"
        return "FAIL", result[5:]
    if not result.startswith("PASS "):
        return None
    if scenario != "cancel" and not any(row.startswith("PIXELS ") for row in rows):
        return "FAIL", "no confirmed video pixels"
    if scenario not in ("cancel", "offline", "live", "rtmp", "rtsp", "rtsp_udp") and not any(
            row.startswith("RATE ") for row in rows):
        return "FAIL", "missing measured 1.5x playback rate"
    if scenario == "cache" and "CACHE normal replay originDelta=0" not in rows:
        return "FAIL", "ordinary cache replay with zero HTTP requests was not confirmed"
    if scenario == "cache" and "CACHE offline replay" not in rows:
        return "FAIL", "cache was not replayed offline"
    if scenario == "tracks" and "CHANGED audio" not in rows:
        return "FAIL", "no confirmed audio change"
    if scenario == "offline" and result != "PASS offline hit and changed account rejected":
        return "FAIL", "offline isolation was not confirmed"
    return "PASS", result[5:]


def run_device(serial, index, backend, scenarios, ports, apk):
    def adb(*args, timeout=15):
        call = subprocess.run(["adb", "-s", serial, *args], text=True, capture_output=True, timeout=timeout)
        if call.returncode:
            raise RuntimeError(f"adb {args[0]} failed on device {index}")
        return call.stdout

    def test(name):
        # Independent trials, even when two devices start in the same millisecond.
        run = secrets.randbelow(2_147_483_646) + 1
        adb("shell", "am", "force-stop", PACKAGE)
        started = adb("shell", "am", "start", "-W", "-n", ACTIVITY, "--es", "scenario",
                      name, "--ei", "run", str(run))
        if "Status: ok" not in started:
            return "FAIL", "cannot start test Activity"
        until = time.monotonic() + 36
        while time.monotonic() < until:
            time.sleep(.45)
            dump = adb("shell", "dumpsys", "activity", ACTIVITY, "--gsy-results")
            result = read_results(dump, run, backend, name)
            if result:
                return result
            if not adb("shell", "pidof", PACKAGE).strip():
                return "FAIL", "process exited"
            if re.search(rf"(?m)^GSY17Check {run} (?!{backend} )", dump):
                return "FAIL", "installed app uses a different backend"
        return "FAIL", "no terminal receipt"

    model = adb("shell", "getprop", "ro.product.model").strip()
    label = f"{index} {model}"
    rows = []
    with contextlib.ExitStack() as stack:
        for device, host in ports.items():
            # Never overwrite an existing developer reverse mapping.
            remote = "tcp:" + str(device)
            adb("reverse", "--no-rebind", remote, "tcp:" + host)
            stack.callback(adb, "reverse", "--remove", remote)
        if apk:
            install = adb("install", "-r", "-t", str(apk), timeout=150)
            if "Success" not in install:
                raise RuntimeError(f"Installation failed on device {index}")
        stack.callback(adb, "shell", "am", "force-stop", PACKAGE)
        for scenario in scenarios:
            status, detail = test(scenario)
            rows.append((label, backend, scenario, status, detail))
            print(*rows[-1], flush=True)
    return rows


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--serial", action="append", required=True, help="adb serial, repeat for multiple devices")
    cli.add_argument("--backend", choices=MATRIX, required=True)
    cli.add_argument("--scenario", action="append", choices=sorted(set(sum(MATRIX.values(), ()))),
                     help="repeat to select specific fixtures")
    cli.add_argument("--install", action="store_true", help="install this module's current release APK first")
    cli.add_argument("--report", type=Path, help="write CSV containing device model, not serial number")
    args = cli.parse_args()
    if len(set(args.serial)) != len(args.serial):
        cli.error("each device must be listed only once")
    apk = None
    if args.install:
        files = list((HERE / "build/outputs/apk/release").glob("*.apk"))
        if len(files) != 1:
            cli.error("Build the requested :session-consumer:assembleRelease first")
        apk = files[0]
    scenarios = args.scenario or MATRIX[args.backend]
    with fixtures(scenarios) as ports, concurrent.futures.ThreadPoolExecutor(len(args.serial)) as pool:
        futures = [pool.submit(run_device, serial, i, args.backend, scenarios, ports, apk)
                   for i, serial in enumerate(args.serial, 1)]
        rows = [row for result in futures for row in result.result()]
    if args.report:
        args.report.parent.mkdir(parents=True, exist_ok=True)
        with args.report.open("w", encoding="utf-8-sig", newline="") as stream:
            writer = csv.writer(stream)
            writer.writerow(("device", "engine", "scenario", "status", "detail"))
            writer.writerows(rows)
    states = {row[3] for row in rows}
    return 1 if "FAIL" in states else 2 if "BLOCKED" in states else 0


if __name__ == "__main__":
    sys.exit(main())
