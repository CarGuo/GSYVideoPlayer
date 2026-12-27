#!/usr/bin/env python3
"""Run loopback test media for the GSY 17 independent consumer. No device access."""
import argparse
import asyncio
import contextlib
from pathlib import Path
import re
import shutil
import signal
import subprocess
import xml.etree.ElementTree as ET
from urllib.error import HTTPError
import urllib.request

import origin
import rtmp
import rtsp

HOST = "127.0.0.1"
MOVIE = Path(__file__).resolve().parents[3] / "app/src/main/res/raw/test.mp4"


def check_http(base, movie):
    opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))

    def read(path, headers=None):
        request = urllib.request.Request(base + path, headers=headers or {})
        with opener.open(request, timeout=5) as reply:
            return reply.status, reply.headers, reply.read()

    status, headers, data = read("redirect.mp4", {"Range": "bytes=100-199"})
    if status != 206 or data != movie.read_bytes()[100:200] or not headers.get("Content-Range"):
        raise RuntimeError("Redirect or range response mismatch")
    try:
        read("test.mp4", {"Range": f"bytes={movie.stat().st_size}-"})
    except HTTPError as error:
        if error.code != 416:
            raise
    else:
        raise RuntimeError("Expected 416 for an invalid range")
    if b"#EXT-X-ENDLIST" not in read("hls/index.m3u8")[2]:
        raise RuntimeError("Expected HLS VOD")
    manifest = read("live/index.m3u8")[2]
    if b"#EXT-X-ENDLIST" in manifest or manifest.count(b"#EXTINF") != 5:
        raise RuntimeError("Expected five live segments")
    return int(re.search(rb"#EXT-X-MEDIA-SEQUENCE:(\d+)", manifest)[1])


def dash_samples(base):
    # FFmpeg builds without libxml2 can package DASH but cannot demux an MPD.
    # Resolve the two generated SegmentTemplates and decode their first fragments.
    opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))

    def read(name):
        if not re.fullmatch(r"[a-zA-Z0-9_.-]+", name):
            raise RuntimeError("Unexpected DASH segment name")
        with opener.open(base + "dash/" + name, timeout=5) as reply:
            return reply.read()

    manifest = ET.fromstring(read("index.mpd"))
    samples = {}
    for group in manifest.findall(".//{*}AdaptationSet"):
        kind = group.get("contentType")
        rep = group.find("{*}Representation")
        template = rep.find("{*}SegmentTemplate")
        number = int(template.get("startNumber", 1))
        init = template.get("initialization").replace("$RepresentationID$", rep.get("id"))
        chunk = template.get("media").replace("$RepresentationID$", rep.get("id"))
        chunk = chunk.replace("$Number%05d$", f"{number:05d}").replace("$Number$", str(number))
        samples[kind] = read(init) + read(chunk)
    if samples.keys() != {"video", "audio"}:
        raise RuntimeError("DASH audio and video are both required")
    return samples


async def decode(url, sample=None, kind="video"):
    selector = kind[0]
    client = await asyncio.create_subprocess_exec(
        "ffmpeg", "-nostdin", "-loglevel", "error", "-xerror", "-i", "pipe:0" if sample else url,
        "-map", f"0:{selector}:0", f"-frames:{selector}", "12", "-f", "framemd5", "pipe:1",
        stdin=asyncio.subprocess.PIPE if sample else None, stdout=asyncio.subprocess.PIPE)
    try:
        out, _ = await asyncio.wait_for(client.communicate(sample), 25)
        if client.returncode or sum(line.startswith(b"0,") for line in out.splitlines()) != 12:
            raise RuntimeError(f"Decode failed for {url}")
        print("DECODE", url, flush=True)
    finally:
        if client.returncode is None:
            client.kill()
            await client.wait()


async def run(args, http_port, live, encoded):
    stop = asyncio.Event()
    loop = asyncio.get_running_loop()
    for sig in (signal.SIGINT, signal.SIGTERM):
        loop.add_signal_handler(sig, stop.set)
    clients = set()

    def track(coro):
        task = asyncio.create_task(coro)
        clients.add(task)
        task.add_done_callback(clients.discard)

    async with contextlib.AsyncExitStack() as stack:
        video = await stack.enter_async_context(await asyncio.start_server(
            lambda r, w: track(rtsp.stream(r, w, encoded, rtsp_url)), HOST, args.rtsp_port))
        flash = await stack.enter_async_context(await asyncio.start_server(
            lambda r, w: track(rtmp.stream(r, w, args.movie)), HOST, args.rtmp_port))
        device_port = args.device_rtsp_port or video.sockets[0].getsockname()[1]
        rtsp_url = f"rtsp://{HOST}:{device_port}/live"
        rtmp_url = f"rtmp://{HOST}:{flash.sockets[0].getsockname()[1]}/live/test"
        base = f"http://{HOST}:{http_port}/"
        print("READY", base, rtmp_url, "RTSP host port", video.sockets[0].getsockname()[1],
              "Content-Base", rtsp_url, flush=True)
        try:
            if args.check:
                initial = await asyncio.to_thread(check_http, base, args.movie)
                for url in (rtsp_url, rtmp_url, base + "hls/index.m3u8", base + "live/index.m3u8"):
                    await decode(url)
                for kind, sample in (await asyncio.to_thread(dash_samples, base)).items():
                    await decode("DASH first " + kind + " fragment", sample, kind)
                demuxers = subprocess.check_output(["ffmpeg", "-loglevel", "error", "-demuxers"])
                if re.search(rb"(?m)^\s*D\s+dash\s", demuxers):
                    await decode(base + "dash/index.mpd")
                else:
                    print("DASH manifest parsed in Python. Local FFmpeg lacks the dash demuxer.")
                await asyncio.sleep(4)
                if await asyncio.to_thread(check_http, base, args.movie) <= initial:
                    raise RuntimeError("Live playlist did not advance")
                print("PASS range, redirect, HLS VOD, rolling HLS, DASH, RTSP and RTMP", flush=True)
            else:
                while not stop.is_set():
                    if live.poll() is not None:
                        raise RuntimeError("Live HLS process exited")
                    try:
                        await asyncio.wait_for(stop.wait(), 1)
                    except asyncio.TimeoutError:
                        pass
        finally:
            for task in list(clients):
                task.cancel()
            await asyncio.gather(*clients, return_exceptions=True)


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--movie", type=Path, default=MOVIE)
    cli.add_argument("--rtsp-port", type=int, default=29745)
    cli.add_argument("--rtmp-port", type=int, default=29746)
    cli.add_argument("--http-port", type=int, default=29747)
    cli.add_argument("--device-rtsp-port", type=int, default=18745, help="Advertise this port, 0 for host")
    cli.add_argument("--check", action="store_true", help="Use ephemeral ports, decode samples, then exit")
    options = cli.parse_args()
    options.movie = options.movie.resolve()
    if not options.movie.is_file() or not shutil.which("ffmpeg"):
        cli.error("A local H.264/AAC MP4 and ffmpeg on PATH are required")
    if options.check:
        options.http_port = options.rtmp_port = options.rtsp_port = options.device_rtsp_port = 0
    sample = rtsp.encode(options.movie)
    with origin.serve(options.movie, options.http_port) as (port, process):
        asyncio.run(run(options, port, process, sample))
