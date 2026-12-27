# R8 full mode 与源码构建

## 一、直接执行

源码工程的构建版本见 [Gradle Wrapper](../gradle/wrapper/gradle-wrapper.properties)、[AGP](../build.gradle) 和 [Compose 编译器](../gradle/dependencies.gradle)。CI 使用 JDK 21。Release 必须执行优化和缩减，保留 full mode。下游项目请使用优化版默认配置，避免关闭全局优化或忽略全部缺失类。

- 全屏和小窗依赖公开的 (Context) 和 (Context, Boolean) 构造器。Boolean 使用装箱类型。
- PlayerFactory 与 CacheFactory 用反射创建后端，需要公开无参构造器。
- IJK、RTMP、Ali 的原生桥和 jUPnP 的注解、泛型、反射成员需要按各自的库验证。Media3 采用官方 AAR 的规则。
- 使用基线 15.0.0 时，请保留[该版本的集成规则](https://github.com/CarGuo/GSYVideoPlayer/blob/9d37a8f885c7c5d1de9390a0c1d0e62eb417b1e0/README_CN.md#七混淆)。16.0.0 的规则由 AAR 提供，切换依赖后检查合并配置与映射。

### 16.0.0 构建与验证

- `AGP 9.5.3` 与 `Gradle 9.6.0`，Wrapper 带 SHA-256 校验。使用内建 Kotlin 与 Compose 编译器 2.2.10，compileSdk 36，CI 采用 JDK 21。已移除手动覆盖 R8 的设置。当前映射文件记录 R8 9.5.29。
- Demo 和精简消费者都使用优化版默认规则、代码压缩和资源压缩。资源 ID 采用非 final 模式。Java AAR 保护自定义工厂与两类窗口构造器，base AAR 保护 IJK JNI，RTMP 和投屏沿用各自规则。Compose 的 Host 构造由 Java 库覆盖。
- AliyunPlayer 7.5.0-full 自带 JNI 规则，但 AIO 引用的两个注解没有随包提供。[兼容规则](../gsyVideoPlayer-aliplay/consumer-rules.pro)仅针对这两个注解。升级时要重新核对是否仍有必要。
- 运行 [tests/verify-release.sh](../tests/verify-release.sh) 后，查看各应用 build/outputs/mapping/release 下的 mapping.txt、configuration.txt、seeds.txt、usage.txt、resources.txt 和 configanalyzer.html。只在有权限的环境内保留对应版本与映射，不公开上传。
- 源码消费者与本地 Maven AAR 消费者共用[独立测试应用](../tests/r8-consumer/build.gradle)，不引用 Demo 的 proguard-rules.pro。Java 版与 Compose 版的输出目录分别为 `tests/r8-consumer/build/outputs` 和 `tests/r8-consumer/build/compose-smoke/outputs`。两种配置共用应用 ID，测试前分别核对实际安装文件与当前临时签名 APK。
- [统一脚本](../tests/verify-release.sh)检查三条发布依赖的编译与运行标准库版本、Cast 的运行时可达性以及四版 Kotlin 编译器。另用[旧宿主](../tests/kotlin-legacy-host/build.gradle)在 AGP 8.13.1、Kotlin 1.9.20、Compose Compiler 1.5.5 下独立压缩。重复验证命令与设备范围见[开发记录](DEVELOPMENT.md#可重复验收)。

### 实验应用与测试 APK

优化前，AGP 可能把测试框架依赖视为应用已有的依赖。若 R8 随后删除应用不需要的实现，测试运行器会在第一条用例前崩溃。实验包从已解析的运行时依赖中提取 AndroidX Tracing，仅将测试需要的实现放入独立测试 APK。播放器和生产规则无需增加 keep。验证脚本读取两份 DEX 的类定义，再由实体机执行完整的启动、定位和切换用例。XML 中执行数为零必须判定为未通过。[运行步骤](../tests/r8-consumer/DEVICE.md#云端实体机)

## 二、深度交互

[R8 full mode 官方说明](https://developer.android.com/topic/performance/app-optimization/full-mode) · [库作者规则](https://developer.android.com/topic/performance/app-optimization/library-optimization) · [内建 Kotlin 迁移](https://developer.android.com/build/migrate-to-built-in-kotlin) · [AGP 9.5 发布说明](https://developer.android.com/build/releases/agp-9-5-0-release-notes)

分析时核对 mapping、usage、configuration、缺失类和设备运行。历史评分只适用于原始提交，当前版本以实际产物和[验收记录](DEVELOPMENT.md)为准。不得提交签名材料、凭据或带真实业务数据的日志。
