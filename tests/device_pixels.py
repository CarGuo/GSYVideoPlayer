"""17.0.0. Sample a focused phone display in memory for real UI assertions."""
import struct
import subprocess
import zlib

PNG = b"\x89PNG\r\n\x1a\n"


def screenshot_png(raw):
    # Android may write a multi-display warning to the same exec-out pipe as the
    # screenshot. Frame the PNG by its signature and chunks before decoding it.
    start = raw.find(PNG)
    if start < 0:
        raise RuntimeError(f"adb screencap returned no PNG ({len(raw)} bytes)")
    pos = start + len(PNG)
    size = None
    while pos + 12 <= len(raw):
        length, kind = struct.unpack_from(">I4s", raw, pos)
        end = pos + 8 + length
        if end + 4 > len(raw):
            break
        if zlib.crc32(memoryview(raw)[pos + 4:end]) != struct.unpack_from(">I", raw, end)[0]:
            raise RuntimeError("Corrupt screenshot PNG chunk")
        if size is None:
            if kind != b"IHDR" or length != 13:
                raise RuntimeError("Invalid screenshot PNG header")
            size = struct.unpack_from(">II", raw, pos + 8)
        pos = end + 4
        if kind == b"IEND" and length == 0:
            if raw.find(PNG, pos) >= 0:
                raise RuntimeError("Expected one display screenshot")
            return raw[start:pos], size
    raise RuntimeError("Truncated screenshot PNG")


def sample_rgb(adb, x, y, width, height):
    stream = subprocess.check_output(adb + ["exec-out", "screencap", "-p"], timeout=15)
    png, (w, h) = screenshot_png(stream)
    if min(x, y) < 0 or min(width, height) <= 0 or x + width > w or y + height > h:
        raise RuntimeError(f"Video sample outside screenshot {w}x{h}")
    return subprocess.run(["ffmpeg", "-v", "error", "-xerror", "-f", "image2pipe", "-c:v", "png",
                           "-i", "pipe:0", "-frames:v", "1",
                           "-vf", f"crop={width}:{height}:{x}:{y},scale=80:45",
                           "-pix_fmt", "rgb24", "-f", "rawvideo", "pipe:1"],
                          input=png, stdout=subprocess.PIPE, check=True, timeout=15).stdout
