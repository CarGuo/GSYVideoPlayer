# v15.0.0 IJK / FFmpeg 6 native bundle

The three Android ABIs use [FFmpeg n6.1.7 with IJK integration patches](https://github.com/CarGuo/FFmpeg/commit/7b4aad19e204f16200e23756e6a3fa9d1b3097d4) and OpenSSL 3.5.10 (`938b2b47eb2a7c2d12fd0f23aa14b560249883ca`). The [pinned IJK build lane](https://github.com/CarGuo/ijkplayer/blob/5b95c0d76ea3ee571babf00fa019b529f062ddf3/doc/FFMPEG6.md) records toolchains, dependency pins and source instructions.

- `arm64-v8a` and `x86_64`: 16 KiB ELF page layout. The consuming APK/AAB must also be packaged for 16 KiB.
- `armeabi-v7a`: retains its 4 KiB layout. Legacy `armeabi` and `x86`, RTMP, and other player backends are unchanged.
- Choose `ex_so` or the matching standalone modules. Do not mix FFmpeg, player or SDL libraries from different bundles.
- HTTPS remains available. Use FORMAT options `tls_verify=1` and a trusted PEM `ca_file` for server authentication. The default `tls_verify=0` does not verify server identity.
- The OpenSSL [license](https://github.com/CarGuo/ijkplayer/blob/4af4d9f9712efac867eef7de28372c7676335388/doc/third-party/openssl-3.5.10-LICENSE.txt) and IJK/FFmpeg license obligations continue to apply.

## Source and upgrade notes

- [FFmpeg #1](https://github.com/CarGuo/FFmpeg/pull/1) and [IJK #7](https://github.com/CarGuo/ijkplayer/pull/7) introduced the FFmpeg 6 builds used in [GSY #4278](https://github.com/CarGuo/GSYVideoPlayer/pull/4278). The previous v15.0.0 libraries come from [GSY #4279](https://github.com/CarGuo/GSYVideoPlayer/pull/4279), after [FFmpeg #2](https://github.com/CarGuo/FFmpeg/pull/2) restored initial RTSP redirects and [IJK #9](https://github.com/CarGuo/ijkplayer/pull/9) restored local symbol binding and static OpenSSL settings. Rebuild using the [pinned toolchains](BUILD_SO_EN.md).
- The source includes [#4273](https://github.com/CarGuo/GSYVideoPlayer/pull/4273) for AudioTrack reopening and [#4275](https://github.com/CarGuo/GSYVideoPlayer/pull/4275) for small SoundTouch timestamp differences. No extra patch is needed. The portable integer-sample energy calculation described in [#4280](https://github.com/CarGuo/GSYVideoPlayer/issues/4280) was corrected in [IJK #10](https://github.com/CarGuo/ijkplayer/pull/10). This bundle is rebuilt from IJK `5b95c0d76ea3ee571babf00fa019b529f062ddf3` with the same FFmpeg and OpenSSL source pins.
- Keep the default `find_stream_info=1` for MP4/MOV rotation. Give extensionless HLS playlists the correct [MIME type](DECODERS_EN.md#hls-playlists-without-a-filename-extension).
- The [async protocol warning](https://github.com/CarGuo/FFmpeg/blob/7b4aad19e204f16200e23756e6a3fa9d1b3097d4/libavformat/ijkutils.c#L78-L79) still mentions FFmpeg 5.1. Identify FFmpeg by `av_version_info()` and verify the shipped files against the hashes below.

## Files

The standalone and `ex_so` copies have identical SHA-256 hashes.

| ABI | File | SHA-256 |
| --- | --- | --- |
| `arm64-v8a` | `libijkffmpeg.so` | `31fa24a6ac7720f2297af6e973a9610a6f19a3852d54ff1cfea1138697185195` |
| `arm64-v8a` | `libijkplayer.so` | `75b6eb96525a606f7063b477524860ac1077f38a1ef6ecdc66e002f74a62603e` |
| `arm64-v8a` | `libijksdl.so` | `acb3f8e57c4c79d6b7cef0702bdd272260c81c0cd4d5afdbba8c6b62f57d688c` |
| `armeabi-v7a` | `libijkffmpeg.so` | `a15e10f2d0c362ffb97b3881a04af28fa927807886169392202c3298af5546d1` |
| `armeabi-v7a` | `libijkplayer.so` | `d54c0ee2d52696f1c945d49bacc3144cd3b28a6de480d34a8496eea424e66ba4` |
| `armeabi-v7a` | `libijksdl.so` | `bde4068b2475ed3a1eceb91ff9fdfd686bc7985d82e8b922c0c0f2d9ac1cfb53` |
| `x86_64` | `libijkffmpeg.so` | `ff76eb1c82e325d6a9f4f72e8cc291f41c55aa6e2551286824c826bd28c478b5` |
| `x86_64` | `libijkplayer.so` | `b34596cb9f0d810cd92ac739a672c8743729f7b36b881f692e71c608d625468c` |
| `x86_64` | `libijksdl.so` | `8c7145e987e4778c2b1b86221f8da6c64ea23c8cd55bbdb4c4c188642dea6db8` |

## Previous v15.0.0 verification on 2026-12-16

The GSY demo used a separate debug application ID and test-only fixtures on a Redmi M2104K10AC running Android 13 (API 33, 4 KiB pages). Each run checked process bitness and exercised `GSYVideoBaseManager` with the pre-#4280 native files from GSY #4279. Both ABIs also passed independent CA loading with the actual FFmpeg library.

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
