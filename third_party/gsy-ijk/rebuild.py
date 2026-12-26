#!/usr/bin/env python3
"""Rebuild the three IJK FFmpeg 6 ABI sets from initialized, pinned local sources."""
import argparse
import hashlib
import os
from pathlib import Path
import platform
import re
import shutil
import subprocess as sp
import sys
import tempfile

HERE = Path(__file__).resolve().parent
# Relative to IJK. The dependency commits come from init-android-ffmpeg6.sh.
PINS = {
    ".": "4af4d9f9712efac867eef7de28372c7676335388",
    "extra/ffmpeg6": "7b4aad19e204f16200e23756e6a3fa9d1b3097d4",
    "extra/openssl-3.5.10": "938b2b47eb2a7c2d12fd0f23aa14b560249883ca",
    "ijkmedia/ijkyuv": "a0c7dd3e4b095649881f39152655437b8cde1589",
    "ijkmedia/ijksoundtouch": "6bf39cd3bf6b0c156267d12446b0d6bdcfcd53c2",
}
PATCHES = {"ijk": ".", "ffmpeg": "extra/ffmpeg6", "soundtouch": "ijkmedia/ijksoundtouch"}
LANES = {"arm64": ("arm64-v8a", "28.2.13676358"),
         "armv7a": ("armeabi-v7a", "22.1.7171670"),
         "x86_64": ("x86_64", "28.2.13676358")}
RUNNER = "android/contrib/compile-ffmpeg6.sh"
RUNNER_SHA = "f29bae52a0ed53a646512c792dfe0e34ae3c25832bc47dcc4a301160f4fae681"


def check(ok, reason):
    if not ok:
        raise ValueError(reason)


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def export_git(src, root):
    # git archive excludes ignored build outputs and never copies repository metadata.
    for sub, pin in PINS.items():
        repo = src / sub
        git = ["git", "--no-replace-objects", "-C", repo]
        check((repo / ".git").exists() and sp.check_output(git + ["rev-parse", "HEAD"]).decode().strip() == pin,
              f"Expected {pin} at {repo}")
        check(not sp.check_output(git + ["status", "--porcelain", "--untracked-files=normal"]),
              f"Local changes in {repo}")
        target = root / sub
        target.mkdir(parents=True, exist_ok=True)
        with tempfile.TemporaryFile(dir=root.parent) as archive:
            sp.run(git + ["archive", "--format=tar", pin], check=True, stdout=archive)
            archive.seek(0)
            sp.run(["tar", "-xf", "-", "-C", target], check=True, stdin=archive)
        print("source", sub, pin)


def stage(root, package):
    # Require every changed source and test to match the post-patch manifest.
    manifest = package / "sources.sha256"
    expected = {}
    for line in manifest.read_text().splitlines():
        match = re.fullmatch(r"([a-fA-F0-9]{64}) [ *](.+)", line)
        check(match, f"Bad sources.sha256 line: {line!r}")
        path = Path(match[2])
        check(not path.is_absolute() and ".." not in path.parts and path not in expected, f"Bad path: {path}")
        expected[path] = match[1].lower()
    required = {Path(f"android/contrib/ffmpeg6/{lane}.flags") for lane in LANES}
    for key, sub in PATCHES.items():
        data = (package / "patches" / f"{key}.patch").read_bytes()
        apply = ["git", "apply", "--whitespace=error"]
        stats = sp.check_output(apply + ["--numstat", "-z"], cwd=root/sub, input=data)
        files = [Path(sub) / item.split("\t", 2)[2] for item in stats.decode().split("\0") if item]
        check(files, f"Empty patch: {key}")
        required.update(files)
        sp.run(apply, input=data, cwd=root/sub, check=True)
        print("patch", key, len(files), "files")
    check(required <= expected.keys(), f"Missing in sources.sha256: {required-expected.keys()}")
    for path, digest in expected.items():
        p = root / path
        check(root in p.resolve().parents and p.is_file() and sha(p) == digest, f"Source mismatch: {path}")
    print("verified", len(expected), "source, test and flag hashes")

    # 16.0.0: preserve the upstream compiler flags while avoiding a second
    # dependency initialization that would reject the patched snapshots.
    original = root / RUNNER
    check(sha(original) == RUNNER_SHA, "Unexpected upstream build script")
    text = original.read_text()
    start = text.index('if ! git -C "$root" diff --quiet HEAD --; then')
    end = text.index('ff_src="$root/extra/ffmpeg6"', start)
    text = text[:start] + '(cd "$root" && sha256sum -c ../package/sources.sha256)\n' + text[end:]
    text = text.replace('"$root/init-android-ffmpeg6.sh"\n', '')
    paths = {"$root": ".", "$ff_src": "extra/ffmpeg6", "$ssl_src": "extra/openssl-3.5.10",
             "$root/ijkmedia/ijkyuv": "ijkmedia/ijkyuv", "$root/ijkmedia/ijksoundtouch": "ijkmedia/ijksoundtouch"}
    for var, sub in paths.items():
        text = text.replace(f'$(git -C "{var}" rev-parse HEAD)', PINS[sub])
    check("git -C" not in text and "init-android" not in text, "Incomplete runner adaptation")
    runner = original.with_name("compile-local.sh")
    runner.write_text(text)
    sp.run(["bash", "-n", runner], check=True)
    print("runner syntax OK", sha(runner))
    return runner


def build(root, runner, package, ndks, out):
    check(platform.system() == "Linux" and platform.machine() == "x86_64", "Build on Linux x86_64")
    for _, revision in LANES.values():
        check((ndks/revision/"ndk-build").is_file(), f"Missing local NDK {revision}")
    result = root.parent / "result"
    shutil.copytree(package, result)
    for lane, (abi, revision) in LANES.items():
        env = dict(os.environ, ANDROID_NDK=str(ndks/revision), TMPDIR=str(root.parent))
        sp.run(["bash", runner, lane], cwd=root, env=env, check=True)
        folder = root / "android/contrib/build" / f"ffmpeg6-{lane}" / "output"
        (result/abi).mkdir()
        for name in ["libijkffmpeg.so", "libijkplayer.so", "libijksdl.so"]:
            shutil.copyfile(folder/name, result/abi/name)
        evidence = result / "evidence" / abi
        evidence.mkdir(parents=True)
        for name in ["config.h", "config_components.h"]:
            shutil.copyfile(folder/"include"/name, evidence/name)
        meta = (folder/"build-manifest.txt").read_text()
        meta += f"source_manifest_sha256={sha(package/'sources.sha256')}\n"
        meta += f"runner_sha256={sha(runner)}\n"
        for patch in sorted((package/"patches").glob("*.patch")):
            meta += f"{sha(patch)}  patches/{patch.name}\n"
        (evidence/"build-manifest.txt").write_text(meta)
    sums = "".join(f"{sha(p)}  {p.relative_to(result)}\n" for p in sorted(result.rglob("*")) if p.is_file())
    (result/"SHA256SUMS").write_text(sums)
    shutil.copytree(result, out)
    print("built", out)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("ijk", type=Path, help="Clean initialized IJK Git checkout")
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--check", action="store_true", help="Check sources, patches and shell syntax only")
    mode.add_argument("--out", type=Path, help="New output directory outside the checkout")
    parser.add_argument("--ndks", type=Path, help="Parent of 28.2.13676358 and 22.1.7171670")
    args = parser.parse_args()
    src = args.ijk.resolve(strict=True)
    tmp = Path(os.getenv("TMPDIR") or "/tmp").resolve()
    if args.out:
        check(args.ndks, "Supply --ndks for a build")
        args.out = args.out.resolve()
        check(not args.out.exists(), "Output already exists")
    for dest in [tmp, args.out]:
        check(not dest or (dest != src and src not in dest.parents), "Keep temporary and output directories outside the checkout")
    os.environ.update(GIT_OPTIONAL_LOCKS="0", GIT_NO_LAZY_FETCH="1", GIT_ALLOW_PROTOCOL="", LC_ALL="C")
    with tempfile.TemporaryDirectory(dir=tmp, prefix="ijk-rebuild-") as work:
        root, package = Path(work)/"ijk", Path(work)/"package"
        export_git(src, root)
        os.environ["GIT_CEILING_DIRECTORIES"] = work
        (package/"patches").mkdir(parents=True)
        # Normalize patch and sha256sum text copied from CRLF checkouts.
        for rel in ["sources.sha256"] + [f"patches/{k}.patch" for k in PATCHES]:
            (package / rel).write_bytes((HERE / rel).read_bytes().replace(b"\r\n", b"\n"))
        runner = stage(root, package)
        if args.out:
            build(root, runner, package, args.ndks.resolve(), args.out)


if __name__ == "__main__":
    try:
        main()
    except (ValueError, OSError, sp.CalledProcessError) as error:
        sys.exit(f"FAIL {error}")
