# v15.0.0 IJK / FFmpeg 6 native builds

[中文](BUILD_SO.md)

For a standard integration, choose the aggregate or standalone ABI modules in the [dependency guide](DEPENDENCIES_EN.md). Use the sources and tools below to customize codecs or build the native libraries yourself. The [three-ABI manifest](IJK_FFMPEG6_NATIVE.md) lists the SHA-256 hashes of the files in GSYVideoPlayer.

## Sources and toolchains

- The [IJK build at `4af4d9f9`](https://github.com/CarGuo/ijkplayer/blob/4af4d9f9712efac867eef7de28372c7676335388/android/contrib/compile-ffmpeg6.sh) includes the AudioTrack large-buffer and SoundTouch timestamp-jitter fixes. Skip the old patches when building v15.
- The [initializer](https://github.com/CarGuo/ijkplayer/blob/4af4d9f9712efac867eef7de28372c7676335388/init-android-ffmpeg6.sh) pins [FFmpeg n6.1.7 with IJK patches at `7b4aad19`](https://github.com/CarGuo/FFmpeg/commit/7b4aad19e204f16200e23756e6a3fa9d1b3097d4), [OpenSSL 3.5.10 at `938b2b47`](https://github.com/openssl/openssl/commit/938b2b47eb2a7c2d12fd0f23aa14b560249883ca), libyuv and SoundTouch.
- Use Linux x86_64 with Bash, Git, Perl, GNU Make, `sha256sum`, `strings` and the Android NDKs below. The x86_64 build also requires NASM or YASM.

| Argument | Android ABI | NDK version | Native API | ELF alignment | Standalone GSY module |
| --- | --- | --- | --- | --- | --- |
| `arm64` | `arm64-v8a` | r28c · 28.2.13676358 | 21 | 16 KiB | `gsyVideoPlayer-armv64` |
| `armv7a` | `armeabi-v7a` | r22b · 22.1.7171670 | 16 | 4 KiB | `gsyVideoPlayer-armv7a` |
| `x86_64` | `x86_64` | r28c · 28.2.13676358 | 21 | 16 KiB | `gsyVideoPlayer-x86_64` |

The API levels in the table apply to native compilation. The GSY Java core still requires API 23. Legacy `armeabi`, `x86` and the separate RTMP module are outside this build.

## Build in a fresh directory

Set `ANDROID_HOME` and install both NDKs under its `ndk/` directory. Start in a fresh directory. The script checks the source and NDK versions and refuses to overwrite an existing `output/` directory. It initializes dependencies and builds FFmpeg, player and SDL together.

```bash
set -euo pipefail
git init -q ijkplayer-ffmpeg6-v15
cd ijkplayer-ffmpeg6-v15
git fetch --depth 1 https://github.com/CarGuo/ijkplayer.git 4af4d9f9712efac867eef7de28372c7676335388
git checkout --detach FETCH_HEAD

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
```

`build-manifest.txt` records the source commits, configuration and SHA-256 hashes for all three files in this build. The last step checks the local files against that manifest. A rebuild can differ byte for byte from the files in GSYVideoPlayer. To customize the build, edit the [per-ABI flags](https://github.com/CarGuo/ijkplayer/tree/4af4d9f9712efac867eef7de28372c7676335388/android/contrib/ffmpeg6). The script requires tracked files to match the current commit. See the [codec guide](DECODERS_EN.md) for examples.

## Replace and package the libraries

1. For each ABI, take `libijkffmpeg.so`, `libijkplayer.so` and `libijksdl.so` from the same `output/` directory. Update `src/main/jniLibs/<Android ABI>/` in both the standalone module above and `gsyVideoPlayer-ex_so`. Compare the SHA-256 hashes of the two copies. Include only one set per ABI in an app.
2. Preserve local binding of internal FFmpeg symbols (`-Bsymbolic`), static OpenSSL settings (`no-shared no-module no-dso`) and the ARMv7 `-fno-unroll-loops` flag. The script also checks OpenSSL runtime paths to keep temporary build directories out of the device configuration.
3. Check 64-bit ELF LOAD alignment and ZIP alignment of uncompressed libraries in the final APK separately. Use `zipalign -c -P 16 -v 4 app-release.apk` from Android SDK Build Tools to check the APK. For an AAB, also inspect the generated APKs.

See the [IJK FFmpeg 6 guide](https://github.com/CarGuo/ijkplayer/blob/4af4d9f9712efac867eef7de28372c7676335388/doc/FFMPEG6.md) for build details and license links. For older builds, refer to the [v14.1.0 FFmpeg 5 guide](https://github.com/CarGuo/GSYVideoPlayer/blob/v14.1.0/doc/BUILD_SO_EN.md) or the [historical FFmpeg 4.3 patch](../16kpatch/README.md).
