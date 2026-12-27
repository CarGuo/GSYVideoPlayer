# v17.0.0 IJK / FFmpeg 6 native builds

[中文](BUILD_SO.md)

The [17.0.0 IJK adapter](ENGINES_17_EN.md) ships an updated `libijkplayer.so` on all three ABIs. It fixes a startup stall when switching SoundTouch modes. The `libijkffmpeg.so` and `libijksdl.so` files are unchanged from 16.0.0. Standalone System, Ali and Media3 integrations do not need IJK libraries.

Choose `ex_so` or the standalone ABI modules for `gsyvideoplayer-ijk` using the [dependency guide](DEPENDENCIES_EN.md). Check the app’s `jniLibs` and final package for stale copies of `libijkplayer.so`. The [native manifest](IJK_FFMPEG6_NATIVE.md#files) lists SHA-256 hashes for all three libraries.

**Use this repository’s [rebuild.py](../third_party/gsy-ijk/rebuild.py) for the 17.0.0 native bundle.** It applies the local [IJK](../third_party/gsy-ijk/patches/ijk.patch), [FFmpeg](../third_party/gsy-ijk/patches/ffmpeg.patch) and [SoundTouch](../third_party/gsy-ijk/patches/soundtouch.patch) patches to the pinned sources. They address AudioTrack startup, looping at end of playback, HTTP interruptions and seeks, and integer sample overflow. Running the pinned upstream build script directly produces the 15.0.0 baseline.

## Sources and toolchains

- The [IJK build at `4af4d9f9`](https://github.com/CarGuo/ijkplayer/blob/4af4d9f9712efac867eef7de28372c7676335388/android/contrib/compile-ffmpeg6.sh) includes the AudioTrack large-buffer and SoundTouch timestamp-jitter fixes used in 15.0.0.
- The [initializer](https://github.com/CarGuo/ijkplayer/blob/4af4d9f9712efac867eef7de28372c7676335388/init-android-ffmpeg6.sh) pins [FFmpeg n6.1.7 with IJK patches at `7b4aad19`](https://github.com/CarGuo/FFmpeg/commit/7b4aad19e204f16200e23756e6a3fa9d1b3097d4), [OpenSSL 3.5.10 at `938b2b47`](https://github.com/openssl/openssl/commit/938b2b47eb2a7c2d12fd0f23aa14b560249883ca), libyuv and SoundTouch.
- Use Linux x86_64 with Python 3.9+, Bash, Git, Perl, GNU tar, GNU Make, `sha256sum`, `strings` and the Android NDKs below. The x86_64 build also requires NASM.

| Argument | Android ABI | NDK version | Native API | ELF alignment | Standalone GSY module |
| --- | --- | --- | --- | --- | --- |
| `arm64` | `arm64-v8a` | r28c · 28.2.13676358 | 21 | 16 KiB | `gsyVideoPlayer-armv64` |
| `armv7a` | `armeabi-v7a` | r22b · 22.1.7171670 | 16 | 4 KiB | `gsyVideoPlayer-armv7a` |
| `x86_64` | `x86_64` | r28c · 28.2.13676358 | 21 | 16 KiB | `gsyVideoPlayer-x86_64` |

The API levels in the table apply to native compilation. The GSY Java core still requires API 23. Legacy `armeabi`, `x86` and the separate RTMP module are outside this build.

## Prepare the pinned sources

Start Bash at the GSYVideoPlayer repository root. Set `ANDROID_HOME` and make sure both NDKs are under `$ANDROID_HOME/ndk/`. For a fresh checkout, run the online setup below and keep the same shell for the build. If the initialized repositories are already available locally, skip this block and set `ijk` to the absolute path of the clean IJK checkout and `work` to a writable directory outside it. If the temporary filesystem disallows execution, set `TMPDIR` to a directory that allows it.

```bash
set -euo pipefail
work="$(mktemp -d)"
ijk="$work/ijkplayer"
git init -q "$ijk"
git -C "$ijk" fetch --depth 1 https://github.com/CarGuo/ijkplayer.git 4af4d9f9712efac867eef7de28372c7676335388
git -C "$ijk" checkout --detach FETCH_HEAD
"$ijk/init-android-ffmpeg6.sh"
```

## Rebuild the 17.0.0 native bundle offline

The [rebuild script](../third_party/gsy-ijk/README.md) checks the revisions and clean status of all five repositories. It applies the patches to a temporary copy, then checks the sources, tests and three ABI flag files against [sources.sha256](../third_party/gsy-ijk/sources.sha256). Leave the checkout unpatched. The output directory must be new. To check inputs and script syntax alone, run `python3 -B third_party/gsy-ijk/rebuild.py "$ijk" --check`.

```bash
set -euo pipefail
out="$work/ijk-17"
python3 -B third_party/gsy-ijk/rebuild.py "$ijk" --ndks "$ANDROID_HOME/ndk" --out "$out"
(cd "$out" && sha256sum -c SHA256SUMS)
printf '%s\n' "$out"
```

Each `$out/<Android ABI>/` contains the three libraries. Look in `$out/evidence/<Android ABI>/` for the build manifest and configuration headers. The top-level `SHA256SUMS` checks the files produced by this run. Different build environments can produce different binary hashes.

## Replace and package the libraries

1. For each ABI, take `libijkffmpeg.so`, `libijkplayer.so` and `libijksdl.so` from that ABI’s directory in a single build. Update `src/main/jniLibs/<Android ABI>/` in both the standalone module above and `gsyVideoPlayer-ex_so`. Compare the SHA-256 hashes of the two copies. Include only one set per ABI in an app.
2. Preserve local binding of internal FFmpeg symbols (`-Bsymbolic`), static OpenSSL settings (`no-shared no-module no-dso`) and the ARMv7 `-fno-unroll-loops` flag. The script also checks OpenSSL runtime paths to keep temporary build directories out of the device configuration.
3. Check 64-bit ELF LOAD alignment and ZIP alignment of uncompressed libraries in the final APK separately. Use `zipalign -c -P 16 -v 4 app-release.apk` from Android SDK Build Tools to check the APK. For an AAB, also inspect the generated APKs.

## Historical build for 15.0.0

To reproduce the older version only, run the following after preparing the pinned sources above. The libraries go into `android/contrib/build/ffmpeg6-<argument>/output/` under the IJK checkout.

```bash
(
  set -euo pipefail
  cd "$ijk"
  for abi in arm64 armv7a x86_64; do
    case "$abi" in
      armv7a) export ANDROID_NDK="$ANDROID_HOME/ndk/22.1.7171670" ;;
      *)      export ANDROID_NDK="$ANDROID_HOME/ndk/28.2.13676358" ;;
    esac
    android/contrib/compile-ffmpeg6.sh "$abi"
    (
      cd "android/contrib/build/ffmpeg6-$abi/output"
      tail -n 3 build-manifest.txt | sha256sum -c -
    )
  done
)
```

`build-manifest.txt` records the source commits, configuration and SHA-256 hashes for all three files in this build. The last step checks the local files against that manifest. To customize this older version, edit the [per-ABI flags](https://github.com/CarGuo/ijkplayer/tree/4af4d9f9712efac867eef7de28372c7676335388/android/contrib/ffmpeg6). The script requires tracked files to match the current commit. See the [codec guide](DECODERS_EN.md) for examples.

See the [IJK FFmpeg 6 guide](https://github.com/CarGuo/ijkplayer/blob/4af4d9f9712efac867eef7de28372c7676335388/doc/FFMPEG6.md) for build details and license links. For older builds, refer to the [v14.1.0 FFmpeg 5 guide](https://github.com/CarGuo/GSYVideoPlayer/blob/v14.1.0/doc/BUILD_SO_EN.md) or the [historical FFmpeg 4.3 patch](../16kpatch/README.md).
