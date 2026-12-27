#!/usr/bin/env python3
"""Loopback RTMP fixture. A fresh, real-time copy of the MP4 per playback."""
import asyncio
import itertools
import shutil
import socket
import time

HOST = "127.0.0.1"
PATH = "/live/test"
client_ids = itertools.count(1)


def report(*args):
    print(time.strftime("%H:%M:%S"), *args, flush=True)


async def stream(reader, writer, movie):
    start = time.monotonic()
    cid = next(client_ids)
    proc = upstream = None
    flows = []
    counts = [0, 0]
    report("CONNECT", cid)

    async def relay(src, dst, index):
        while True:
            block = await src.read(64 * 1024)
            if not block:
                return
            dst.write(block)
            await dst.drain()
            counts[index] += len(block)
            if index == 1 and counts[index] >= 65536 > counts[index] - len(block):
                report("STREAM", cid, "sent>=64KiB", "ms", int(1000 * (time.monotonic() - start)))

    try:
        # FFmpeg's built-in RTMP listener accepts exactly one connection.
        # Allocate a private loopback worker per session. Reconnects can overlap.
        with socket.socket() as hold:
            hold.bind((HOST, 0))
            worker = hold.getsockname()[1]
        proc = await asyncio.create_subprocess_exec(
            shutil.which("ffmpeg"), "-hide_banner", "-nostdin", "-loglevel", "quiet",
            "-re", "-stream_loop", "-1", "-i", str(movie),
            "-map", "0:v:0", "-map", "0:a:0", "-c", "copy",
            "-f", "flv", "-flvflags", "no_duration_filesize", "-flush_packets", "1",
            "-listen", "1", "-tcp_nodelay", "1", f"rtmp://{HOST}:{worker}{PATH}")
        for _ in range(250):
            if proc.returncode is not None:
                raise RuntimeError(f"FFmpeg exited during startup ({proc.returncode})")
            try:
                remote, upstream = await asyncio.open_connection(HOST, worker)
                break
            except ConnectionRefusedError:
                await asyncio.sleep(.01)
        else:
            raise TimeoutError("FFmpeg listener did not start")
        flows = [asyncio.create_task(relay(reader, upstream, 0)),
                 asyncio.create_task(relay(remote, writer, 1))]
        await asyncio.wait(flows, return_when=asyncio.FIRST_COMPLETED)
    except (OSError, RuntimeError, asyncio.TimeoutError) as exc:
        report("ERROR", cid, type(exc).__name__, str(exc))
    finally:
        for f in flows:
            f.cancel()
        await asyncio.gather(*flows, return_exceptions=True)
        writer.close()
        if upstream:
            upstream.close()
        if proc and proc.returncode is None:
            try:
                proc.terminate()
                await asyncio.wait_for(proc.wait(), 1)
            except asyncio.TimeoutError:
                if proc.returncode is None:
                    proc.kill()
                await proc.wait()
            except ProcessLookupError:
                await proc.wait()
        report("CLOSE", cid, "seconds", round(time.monotonic() - start, 3),
               "received", counts[0], "sent", counts[1])
