# 17.0.0 真机回归

## 一、直接执行

### 运行已安装的测试包

[验证脚本](../verify-release.sh)在仓库根目录构建 Demo、R8 样例和测试 APK。本地 Maven 仓库为 `build/verification-maven17`。选择已授权的真机，核对测试签名、安装包 ID 和测试入口。R8 各样例的默认包名相同，建议用独立包名并排安装，保留手机原应用。下面的脚本只启动指定的已安装包，均不执行安装、卸载或清空日志。

| 测试包 | Release APK 目录 | 检查范围 |
|---|---|---|
| Java | `tests/r8-consumer/build/outputs/apk/release` | 旧调用入口、初始化、静音、首帧、暂停、定位、窗口交接 |
| Compose | `tests/r8-consumer/build/compose-smoke/outputs/apk/release` | 新控制器、同会话更换输出、暂停、标题、直接读帧与公开截图接口 |
| Kotlin 1.9.20 宿主 | `tests/kotlin-legacy-host/build/outputs/apk/release` | 旧编译器字节码、内核选择、暂停和定位、释放 |
| 播放实验 | `tests/r8-consumer/build/playback-lab/outputs/apk/release` | 会话探针、窗口切换、故障注入、资源释放 |
| Demo | `app/build/outputs/apk/release` | 播放列表、双路、折叠布局、遥控、网页、画中画、投屏发现 |

先设置 `ANDROID_SERIAL`，或给每个脚本传入 `--serial`。以下为独立包名示例，按测试机实际安装的包名替换。R8 入口保留原类名，并使用 `android.permission.DUMP`。裸视频截图使用 PixelCopy，Compose 出画验收需要 API 24 及以上。Demo 需要 API 26 及以上。

```sh
python3 tests/r8-consumer/run-installed.py --serial "$ANDROID_SERIAL" --package com.shuyu.gsy.fulltest.v17.smoke --runs 2
python3 tests/r8-consumer/run-installed.py --serial "$ANDROID_SERIAL" --package com.shuyu.gsy.fulltest.v17.compose --compose --runs 2
python3 tests/r8-consumer/run-installed.py --serial "$ANDROID_SERIAL" --package com.shuyu.gsy.fulltest.v17.legacy --legacy --runs 2
python3 tests/verify-library.py --serial "$ANDROID_SERIAL" --package com.example.gsyvideoplayer.v17.smoke --engine MEDIA3
```

Java 和 Compose 每轮必须收到本次启动编号、三个内核各自的完成记录和最终完成记录。[Kotlin 1.9.20 宿主](../kotlin-legacy-host/build.gradle)使用独立的 AGP 8 工程和本地仓库，按每个内核定位前后的播放时间及实际耗时判断是否确实发生跳转。Compose 每个内核重新挂载三次，前后保持同一会话、同一次准备和同一条媒体，输出编号递增。直接读帧和公开截图均检查有效像素，最后一次截图包含控件。日志中的 `manifest`、`title`、`capture` 分别标明入口声明、标题和公开截图的失败阶段。

Demo 验收可以重复指定 `--engine MEDIA3`、`--engine SYSTEM`、`--engine IJK`、`--engine ALI` 和 `--mode`。默认检查所有内核和模式。设备允许播放、画面有效、时间推进均要满足。遥控要求按键逐次到达，网页要求 WebView 导航回调实际切换视频。投屏仅检查本地出画与设备发现，如需确认远端播放、进度和切回，需另用已获授权的接收端。没有授权的阿里云播放器会单列阻塞，脚本退出码为 2。出现功能失败时退出码为 1。

### 播放实验

实验包要求 API 24 及以上。以下是已安装独立包的短测示例。`--engine` 取 0、1、2 时分别选择 IJK、Media3、系统播放器。`--cold` 只结束指定测试包进程。测试期间保持屏幕可见，按实际时长、型号和系统记录结果。

```sh
lab=com.shuyu.gsy.fulltest.v17.lab
python3 tests/r8-consumer/run-lab.py bench --package "$lab" --engine 0 --cold --count 8
python3 tests/r8-consumer/run-lab.py switch --package "$lab" --cold --seconds 120
python3 tests/r8-consumer/run-lab.py loop --package "$lab" --engine 1 --cold --seconds 70
python3 tests/r8-consumer/run-lab.py loop --package "$lab" --engine 0 --cold --seconds 65 --video-only
python3 tests/r8-consumer/run-audio.py --package "$lab"
```

- `bench` 记录冷进程首次起播和后续样本，逐次核对准备、首帧和定位。
- `switch` 使用横竖两条本地素材，在不同内核间切换并核对全屏前后画面和释放。
- `loop` 使用约 20.83 秒的本地素材，在同一会话内循环，核对回绕、进度和最后一帧。IJK 的 `--video-only` 在打开媒体时禁用音频流，检查回执中的 `videoOnly=true`。
- `run-audio.py` 默认检查四个内核，也可以重复传入 `--engine MEDIA3`、`--engine IJK`、`--engine SYSTEM`、`--engine ALI`。Media3 直接校验两条本地脉冲音轨的非零 PCM、脉冲间隔、增益、静音和 AudioTrack 播放头。
- IJK、系统和阿里云内核先确认两条音轨依次独占选中，再由设备脚本筛选测试进程的 AudioFlinger 输出，要求每条音轨实际消费至少 2.1 秒的 PCM 帧。音频服务没有提供可核对的计数时验证失败。阿里云许可不足时单列阻塞，退出码为 2，其他验证失败时退出码为 1。
- 测试不会录音或调整系统音量。原生内核的帧计数不能证明样本振幅，所有测试均无法测量扬声器声压。

### 弱网

使用临时工作目录将项目素材无转码分片。先检查 `adb reverse --list`，端口已被其他程序使用时不要覆盖。服务只监听本机环回地址。

```sh
work=$(mktemp -d)
mkdir "$work/hls" "$work/dash"
ffmpeg -v error -i app/src/main/res/raw/test.mp4 -c copy -hls_time 3 -hls_playlist_type vod \
  -hls_segment_filename "$work/hls/seg%03d.ts" "$work/hls/index.m3u8"
ffmpeg -v error -i app/src/main/res/raw/test.mp4 -c copy -map 0 -seg_duration 3 -f dash "$work/dash/index.mpd"
python3 tests/r8-consumer/weak-link.py --hls-dir "$work/hls" --dash-dir "$work/dash" | tee origin.log
```

另开一个终端运行，结束后停止测试服务，仅撤销本次创建的映射。

```sh
(
  set -e
  adb reverse --no-rebind tcp:18744 tcp:18744
  trap 'adb reverse --remove tcp:18744' EXIT
  check_playback() {
    log="client-$1-$2.log"
    mode="$1"
    engine="$2"
    shift 2
    python3 tests/r8-consumer/run-lab.py "$mode" --package "$lab" --engine "$engine" --cold "$@" > "$log"
    python3 tests/r8-consumer/verify-weak.py origin.log "$log" "$@"
  }
  for engine in 0 1 2
  do
    check_playback slow "$engine"
  done
  for mode in hls dash broken
  do
    check_playback "$mode" 1
  done
  check_playback hls 0
  check_playback broken 2
  check_playback broken 0 --http-hook
)
```

按运行编号匹配服务端和客户端。首段放行 640 KiB，此后每条受控连接约 32 KiB/s 持续 5 秒，暂停供数 5 秒，再恢复。HLS 累计分片偏移，DASH 仅限制视频轨。`broken` 还主动截断一次响应，应查证重新连接和 Range，不能只看最终 PASS。播放超过 11 秒后启动另一个测试 Activity，检查暂停、返回时的位置差及 15 秒后的新画面。单机停供和断连不能代替真实蜂窝切网。

两个终端使用相同的仓库根目录。每轮先归档旧日志，避免覆盖。以上命令使用 Python 3.9 或更高版本，按编号核对服务端和设备的相对时长、截断偏移、暂停与返回后的新画面。两端使用不同的时钟，不比较绝对时间。IJK 启用重试时，播放和核对命令都要加 `--http-hook`。

IJK 另跑两条对照，分别保存日志及原始退出码。第一条去掉 `--http-hook`，直接访问同一 MP4。核验时加 `--direct-error`，要求无重试并收到内核错误。第二条保留该参数，在启动服务和执行 `verify-weak.py` 时都加上 `--truncate-retries`，让续传响应也立即断开。单独运行客户端，预期非零退出后再运行验证脚本。客户端必须已经起播，服务只收到一次续传且没有恢复记录，客户端必须在 40 秒内收到错误回调。`-192` 来自测试宿主启用的 25 秒管理层超时，不能作为内核错误通过验证。卡死或测试脚本超时也不满足负向验证。FFmpeg 的 `reconnect_delay_max` 只限制单次读取中的重试间隔，无法独立限制整个播放实例的请求数。[固定版本实现](https://github.com/CarGuo/FFmpeg/blob/7b4aad19e204f16200e23756e6a3fa9d1b3097d4/libavformat/http.c#L1764-L1790)

#### IJK 在循环模式下遇到断流

另有三组失败场景。每组重新启动上面的回环服务并保留独立日志。测试端先要求已起播，随后要求播放器只报告一次终止错误。不得从头再读，也不得依靠管理层超时退出。服务端的 `--change-etag` 只改变续传响应的强 ETag，保持长度和媒体内容相同，以排除解码器发现坏帧的干扰。

| 场景 | 服务端附加参数 | 客户端在 `broken --engine 0 --cold` 后追加 | 核验器在两份日志路径后追加 |
|---|---|---|---|
| 直连截断 | 无 | `--loop-on-error` | `--loop-on-error --direct-error` |
| 续传文件已变化 | `--change-etag` | `--loop-on-error --http-hook` | `--loop-on-error --change-etag` |
| 续传再次断开 | `--truncate-retries` | `--loop-on-error --http-hook` | `--loop-on-error --truncate-retries` |

负向对照的客户端应返回非零值，核验器应返回零。保留同一文件、有效强 ETag 和正确 Range 的恢复对照，确认不会一概拒绝有效续传。普通不循环播放的截断和重试用例仍要单独运行。

### 设备端测试

`-PgsyPlaybackLab` 对应 `:r8-playback-lab`。测试 APK 位于 `tests/r8-consumer/build/playback-lab/outputs/apk/androidTest/release`。被测应用和测试 APK 使用相同的临时测试签名，确认 instrumentation 的目标包与本次安装的应用一致。下面使用测试 APK 的实际包名。

```sh
adb -s "$ANDROID_SERIAL" shell am instrument -w -r "$LAB_TEST_PACKAGE/androidx.test.runner.AndroidJUnitRunner"
```

预期共四项。SessionDeviceTest 分开检查 IJK、Media3、系统播放器，PlaybackDeviceTest 检查定位、首帧和窗口切换。逐项保存结果，任一失败均需单独跟进。

云端测试仅在已获得对应授权和确认可用配额后进行。仅使用测试签名、本地素材和不含用户数据的测试包。每台实体机单独记录型号、系统、ABI 和通过或失败的项目。

### 16 KiB 运行验证

读取真实测试进程的 `Os.sysconf(OsConstants._SC_PAGESIZE)`，出现 `pageBytes=16384` 才能确认覆盖该页大小。记录机型、系统版本、进程 ABI、原生库对齐和实际页大小。ZIP 与 ELF 对齐通过仍需单列运行结果。

## 二、深度交互

设备的非黑画面、播放进度和定位误差各自记录。播放首帧缺测时保留缺测状态。静音播放不能证明声音正确，普通屏幕的布局检查不能证明折叠屏物理开合正常。RTSP 的 `rtsp` 与 `redirect` 模式需额外提供监听 127.0.0.1:18745 的 H.264 TCP 测试源及重定向服务。
