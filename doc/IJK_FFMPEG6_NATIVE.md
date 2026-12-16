# v15.0.0 IJK / FFmpeg 6 native bundle

The three Android ABIs use [FFmpeg n6.1.7 with IJK integration patches](https://github.com/CarGuo/FFmpeg/commit/7b4aad19e204f16200e23756e6a3fa9d1b3097d4) and OpenSSL 3.5.10 (`938b2b47eb2a7c2d12fd0f23aa14b560249883ca`). The [pinned IJK build lane](https://github.com/CarGuo/ijkplayer/blob/4af4d9f9712efac867eef7de28372c7676335388/doc/FFMPEG6.md) records toolchains, dependency pins and source instructions.

- `arm64-v8a` and `x86_64`: 16 KiB ELF page layout. The consuming APK/AAB must also be packaged for 16 KiB.
- `armeabi-v7a`: retains its 4 KiB layout. Legacy `armeabi` and `x86`, RTMP, and other player backends are unchanged.
- Choose `ex_so` or the matching standalone modules. Do not mix FFmpeg, player or SDL libraries from different bundles.
- HTTPS remains available. Use FORMAT options `tls_verify=1` and a trusted PEM `ca_file` for server authentication. The default `tls_verify=0` does not verify server identity.
- The OpenSSL [license](https://github.com/CarGuo/ijkplayer/blob/4af4d9f9712efac867eef7de28372c7676335388/doc/third-party/openssl-3.5.10-LICENSE.txt) and IJK/FFmpeg license obligations continue to apply.

## Source and upgrade notes

- [FFmpeg #1](https://github.com/CarGuo/FFmpeg/pull/1) and [IJK #7](https://github.com/CarGuo/ijkplayer/pull/7) introduced the FFmpeg 6 builds used in [GSY #4278](https://github.com/CarGuo/GSYVideoPlayer/pull/4278). The **final** libraries come from [GSY #4279](https://github.com/CarGuo/GSYVideoPlayer/pull/4279), after [FFmpeg #2](https://github.com/CarGuo/FFmpeg/pull/2) restored initial RTSP redirects and [IJK #9](https://github.com/CarGuo/ijkplayer/pull/9) restored local symbol binding and static OpenSSL settings. Rebuild using the [pinned toolchains](BUILD_SO_EN.md).
- The source includes [#4273](https://github.com/CarGuo/GSYVideoPlayer/pull/4273) for AudioTrack reopening and [#4275](https://github.com/CarGuo/GSYVideoPlayer/pull/4275) for small SoundTouch timestamp differences. No extra patch is needed. The separate integer-sample issue in [#4280](https://github.com/CarGuo/GSYVideoPlayer/issues/4280) remains open.
- Keep the default `find_stream_info=1` for MP4/MOV rotation. Give extensionless HLS playlists the correct [MIME type](DECODERS_EN.md#hls-playlists-without-a-filename-extension).
- The [async protocol warning](https://github.com/CarGuo/FFmpeg/blob/7b4aad19e204f16200e23756e6a3fa9d1b3097d4/libavformat/ijkutils.c#L78-L79) still mentions FFmpeg 5.1. Identify FFmpeg by `av_version_info()` and verify the shipped files against the hashes below.

## Files

The standalone and `ex_so` copies have identical SHA-256 hashes.

| ABI | File | SHA-256 |
| --- | --- | --- |
| `arm64-v8a` | `libijkffmpeg.so` | `7de7ccb701a2e474a2f1ab0f08c88b74bed01d1c0508b4e3193d7cc36eefacee` |
| `arm64-v8a` | `libijkplayer.so` | `a9410ba8afe168d30ccf380342ad6dbea61440ed53cc0125fc9127f12f6fda87` |
| `arm64-v8a` | `libijksdl.so` | `4bf14ee70b0059bc18e9b38d86d42f384ef5c740b234339563ef7560f3c3688a` |
| `armeabi-v7a` | `libijkffmpeg.so` | `69a816c75c2fb268c2e0dc66e3ff5eb774712d72c791785dac5a3368a336b105` |
| `armeabi-v7a` | `libijkplayer.so` | `fbd8db076b21526efcb48421acf5dc864a30c3afd1dac1b0e2feee0b5fd4f0be` |
| `armeabi-v7a` | `libijksdl.so` | `f7d035bb45de1c0317f1067e99585cfdf877b0c4084ae9a3093673c12ad6847f` |
| `x86_64` | `libijkffmpeg.so` | `a0043fc8d3b565eaa42e5ed139098fd4fbe00d03b191bae6d181927cb79a44f5` |
| `x86_64` | `libijkplayer.so` | `5596c017b7d1ea9e525eba9ec768810fd8cbfc6462c5c0471aade985016e3893` |
| `x86_64` | `libijksdl.so` | `562307061c9133dd04e15edc741513215248587962c846ad288d573c9a1da62c` |

## Verification on 2026-12-16

The GSY demo used a separate debug application ID and test-only fixtures on a Redmi M2104K10AC running Android 13 (API 33, 4 KiB pages). Each run checked process bitness and exercised `GSYVideoBaseManager` with the native files identified above. Both ABIs also passed independent CA loading with the actual FFmpeg library.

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
