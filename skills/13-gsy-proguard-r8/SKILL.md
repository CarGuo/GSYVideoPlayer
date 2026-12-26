---
name: gsy-proguard-r8
description: 在启用了 R8 优化 / Full Mode / Configuration Analyzer 的项目里，为 GSYVideoPlayer 配置正确、最小面积的保留规则。
when_to_use: minifyEnabled true 之后运行崩溃；集成 AGP 8.6+/Media3 需要迁移规则；用 R8 Configuration Analyzer 做 keep 规则精简。
inputs:
  - name: kernel
    description: 使用的内核（ijk/exo/aliyun）
    required: true
outputs:
  - proguard-rules.pro 覆盖三处反射热点 + JNI 层 + 序列化，release 构建不崩。
references:
  - file: app/proguard-rules.pro
  - file: doc/R8_ANALYZER_REPORT.md
  - file: gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/player/PlayerFactory.java
  - file: gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/cache/CacheFactory.java
  - file: gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/video/base/GSYBaseVideoPlayer.java
---

# gsy-proguard-r8

## 三个必须的反射热点

分别在源代码里：
1. **PlayerFactory** [#L11-L13](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/player/PlayerFactory.java) —— `Class.newInstance()` 反射构造 `IPlayerManager` 实现。
2. **CacheFactory** —— 同上，构造 `ICacheManager` 实现（见 [CacheFactory](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/cache/CacheFactory.java)）。
3. **GSYBaseVideoPlayer.startWindowFullscreen** —— 通过 `getConstructor(Context, Boolean)` 复刻自身，实现"全屏时另起一份 player"，见 [GSYBaseVideoPlayer](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/video/base/GSYBaseVideoPlayer.java)。

## 规则与验证

参见 [R8 full mode 与源码构建](../../doc/R8_ANALYZER_REPORT.md)。先核对使用的 GSY 版本、该版本 AAR 中打包的规则和最终合并配置。检查自定义管理器与全屏小窗构造器，以及各后端 JNI 和投屏反射。按实际缺失入口补最小规则，避免关闭优化或将整包警告静默。

## 常见崩溃的核对顺序

- 自定义后端构造失败时，检查公开无参构造器及最终 seeds。类令牌不要求保留原名。
- 全屏或小窗失败时，检查宿主的 Context 与装箱 Boolean 构造器，以及 Java AAR 的 proguard.txt。
- 原生加载失败时，按所选 ABI 检查 APK 内库文件、依赖链和 JNI 名称。缺失原生库无法通过 keep 修复。
- Media3 类型缺失时，对照依赖树核查模块和版本。仅在证实缺失类型是可选注解后按具体类型处理。
- 源码依赖和 AAR 都会合并 consumer rules。用独立消费者与最终合并配置验证，无需把相同规则再复制到宿主。


## 16.0.0 Consumer Rules 补充

- `gsyVideoPlayer-base/consumer-rules.pro` 现已保留 `IjkMediaException` 与 `FFmpegApi`（`libijkplayer.so` JNI 目标）。
- `gsyVideoPlayer-java/consumer-rules.pro` 保留 `GSYBaseVideoPlayer` 的 `(Context)`（小窗）与 `(Context, Boolean)`（全屏）构造器，并对 `IPlayerManager`/`ICacheManager` 使用 `-keepclassmembers` 支持未使用后端裁剪。
