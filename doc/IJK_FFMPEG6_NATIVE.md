# IJK / FFmpeg 6 native bundle for 17.0.0

17.0.0 updates libijkplayer.so for each ABI. FFmpeg and SDL are unchanged from 16.0.0. Verify the hashes below before repackaging.

A SoundTouch mode change could stop feeding a newly opened AudioTrack while waiting for the first PCM prefix to drain. A short prefix cannot start playback on devices with a higher [startup threshold](https://developer.android.com/reference/android/media/AudioTrack#getStartThresholdInFrames()). A first head tick can still be followed by an underrun. While audio is queued, the decoder keeps feeding the current transform until the device has played one hardware buffer in the current output epoch. An empty output can switch immediately. It leaves the existing synthetic-only reset and pause/seek checks in place. The shared manager also leaves the initial audio mode untouched unless explicitly requested.

The three Android ABIs use [FFmpeg n6.1.7 with IJK integration patches](https://github.com/CarGuo/FFmpeg/commit/7b4aad19e204f16200e23756e6a3fa9d1b3097d4) and OpenSSL 3.5.10 (`938b2b47eb2a7c2d12fd0f23aa14b560249883ca`). Apply the [three GSY source patches](../third_party/gsy-ijk/README.md) on top of these revisions to build the 17.0.0 binaries. The [pinned IJK build lane](https://github.com/CarGuo/ijkplayer/blob/4af4d9f9712efac867eef7de28372c7676335388/doc/FFMPEG6.md) records toolchains, dependency pins and source instructions.

- `arm64-v8a` and `x86_64`: 16 KiB ELF page layout. The consuming APK/AAB must also be packaged for 16 KiB.
- `armeabi-v7a`: retains its 4 KiB layout. This inventory covers the three IJK ABIs only. Check RTMP and vendor binaries separately.
- Choose `ex_so` or the matching standalone modules. Do not mix FFmpeg, player or SDL libraries from different bundles.
- HTTPS remains available. Use FORMAT options `tls_verify=1` and a trusted PEM `ca_file` for server authentication. The default `tls_verify=0` does not verify server identity.
- The OpenSSL [license](https://github.com/CarGuo/ijkplayer/blob/4af4d9f9712efac867eef7de28372c7676335388/doc/third-party/openssl-3.5.10-LICENSE.txt) and IJK/FFmpeg license obligations continue to apply.

## Source and upgrade notes

- The 15.0.0 base is [GSY #4279](https://github.com/CarGuo/GSYVideoPlayer/pull/4279), including [initial RTSP redirects](https://github.com/CarGuo/FFmpeg/pull/2), [local symbol binding and static OpenSSL](https://github.com/CarGuo/ijkplayer/pull/9). See [build instructions](BUILD_SO_EN.md) for the patched 17.0.0 build.
- The [IJK patch](../third_party/gsy-ijk/patches/ijk.patch) uses a validated playback head and queued audio to reduce unnecessary delays at the end of a loop. A terminal HTTP read error must reach the host without restarting a looping stream. A successful explicit seek can resume reading.
- The [FFmpeg patch](../third_party/gsy-ijk/patches/ffmpeg.patch) distinguishes a clean end from a truncated response. With `ijkhttphook:`, automatic recovery needs a stable final URL, a strong ETag, consistent size and a valid range response at the interrupted byte. Ordinary seeks can still work on untagged media. A chunked response can be replayed after a clean end. A 206 with an unknown total can supply the requested range without granting automatic recovery. Compressed streams can be fully reread from zero. Use `ijkhttphook:` only with a repeatable source. The GSY manager allows one eligible callback retry per player and defers to explicit FFmpeg reconnect options. Connection failures and read interruptions have separate retry policies.
- Direct HTTP keeps automatic retries disabled by default. When a host enables `reconnect=1` for a known-size, seekable resource, a nonzero resume guards an existing strong ETag against changed, missing or weak validators. Without an original strong ETag, direct HTTP retains its previous behavior and cannot establish entity identity.
- The [SoundTouch patch](../third_party/gsy-ijk/patches/soundtouch.patch) addresses integer overflow in the correlation and energy calculations tracked in [#4280](https://github.com/CarGuo/GSYVideoPlayer/issues/4280). This is separate from the earlier [AudioTrack reopen](https://github.com/CarGuo/GSYVideoPlayer/pull/4273) and [timestamp](https://github.com/CarGuo/GSYVideoPlayer/pull/4275) fixes.
- [GSY #4281](https://github.com/CarGuo/GSYVideoPlayer/pull/4281) integrated the window energy fix from [IJK #10](https://github.com/CarGuo/ijkplayer/pull/10) at `5b95c0d76ea3ee571babf00fa019b529f062ddf3`. The 17.0.0 build applies the consolidated SoundTouch patch to the pinned base above. It uses a signed 64-bit delta when window energy decreases and recomputes the full window for odd channel counts.
- Keep the default `find_stream_info=1` for MP4/MOV rotation. Give extensionless HLS playlists the correct [MIME type](DECODERS_EN.md#hls-playlists-without-a-filename-extension).
- The [async protocol warning](https://github.com/CarGuo/FFmpeg/blob/7b4aad19e204f16200e23756e6a3fa9d1b3097d4/libavformat/ijkutils.c#L78-L79) still mentions FFmpeg 5.1. Identify FFmpeg by `av_version_info()` and verify the shipped files against the hashes below.

## Regression checks

Run `python3 -B tests/verify-ijk-priming.py --source-root /path/to/patched-ijk` in the main repository with a patched IJK checkout and a C compiler. It compiles the production gate and PCM tracker, including the 1,024-frame prefix with zero or 128 frames played. The output is checked before draining and again after any resampler or SoundTouch tail. The [device lab](../tests/api-coverage/README.md) separately checks playback progress, track changes, output ownership, seeking and the measured rate.

## Files

The standalone and `ex_so` copies have identical SHA-256 hashes.

| ABI | File | SHA-256 |
| --- | --- | --- |
| `arm64-v8a` | `libijkffmpeg.so` | `00b61f14a2e0032d7ceba593aadc5069e8f01633c91bee25b820f89ff37f53e6` |
| `arm64-v8a` | `libijkplayer.so` | `5d04a141e82329393c6c6335e4e4c1854b5857f281d308a85f801afbeb28a731` |
| `arm64-v8a` | `libijksdl.so` | `b5532c44f9da7e3b96dd79c272109a11cf954287be77e5bcfb47f312d5d67b9b` |
| `armeabi-v7a` | `libijkffmpeg.so` | `306559c2d30ce26f104c70f051f24e102141a5f21f5786f34d45ae1de2fd3dee` |
| `armeabi-v7a` | `libijkplayer.so` | `0587085317b2c149246cb6f272286f2ea4551a084a147a73727d5e948a10d5ee` |
| `armeabi-v7a` | `libijksdl.so` | `713a1f01b25f810642aa0d185d32f56e6e1830b181cc0bc6e5ce37e049cfb4ea` |
| `x86_64` | `libijkffmpeg.so` | `9b8fdc91bb35c4c1ccb6d05c0f8bb657a4eaac372263c38ce352c76077a22c1a` |
| `x86_64` | `libijkplayer.so` | `7c3ffa3f77a4a623a1442ecec1420f760cc00da26dda72c2ec99c5bef561d786` |
| `x86_64` | `libijksdl.so` | `3ea2a589cbd21862e2f3d916a3e7ae30f34210ff74c571bbfd51dbd8943713e1` |

## 16.0.0 verification

The three ABI sets have the same dynamic exports and dependencies as the 15.0.0 set. Strong imports resolved against their dependencies and Android API 21 (64-bit) or API 16 (ARMv7) stubs. An arm64 PLP110 with 4 KiB pages passed ten AVIO read and seek checks, including fixed-length and chunked transfers with and without validators and both types of unknown-length response. The device loaded the new FFmpeg library and its trusted test CA. HTTPS read the full fixture, rejected truncation and sent no HTTP requests with the wrong CA or hostname. See [device tests](../tests/r8-consumer/DEVICE.md) and [validation scope](DEVELOPMENT_EN.md). The previous 16 KiB cloud runs used earlier binaries.

## Historical verification of 15.0.0 on 2026-12-16

The GSY demo used a separate debug application ID and test-only fixtures on a Redmi M2104K10AC running Android 13 (API 33, 4 KiB pages). Each run checked process bitness and exercised `GSYVideoBaseManager` with the [15.0.0 binaries](https://github.com/CarGuo/GSYVideoPlayer/blob/v15.0.0/doc/IJK_FFMPEG6_NATIVE.md). Both ABIs also passed independent CA loading with the actual FFmpeg library.

| Device check | arm64-v8a | armeabi-v7a |
| --- | ---: | ---: |
| Playback tests passed | 19/19 | 19/19 |
| Measured software rate at 3× | 3.07× | 3.07× |
| Two consecutive AAC opens at 1.5× | 1.49× / 1.49× | 1.49× / 1.49× |
| Rotation callback for the MP4 fixture with default probing | 270° | 270° |
| RTSP network error callback with a 1 s timeout | 1,114 ms | 1,116 ms |

The suite included local playback, seeking, completion, short and high-sample-rate audio, HTTP, HLS (including an extensionless playlist with the correct MIME type), HTTPS, Exo callbacks, direct TCP RTSP and redirects at each of the four initial stages. Each negative HLS test first completed a trusted stream. The TLS 1.2 loopback servers recorded certificate alerts and no HTTP requests on the nested endpoints with the wrong CA or wrong subject alternative name.

The Debug and signed Release demo APKs contain all nine matching libraries and passed `zipalign -c -P 16 4`. The ARM64 and x86_64 ELF LOAD segments are aligned to 16 KiB. The ARMv7 libraries retain 4 KiB alignment.

Local publication passed for all 15 modules under both `com.shuyu` and `io.github.carguo`. The checks covered POM and Gradle metadata coordinates, cast dependency isolation and matching native files in the standalone and combined AARs. Java, Cast and Compose passed 52 test executions (26 tests in Debug and Release). The session lifecycle suite passed 48/48.

Playback was muted and used no video surface. The results cover timing, callbacks and protocol behavior. They do not establish audible quality, Bluetooth routing, rendered pixels, hardware decoding, x86_64 runtime or 16 KiB device behavior. See the [changelog](UPDATE_VERSION_EN.md#v1500-2026-12-16) for migration details.
