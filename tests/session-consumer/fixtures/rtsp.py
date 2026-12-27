"""RTSP fixture for TCP-only adb reverse. H.264 video with a silent PCMU track."""
import asyncio
import base64
import contextlib
import re
import struct
import subprocess


def encode(movie):
    # Two seconds, no B frames. Each AUD begins a 40 ms access unit. Limit slice
    # size so each NAL fits in one RTP packet without a fragmentation unit.
    raw = subprocess.check_output([
        "ffmpeg", "-nostdin", "-loglevel", "error", "-i", str(movie), "-an",
        "-vf", "fps=25,scale=160:96", "-frames:v", "50", "-pix_fmt", "yuv420p",
        "-c:v", "libx264", "-preset", "ultrafast", "-tune", "zerolatency",
        "-x264-params", "aud=1:repeat-headers=1:keyint=25:scenecut=0:slice-max-size=1100",
        "-f", "h264", "pipe:1",
    ])
    frames, params = [], {}
    for nal in re.split(b"\x00\x00\x00?\x01", raw):
        if not nal:
            continue
        kind = nal[0] & 31
        if kind == 9:
            frames.append([])
        if kind in (7, 8):
            params[kind] = nal
        frames[-1].append(nal)
    sps, pps = params[7], params[8]
    pair = ",".join(base64.b64encode(n).decode() for n in (sps, pps))
    sdp = ("v=0\r\no=- 1 1 IN IP4 127.0.0.1\r\ns=GSY 17\r\n"
           "c=IN IP4 127.0.0.1\r\nt=0 0\r\na=control:*\r\n"
           "m=audio 0 RTP/AVP 0\r\na=rtpmap:0 PCMU/8000/1\r\na=control:trackID=0\r\n"
           "m=video 0 RTP/AVP 96\r\na=rtpmap:96 H264/90000\r\n"
           f"a=fmtp:96 packetization-mode=1;profile-level-id={sps[1:4].hex()};"
           f"sprop-parameter-sets={pair}\r\na=control:trackID=1\r\n")
    return frames, sdp.encode()


async def play(writer, channels, frames):
    loop = asyncio.get_running_loop()
    origin = loop.time()
    seq = [0, 0]

    def send(track, timestamp, payload, marker):
        pt = (0, 96)[track] | (128 if marker else 0)
        writer.write(struct.pack("!cBHBBHII", b"$", channels[track], len(payload) + 12,
                                 0x80, pt, seq[track] & 0xffff, timestamp & 0xffffffff, 9 + track)
                     + payload)
        seq[track] += 1

    tick = 0
    while True:
        await asyncio.sleep(max(0, origin + tick / 50 - loop.time()))
        if 0 in channels:
            send(0, tick * 160, b"\xff" * 160, tick == 0)
        if 1 in channels and tick % 2 == 0:
            frame = frames[tick // 2 % len(frames)]
            for i, nal in enumerate(frame):
                send(1, tick * 1800, nal, i == len(frame) - 1)
        await writer.drain()
        tick += 1


async def stream(reader, writer, encoded, url):
    frames, sdp = encoded
    channels = {}
    task = None
    try:
        while True:
            first = await reader.readexactly(1)
            if first == b"$":  # interleaved client RTCP
                head = await reader.readexactly(3)
                await reader.readexactly(int.from_bytes(head[1:], "big"))
                continue
            request = first + await reader.readuntil(b"\r\n\r\n")
            lines = request.decode("ascii").strip().split("\r\n")
            method, uri, _ = lines[0].split()
            headers = {k.lower(): v.strip() for k, v in (line.split(":", 1) for line in lines[1:])}
            length = int(headers.get("content-length", 0))
            if not 0 <= length <= 65536:
                return
            await reader.readexactly(length)
            status, body = "200 OK", b""
            extra = {"Session": "17000000"}
            if method == "OPTIONS":
                extra["Public"] = "OPTIONS, DESCRIBE, SETUP, PLAY, PAUSE, TEARDOWN, GET_PARAMETER"
            elif method == "DESCRIBE":
                extra.update({"Content-Type": "application/sdp", "Content-Base": url + "/"})
                body = sdp
            elif method == "SETUP":
                transport = headers.get("transport", "")
                if "TCP" not in transport.upper():
                    # UDP packets cannot cross adb reverse. Make fallback observable.
                    status, extra = "461 Unsupported Transport", {}
                else:
                    track = int(uri.rsplit("=", 1)[1])
                    if track not in (0, 1):
                        return
                    m = re.search(r"interleaved=(\d+)-", transport, re.I)
                    channel = int(m[1]) if m else 2 * track
                    if not 0 <= channel < 255:
                        return
                    channels[track] = channel
                    extra["Transport"] = f"RTP/AVP/TCP;unicast;interleaved={channel}-{channel+1}"
                print("RTSP SETUP", status, flush=True)
            elif method == "PLAY":
                extra["Range"] = "npt=0.000-"
                extra["RTP-Info"] = ",".join(f"url={url}/trackID={i};seq=0;rtptime=0" for i in channels)
            elif method == "PAUSE" and task:
                task.cancel()
                await asyncio.gather(task, return_exceptions=True)
                task = None
            response = f"RTSP/1.0 {status}\r\nCSeq: {int(headers['cseq'])}\r\n"
            response += "".join(f"{k}: {v}\r\n" for k, v in extra.items())
            writer.write((response + f"Content-Length: {len(body)}\r\n\r\n").encode() + body)
            await writer.drain()
            if method == "PLAY" and not task:
                task = asyncio.create_task(play(writer, channels, frames))
            if method == "TEARDOWN":
                return
    except (OSError, EOFError, KeyError, ValueError, asyncio.LimitOverrunError):
        pass
    finally:
        if task:
            task.cancel()
            with contextlib.suppress(asyncio.CancelledError, OSError):
                await task
        writer.close()
