#!/usr/bin/env python3
"""Serve only the project MP4 and optional remuxed HLS on loopback. No external requests."""
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from threading import Lock
import argparse
import re
import time

ASSET = Path(__file__).resolve().parents[2] / "app/src/main/res/raw/test.mp4"
VIDEO = ASSET.read_bytes()
LOCK = Lock()
JOBS = {}
TRUNCATED = set()


def event(run, text):
    print(f"{time.time():.3f} {run} {text}", flush=True)


def pace(run, mode, sent):
    # 640 KiB startup burst, then 32 KiB/s for 5 s, then 5 s without bytes.
    # A range reconnect must not bypass or restart this outage.
    if sent is None:  # Manifest, init segment or a separate DASH audio track.
        return False
    with LOCK:
        if run not in JOBS:
            if sent < 640 * 1024:
                return False
            JOBS[run] = time.monotonic()
            event(run, f"THROTTLE offset={sent}")
        elapsed = time.monotonic() - JOBS[run]
    if elapsed < 5:
        time.sleep(0.125)
        return False
    if elapsed < 10:
        event(run, f"OUTAGE offset={sent}")
        if mode == "broken":
            with LOCK:
                if run not in TRUNCATED:
                    TRUNCATED.add(run)
                    event(run, "TRUNCATE")
                    return True
        time.sleep(max(0, 10 - elapsed))
        event(run, "RECOVER")
    return False


class Origin(BaseHTTPRequestHandler):
    def log_message(self, *_):
        pass

    def do_HEAD(self):
        self.do_GET()

    def do_GET(self):
        m = re.fullmatch(r"/(slow|broken|hls|dash)/(\d+)/([a-z0-9.-]+)", self.path)
        if not m:
            self.send_error(404)
            return
        mode, run, leaf = m.groups()
        if leaf == "video.mp4":
            data, mime, base = VIDEO, "video/mp4", 0
        elif mode in ("hls", "dash") and leaf in SEGMENTS:
            data, mime, base = SEGMENTS[leaf]
        else:
            self.send_error(404)
            return
        byte_range = self.headers.get("Range")
        start, end = 0, len(data) - 1
        if byte_range:
            match = re.fullmatch(r"bytes=(\d+)-(\d*)", byte_range)
            if not match:
                self.send_error(400)
                return
            start = int(match[1])
            if match[2]:
                end = min(end, int(match[2]))
            if start > end:
                self.send_response(416)
                self.send_header("Content-Range", f"bytes */{len(data)}")
                self.end_headers()
                return
        event(run, f"{self.command} {mode} {leaf} {start}-{end}")
        self.send_response(206 if byte_range else 200)
        if byte_range:
            self.send_header("Content-Range", f"bytes {start}-{end}/{len(data)}")
        self.send_header("Accept-Ranges", "bytes")
        self.send_header("Content-Length", str(end - start + 1))
        self.send_header("Content-Type", mime)
        # 16.0.0: change only the validator. Identical lengths and valid MP4 bytes
        # prevent a decoder failure from masquerading as an identity check.
        with LOCK:
            changed = args.change_etag and mode == "broken" and run in TRUNCATED
        if changed:
            event(run, f"CHANGED_ETAG offset={start}")
        self.send_header("ETag", f'"replacement-{leaf}"' if changed else f'"fixture-{leaf}"')
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        if self.command == "HEAD":
            return
        # 16.0.0: a range response that delivers no bytes must not loop forever.
        if args.truncate_retries and mode == "broken":
            with LOCK:
                if run in TRUNCATED:
                    event(run, f"TRUNCATE_RETRY offset={start}")
                    self.close_connection = True
                    return
        try:
            for pos in range(start, end + 1, 4096):
                if pace(run, mode, None if base is None else base + pos):
                    self.close_connection = True
                    return
                self.wfile.write(data[pos:min(end + 1, pos + 4096)])
            event(run, f"END {leaf} {end}")
        except (BrokenPipeError, ConnectionResetError):
            event(run, f"CLIENT_CLOSED {leaf}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--port", type=int, default=18744)
    fault = parser.add_mutually_exclusive_group()
    fault.add_argument("--truncate-retries", action="store_true",
                        help="For broken MP4, also terminate every subsequent response before its body")
    fault.add_argument("--change-etag", action="store_true",
                       help="Return a different strong ETag on the broken MP4 range retry")
    parser.add_argument("--hls-dir", type=Path)
    parser.add_argument("--dash-dir", type=Path)
    args = parser.parse_args()
    SEGMENTS = {}
    if args.dash_dir:
        SEGMENTS["index.mpd"] = ((args.dash_dir / "index.mpd").read_bytes(), "application/dash+xml", None)
        # ffmpeg -map 0, stream 0 is video. Throttle the video adaptation only.
        offset = 0
        for path in sorted(args.dash_dir.glob("*-stream*.m4s")):
            payload = path.read_bytes()
            video = path.name.startswith("chunk-stream0-")
            SEGMENTS[path.name] = (payload, "video/iso.segment" if "stream0" in path.name else "audio/iso.segment",
                                   offset if video else None)
            if video:
                offset += len(payload)
    if args.hls_dir:
        SEGMENTS["index.m3u8"] = ((args.hls_dir / "index.m3u8").read_bytes(), "application/vnd.apple.mpegurl", None)
        offset = 0
        for path in sorted(args.hls_dir.glob("seg*.ts")):
            payload = path.read_bytes()
            SEGMENTS[path.name] = (payload, "video/mp2t", offset)
            offset += len(payload)
    with ThreadingHTTPServer(("127.0.0.1", args.port), Origin) as server:
        print("READY", server.server_port, flush=True)
        server.serve_forever()
