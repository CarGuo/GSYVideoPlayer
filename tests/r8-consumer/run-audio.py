#!/usr/bin/env python3
"""Verify two local audio tracks using Media3 PCM and native AudioFlinger consumption."""
import argparse
import math
import re
import secrets
import subprocess
import time

BASE = "com.shuyu.gsy.fulltest"
ENGINES = ("MEDIA3", "IJK", "SYSTEM", "ALI")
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


def mixer_sample(rows, pid, uid):
    """Read only this process's one active PCM output. Reject unfamiliar dump formats."""
    # 17.0.0. AOSP services/audioflinger/Tracks.cpp, Track::appendDump.
    # Client became PID/UID on newer releases. Server is a hexadecimal
    # frame count, distinct from the writable buffer capacity and fill level.
    active = re.compile(r"\b(\d+|none)\s+yes\s+(\d+)(?:\s*/\s*(\d+))?\s+(.+)")
    found = []
    for line in rows.splitlines():
        match = active.search(line)
        if not match or int(match[2]) != pid or (match[3] and int(match[3]) != uid):
            continue
        fields = match[4].split()
        try:
            if fields[3].startswith("0x"):  # API 29+, includes port and usage
                session, fmt, rate, gain, server = 0, 4, 6, 11, 14
                if fields[15] in ("true", "false"):  # port gain / mute columns
                    if fields[15] == "true":
                        continue
                    server = 16
            elif fields[2].startswith("0x"):  # API 28
                session, fmt, rate, gain, server = 0, 3, 5, 7, 10
            else:  # API 24–27, volume shaper added in 26
                session, fmt, rate, gain = 3, 1, 7, 8
                server = 10 if re.fullmatch(r"[a-fA-F0-9]{8}", fields[10]) else 11
            hz = int(fields[rate])
            gains = [float(fields[gain]), float(fields[gain + 1])]
            if (not 8000 <= hz <= 192000 or not 1 <= int(fields[fmt], 16) <= 6
                    or not all(math.isfinite(db) and db > -90 for db in gains)
                    or not re.fullmatch(r"[a-fA-F0-9]{8}", fields[server])):
                continue
            identity = (pid, uid, match[1], int(fields[session]), hz)
            found.append((identity, int(fields[server], 16)))
        except (IndexError, ValueError):
            continue
    return found[0] if len(found) == 1 else None


class MixerWindow:
    """Require sustained consumption on one track without counting resets or seek jumps."""

    def __init__(self):
        self.key = None
        self.measured_ms = 0

    def observe(self, sample, now):
        if sample is None:
            self.key = None
            return
        key, head = sample
        if self.key == key:
            elapsed = now - self.start
            played = ((head - self.initial) & 0xffffffff) / key[-1]
            if head != self.last and self.last != self.initial and .6 * elapsed <= played <= 1.5 * elapsed:
                self.measured_ms = max(self.measured_ms, int(played * 1000))
            if played <= elapsed * 1.5 + .2:
                self.last = head
                return
        self.key, self.initial, self.last, self.start = key, head, head, now


def run(serial, package, engine):
    adb = ["adb"] + (["-s", serial] if serial else []) + ["shell"]

    def shell(*args):
        return subprocess.check_output([*adb, *args], text=True, timeout=25)

    marker = secrets.randbelow(2_000_000_000) + 1
    component = package + "/" + BASE + ".AudioOutputActivity"
    # A previous run keeps its terminal receipt visible for five seconds.
    # Start a fresh test process so a reused top Activity cannot consume the new intent.
    response = shell("am", "start", "-S", "-W", "-n", component, "--ei", "run", str(marker),
                     "--es", "engine", engine)
    if "Status: ok" not in response:
        raise RuntimeError("AudioOutputActivity did not start")
    deadline = time.monotonic() + 28
    prefix = f"GSYAudio {marker} "
    windows = {1: MixerWindow(), 2: MixerWindow()}
    while time.monotonic() < deadline:
        time.sleep(0.4)
        output = shell("dumpsys", "activity", component, "--gsy-audio")
        for line in output.splitlines():
            if not line.strip().startswith(prefix):
                continue
            result = line.strip()[len(prefix):]
            if result == "BEGIN":
                continue
            if engine == "MEDIA3":
                verify(result)
                print(engine, prefix + result, flush=True)
                return True
            if engine == "ALI" and result == "BLOCKED ALI license":
                print(result, flush=True)
                return False
            if result == "COMPLETE " + engine:
                measured = [window.measured_ms for window in windows.values()]
                if min(measured) < 2100:
                    raise RuntimeError(f"{engine}: insufficient AudioFlinger evidence in ms {measured}")
                print(f"{engine} PASS mixer_ms={measured}", flush=True)
                return True
            match = re.fullmatch(r"MEASURE " + engine + r" ([12]) ([1-9]\d*) ([1-9]\d*)", result)
            if not match:
                raise RuntimeError(f"{engine}: {result}")
            phase, pid, uid = map(int, match.groups())
            # Filter on device. Never store or print another app's audio state.
            pattern = rf"yes[[:space:]]+{pid}([[:space:]]*\/[[:space:]]*{uid})?[[:space:]]"
            rows = shell(f"dumpsys media.audio_flinger | sed -nE '/{pattern}/p'")
            windows[phase].observe(mixer_sample(rows, pid, uid), time.monotonic())
    raise RuntimeError("No matching terminal audio receipt")


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--serial", help="Choose an authorized test device or set ANDROID_SERIAL")
    cli.add_argument("--package", default=BASE, help="Installed playback lab application ID")
    cli.add_argument("--engine", choices=ENGINES, action="append", help="Repeat to select engines (default: all)")
    args = cli.parse_args()
    if not re.fullmatch(re.escape(BASE) + r"(?:\.[A-Za-z]\w*)*", args.package, re.ASCII):
        cli.error("Expected the playback lab application ID")
    failed = blocked = False
    for engine in args.engine or ENGINES:
        try:
            if not run(args.serial, args.package, engine):
                blocked = True
        except (RuntimeError, subprocess.SubprocessError) as error:
            failed = True
            print(f"{engine} FAIL {error}", flush=True)
    raise SystemExit(1 if failed else 2 if blocked else 0)
