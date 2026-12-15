# IJK / FFmpeg 6 native bundle

The three Android ABIs use [FFmpeg n6.1.7 with IJK integration patches](https://github.com/CarGuo/FFmpeg/commit/01c4ac01ced506b2676d4a573caa86fc53e4329a) and OpenSSL 3.5.10 (`938b2b47eb2a7c2d12fd0f23aa14b560249883ca`). The IJK player includes the existing SoundTouch fixes; SDL retains the existing AudioTrack large-buffer fix. The [pinned IJK build lane](https://github.com/CarGuo/ijkplayer/blob/b7a9bbcb5108ea5f6295d59be5a1b537316a22bd/doc/FFMPEG6.md) records toolchains, dependency pins and source instructions.

- `arm64-v8a` and `x86_64`: 16 KiB ELF page layout. The consuming APK/AAB must also be packaged for 16 KiB.
- `armeabi-v7a`: retains its 4 KiB layout. Legacy `armeabi` and `x86`, RTMP, and other player backends are unchanged.
- Choose `ex_so` or the matching standalone modules. Do not mix FFmpeg, player or SDL libraries from different bundles.
- HTTPS remains available. Use FORMAT options `tls_verify=1` and a trusted PEM `ca_file` for server authentication; the default is unchanged.
- The OpenSSL [license](https://github.com/CarGuo/ijkplayer/blob/b7a9bbcb5108ea5f6295d59be5a1b537316a22bd/doc/third-party/openssl-3.5.10-LICENSE.txt) and IJK/FFmpeg license obligations continue to apply.

## Files

The standalone and `ex_so` copies have identical SHA-256 hashes.

| ABI | File | SHA-256 |
| --- | --- | --- |
| `arm64-v8a` | `libijkffmpeg.so` | `1532eabc30f28c55841cc1c69f6653714d22a29f9f7a63c01eaa0ec7806439eb` |
| `arm64-v8a` | `libijkplayer.so` | `8e359571e75bf785c963efd9697ca3dbc86cb1cbe0967ae813e3995a66d252fa` |
| `arm64-v8a` | `libijksdl.so` | `a22383acd078aaa4f372ece8bb3d2693e36cdadab4400e500b7115a46f6af4e2` |
| `armeabi-v7a` | `libijkffmpeg.so` | `cf77c649d4c4f5a48e33ebe648352d1688616d227fb78755441cd59de5f37da7` |
| `armeabi-v7a` | `libijkplayer.so` | `b4d61b3de841f12e8568a3856a2107d83ea476767a24deab77ad383f5ec8a68a` |
| `armeabi-v7a` | `libijksdl.so` | `ed4c787a5c6f419ffa3bbcba3d7c9e79380cd96e32dba673cf06d3cbde2cc7a4` |
| `x86_64` | `libijkffmpeg.so` | `a57674e1431bc9d6803be63a27088ddbb25d3e678926f2a57fffb983cf72a145` |
| `x86_64` | `libijkplayer.so` | `5aede7f99c31d7f251f7fe1f9822af7ff55f1b53a23b36e9b3529fdc9a3e37cb` |
| `x86_64` | `libijksdl.so` | `90bd8ff1a31c0d0f32267fbe4f990841b8a276c0556e24e901dd885b9873a16e` |
