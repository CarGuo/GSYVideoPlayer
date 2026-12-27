#!/usr/bin/env python3
"""Check two local decoded signals, app gain, mute and the real AudioTrack playback head."""
import argparse
import re
import secrets
import subprocess
import time

BASE = "com.shuyu.gsy.fulltest"
READING = r"gain=(\d+) peak=(\d+) pulses=(\d+) interval=(\d+) head=(\d+)"


def verify(result):
    match = re.fullmatch("PASS " + READING + " mute=0 " + READING, result)
    if not match:
        raise RuntimeError(result)
    fields = list(map(int, match.groups()))
    for start, expected_gain, expected_ms in ((0, 250, 1000), (5, 500, 500)):
        gain, peak, pulses, interval, head = fields[start:start + 5]
        if (gain != expected_gain or not 400 < peak <= 32768 or pulses < 3
                or abs(interval - expected_ms) > 60 or head < 2100):
            raise RuntimeError("Unexpected PCM or AudioTrack measurement: " + result)


def run(serial, package):
    adb = ["adb"] + (["-s", serial] if serial else []) + ["shell"]

    def shell(*args):
        return subprocess.check_output([*adb, *args], text=True, timeout=25)

    marker = secrets.randbelow(2_000_000_000) + 1
    component = package + "/" + BASE + ".AudioOutputActivity"
    response = shell("am", "start", "-W", "-n", component, "--ei", "run", str(marker))
    if "Status: ok" not in response:
        raise RuntimeError("AudioOutputActivity did not start")
    deadline = time.monotonic() + 28
    prefix = f"GSYAudio {marker} "
    while time.monotonic() < deadline:
        time.sleep(0.4)
        output = shell("dumpsys", "activity", component, "--gsy-audio")
        for line in output.splitlines():
            if not line.strip().startswith(prefix):
                continue
            result = line.strip()[len(prefix):]
            if result != "BEGIN":
                verify(result)
                print(prefix + result, flush=True)
                return
    raise RuntimeError("No matching terminal audio receipt")


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--serial", help="Choose an authorized test device or set ANDROID_SERIAL")
    cli.add_argument("--package", default=BASE, help="Installed playback lab application ID")
    args = cli.parse_args()
    if not re.fullmatch(re.escape(BASE) + r"(?:\.[A-Za-z]\w*)*", args.package, re.ASCII):
        cli.error("Expected the playback lab application ID")
    run(**vars(args))
