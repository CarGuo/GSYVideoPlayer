# Android Release 与 R8 验证

[测试工程](DEVELOPMENT.md) · [独立消费端](../tests/session-consumer/README.md) · [真机实验](../tests/r8-consumer/DEVICE.md)

使用 [verify-release.sh](../tests/verify-release.sh) 生成本地发布元数据和混淆消费端。依次核对直接依赖、聚合依赖、Compose 宿主、测试 APK 和四个独立内核消费端。脚本完成后，还需测试真实 Release 行为。

在仓库根目录使用 JDK 21 执行。验证脚本使用 `build/verification-maven17` 隔离本地仓库，不上传产物。带 15 和 16 正式版基线的 API 比对见[测试工程](DEVELOPMENT.md)。

```sh
bash tests/verify-release.sh -Pandroid.builder.sdkDownload=false
```

映射文件位于各构建目录的 `outputs/mapping/release/`，核对 `mapping.txt` 和 `configuration.txt`。主应用使用 `app/build`。Java、Compose 和播放实验分别使用 `tests/r8-consumer/build` 及其 `compose-smoke`、`playback-lab` 子目录。独立内核消费端使用 `tests/session-consumer/build`，切换内核前应保留对应 APK 和映射文件。

1. 确认消费端读取构建出的 Maven 元数据，版本一致，ABI 来源唯一。检查 Kotlin 编译器、Compose 插件和真实运行时标准库。
2. 分别检查 SDK AAR 内的 consumer rules、最终合并规则和 APK/AAB 的 DEX。重点覆盖 JNI 注册、反射实例化、回调类型和厂商依赖。
3. 用 [verify-artifacts.py](../tests/verify-artifacts.py) 复核打包内容。原生库 ELF 段、APK 中未压缩库的 ZIP 偏移、实际设备页大小分别记录。
4. 使用真实混淆消费端切换窗口、定位、切轨、关闭和重播。新增规则应对应可复现的缺失入口，避免以整包保留覆盖问题。

[Android R8 full mode](https://developer.android.com/topic/performance/app-optimization/full-mode) · [API 签名核对](MIGRATION_17.md)
