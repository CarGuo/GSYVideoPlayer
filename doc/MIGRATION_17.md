# 从 15 / 16 迁移到 17.0.0

[English](MIGRATION_17_EN.md) · [项目首页](../README_CN.md) · [文档目录](GSYVIDEO_PLAYER_PROJECT_INFO.md)

> **17.0.0 是破坏性更新，当前为源码版。** 已使用整包的项目保留原来的仓库、组名、模块名和页面代码。等原渠道发布 17.0.0 后，只改版本号即可。上线前请核对下方例外。

[17 版本记录](UPDATE_VERSION.md#v17) · [从 15 跨版本升级还要检查的变化](UPDATE_VERSION.md#v16) · [完整依赖](DEPENDENCIES.md)

## 已有项目沿用原来的依赖

以 Maven Central 整包为例，发布后只改这一行的版本号。

```diff
- implementation 'io.github.carguo:gsyvideoplayer:16.0.0'
+ implementation 'io.github.carguo:gsyvideoplayer:17.0.0'
```

如果项目用 Gradle 属性或版本目录统一管理版本，只需修改该值。已引入的 Compose、Exo2、阿里云和投屏等 GSY 模块继续使用原坐标，版本保持一致。使用 GitHub Packages 或 JitPack 时，沿用原来的坐标和版本号或标签格式，等原渠道提供对应版本后再升级。

`StandardGSYVideoPlayer`、`GSYVideoOptionBuilder` 和 `rememberGSYPlayerController()` 继续通过新核心工作。已有页面无需手动创建独立会话。

## 需要单独处理的情况

| 现有工程 | 17 的变化及处理 |
| --- | --- |
| 只依赖 `gsyvideoplayer-cast` 就能引用标准控件 | 投屏模块从依赖 `gsyvideoplayer-java` 改为依赖 `gsyvideoplayer-core`。需要标准控件时，显式引入整包或 Java 组件。只做 DLNA 控制的应用可以单独依赖投屏模块，最低 API 26。 |
| 单独依赖 `gsyvideoplayer-armv5` 或 `gsyvideoplayer-x86` | 17 移除了这两个 IJK 包。仍需在 `armeabi` 或 32 位 `x86` 上用 IJK 的应用应留在已验证的旧版本，先评估其他内核或设备支持。不能用 64 位库替换 32 位库。 |
| 依赖整包或自行打包 IJK | 整包通过 `runtimeOnly` 引入 `gsyvideoplayer-ex_so`，含 `arm64-v8a`、`armeabi-v7a`、`x86_64`。分包时只选合集或独立 ABI 包。检查 `jniLibs`、ABI 过滤和最终 APK，避免装入旧的 `libijkplayer.so`。 |
| 用 `AnimatedGifEncoder.setTransparent(-1)` 关闭透明色 | 改用 `clearTransparent()`。17 会把 `-1` 当作白色，详见下文。 |
| 从 15 直接升级 | 同时应用 16 的[迁移说明](UPDATE_VERSION.md#v16)。每次配置媒体时传入请求头。IJK 初始化回调中如需原始实例，先调用 `IPlayerInitSuccessListener.unwrap(player)` 再判断类型。 |

## 仅在切换播放路径时核对缓存

- 继续用 `ProxyCacheManager` 的页面仍读写 `gsy-proxy-v2`。仅升级版本无需迁移文件。
- 改用系统、IJK 或阿里云独立内核后，默认代理为支持的 HTTP(S) 渐进式点播使用 `gsy-proxy-v3`。对应的 `ProxyOfflineStore` 也使用该目录，旧的 v2 文件不会自动命中。Media3 的播放缓存仍用 `exo-v2`，下载仍用 `gsy-download-v2`。
- 需要[离线播放](CACHE.md)时先保留原数据。按当前账号、请求头和缓存目录构造请求，检查 `store.supports(item)`，再在工作线程调用 `store.inspect(context, item)`。缺失时按需重新下载，确认状态为 `READY` 后再用 `offlineOnly(true)` 播放。不要手动移动或重命名缓存文件。

## 按页面迁移到独立会话（可选）

共享入口现在通过 `PlaybackController` 管理播放，自定义 `IPlayerManager` 仍可作为驱动。已有页面使用 `Exo2PlayerManager` 或 `AliPlayerManager` 时，保留对应的 `gsyvideoplayer-exo2` 或 `gsyvideoplayer-aliplay` 适配模块。直接创建新内核的页面可以使用 `gsyvideoplayer-media3` 或 `gsyvideoplayer-ali`。

例如，原来在应用初始化时设置所有共享页面的 Media3 内核和缓存。

```java
PlayerFactory.setPlayManager(Exo2PlayerManager.class);
CacheFactory.setCacheManager(ExoPlayerCacheManager.class);
```

如果只有详情页需要独立播放，可在该页的 `StandardGSYVideoPlayer` 上指定工厂。整包已经包含 `Media3Engine`。在主线程首次起播前设置一次工厂，`headers` 是本次请求的 `Map<String, String>`。

```java
player.setEngineFactory(Media3Engine::new);
new GSYVideoOptionBuilder()
    .setUrl(url)
    .setMapHeadData(headers)
    .setCacheWithPlay(true)
    .build(player);
player.startPlayLogic();
```

页面永久退出时调用 `player.release()`。若用 `setController(session)` 传入外部会话，由创建方最后调用 `session.close()`。不要通过 `GSYVideoManager.releaseAllVideos()` 释放独立会话。其他共享页面仍需原有工厂时，保留应用初始化逻辑。

Compose 页面可给 `rememberGSYPlayerController(factory = factory)` 传入稳定的工厂实例，避免重组时重建。直接使用 `Player` 和 `PlayerSurface` 的页面可选 [`gsyvideoplayer-ui-compose`](COMPOSE_USE.md)。

| 项目中的用法 | 17 的替换方式 |
| --- | --- |
| 进程级播放器配置 | 用每个页面的 `PlaybackEngine.Factory` 构建会话，显式选择焦点与解码偏好 |
| 自定义控件继承和跨窗口复制播放器 | 绑定 `PlayerView` 或 `Player`，窗口间移动输出，控制器保持唯一 |
| 全局事件监听 | `addObserver` 返回独立订阅，按生命周期关闭 |
| 按 URL 判断缓存命中 | 使用完整请求、匹配的 `OfflineMediaStore`、`inspect` 与 `offlineOnly` |
| 为每个列表项创建常驻播放器 | 前台会话加一个候选，按资源预算启动或取消准备 |
| 在播放内核内叠加广告、滤镜或投屏 | 分别使用 `AdSchedule`、`VideoOutput`、`CastRoute` |

## 升级后的验证与回退

1. 用现有页面验证播放、暂停、音频焦点和退出释放。自定义管理器需在混淆后检查实例身份、回调线程与释放结果。
2. 检查直播、点播、账号切换、来源版本、字幕和缓存策略。禁止凭据出现在日志或测试附件。
3. 检查项目所用内核的可用命令、选轨、倍速、定位和失败路径。按需回归 [短视频](SHORT_VIDEO.md)、[特效](EFFECTS.md) 和 [投屏](CAST_TEST_PLAYBOOK.md)。
4. 验证 Release 混淆包、AAB 与实际设备安装包。核对所需 ABI、64 位原生库和最终拆分 APK 的对齐。

在宿主工程执行 `./gradlew :app:dependencies --configuration releaseRuntimeClasspath`，检查最终解析的模块和版本。项目有产品风味时使用实际变体名。回退时恢复所有 GSY 模块的原版本及相应的依赖锁和原生库，重新构建并验证原有播放与离线内容。保留用户下载，避免用清空数据掩盖升级问题。

[迁移后的验收](DEVELOPMENT.md) · [模块边界](ARCHITECTURE.md)

## 核对既有调用

[共享管理器](MANAGER_API.md) · [静态配置](DISPLAY.md) · [方向监听](ORIENTATION.md)

有自定义控件或管理器时，请用 17 编译宿主工程，在真机上运行混淆后的应用，核对继承关系、受保护成员、回调和播放行为。可参考[回归矩阵](REGRESSION_17.md)。

### GIF 透明色

15 和 16 的 GIF 编码器用 `-1` 表示未设置透明色，但 Android 的 `Color.WHITE` 也等于 `-1`。17 按 RGB 值匹配调色板，`setTransparent(Color.WHITE)` 会将白色设为透明。若旧代码用 `setTransparent(-1)` 关闭透明色，请改用 `clearTransparent()`。从未设置透明色的编码器仍默认输出不透明帧。

### 使用过 16 发布后源码的自定义内核

`PlaybackEngine` 和 `PreloadingEngine` 在 [16.0.0 标签之后](https://github.com/CarGuo/GSYVideoPlayer/commit/c306cf4945a4ae29191277bbdad61b5cabec1359)才进入 `gsyvideoplayer-base`。只使用 16.0.0 正式版的应用可跳过本节。若基于这段源码实现了内核，17 已将接口移至 `gsyvideoplayer-core`，Java 包名不变。通过 Gradle 引入新版 `gsyvideoplayer-base` 会自动引入 core。手工复制 AAR 的项目需同时补齐依赖。

现有 `PlaybackEngine` 可以直接交给 17 的 `PlaybackController`。调用 `stop()` 后，控制器立即结束当前会话并清空时间读数，之后 `play()` 会重新选择同一条目。旧内核默认通过 `setPlayWhenReady(false)` 停播，`PreloadingEngine` 同时取消候选项。旧内核可能保留解码资源到下一次 `select()` 或 `release()`。如需立即释放解码资源，请覆写 `stop()`，保留再次选择媒体的能力。

旧内核继续支持静音。调节音量前检查 `controller.state().can(PlaybackController.Command.CHANGE_VOLUME)`。支持音量的扩展需同时实现 `supportsVolume()` 和 `setVolume(left, right)`。仅支持静音时，直接调节音量会抛出 `UnsupportedOperationException`，内置音频焦点策略在临时降音时会暂停，恢复焦点后尊重用户当前的播放意图。
