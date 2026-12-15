# IJK / FFmpeg 6 native bundle

The three Android ABIs use [FFmpeg n6.1.7 with IJK integration patches](https://github.com/CarGuo/FFmpeg/commit/7b4aad19e204f16200e23756e6a3fa9d1b3097d4) and OpenSSL 3.5.10 (`938b2b47eb2a7c2d12fd0f23aa14b560249883ca`). The IJK player includes the existing SoundTouch fixes; SDL retains the existing AudioTrack large-buffer fix. The [pinned IJK build lane](https://github.com/CarGuo/ijkplayer/blob/4af4d9f9712efac867eef7de28372c7676335388/doc/FFMPEG6.md) records toolchains, dependency pins and source instructions.

- `arm64-v8a` and `x86_64`: 16 KiB ELF page layout. The consuming APK/AAB must also be packaged for 16 KiB.
- `armeabi-v7a`: retains its 4 KiB layout. Legacy `armeabi` and `x86`, RTMP, and other player backends are unchanged.
- Choose `ex_so` or the matching standalone modules. Do not mix FFmpeg, player or SDL libraries from different bundles.
- HTTPS remains available. Use FORMAT options `tls_verify=1` and a trusted PEM `ca_file` for server authentication; the default is unchanged.
- The OpenSSL [license](https://github.com/CarGuo/ijkplayer/blob/4af4d9f9712efac867eef7de28372c7676335388/doc/third-party/openssl-3.5.10-LICENSE.txt) and IJK/FFmpeg license obligations continue to apply.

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
