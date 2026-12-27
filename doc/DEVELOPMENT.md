# 测试与验收边界

[English](DEVELOPMENT_EN.md) · [项目首页](../README_CN.md) · [文档目录](GSYVIDEO_PLAYER_PROJECT_INFO.md)

## 从本地构建开始

使用已安装的 Android SDK、JDK、adb、Python 和 FFmpeg。`verify-release.sh` 使用独立的本地 Maven 仓库验证发布元数据、混淆消费端、测试和产物。它不发布版本。真机测试需要单独执行。

```sh
bash tests/verify-release.sh -Pandroid.builder.sdkDownload=false
```

## 复查 15 和 16 的调用

将 15.0.0、16.0.0 各 15 个 AAR 按 Maven 目录放进独立的参考库。设置 `GSY_API_BASELINE` 后，脚本会在打包消费者之前核对两个版本的公开和受保护声明，结果写入 `build/api-report.csv`。未提供参考库时不会执行这项核对。保留 Kotlin 在 JVM 上可见的重载，特别是旧调用方编译时引用的单参数方法。签名比对通过后仍需验证 [旧调用方的实际行为](MIGRATION_17.md)。

```sh
GSY_API_BASELINE="$REFERENCE_REPO" bash tests/verify-release.sh -Pandroid.builder.sdkDownload=false
```

发布检查还会核对字段的访问范围、常量和可写性，输出 `build/api-fields.csv`。[执行记录说明](../tests/api-coverage/README.md)区分 JVM 单测、旧版编译调用方与真机实测。实验应用检查 GL 读回像素、RTMP 收发和 IJK 双音轨时钟。IJK 用例在播放刚开始时显式切换 SoundTouch，覆盖音频缓冲不足的情况。Java 宿主另测多次普通起播。

## 两类真机应用

- [独立测试宿主](../tests/session-consumer/README.md)每次只打入一个内核。使用本地样片和回环服务检查点播、直播、取消、重定向、音轨、缓存与账号隔离。System 测 RTSP/UDP，IJK 和 Media3 测 RTSP 与 RTMP，Media3 另测 DASH。Ali 需要绑定测试应用的授权。
- [Demo](DEMO_COVERAGE_17.md) 验证真实操作。已安装 Debug Demo 的设备可运行以下命令。`SERIAL` 指定本次测试的手机，可以重复传入 `--serial`。脚本会重新打开所选 Demo。

```sh
adb devices
python3 -B tests/verify-feed.py --serial "$SERIAL" --engine MEDIA3
python3 -B tests/verify-effects.py --serial "$SERIAL" --engine MEDIA3
python3 -B tests/verify-media.py --serial "$SERIAL" --engine MEDIA3
python3 -B tests/verify-library.py --serial "$SERIAL" --engine MEDIA3
```

`verify-feed.py` 对照内核首帧和纹理更新、暂停与恢复、长按倍速、连续接管、反向滑动及后台取消。`verify-effects.py` 通过暂停帧像素确认 GL 变化，再核对弹幕时间、广告跳过和中插回切。`verify-media.py` 覆盖自选来源、字幕、轨道、解码偏好与缓存。`verify-library.py` 覆盖列表、多实例、小窗、TV、折叠屏、Web 和投屏发现，不会把媒体发给附近的设备。命令示例仅验证 Media3。切换 `--engine` 分别运行 `SYSTEM`、`IJK` 和已授权的 `ALI`。

## 如何判断结果

失败、授权受阻、缺设备、未执行和通过分开报告。只运行本地视频无法评价公网首帧。通过模拟接收端测试不能证明电视兼容。检查 ELF 和 APK 内偏移后，还需确认实际设备的 `adb shell getconf PAGE_SIZE`，4096 字节页上的成功记录无法证明 16384 字节运行环境。

## 验证工程

[回归场景](REGRESSION_17.md) · [独立消费端](../tests/session-consumer/README.md) · [R8 真机测试](../tests/r8-consumer/DEVICE.md) · [API 迁移](MIGRATION_17.md)
