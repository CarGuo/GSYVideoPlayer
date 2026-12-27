---
name: gsy-proguard-r8
description: 定位 GSYVideoPlayer 17 在混淆构建中的反射、JNI 和可选依赖问题。
when_to_use: Debug 可用但 Release 崩溃、R8 报缺失类、原生库加载失败，或升级后验证独立 AAR。
inputs:
  - name: kernel
    description: 使用的内核、原生库和扩展模块
    required: true
outputs:
  - 有明确触发路径的最小规则、产物证据和混淆消费端验证结果。
references:
  - file: tests/session-consumer/README.md
  - file: tests/r8-consumer/DEVICE.md
  - file: gsyVideoPlayer-java/consumer-rules.pro
  - file: gsyVideoPlayer-ijk/consumer-rules.pro
  - file: gsyVideoPlayer-cast/consumer-rules.pro
  - file: doc/R8_ANALYZER_REPORT.md
  - file: tests/verify-release.sh
  - file: tests/verify-artifacts.py
---

# R8、JNI 与发布消费端验证

## 从实际消费端开始

核对应用最终解析的模块、版本和 ABI。优先用 [独立消费工程](../../tests/session-consumer/README.md) 和 [混淆设备验证](../../tests/r8-consumer/DEVICE.md) 复现。核对发布元数据、AAR 中的 consumer rules、应用合并后的 R8 配置和最终 DEX。用同一构建的 `mapping.txt` 还原堆栈。

| 现象 | 核对内容 |
| --- | --- |
| 全屏或小窗找不到构造函数 | [标准 View 的保留规则](../../gsyVideoPlayer-java/consumer-rules.pro) 覆盖 `GSYBaseVideoPlayer` 子类的公开 `(Context)` 和 `(Context, Boolean)` 构造。检查实际子类签名，注意包装类型 |
| 自定义内核或缓存无法实例化 | `IPlayerManager`、`ICacheManager` 的 Class 配置路径需要公开无参构造，检查类是否实际随应用打包。直接使用工厂时核对真实调用路径 |
| IJK JNI 注册或回调失败 | [JNI 规则](../../gsyVideoPlayer-ijk/consumer-rules.pro)、ABI 过滤、原生库是否重复或缺失，以及异常类、原生回调和方法描述符 |
| 投屏服务反射失败 | [投屏规则](../../gsyVideoPlayer-cast/consumer-rules.pro) 对 jUPnP 注解、服务和模型成员的保留。验证真实发现和控制 |
| `NoSuchMethodError` 或 `NoClassDefFoundError` | 先查运行时依赖与编译时是否一致，再检查混淆映射。核对 Compose 版本、插件和所选驱动。缺失的依赖无法靠保留规则补回 |

## 验证修改

1. 查找缺失成员的调用者和实际二进制签名。只给可复现的动态入口补规则。避免整包 `-keep` 或全局屏蔽警告。
2. 参照 [R8 验证指南](../../doc/R8_ANALYZER_REPORT.md) 和 [验证脚本](../../tests/verify-release.sh) 重新生成独立消费产物。确认聚合、分模块、Compose 和单内核路径按需可用。
3. 通过 [产物检查](../../tests/verify-artifacts.py) 分别核对 ELF 段对齐、APK 里未压缩原生库的 ZIP 偏移、真机页大小。三者分别记录，不能用一种检查替代另一种。
4. 在混淆构建中运行起播、暂停、定位、全屏、小窗、停止与重新进入。按实际使用的扩展补测投屏和自定义内核。报告构建、静态核对、真机结果与未测项。
