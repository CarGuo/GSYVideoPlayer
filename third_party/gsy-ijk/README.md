# GSY 16.0.0 的 IJK 原生库复建

固定 [IJK 4af4d9f9](https://github.com/CarGuo/ijkplayer/tree/4af4d9f9712efac867eef7de28372c7676335388)、FFmpeg 6.1.7 和 OpenSSL 3.5.10，沿用[上游 Linux 构建参数](https://github.com/CarGuo/ijkplayer/blob/4af4d9f9712efac867eef7de28372c7676335388/android/contrib/compile-ffmpeg6.sh)。

| 补丁 | 修复及回归重点 |
|---|---|
| [IJK](patches/ijk.patch) | 仅在播放头可信时按剩余 PCM 缩短片尾等待。断流后保留错误，成功定位后可恢复，避免误触发循环 |
| [FFmpeg](patches/ffmpeg.patch) | 核对 HTTP 重连和定位时的资源标识与偏移。重置分块结束状态，区分本次范围和资源总长，允许压缩流从零完整重读 |
| [SoundTouch](patches/soundtouch.patch) | 修复整数采样的能量与相关性溢出，覆盖极值和 MMX 非对齐读取 |

## 离线复建

准备 Linux x86_64、Python 3.9+、Git、Bash、GNU tar、make、Perl、binutils、NASM 及本地 NDK。提前按上游 [init-android-ffmpeg6.sh](https://github.com/CarGuo/ijkplayer/blob/4af4d9f9712efac867eef7de28372c7676335388/init-android-ffmpeg6.sh) 在 IJK 仓库内准备 FFmpeg、OpenSSL、libyuv 和 SoundTouch。五个 Git 仓库都应位于指定提交且工作区干净。

在本目录运行。请将路径替换为本机路径，输出目录须尚不存在。临时和输出目录都应放在 IJK 源码外，构建路径避免空格。

```sh
python3 -B rebuild.py /src/ijkplayer --check
python3 -B rebuild.py /src/ijkplayer --ndks /opt/android-sdk/ndk --out /build/ijk-16
cd /build/ijk-16 && sha256sum -c SHA256SUMS
```

`--check` 在临时副本应用补丁，按 [sources.sha256](sources.sha256) 核验改过的源码、测试与三份编译配置，再检查构建脚本语法。构建时同样执行这些检查。脚本只读取原仓库，在临时副本中用摘要检查代替再次初始化。可通过 `JOBS` 指定并行度。

| ABI | NDK | 最低 API | ELF 对齐 |
|---|---|---|---|
| arm64-v8a、x86_64 | 28.2.13676358 | 21 | 16 KiB |
| armeabi-v7a | 22.1.7171670 | 16 | 4 KiB |

输出包含每种 ABI 的三个 SO、构建清单、配置头和补丁。不同构建环境的二进制摘要可能不同。换库时同一 ABI 的三个库应整组同步至独立模块及 `ex_so`，再核验 [原生库清单](../../doc/IJK_FFMPEG6_NATIVE.md)、安装包对齐与真机播放。
