# Android Release 与 R8 验证

[测试工程](DEVELOPMENT.md) · [独立消费端](../tests/session-consumer/README.md) · [真机实验](../tests/r8-consumer/DEVICE.md)

使用 [verify-release.sh](../tests/verify-release.sh) 生成本地发布元数据和混淆消费端。依次核对直接依赖、聚合依赖、Compose 宿主、测试 APK 和四个独立内核消费端。脚本完成后，还需测试真实 Release 行为。

1. 确认消费端读取构建出的 Maven 元数据，版本一致，ABI 来源唯一。检查 Kotlin 编译器、Compose 插件和真实运行时标准库。
2. 分别检查 SDK AAR 内的 consumer rules、最终合并规则和 APK/AAB 的 DEX。重点覆盖 JNI 注册、反射实例化、回调类型和厂商依赖。
3. 用 [verify-artifacts.py](../tests/verify-artifacts.py) 复核打包内容。原生库 ELF 段、APK 中未压缩库的 ZIP 偏移、实际设备页大小分别记录。
4. 使用真实混淆消费端切换窗口、定位、切轨、关闭和重播。新增规则应对应可复现的缺失入口，避免以整包保留覆盖问题。

[Android R8 full mode](https://developer.android.com/topic/performance/app-optimization/full-mode) · [API 签名核对](MIGRATION_17.md)
