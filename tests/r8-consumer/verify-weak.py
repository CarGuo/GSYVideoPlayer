#!/usr/bin/env python3
"""16.0.0. Correlate the independent loopback origin and the device. Never infer injection from PASS."""
import argparse
from pathlib import Path
import re


def require(ok, message):
    if not ok:
        raise ValueError(message)


def verify(origin, client, repeated, http_hook=False, changed=False, direct_error=False, loop_on_error=False):
    marker = re.match(r"HOST (\d+) ", client)
    require(marker, "Missing launch record")
    run = marker[1]
    rows = [line.split() for line in client.splitlines() if line.startswith(run + " ")]
    require(rows and len({row[1] for row in rows}) == 1, "Missing or changed player process")
    require(rows[0][3] == "BEGIN" and sum(row[3] == "BEGIN" for row in rows) == 1, "Invalid start")
    mode = rows[0][4].removeprefix("mode=")
    require(mode in ("broken", "slow", "hls", "dash"), "Expected a weak HTTP fixture")
    events = [row[3] for row in rows]
    ticks = [int(row[2]) for row in rows]
    # HEALTH uses the tick entry time, PLAY is stamped later within that same tick.
    for health in (False, True):
        series = [t for t, e in zip(ticks, events) if (e == "HEALTH") == health]
        require(series == sorted(series), "Out-of-order device events")
    sequence = [e for e in events if e != "HEALTH"]
    expected = ["BEGIN"]
    negative = repeated or changed or direct_error
    if negative:
        require(mode == "broken" and rows[0][5] == "engine=0", "Expected a broken IJK stream")
    if http_hook or repeated or changed:
        require(mode in ("broken", "slow") and rows[0][5] == "engine=0"
                and [row[4:] for row in rows if row[3] == "TRANSPORT"] == [["ijkhttphook"]],
                "Missing IJK hook in this run")
        expected.append("TRANSPORT")
    if loop_on_error:
        require(negative and [r[4:] for r in rows if r[3] == "LOOPING"] == [["enabled"]],
                "Loop-on-error needs a negative test with looping enabled")
        expected.append("LOOPING")
    expected.append("PLAY")
    expected.extend(["FAIL"] if negative else ["PAUSE", "RESUME", "RECOVERED", "PASS"])
    require(sequence == expected and events[-1] == expected[-1], "Incomplete playback sequence")
    require(rows[events.index("PLAY")][4] == rows[0][5], "Engine changed during playback")
    requests = [line.split() for line in origin.splitlines() if len(line.split()) > 2
                and line.split()[1] == run]

    def find(event):
        return [row for row in requests if row[2] == event]

    get = find("GET")
    require(get and all(r[3] == mode for r in get), "Missing or mismatched requests")
    # 16.0.0. Compare elapsed durations only. Host and phone clocks have different epochs.
    def check_duration(server_event, device_event):
        elapsed = ticks[events.index(device_event)] - ticks[0]
        needed = round((float(server_event[0]) - float(get[0][0])) * 1000)
        require(0 < needed <= elapsed + 2, "Device result predates the injected fault")

    require(len(find("THROTTLE")) == 1 and find("OUTAGE"), "Missing or repeated fault start")
    throttle, = find("THROTTLE")
    outage = find("OUTAGE")[0]
    require(requests.index(get[0]) < requests.index(throttle) < requests.index(outage)
            and float(get[0][0]) <= float(throttle[0]), "Out-of-order fault injection")
    require(float(outage[0]) - float(throttle[0]) >= 4.9, "Throttle too short")
    if mode == "broken":
        require(len(find("TRUNCATE")) == 1, "Expected one initial truncation")
        cut, = find("TRUNCATE")
        require(requests.index(outage) < requests.index(cut), "Truncation before outage")
        # 16.0.0. Identical GET lines can share a timestamp. Count each event
        # after the cut, even if its text matches an earlier request.
        resumed = [row for row in requests[requests.index(cut) + 1:] if row[2] == "GET"]
        offset = int(outage[3].split("=")[1])
        if not direct_error:
            require(resumed and offset > 0 and resumed[0][-1].startswith(str(offset) + "-"),
                    "No request at the exact interrupted offset")
        if negative:
            # 16.0.0: prove which response failed and distinguish IJK's own
            # terminal callback from a later manager timeout or automatic replay.
            require(not find("RECOVER") and len(resumed) == (0 if direct_error else 1),
                    "Unexpected additional request or recovery")
            require(len(find("TRUNCATE_RETRY")) == int(repeated)
                    and len(find("CHANGED_ETAG")) == int(changed), "Wrong range fault")
            if direct_error:
                check_duration(cut, "FAIL")
            else:
                retry, = find("CHANGED_ETAG" if changed else "TRUNCATE_RETRY")
                require(requests.index(resumed[0]) < requests.index(retry) and retry[3] == outage[3],
                        "No matching fault on the range retry")
                check_duration(retry, "FAIL")
            require(re.fullmatch(r"reason=engine--?\d+--?\d+", rows[-1][4]),
                    "Expected playback onError, not a test timeout")
            require(0 < ticks[-1] - ticks[0] < 40000, "Unbounded failure")
            require(rows[-1][4] != "reason=engine--192--192",
                    "The manager timed out before IJK reported the error")
            return ("Verified " + ("no retry" if direct_error else "one failed retry")
                    + " and terminal engine error")
    require(not negative and not find("TRUNCATE_RETRY") and not find("CHANGED_ETAG"), "Wrong fault mode")
    require(find("RECOVER"), "No server recovery")
    recovery = find("RECOVER")[0]
    require(float(recovery[0]) - float(outage[0]) >= 4.5, "Outage too short")
    check_duration(recovery, "RECOVERED")
    pause, resume = (rows[events.index(e)] for e in ("PAUSE", "RESUME"))
    position = int(pause[4].removeprefix("position="))
    require(position > 11000 and int(resume[2]) - int(pause[2]) >= 2000
            and 0 <= int(resume[4].removeprefix("delta=")) <= 500,
            "Background playback was not paused")
    result = dict(item.split("=", 1) for item in rows[events.index("RECOVERED")][4:])
    require(int(result["newFrames"]) >= 2 and int(result["position"]) > max(15000, position + 500),
            "Missing post-resume video")
    return "Verified injection and playback recovery"


if __name__ == "__main__":
    cli = argparse.ArgumentParser()
    cli.add_argument("origin", type=Path)
    cli.add_argument("client", type=Path)
    fault = cli.add_mutually_exclusive_group()
    fault.add_argument("--truncate-retries", action="store_true")
    fault.add_argument("--change-etag", action="store_true")
    fault.add_argument("--direct-error", action="store_true", help="Require a terminal IJK error without retry")
    cli.add_argument("--loop-on-error", action="store_true", help="Require looping and a native error callback")
    cli.add_argument("--http-hook", action="store_true", help="Require the IJK hook in the selected run")
    args = cli.parse_args()
    if args.direct_error and args.http_hook:
        cli.error("Direct playback cannot use the HTTP hook")
    print(verify(args.origin.read_text(), args.client.read_text(), args.truncate_retries, args.http_hook,
                 args.change_etag, args.direct_error, args.loop_on_error))
