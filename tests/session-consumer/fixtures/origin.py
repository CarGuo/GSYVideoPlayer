"""Generate HLS and DASH locally and serve one byte range per request."""
import contextlib
import http.server
import os
from pathlib import Path
import re
import subprocess
import tempfile
import threading
import time
import urllib.parse

MIME = {".mp4": "video/mp4", ".m3u8": "application/vnd.apple.mpegurl",
        ".ts": "video/mp2t", ".mpd": "application/dash+xml", ".m4s": "video/iso.segment"}


class Request(http.server.BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"
    timeout = 15
    counts = {}
    counts_lock = threading.Lock()

    def handle(self):
        # Clients routinely abandon a keep-alive connection after a seek or release.
        with contextlib.suppress(ConnectionError, TimeoutError):
            super().handle()

    def log_request(self, *args):
        pass  # Avoid logging query strings or request headers.

    def empty(self, status, **headers):
        self.send_response(status)
        for key, value in headers.items():
            self.send_header(key.replace("_", "-"), value)
        self.send_header("Content-Length", "0")
        self.end_headers()

    def do_HEAD(self):
        self.do_GET()

    def do_GET(self):
        request = urllib.parse.urlsplit(self.path)
        path = request.path
        # 17.0.0. Count every HEAD, GET and range request per playback trial.
        # Reading the counter does not itself count as an origin media request.
        if re.fullmatch(r"trial=[0-9]+", request.query):
            key = (self.server.server_port, request.query)
            with self.counts_lock:
                if path == "/request-count":
                    return self.empty(200, X_Media_Requests=str(self.counts.get(key, 0)))
                if path == "/test.mp4":
                    self.counts[key] = self.counts.get(key, 0) + 1
        if path == "/redirect.mp4":
            return self.empty(302, Location="/test.mp4")
        if path == "/test.mp4":
            target = self.server.movie
        elif re.fullmatch(r"/(live|hls|dash)/[a-zA-Z0-9_-]+\.(ts|m3u8|mpd|m4s)", path):
            target = self.server.root / path[1:]
        else:
            return self.empty(404)
        try:
            with target.open("rb") as f:
                stat = os.fstat(f.fileno())
                size = stat.st_size
                etag = f'"{stat.st_mtime_ns:x}-{size:x}"'
                start, end, status = 0, size - 1, 200
                requested = self.headers.get("Range")
                if requested and self.headers.get("If-Range", etag) == etag:
                    m = re.fullmatch(r"bytes=(\d{0,20})-(\d{0,20})", requested.strip())
                    if not m or not any(m.groups()):
                        return self.empty(416, Content_Range=f"bytes */{size}")
                    if m[1]:
                        start = int(m[1])
                        if m[2]:
                            end = min(end, int(m[2]))
                    else:
                        start = max(0, size - int(m[2]))
                    if end < start or start >= size:
                        return self.empty(416, Content_Range=f"bytes */{size}")
                    status = 206
                self.send_response(status)
                self.send_header("Content-Type", MIME[target.suffix])
                self.send_header("Accept-Ranges", "bytes")
                self.send_header("ETag", etag)
                self.send_header("Content-Length", str(end - start + 1))
                if path.startswith("/live/"):
                    self.send_header("Cache-Control", "no-store")
                if status == 206:
                    self.send_header("Content-Range", f"bytes {start}-{end}/{size}")
                self.end_headers()
                if self.command == "GET":
                    f.seek(start)
                    self.wfile.write(f.read(end - start + 1))
        except FileNotFoundError:
            self.empty(404)
        except (ConnectionError, TimeoutError):
            pass


@contextlib.contextmanager
def serve(movie, port):
    with tempfile.TemporaryDirectory(prefix="gsy-17-streams-") as tmp, \
            http.server.ThreadingHTTPServer(("127.0.0.1", port), Request) as server:
        root = Path(tmp)
        server.movie, server.root = movie, root
        for name in ("hls", "live", "dash"):
            (root / name).mkdir()
        ffmpeg = ["ffmpeg", "-nostdin", "-loglevel", "error"]
        source = ["-i", str(movie), "-map", "0:v:0", "-map", "0:a:0", "-c", "copy"]
        hls = ["-f", "hls", "-hls_time", "3"]
        subprocess.run(ffmpeg + source + hls + ["-hls_playlist_type", "vod",
                       "-hls_segment_filename", "seg%03d.ts", "index.m3u8"], cwd=root / "hls", check=True)
        subprocess.run(ffmpeg + source + ["-f", "dash", "-seg_duration", "3", "index.mpd"],
                       cwd=root / "dash", check=True)
        # The first five segments are available before clients begin. Only committed
        # segments are exposed, and the moving window never emits an end marker.
        live = subprocess.Popen(ffmpeg + ["-readrate", "1", "-readrate_initial_burst", "16",
            "-readrate_catchup", "100", "-stream_loop", "-1"] + source + hls + ["-hls_list_size", "5",
            "-hls_flags", "temp_file+delete_segments+omit_endlist+independent_segments",
            "-hls_delete_threshold", "6", "-start_number", str(int(time.time() / 3)),
            "-hls_segment_filename", "part%010d.ts", "index.m3u8"], cwd=root / "live")
        try:
            manifest = root / "live/index.m3u8"
            deadline = time.monotonic() + 20
            while live.poll() is None and time.monotonic() < deadline:
                if manifest.exists() and manifest.read_bytes().count(b"#EXTINF") >= 5:
                    break
                time.sleep(0.1)
            else:
                raise RuntimeError("Live HLS stream failed to start")
            thread = threading.Thread(target=server.serve_forever, daemon=True)
            thread.start()
            try:
                yield server.server_port, live
            finally:
                server.shutdown()
                thread.join()
        finally:
            if live.poll() is None:
                live.terminate()
                try:
                    live.wait(timeout=4)
                except subprocess.TimeoutExpired:
                    live.kill()
                    live.wait()
