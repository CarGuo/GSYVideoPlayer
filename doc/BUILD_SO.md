# v17.0.0 IJK / FFmpeg 6 原生库构建

[English](BUILD_SO_EN.md)

[17.0.0 的 IJK 适配器](ENGINES_17.md)在三个 ABI 上都更新了 `libijkplayer.so`，修复切换 SoundTouch 模式时音频可能无法启动的问题。`libijkffmpeg.so` 和 `libijksdl.so` 与 16.0.0 一致。单独接入 System、Ali 或 Media3 时无需 IJK 原生库。

按[依赖说明](DEPENDENCIES.md)为 `gsyvideoplayer-ijk` 选择 `ex_so` 或独立 ABI 模块。升级时检查宿主的 `jniLibs` 和最终安装包，避免旧的 `libijkplayer.so` 覆盖新版。三种库的 SHA-256 见[原生库清单](IJK_FFMPEG6_NATIVE.md#files)。

**复建这套原生库请使用本仓库的 [rebuild.py](../third_party/gsy-ijk/rebuild.py)。** 它在固定上游版本上应用 [IJK](../third_party/gsy-ijk/patches/ijk.patch)、[FFmpeg](../third_party/gsy-ijk/patches/ffmpeg.patch) 和 [SoundTouch](../third_party/gsy-ijk/patches/soundtouch.patch) 补丁，包含 AudioTrack 启动、片尾循环、HTTP 断流与定位、整数采样溢出的修复。直接运行固定上游的构建脚本会得到 15.0.0 基线。

## 源码和工具链

- [IJK 构建脚本 `4af4d9f9`](https://github.com/CarGuo/ijkplayer/blob/4af4d9f9712efac867eef7de28372c7676335388/android/contrib/compile-ffmpeg6.sh) 已包含 15.0.0 使用的 AudioTrack 大缓冲和 SoundTouch 时间戳抖动修复。
- [初始化脚本](https://github.com/CarGuo/ijkplayer/blob/4af4d9f9712efac867eef7de28372c7676335388/init-android-ffmpeg6.sh) 固定了 [FFmpeg n6.1.7 + IJK 集成补丁 `7b4aad19`](https://github.com/CarGuo/FFmpeg/commit/7b4aad19e204f16200e23756e6a3fa9d1b3097d4)、[OpenSSL 3.5.10 `938b2b47`](https://github.com/openssl/openssl/commit/938b2b47eb2a7c2d12fd0f23aa14b560249883ca)、libyuv 和 SoundTouch。
- 在 Linux x86_64 上准备 Python 3.9+、Bash、Git、Perl、GNU tar、GNU Make、`sha256sum`、`strings` 和下表中的 Android NDK。构建 x86_64 还需要 NASM。

| 构建参数 | Android ABI | NDK 版本 | 原生 API | ELF 页对齐 | GSY 独立模块 |
| --- | --- | --- | --- | --- | --- |
| `arm64` | `arm64-v8a` | r28c · 28.2.13676358 | 21 | 16 KiB | `gsyVideoPlayer-armv64` |
| `armv7a` | `armeabi-v7a` | r22b · 22.1.7171670 | 16 | 4 KiB | `gsyVideoPlayer-armv7a` |
| `x86_64` | `x86_64` | r28c · 28.2.13676358 | 21 | 16 KiB | `gsyVideoPlayer-x86_64` |

表中的 API 用于编译原生库。GSY Java 核心最低仍为 API 23。旧 `armeabi`、`x86` 和独立 RTMP 模块不在这套构建中。

## 准备固定源码

在 GSYVideoPlayer 仓库根目录打开 Bash，设置好 `ANDROID_HOME`，确保两套 NDK 都在 `$ANDROID_HOME/ndk/` 下。从零准备源码时执行下面的联网步骤，然后在同一个终端继续。已有初始化完成的干净源码时，可跳过这一步，直接将 `ijk` 设为 IJK 仓库的绝对路径，`work` 设为仓库外的可写目录。若系统临时分区禁止执行程序，请将 `TMPDIR` 设为允许执行的目录。

```bash
set -euo pipefail
work="$(mktemp -d)"
ijk="$work/ijkplayer"
git init -q "$ijk"
git -C "$ijk" fetch --depth 1 https://github.com/CarGuo/ijkplayer.git 4af4d9f9712efac867eef7de28372c7676335388
git -C "$ijk" checkout --detach FETCH_HEAD
"$ijk/init-android-ffmpeg6.sh"
```

## 离线复建 17.0.0 原生库

[复建脚本](../third_party/gsy-ijk/README.md)核对五个仓库的提交和工作区状态，在临时副本中应用补丁，再按 [sources.sha256](../third_party/gsy-ijk/sources.sha256) 核对源码、测试与三份 ABI 配置。请保持输入仓库干净，避免手动重复打补丁。输出目录须尚不存在。只需检查输入及脚本语法时，可运行 `python3 -B third_party/gsy-ijk/rebuild.py "$ijk" --check`。

```bash
set -euo pipefail
out="$work/ijk-17"
python3 -B third_party/gsy-ijk/rebuild.py "$ijk" --ndks "$ANDROID_HOME/ndk" --out "$out"
(cd "$out" && sha256sum -c SHA256SUMS)
printf '%s\n' "$out"
```

每个 ABI 的三份库在 `$out/<Android ABI>/`，构建清单和配置头在 `$out/evidence/<Android ABI>/`。根目录的 `SHA256SUMS` 用于核对本次生成的文件。不同环境重编可能产生不同的二进制摘要。

## 成套替换和打包

1. 每个 ABI 从同一次构建的对应目录取出 `libijkffmpeg.so`、`libijkplayer.so` 和 `libijksdl.so`。同步更新表中独立模块和 `gsyVideoPlayer-ex_so` 的 `src/main/jniLibs/<Android ABI>/`，核对两处文件的 SHA-256。应用只引入一套对应 ABI 的库。
2. 保留 FFmpeg 内部符号本地绑定（`-Bsymbolic`）、OpenSSL 静态构建（`no-shared no-module no-dso`）和 ARMv7 的 `-fno-unroll-loops`。脚本还会检查 OpenSSL 运行路径，避免将主机构建临时目录带到设备上。
3. 分别检查 64 位 ELF 的 LOAD 对齐和最终 APK 内未压缩原生库的 ZIP 对齐。可用 Android SDK Build Tools 的 `zipalign -c -P 16 -v 4 app-release.apk` 检查 APK。使用 AAB 时也要核对生成的 APK。

## 历史构建 15.0.0

只复现旧版时，准备好上述固定源码后运行以下命令。产物位于 IJK 下的 `android/contrib/build/ffmpeg6-<构建参数>/output/`。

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

`build-manifest.txt` 记录本次构建的源码提交、配置和三份库的 SHA-256。最后一步核对本地输出与本地清单。如需定制旧版，请调整[对应 ABI 的配置](https://github.com/CarGuo/ijkplayer/tree/4af4d9f9712efac867eef7de28372c7676335388/android/contrib/ffmpeg6)，脚本要求已跟踪文件与当前提交一致。选项示例见[编解码配置](DECODERS.md)。

构建细节和许可证入口见 [IJK FFmpeg 6 指南](https://github.com/CarGuo/ijkplayer/blob/4af4d9f9712efac867eef7de28372c7676335388/doc/FFMPEG6.md)。复现旧版请参阅 [v14.1.0 的 FFmpeg 5 指南](https://github.com/CarGuo/GSYVideoPlayer/blob/v14.1.0/doc/BUILD_SO.md) 或 [FFmpeg 4.3 历史补丁](../16kpatch/README.md)。
