# 测试与验收边界

[English](DEVELOPMENT_EN.md) · [项目首页](../README_CN.md) · [文档目录](GSYVIDEO_PLAYER_PROJECT_INFO.md)

[View 和 Java 控件](JAVA_TEST_PLAYBOOK.md) · [Compose 和竖滑](COMPOSE_TEST_PLAYBOOK.md) · [Demo 片源与协议](VIDEO_URLS.md)

## 从本地构建开始

使用已安装的 Android SDK、JDK、adb、Python 和 FFmpeg。`verify-release.sh` 在独立构建目录中验证发布元数据、混淆消费端、测试和产物。它不发布版本。真机测试需要单独执行。

```sh
bash tests/verify-release.sh -Pandroid.builder.sdkDownload=false
```

## 复查 15 和 16 的调用

将 15.0.0、16.0.0 各 15 个 AAR 按 Maven 目录放进独立的参考库。设置 `GSY_API_BASELINE` 后，脚本会在打包消费者之前核对两个版本的公开和受保护声明，结果写入 `build/api-report.csv`。仅本地运行时可以略过参考库，这会跳过旧签名、字段及命令链接检查。GitHub Actions 要求提供该目录。保留 Kotlin 在 JVM 上可见的重载，特别是旧调用方编译时引用的单参数方法。签名比对通过后仍需验证 [旧调用方的实际行为](MIGRATION_17.md)。

```sh
REFERENCE_REPO="$(mktemp -d)"
bash tests/fetch-api-baseline.sh "$REFERENCE_REPO"
GSY_API_BASELINE="$REFERENCE_REPO" GSY_LEGACY_GRADLE=gradle \
  bash tests/verify-release.sh -Pandroid.builder.sdkDownload=false
```

正式发布的 15.0.0 没有 PlayerCommand，16.0.0 尚未包含独立 PlaybackEngine。链接测试分别编译旧版子类，另用[16 发布后的接口快照](../tests/engine-linkage/post16)编译扩展，再换入 17 的 AAR 运行。接口快照只参与测试，不打进 SDK。

[CI](../.github/workflows/ci.yml) 使用 JDK 21，另装 Gradle 8.14。复现时先把 `REFERENCE_REPO` 指向独立的临时目录。[下载脚本](../tests/fetch-api-baseline.sh)从 Maven Central 取两版 AAR 并核对 SHA-256，可复用校验通过的文件。`GSY_LEGACY_GRADLE` 填 Gradle 8.14 的可执行文件路径或 PATH 中的命令名，供 [Kotlin 1.9.20、AGP 8.13.1 宿主](../tests/kotlin-legacy-host/build.gradle)构建 Release。主工程仍用自身的 Wrapper。本地略去此变量会跳过独立宿主，GitHub Actions 中缺少该变量会使验证失败。

已设置参考库时，发布检查还会核对字段的访问范围、常量和可写性，输出 `build/api-fields.csv`。[执行记录说明](../tests/api-coverage/README.md)区分 JVM 单测、旧版编译调用方与真机实测。实验应用检查 GL 读回像素、RTMP 收发和 IJK 双音轨时钟。IJK 用例在播放刚开始时显式切换 SoundTouch，覆盖音频缓冲不足的情况。Java 宿主另测多次普通起播。

## 选择真机测试应用

- [独立测试宿主](../tests/session-consumer/README.md)每次只打入一个内核。使用本地样片和回环服务检查点播、直播、取消、重定向、音轨、缓存与账号隔离。System 测 RTSP/UDP，IJK 和 Media3 测 RTSP 与 RTMP，Media3 另测 DASH。Ali 需要绑定测试应用的授权。
- [Demo](DEMO_COVERAGE_17.md) 验证真实操作。已安装 Debug Demo 的设备可运行以下命令。`SERIAL` 指定本次测试的手机，可以重复传入 `--serial`。脚本会重新打开所选 Demo。

```sh
adb devices
python3 -B tests/verify-feed.py --serial "$SERIAL" --engine MEDIA3
python3 -B tests/verify-effects.py --serial "$SERIAL" --engine MEDIA3
python3 -B tests/verify-media.py --serial "$SERIAL" --engine MEDIA3
python3 -B tests/verify-library.py --serial "$SERIAL" --engine MEDIA3
python3 -B tests/verify-showcase.py --serial "$SERIAL" --engine MEDIA3 --pip
```

`verify-feed.py` 对照内核首帧和纹理更新、暂停与恢复、长按倍速、连续接管、反向滑动及后台取消。`verify-effects.py` 通过暂停帧像素确认 GL 变化，再核对弹幕时间、广告跳过和中插回切。`verify-media.py` 覆盖自选来源、字幕、轨道、解码偏好与缓存。`verify-library.py` 覆盖列表、多实例、小窗、TV、折叠屏、Web 和投屏发现，不会把媒体发给附近的设备。命令示例仅验证 Media3。切换 `--engine` 分别运行 `SYSTEM`、`IJK` 和已授权的 `ALI`。

竖滑测试按设备时钟和播放进度测量倍速。2 倍速至少测 2,200 毫秒，恢复 1 倍速后至少测 1,400 毫秒。IJK 还要在 1,200 毫秒内观测到输出倍速生效，并在测量期间保持。采样时如发生定位、缓冲、进度回退或换片，测试失败。

[扩展示例验收](../tests/verify-showcase.py)可通过 `--mode widget`、`--mode list`、`--mode compose`、`--mode toolkit` 分别执行。列表停稳应自动切换视频，详情往返保持会话、选择和进度。`--pip` 另测系统画中画。Compose 在 `GSYComposePlayer` 与 `GSYVideoPlayerView` 之间切换并检查可见画面。工具箱检查 WebVTT、SRT、字幕关闭、拖动时的缩略图预览、负片滤镜、截图和 GIF。用 `run-as` 读取 Debug Demo 刚导出的两个缓存文件，在内存中解码，要求多帧画面确实不同。

### 维护者补充检查

- 在已安装 [Playback Lab](../tests/r8-consumer/DEVICE.md) 的手机执行 `python3 -B tests/r8-consumer/run-audio.py --serial "$SERIAL"`。带后缀的包另传 `--package`。该测试会播放内置的两条测试音轨，在 Media3 输出端检查非零 PCM、两种脉冲间隔、应用增益、静音和 AudioTrack 播放头。IJK、系统与 Ali 则检查测试进程两条音轨的 AudioFlinger 消费帧数。用 `--engine IJK` 等参数可单独选择内核。不会调整系统音量或录音，无法据此判断外放扬声器或蓝牙设备的实际声压。

- 分别执行[混淆后的 Java 和 Compose 调用方](../tests/r8-consumer/DEVICE.md)，核对释放回调、输出编号、实际像素和定位后的进度。Demo 的结果不能代替旧调用方的验证。
- [IJK 起播检查](../tests/verify-ijk-priming.py)需要已应用补丁、包含 `ijkmedia/` 的 IJK 源码目录和 C 编译器。下面的命令检查排空前和变速尾音排出后的判断。真机播放进度和实际声音另行验证。

```sh
python3 -B tests/verify-ijk-priming.py --source-root "$IJK_SOURCE_ROOT"
```

## 如何判断结果

失败、授权受阻、缺设备、未执行和通过分开报告。只运行本地视频无法评价公网首帧。通过模拟接收端测试不能证明电视兼容。检查 ELF 和 APK 内偏移后，还需确认实际设备的 `adb shell getconf PAGE_SIZE`，4096 字节页上的成功记录无法证明 16384 字节运行环境。

## 验证工程

[回归场景](REGRESSION_17.md) · [独立消费端](../tests/session-consumer/README.md) · [R8 真机测试](../tests/r8-consumer/DEVICE.md) · [API 迁移](MIGRATION_17.md)
