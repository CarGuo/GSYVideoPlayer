# 16.0.0 真机回归

## 一、直接执行

如连接多台设备，先用 Android 的 `ANDROID_SERIAL` 环境变量限定已授权的测试手机。不要让脚本自动选择其他设备。先在仓库根目录执行 [完整验证脚本](../verify-release.sh)。本地 Maven 仓库为 `build/verification-maven`。这里只运行自有的测试包，所有入口均受 `android.permission.DUMP` 保护。使用已授权的真机和同一临时测试签名，逐个安装。四个测试 APK 共用 `com.shuyu.gsy.fulltest`，安装下一个会覆盖前一个。不要卸载或覆盖未知来源的同名应用。运行脚本只操作已安装的测试应用，不能替代签名验证。

| 测试包 | Release APK 所在目录 | 安装后从仓库根目录执行 |
|---|---|---|
| Java | `tests/r8-consumer/build/outputs/apk/release` | `python3 tests/r8-consumer/run-installed.py --runs 6` |
| Compose | `tests/r8-consumer/build/compose-smoke/outputs/apk/release` | `python3 tests/r8-consumer/run-installed.py --compose --runs 2` |
| Kotlin 1.9.20 | `tests/kotlin-legacy-host/build/outputs/apk/release` | `python3 tests/r8-consumer/run-installed.py --legacy --runs 2` |
| 长稳和故障注入 | `tests/r8-consumer/build/playback-lab/outputs/apk/release` | 见下 |

[旧宿主](../kotlin-legacy-host/build.gradle)使用 Gradle 8.14、AGP 8.13.1、Compose Compiler 1.5.5 和本地已发布的 AAR。根工程使用另一版 Gradle。用本机的 Gradle 8.14 可执行文件运行第一条命令。实验包要求 API 24 及以上，用网络安全配置仅向 127.0.0.1 开放明文测试流。

```sh
gradle -p tests/kotlin-legacy-host assembleRelease -Pandroid.builder.sdkDownload=false
./gradlew -PgsyPlaybackLab -PgsyConsumerRepository="$PWD/build/verification-maven" \
  -Pandroid.builder.sdkDownload=false :r8-playback-lab:assembleRelease :r8-playback-lab:lintRelease
```

`--engine` 分别以 0、1、2 表示 IJK、Media3、系统播放器。`--cold` 只在启动前结束测试包进程，不能保证文件系统缓存处于冷态。测试需要保持屏幕可用，期间切走应用会判为中断。在折叠屏手机上撤销系统姿态覆盖后，系统可能延迟息屏。启动下一个宿主前再次检查 `adb shell dumpsys power` 中的唤醒状态，确认屏幕仍亮且测试窗口可见。若在启动前已息屏，保留时间线和原失败记录，恢复显示后用同一包和原断言重测。用相同的电源、屏幕姿态、素材和环境做对照，固定设备后执行。

```sh
python3 tests/r8-consumer/run-lab.py bench --engine 0 --cold --count 31
python3 tests/r8-consumer/run-lab.py switch --cold --seconds 1800
python3 tests/r8-consumer/run-lab.py loop --engine 0 --cold --seconds 600
python3 tests/r8-consumer/run-lab.py loop --engine 1 --cold --seconds 28800
```

- 每次 `bench` 第 0 条为冷进程首播，第 1 至 5 条预热，第 6 至 30 条为热样本。先用相同基线做两轮 A/A，再用 A、B、B、A、B、A、A、B 顺序各跑四批。每版每内核有 100 条热样本。基线取 `v15.0.0` 的全部库 `src/main`，在独立目录用相同构建脚本、测试源码、依赖和 R8 构建。旧 Media3 代码还保留一个未使用的兼容导入，两端均仅在编译时加入无传递依赖的 `androidx.media:media:1.7.0`。对照构建不传 `gsyConsumerRepository`，以免两端都读到候选 AAR。留存两份测试宿主 class 和 Release 运行依赖树，逐字节核对。
- `switch` 交替使用 960×544 的 test.mp4 和 614×1216 的 test4.mp4，逐次切换内核。每次重建、进入全屏、验证画面、返回、释放。切换后要有新纹理更新、正确的视频方向、递增的进度、唯一回调接收方和一次准备。两个采样点各要求至少两个时间戳不同的视频缓冲，最后一个更新距采样不超过 500 毫秒。保持入场 950 毫秒和返回 1300 毫秒的原检查时间。
- `loop` 在同一会话内重复播放 20.833 秒的 test.mp4，检查纹理更新、进度、主线程采样间隔、圈数和末帧。超过 5 秒无进展视为异常。每 30 秒记录 PSS、原生堆、线程及文件描述符，结束后再检查 1 秒及 30 秒时的资源。长稳不要依赖 logcat 的环形缓冲区，脚本读取测试应用专用的只读测量文件，校验运行编号、进程与记录连续性。

IJK 在两个版本各跑 600 秒，Media3 在候选版跑 8 小时。对照时也按实际时长核对圈数。满 60 秒后要求圈数在 `floor(播放毫秒数 / 22000)` 和 `floor(播放毫秒数 / 20000)` 之间，且最近一次回绕距结束不超过 26 秒。短测通过不代表长测通过。循环间隔异常时可依次执行 `loop --engine 0 --cold --seconds 70` 和追加 `--video-only` 的同一命令。仅后者关闭音频解码，普通静音仍解码音频。两组独立记录，禁用音轨的结果不能替代主回归。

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
    python3 tests/r8-consumer/run-lab.py "$mode" --engine "$engine" --cold "$@" > "$log"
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

16.0.0 增加三组负向对照。每组重新启动上面的回环服务并保留独立日志。测试端先要求已起播，随后要求播放器只报告一次终止错误。不得从头再读，也不得依靠管理层超时退出。服务端的 `--change-etag` 只改变续传响应的强 ETag，保持长度和媒体内容相同，以排除解码器发现坏帧的干扰。

| 场景 | 服务端附加参数 | 客户端在 `broken --engine 0 --cold` 后追加 | 核验器在两份日志路径后追加 |
|---|---|---|---|
| 直连截断 | 无 | `--loop-on-error` | `--loop-on-error --direct-error` |
| 续传文件已变化 | `--change-etag` | `--loop-on-error --http-hook` | `--loop-on-error --change-etag` |
| 续传再次断开 | `--truncate-retries` | `--loop-on-error --http-hook` | `--loop-on-error --truncate-retries` |

负向对照的客户端应返回非零值，核验器应返回零。保留同一文件、有效强 ETag 和正确 Range 的恢复对照，确认不会一概拒绝有效续传。普通不循环播放的截断和重试用例仍要单独运行。

### 云端实体机

`-PgsyPlaybackLab` 使用独立的 `:r8-playback-lab` 任务。统一构建还会在 `build/playback-lab/outputs/apk/androidTest/release` 生成测试 APK。它与应用需使用同一套临时测试签名。核对目标包名、签名及哈希，不能使用正式签名或包含业务账号、请求头和用户文件的应用。

先在获准的设备上安装应用和测试包，使用下列命令复查。应恰有一项通过，且日志含三个内核、六次定位样本、实际切换次数及释放后检查。

```sh
adb shell am instrument -w -r -e class com.shuyu.gsy.fulltest.PlaybackDeviceTest   com.shuyu.gsy.fulltest.test/androidx.test.runner.AndroidJUnitRunner
```

测试框架通过 [UiAutomation](https://developer.android.com/reference/android/app/UiAutomation#executeShellCommand(java.lang.String)) 启动固定的实验 Activity，仅传入内部生成的参数。避免厂商后台启动策略导致空跑。先查 XML 执行数，再查同一进程内 6 次定位、每个内核的全屏进出及实际释放间隔。切换时长单独计算，不含最后的释放等待。该用例不依赖 adb 端口映射，所有视频都来自实验应用 APK。读取 `GSYDeviceTest` 输出中的实际 ABI、进程位数、页大小及低内存标记。测试覆盖旧系统、纯 32 位、厂商系统、大屏和新 Android。折叠机型的横屏运行不能证明一次真实开合。没有 `pageBytes=16384` 的记录时应保留 16 KiB 实机缺口。

在获得项目及外发授权后，按[实时设备目录](https://firebase.google.com/docs/test-lab/android/available-testing-devices)选择 `PHYSICAL` 的型号和系统组合，先跑一台再扩展。下例从环境变量传入应用、测试 APK 和设备参数，避免携带个人项目名。多台设备每台单列一项 `--device`。默认发版验证不连接云测，也不主动产生费用。每次提交前核算[项目配额与费用](https://firebase.google.com/docs/test-lab/usage-quotas-pricing)。

```sh
gcloud firebase test android models list --filter="form=PHYSICAL"
gcloud firebase test android run --type=instrumentation --app="$LAB_APK" --test="$TEST_APK"   --test-targets "class com.shuyu.gsy.fulltest.PlaybackDeviceTest"   --device="model=$MODEL,version=$API,locale=en,orientation=$ORIENTATION"   --timeout=5m --no-record-video --no-performance-metrics --num-flaky-test-attempts=0
```

全屏和返回分别要求至少两次不同时间戳的视频缓冲更新，最后一次距采样不超过 500 毫秒。返回后还要确认进度继续、画面非黑、全屏窗口已释放、同一来源只准备一次。保留 `WINDOW` 的样本号、内核、位置、更新数、距最后更新的时间和纹理时间戳，排查有声音或进度但画面停滞的情形。

### 16 KiB 运行验证

先检查实际运行进程的 `Os.sysconf(OsConstants._SC_PAGESIZE)`，需要看到 `pageBytes=16384`，并分别记录型号、系统、ABI 及实体或虚拟类型。Android 官方另给出 [getconf 和对齐检查方法](https://developer.android.com/guide/practices/page-sizes)。16 KiB 设备与页面兼容模式分开记录。ZIP、ELF 对齐通过不能代替这项运行验证。

获得云端虚拟设备授权后，在同一个 Firebase 项目内选择目录中可用的 `MediumPhone_ps16k.arm`，沿用上面的测试包和命令。先在 API 36、37 的普通配置各跑一次。可用时再单独跑 API 36 的 `MediumPhone_ps16k_backcompat.arm`，单列结果，不能据此推断普通配置通过。结果要求三内核均有定位、画面和全屏往返，进程为 64 位，且每台均有一条通过的 JUnit 用例。Google 目录中同一手机型号的不同系统镜像可能都运行在 4 KiB，不要依据型号推断页大小。

## 二、深度交互

首画面为 TextureView 更新时首次采到非黑像素。定位画面为请求 6000 ms 后，位置至少 5600 ms 并有非黑更新。两者都不等同于光学出屏时刻或精确帧 PTS。播放事件不可用记缺测，不能当成 0 ms。静音测试不证明声音正确。系统姿态覆盖不能替代物理开合。RTSP 的 `rtsp` 与 `redirect` 模式需额外准备 127.0.0.1:18745 的 H.264 TCP 测试源及重定向服务，HTTP 脚本不提供 RTSP。

首帧和定位以[既定验收口径](../../doc/review-v15/VALIDATION.md)比较，保留失败和中断日志。所有构建、热样本和长时间会话的结论都应带上版本、设备与输入条件。以[开发记录](../../doc/DEVELOPMENT.md)列出的实际结果为准。
