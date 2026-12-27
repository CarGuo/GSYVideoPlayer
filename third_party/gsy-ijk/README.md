# GSY 17.0.0 的 IJK 原生库复建

固定 [IJK 4af4d9f9](https://github.com/CarGuo/ijkplayer/tree/4af4d9f9712efac867eef7de28372c7676335388)、FFmpeg 6.1.7 和 OpenSSL 3.5.10，沿用[上游 Linux 构建参数](https://github.com/CarGuo/ijkplayer/blob/4af4d9f9712efac867eef7de28372c7676335388/android/contrib/compile-ffmpeg6.sh)。

与 16.0.0 相比，三个 ABI 的 `libijkplayer.so` 都已更新，`libijkffmpeg.so` 和 `libijksdl.so` 保持不变。17.0.0 的 IJK 补丁处理 SoundTouch 切换时的启动等待。若设备尚未播完一整个硬件缓冲区且队列还有真实 PCM 待播，先用当前模式继续供给数据。播放头首次前进仍可能随即欠载。队列为空时可直接切换。回归应覆盖启动阈值较高的设备，并检查暂停、定位和队列切换后不会使用上一轮的播放头。

| 补丁 | 修复及回归重点 |
|---|---|
| [IJK](patches/ijk.patch) | 切换音频模式前确保当前队列能够启动。仅在播放头可信时按剩余 PCM 缩短片尾等待。断流后保留错误，成功定位后可恢复，避免误触发循环 |
| [FFmpeg](patches/ffmpeg.patch) | 核对 HTTP 重连和定位时的资源标识与偏移。重置分块结束状态，区分本次范围和资源总长，允许压缩流从零完整重读 |
| [SoundTouch](patches/soundtouch.patch) | 修复整数采样的能量与相关性溢出，覆盖极值和 MMX 非对齐读取 |

### 启动与模式切换回归

在主仓库根目录执行 `python3 -B tests/verify-ijk-priming.py --source-root /path/to/patched-ijk`。输入必须是已应用本仓库补丁的 IJK 源码副本。脚本用本机 C 编译器运行实际播放头跟踪器和切换判断，验证写入 1,024 帧后播放 0 帧或 128 帧、旧队列、纯静音和缓冲区边界。重采样器或 SoundTouch 排出的尾音也会改变队列状态，因此进入排空前和提交切换前均需检查。另按[真机说明](../../tests/api-coverage/README.md)测试日常起播、立即切换、暂停、切轨、定位和变速进度。

## 离线复建

准备 Linux x86_64、Python 3.9+、Git、Bash、GNU tar、make、Perl、binutils、NASM 及本地 NDK。提前按上游 [init-android-ffmpeg6.sh](https://github.com/CarGuo/ijkplayer/blob/4af4d9f9712efac867eef7de28372c7676335388/init-android-ffmpeg6.sh) 在 IJK 仓库内准备 FFmpeg、OpenSSL、libyuv 和 SoundTouch。五个 Git 仓库都应位于指定提交且工作区干净。

在本目录运行。请将路径替换为本机路径，输出目录须尚不存在。临时和输出目录都应放在 IJK 源码外，构建路径避免空格。

```sh
python3 -B rebuild.py /src/ijkplayer --check
python3 -B rebuild.py /src/ijkplayer --ndks /opt/android-sdk/ndk --out /build/ijk-17
cd /build/ijk-17 && sha256sum -c SHA256SUMS
```

`--check` 在临时副本应用补丁，按 [sources.sha256](sources.sha256) 核验改过的源码、测试与三份编译配置，再检查构建脚本语法。构建时同样执行这些检查。脚本只读取原仓库，在临时副本中用摘要检查代替再次初始化。可通过 `JOBS` 指定并行度。

| ABI | NDK | 最低 API | ELF 对齐 |
|---|---|---|---|
| arm64-v8a、x86_64 | 28.2.13676358 | 21 | 16 KiB |
| armeabi-v7a | 22.1.7171670 | 16 | 4 KiB |

输出包含每种 ABI 的三个 SO、构建清单、配置头和补丁。不同构建环境的二进制摘要可能不同。换库时同一 ABI 的三个库应整组同步至独立模块及 `ex_so`，再核验 [原生库清单](../../doc/IJK_FFMPEG6_NATIVE.md)、安装包对齐与真机播放。
