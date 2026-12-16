# v15.0.0 IJK / FFmpeg 6 原生库构建

[English](BUILD_SO_EN.md)

直接接入 GSYVideoPlayer 时，按[依赖说明](DEPENDENCIES.md)选择整包或独立 ABI 模块即可。需要定制编解码器或自行构建时，使用下面的固定源码和工具链。仓库内原生库的 SHA-256 见[三 ABI 清单](IJK_FFMPEG6_NATIVE.md)。

## 源码和工具链

- [IJK 构建脚本 `4af4d9f9`](https://github.com/CarGuo/ijkplayer/blob/4af4d9f9712efac867eef7de28372c7676335388/android/contrib/compile-ffmpeg6.sh) 已包含 AudioTrack 大缓冲和 SoundTouch 时间戳抖动修复。无需再给 v15 源码套用旧版补丁。
- [初始化脚本](https://github.com/CarGuo/ijkplayer/blob/4af4d9f9712efac867eef7de28372c7676335388/init-android-ffmpeg6.sh) 固定了 [FFmpeg n6.1.7 + IJK 集成补丁 `7b4aad19`](https://github.com/CarGuo/FFmpeg/commit/7b4aad19e204f16200e23756e6a3fa9d1b3097d4)、[OpenSSL 3.5.10 `938b2b47`](https://github.com/openssl/openssl/commit/938b2b47eb2a7c2d12fd0f23aa14b560249883ca)、libyuv 和 SoundTouch。
- 在 Linux x86_64 上准备 Bash、Git、Perl、GNU Make、`sha256sum`、`strings` 和下表中的 Android NDK。构建 x86_64 还需要 NASM 或 YASM。

| 构建参数 | Android ABI | NDK 版本 | 原生 API | ELF 页对齐 | GSY 独立模块 |
| --- | --- | --- | --- | --- | --- |
| `arm64` | `arm64-v8a` | r28c · 28.2.13676358 | 21 | 16 KiB | `gsyVideoPlayer-armv64` |
| `armv7a` | `armeabi-v7a` | r22b · 22.1.7171670 | 16 | 4 KiB | `gsyVideoPlayer-armv7a` |
| `x86_64` | `x86_64` | r28c · 28.2.13676358 | 21 | 16 KiB | `gsyVideoPlayer-x86_64` |

表中的 API 用于编译原生库。GSY Java 核心最低仍为 API 23。旧 `armeabi`、`x86` 和独立 RTMP 模块不在这套构建中。

## 在新目录构建

以下命令假定已设置 `ANDROID_HOME`，两套 NDK 均安装在其 `ndk/` 目录中。请使用全新目录，脚本会校验源码和 NDK 版本，拒绝覆盖已有的 `output/`。构建脚本会自动初始化依赖并编译 FFmpeg、player 和 SDL。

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

`build-manifest.txt` 记录本次构建的源码提交、配置和三份库的 SHA-256。最后一步核对本地输出与本地清单。重新构建的文件可能与 GSY 仓库内的文件有字节差异。定制时修改[对应 ABI 的配置](https://github.com/CarGuo/ijkplayer/tree/4af4d9f9712efac867eef7de28372c7676335388/android/contrib/ffmpeg6)，脚本要求已跟踪文件与当前提交一致。选项示例见[编解码配置](DECODERS.md)。

## 成套替换和打包

1. 每个 ABI 从同一个 `output/` 取出 `libijkffmpeg.so`、`libijkplayer.so` 和 `libijksdl.so`。同步更新表中独立模块和 `gsyVideoPlayer-ex_so` 的 `src/main/jniLibs/<Android ABI>/`，核对两处文件的 SHA-256。应用只引入一套对应 ABI 的库。
2. 保留 FFmpeg 内部符号本地绑定（`-Bsymbolic`）、OpenSSL 静态构建（`no-shared no-module no-dso`）和 ARMv7 的 `-fno-unroll-loops`。脚本还会检查 OpenSSL 运行路径，避免将主机构建临时目录带到设备上。
3. 分别检查 64 位 ELF 的 LOAD 对齐和最终 APK 内未压缩原生库的 ZIP 对齐。可用 Android SDK Build Tools 的 `zipalign -c -P 16 -v 4 app-release.apk` 检查 APK。使用 AAB 时也要核对生成的 APK。

构建细节和许可证入口见 [IJK FFmpeg 6 指南](https://github.com/CarGuo/ijkplayer/blob/4af4d9f9712efac867eef7de28372c7676335388/doc/FFMPEG6.md)。复现旧版请参阅 [v14.1.0 的 FFmpeg 5 指南](https://github.com/CarGuo/GSYVideoPlayer/blob/v14.1.0/doc/BUILD_SO.md) 或 [FFmpeg 4.3 历史补丁](../16kpatch/README.md)。
