# GSYVideoPlayer Compose 支持

> **当前状态：v13.1.0 起随主版本发布**
>
> `gsyVideoPlayer-compose` 模块已纳入 Maven Central / GitHub Packages 发布流。外部项目可直接使用 `io.github.carguo:gsyvideoplayer-compose:16.0.0`；在本仓库内开发或调试时，仍可使用 `implementation project(":gsyVideoPlayer-compose")` 的源码依赖方式。
>
> 当前改造与回归证据见[开发记录](DEVELOPMENT.md)。

`gsyVideoPlayer-compose` 提供两种界面接入方式。

| 模式 | 适用场景 | 使用入口 |
|---|---|---|
| **Wrapper（AndroidView 包装）** | 已用 GSY，想快速塞进 Compose 屏；保留全屏、手势、缓存、字幕、滤镜等全部能力 | `GSYVideoPlayerView(setUp = { builder.build(it) })` |
| **Native（Compose 原生控件层）** | 想完全用 Compose 重绘控制 UI，但仍复用 GSY 多内核与渲染管线 | `GSYComposePlayer + GSYPlayerController` |

这两种方式都复用 Java 播放链路。Native 模式中的 `GSYPlayerController` 控制 `GSYComposeHostPlayer`。`setStartAfterPrepared(false)` 控制当前视频准备好后是否起播，`cacheWithPlay` 控制边播边存，两者都不会提前加载下一条视频。

[竖滑短视频示例](SHORT_VIDEO.md)使用 **v16.0.0 之后的开发中源码**。它在 `gsyVideoPlayer-base` 的 `PlaybackController` 中管理多条视频，由 `gsyVideoPlayer-exo_player2` 的 `Media3FeedBackend` 提供相邻项预加载。仅引入 `gsyvideoplayer-compose:16.0.0` 无法使用这组队列 API。

模块基于 [gsyVideoPlayer-java](../gsyVideoPlayer-java)，复用已有多内核和渲染层。v14.0.0 同步传统 View 与 Compose 的缓冲和显示比例 API；IJK 使用方还需选择 `ex_so` 或独立 ABI 原生模块，详见 [DEPENDENCIES.md](DEPENDENCIES.md)。

---

## 一、引入依赖

```groovy
// 方式 A：Maven Central（GitHub Packages 改用 com.shuyu）
implementation "io.github.carguo:gsyvideoplayer-compose:16.0.0"

// 方式 B：本仓库内源码依赖
implementation project(":gsyVideoPlayer-compose")
```

模块本身已 `api` 依赖 `gsyVideoPlayer-java`，无需重复引入；但如果你需要 EXO/Ali 内核，还需按照原有方式额外引入对应坐标。

> 核心 minSdk 23。源码构建参考[工具链](R8_ANALYZER_REPORT.md)，Compose 编译器跟随工程 Kotlin 版本。

---

## v14.1.0 状态同步与生命周期修复

- `snapshot.speed` 与 `stateFlow.speed` 统一读取当前 host 的倍速配置。新的 `setUp` 使用本次 builder 的倍速：默认是 `1f`，显式 `builder.setSpeed(...)` 则使用该值；应用配置及首次挂载后立即同步，不再沿用旧视频的 Controller 缓存（[#4267](https://github.com/CarGuo/GSYVideoPlayer/issues/4267)）。该值表示 host 配置，不是对内核实际播放速率的确认。
- `autoPauseResume = true` 时，缓冲期间的 `ON_PAUSE` 仍能暂停，并在 `ON_RESUME` 恢复。迟到或重复的缓冲通知不会覆盖新的暂停/恢复决定；准备阶段的延迟暂停和 `startAfterPrepared = false` 路径保持原有行为（[#4268](https://github.com/CarGuo/GSYVideoPlayer/issues/4268)）。该状态机修复位于 Java 核心，Wrapper 和传统 View 调用方同样适用。

完整变更见 [v14.1.0 更新说明](UPDATE_VERSION.md#v1410-2026-11-11)。

## v14.0.0 行为与 API 更新

- `detachHost` 解绑回调和 tick，`dispose` 保留 host 直到统一释放内核资源；AndroidView 卸载后不会继续操作已分离的宿主（#4259）。
- `snapshot.bufferPercent` 合并 Exo/Ali 的轮询值和 IJK/System 的回调值，并输出 `BufferingProgress`；缓冲进度不是整段媒体的下载比例（#4261）。
- 在主线程先设置全局显示比例，再刷新当前 controller；方法同时更新内嵌宿主及当前全屏实例：

```kotlin
GSYVideoType.setShowType(GSYVideoType.SCREEN_TYPE_16_9)
controller.changeTextureViewShowType()
```

`GSYVideoType` 是全局配置，Demo 在退出时恢复进入前的显示比例。`FullFeatureNativeActivity` 展示完整用法；`CacheDownloadComposeActivity` 展示 IJK/EXO 缓存切换及工厂恢复。折叠屏和 GL 接入见 [RECENT_FEATURES.md](RECENT_FEATURES.md)，完整变更见 [v14 更新说明](UPDATE_VERSION.md#v1400-2026-10-10)。

## 二、模式一：AndroidView 包装

最快的接入方式，完全等价于在 XML 里放一个 `StandardGSYVideoPlayer`。

```kotlin
@Composable
fun MyVideoScreen(url: String) {
    GSYVideoPlayerView(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f),
        setUp = { player ->
            GSYVideoOptionBuilder()
                .setUrl(url)
                .setCacheWithPlay(true)
                .setVideoTitle("Compose Demo")
                .setIsTouchWiget(true)
                .build(player)
            player.startPlayLogic()
        },
        // 默认会自动桥接 onPause/onResume 与离屏 release
        autoPauseResume = true,
        autoReleaseOnDispose = true,
    )
}
```

特性：
- **一行 Composable 拿到 GSY 全部内置 UI**（全屏切换、手势、字幕、弹幕、滤镜……）
- 自动桥接 `Lifecycle.Event.ON_PAUSE → player.onHostPause()`、`ON_RESUME → player.onHostResume()`（保留用户手动暂停）
- 离开 Composition 时自动 `release()`（可关闭）

如果需要使用其它 `NormalGSYVideoPlayer` 子类（例如 `ListGSYVideoPlayer`、`SampleControlVideo`），用通用版本：

```kotlin
GSYAnyVideoPlayerView(
    modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
    factory = { ctx -> SampleControlVideo(ctx) },
    setUp = { player ->
        GSYVideoOptionBuilder().setUrl(url).build(player)
        player.startPlayLogic()
    },
)
```

#### `setUpKey`：参数变化时如何让 `setUp` 重跑

`setUp` 默认**只在 factory 阶段调用一次**。这是有意设计：每次 `recomposition` 都执行
`builder.build(player)` 会重置 url / 重启播放，反而是 bug 而非 feature。

如果你想让 url 等参数变化时**主动**重新执行 `setUp`，传 `setUpKey`：

```kotlin
GSYVideoPlayerView(
    setUp = { player -> GSYVideoOptionBuilder().setUrl(url).build(player); player.startPlayLogic() },
    setUpKey = url,   // url 变化时再次调用 setUp，否则 update 阶段是 no-op
)
```

`setUpKey == null`（默认）：兼容老用法，`AndroidView.update` 不做任何事。

---

## 三、模式二：Compose 原生控件层

UI 完全由 Compose 自绘，画面依然由 `TextureView`（在 `AndroidView` 中）承载，内核走 `IPlayerManager`。

### 1. 一行写法（带默认控制条）

```kotlin
@Composable
fun MyNativeScreen(url: String) {
    val controller = rememberGSYPlayerController(url = url, title = "Native Demo")

    GSYComposePlayer(
        controller = controller,
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f),
        showDefaultControls = true,
    )
}
```

`rememberGSYPlayerController` 离开 Composition 时会调用内部的 `dispose()`，永久释放绑定。业务手动调用 `release()` 会结束当前媒体，仍可在已挂载的 Host 上重新 `setUp`。解绑期间访问 View 的方法不执行。

### 2. 完全自定义 UI

```kotlin
val controller = rememberGSYPlayerController(url = url)
val snap by controller.snapshot

Box(modifier = Modifier.fillMaxSize()) {
    GSYPlayerSurface(controller, Modifier.matchParentSize())   // 画面
    MyOwnControls(snap, controller, Modifier.matchParentSize())// 自绘控制层
}
```

### 3. 控制器 API

`GSYPlayerController`：

```kotlin
// 两种配置方式任选其一
// controller.setUp(GSYVideoOptionBuilder().setUrl(url))
controller.setUp(url, cacheWithPlay = false, title = "")

controller.play()
controller.togglePlayPause()
controller.pause()
controller.resume()
controller.seekTo(5_000L)
controller.setSpeed(1.5f, soundTouch = true)

// 全屏（R2 起新增，由 GSY 内核接管，等价于 Java 版 startWindowFullscreen / backFromFull）
controller.enterFullscreen(activity, hideActionBar = true, hideStatusBar = true)
controller.exitFullscreen(activity)              // 返回 Boolean，false 表示当前并不在全屏态
val inFs: Boolean = controller.isFullscreen      // 直读底层标志位

// 用户级 VideoAllCallBack（与内部 dispatcher 链式分发，不再覆盖 events）
controller.setUserVideoAllCallBack(object : GSYSampleCallBack() {
    override fun onClickStartIcon(url: String?, vararg objects: Any?) { /* 用户埋点 */ }
})

// 逃生口：直接拿底层 StandardGSYVideoPlayer 调用尚未封装的方法（必须主线程，解绑或永久关闭后无效）
controller.withHost { player ->
    player.setSubtitleSource(GSYSubtitleSource.Builder("https://example.com/sub.srt").build())
    player.setSubtitleEnabled(true)
    // 默认 TextureView 完成布局后，沿画面中心做水平镜像
    player.renderProxy?.let { render ->
        if (render.width > 0) {
            render.setTransform(android.graphics.Matrix().apply {
                setScale(-1f, 1f, render.width / 2f, 0f)
            })
            render.invalidate()
        }
    }
    player.taskShotPic { bmp -> /* 截图回调 */ }              // 快照
}

val snap: State<GSYPlayerSnapshot> = controller.snapshot
// snap.value -> GSYPlayerSnapshot(state, currentPosition, duration,
//                                 bufferPercent, isPlaying, videoWidth, videoHeight)

// 需要主动结束当前媒体时调用。挂载期间仍可重新 setUp。
// controller.release()
```

`GSYPlayState` 状态机与原生 `GSYVideoView.CURRENT_STATE_*` 一一对应：

```
Idle  Preparing  Playing  Buffering  Paused  Completed  Error
```

> ⚠️ **关于 `withHost { ... }`**：这是为了在能力对齐补齐之前给业务一个**逃生口**（Escape Hatch），
> 不是推荐路径。**禁止**在 block 里调 `player.setVideoAllCallBack(...)`——会把内部
> dispatcher 顶掉，导致 `events` / `setOnXxx` / `setUserVideoAllCallBack` 全部失效。
> 需要回调请改用 [`setUserVideoAllCallBack`](../gsyVideoPlayer-compose/src/main/java/com/shuyu/gsyvideoplayer/compose/native_/GSYPlayerController.kt) 入口。

### 4. 响应式订阅（推荐：events / stateFlow）

> 自 v13.x 起，`GSYPlayerController` 提供与 Coroutine 完全对齐的响应式接口。
> 旧版 `setOnError / setOnComplete / setOnPrepared` 仍保留但已标记 `@Deprecated`，
> 推荐切换到 `events`（边沿事件）+ `stateFlow`（连续状态）。

```kotlin
import com.shuyu.gsyvideoplayer.compose.native_.GSYPlayerEvent

val controller = rememberGSYPlayerController(url = url, autoPlay = true)

// 1) 一次性"边沿事件"流：onPrepared / onAutoComplete / onPlayError / onEnterFullscreen / onQuitFullscreen
LaunchedEffect(controller) {
    controller.events.collect { event ->
        when (event) {
            is GSYPlayerEvent.Prepared      -> Log.d("Demo", "已准备就绪")
            is GSYPlayerEvent.AutoComplete  -> Log.d("Demo", "播放完成")
            is GSYPlayerEvent.Error         -> Log.e("Demo", "播错 what=${event.what} extra=${event.extra}")
            GSYPlayerEvent.EnterFull        -> fullscreen = true   // 由内核接管全屏后回调
            GSYPlayerEvent.QuitFull         -> fullscreen = false
            else -> Unit
        }
    }
}

// 2) 状态读取——StateFlow 形态，便于在 ViewModel / UseCase 里 collect
LaunchedEffect(controller) {
    controller.stateFlow
        .map { it.isPlaying }
        .distinctUntilChanged()
        .collect { isPlaying -> /* ... */ }
}

// 3) Compose 直接渲染——仍可用 controller.snapshot
val snap: GSYPlayerSnapshot by controller.snapshot
```

设计取舍：
- **状态用 StateFlow / State**：当前状态值唯一、订阅者随时拿最新值，适合渲染。
- **事件用 SharedFlow**：onPrepared / onAutoComplete / onPlayError 是一次性瞬时事件，
  错过即错过；用状态字段做"事件"会逼业务方手写"事件去重"，不优雅。
- `events` 默认 `replay = 0`、`extraBufferCapacity = 16`、溢出 `DROP_OLDEST`，
  emit 不会阻塞、订阅前发生的事件不会重放。

---

## 四、生命周期与全屏

### Wrapper 模式

由 `GSYVideoPlayerView` 自动处理；如需手动控制，传 `autoPauseResume = false` 并自己用 `LifecycleEffect`。

全屏可直接调用底层 `player.startWindowFullscreen(...)`，与传统用法一致。

### Native 模式

`rememberGSYPlayerController` 默认跟随宿主暂停和恢复。离开创建控制器的 Composition 时，框架调用 `dispose()` 永久销毁控制器。

**全屏（推荐路径，自 R2 起）**——由 GSY 内核接管，与 Java 版 `startWindowFullscreen` 走同一管线（反射克隆 host 接管渲染、自动旋转、自动隐藏系统栏）：

```kotlin
val controller = rememberGSYPlayerController(url = url, autoPlay = true)
val activity = LocalContext.current as Activity
var fullscreen by remember { mutableStateOf(false) }

LaunchedEffect(controller) {
    controller.events.collect { ev ->
        when (ev) {
            GSYPlayerEvent.EnterFull -> fullscreen = true
            GSYPlayerEvent.QuitFull  -> fullscreen = false
            else -> {}
        }
    }
}

BackHandler(enabled = fullscreen) { controller.exitFullscreen(activity) }

Button(onClick = { controller.enterFullscreen(activity) }) { Text("全屏") }
```

> 不再推荐 `Dialog(...) + 手动 requestedOrientation` 自绘全屏——两个 demo
> [DetailNativeActivity](../app/src/main/java/com/example/gsyvideoplayer/compose/host/DetailNativeActivity.kt)
> 与 [ListWithFullscreenActivity](../app/src/main/java/com/example/gsyvideoplayer/compose/host/ListWithFullscreenActivity.kt)
> 已切换到上述路径，可作为参考。

---

## 五、内核切换

与原版完全一致，不受 Compose 模块影响：

```kotlin
PlayerFactory.setPlayManager(Exo2PlayerManager::class.java)
CacheFactory.setCacheManager(ExoPlayerCacheManager::class.java)
```

---

## 六、Demo

App 模块下入口 `Compose Demo`（[ComposeDemoListActivity.kt](../app/src/main/java/com/example/gsyvideoplayer/compose/ComposeDemoListActivity.kt)）汇总了 **25 个可运行的 Compose Activity**，外加 1 份共享测试数据：

> 表中第 26 行的 `DemoSamples.kt` 是 `data object`（与 Java/XML Demo 共用同一组测试 URL），并非可运行 Activity，仅为方便溯源附在表尾。

### 6.1 P0 / P1 — 基础与对齐 Java 老 demo（8 项）

| # | 名称 | 入口 | 说明 |
|---|---|---|---|
| 1 | Basic Wrapper（ΔD1 已升级） | [BasicWrapperActivity.kt](../app/src/main/java/com/example/gsyvideoplayer/compose/host/BasicWrapperActivity.kt) | `GSYVideoPlayerView` 最小用法 + 5 个高频 builder 选项（`setSeekRatio` / `setShowPauseCover` / `setReleaseWhenLossAudio` / `setStartAfterPrepared` / `setVideoAllCallBack`）实时演示 |
| 2 | Switch URL（ΔD5 已升级） | [SwitchUrlActivity.kt](../app/src/main/java/com/example/gsyvideoplayer/compose/host/SwitchUrlActivity.kt) | Wrapper 模式下切流；KDoc see-also → D8 无缝切换 |
| 3 | Multi-Window（ΔD6 已升级） | [MultiWindowActivity.kt](../app/src/main/java/com/example/gsyvideoplayer/compose/host/MultiWindowActivity.kt) | 多个播放器同屏共存（互斥版）；指引 → D7 真并行版 |
| 4 | List Play (Native)（ΔD4 已升级） | [ListPlayNativeActivity.kt](../app/src/main/java/com/example/gsyvideoplayer/compose/host/ListPlayNativeActivity.kt) | LazyColumn + Native Composable；离屏 `setUp` 重置 vs `pause` Switch + `setShowPauseCover` Switch + Compose 自绘占位封面 |
| 5 | Auto-Play List（ΔD7 已升级） | [AutoPlayListActivity.kt](../app/src/main/java/com/example/gsyvideoplayer/compose/host/AutoPlayListActivity.kt) | 滚动可视区自动播放/释放；KDoc 解释 surface 接管取舍 |
| 6 | List with Fullscreen | [ListWithFullscreenActivity.kt](../app/src/main/java/com/example/gsyvideoplayer/compose/host/ListWithFullscreenActivity.kt) | 列表内层级式全屏 |
| 7 | Detail Native | [DetailNativeActivity.kt](../app/src/main/java/com/example/gsyvideoplayer/compose/host/DetailNativeActivity.kt) | Native 模式详情页 |
| 8 | Full-Feature Native | [FullFeatureNativeActivity.kt](../app/src/main/java/com/example/gsyvideoplayer/compose/host/FullFeatureNativeActivity.kt) | 速率 / Seek / 错误 / 完成态 |

### 6.2 P5-1 — GSY 招牌差异化能力（8 项）

| # | 名称 | 入口 | 说明 |
|---|---|---|---|
| 9 | Native 滤镜 | [DetailFilterComposeActivity.kt](../app/src/main/java/com/example/gsyvideoplayer/compose/host/DetailFilterComposeActivity.kt) | 通过 `withHost` 注入 `setEffectFilter`，循环切换 6 种 GLSL 滤镜 |
| 10 | Native 缓存 / 下载 | [CacheDownloadComposeActivity.kt](../app/src/main/java/com/example/gsyvideoplayer/compose/host/CacheDownloadComposeActivity.kt) | 切换 IJK + `ProxyCacheManager` 与 Exo2 + `ExoPlayerCacheManager`，查看 `isCacheReady` 并清理播放缓存。离线下载校验见 [HLS 缓存说明](QUESTION.md#5hls-缓存) |
| 11 | Native 字幕 | [SubtitleComposeActivity.kt](../app/src/main/java/com/example/gsyvideoplayer/compose/host/SubtitleComposeActivity.kt) | 3 字幕源切换 + 字号 / 开关，IJK 内核 |
| 12 | Native Seamless 切换（D8） | [SwitchSeamlessComposeActivity.kt](../app/src/main/java/com/example/gsyvideoplayer/compose/host/SwitchSeamlessComposeActivity.kt) | 列表与详情互斥显示画面，复用同一个 controller，不重复调用 `setUp` |
| 13 | Native 前贴片广告 | [AdInListComposeActivity.kt](../app/src/main/java/com/example/gsyvideoplayer/compose/host/AdInListComposeActivity.kt) | 单 controller AD → AutoComplete → 切正片，演示 events 边沿事件链 |
| 14 | Native Compose 自绘弹幕 | [DanmakuComposeActivity.kt](../app/src/main/java/com/example/gsyvideoplayer/compose/host/DanmakuComposeActivity.kt) | Canvas + textMeasurer 与 `snapshot.currentPosition` 同步 |
| 15 | Native EXO 多源切换 | [ExoSwitchSourceComposeActivity.kt](../app/src/main/java/com/example/gsyvideoplayer/compose/host/ExoSwitchSourceComposeActivity.kt) | `PlayerFactory.setPlayManager(Exo2PlayerManager)` + MP4/HLS + 5 档倍速 |
| 16 | Wrapper 真并行多窗口 | [MultiWindowParallelComposeActivity.kt](../app/src/main/java/com/example/gsyvideoplayer/compose/host/MultiWindowParallelComposeActivity.kt) | `MultiSampleVideo` + `CustomManager`，3 个并行播放（非互斥） |

### 6.3 P5-2 — 现代 App 高频形态（8 项）

| # | 名称 | 入口 | 说明 |
|---|---|---|---|
| 17 | 竖滑短视频 · 预加载 | [VerticalShortVideoComposeActivity.kt](../app/src/main/java/com/example/gsyvideoplayer/compose/host/VerticalShortVideoComposeActivity.kt) | [开发中源码](SHORT_VIDEO.md)使用单个 PlaybackController，支持内核切换、预加载与自动连播 |
| 18 | 悬浮窗（画中画） | [FloatingWindowComposeActivity.kt](../app/src/main/java/com/example/gsyvideoplayer/compose/host/FloatingWindowComposeActivity.kt) | `SYSTEM_ALERT_WINDOW` 拉起 `FloatPlayerView`，跨 Activity 常驻 |
| 19 | 多类型列表 | [MoreTypeComposeActivity.kt](../app/src/main/java/com/example/gsyvideoplayer/compose/host/MoreTypeComposeActivity.kt) | LazyColumn 多 type cell（Normal/Ad/Cover/Unknown） |
| 20 | 图文混排（视频 + WebView） | [WebDetailComposeActivity.kt](../app/src/main/java/com/example/gsyvideoplayer/compose/host/WebDetailComposeActivity.kt) | 上方 Compose 播放器 + 下方 `AndroidView` WebView 双栈共存 |
| 21 | 纯音频播放 | [AudioOnlyComposeActivity.kt](../app/src/main/java/com/example/gsyvideoplayer/compose/host/AudioOnlyComposeActivity.kt) | raw 资源 + `enableRawPlay`；Compose 端 controller 仍要挂一个 `GSYPlayerSurface`（host 必须有 Surface 载体，1dp 隐身节点即可） |
| 22 | 自定义 URL / 本地文件 | [LocalFileComposeActivity.kt](../app/src/main/java/com/example/gsyvideoplayer/compose/host/LocalFileComposeActivity.kt) | URL 输入 + cache 切换 + `raw://` / `http://` 多种源类型 |
| 23 | MediaCodec 硬解切换 | [MediaCodecComposeActivity.kt](../app/src/main/java/com/example/gsyvideoplayer/compose/host/MediaCodecComposeActivity.kt) | `GSYVideoType.enableMediaCodec()` / `disableMediaCodec()` 实时切换 |
| 24 | 自定义主题 Controls | [CustomControlsThemeComposeActivity.kt](../app/src/main/java/com/example/gsyvideoplayer/compose/host/CustomControlsThemeComposeActivity.kt) | Compose 自绘控件取代 `GSYDefaultControls`：渐变浮层 + Slider seek + 多主题切换 |

### 6.4 v14.0.0 折叠屏 Demo（1 项）

| # | 名称 | 入口 | 说明 |
| --- | --- | --- | --- |
| 25 | Foldable | [FoldComposeActivity.kt](../app/src/main/java/com/example/gsyvideoplayer/compose/host/FoldComposeActivity.kt) | WindowManager FLAT / BOOK / TABLETOP、稳定 Layout、真实铰链尺寸、全屏与 `extra_posture` 测试注入 |

### 6.5 共享测试数据

| # | 名称 | 入口 | 说明 |
|---|---|---|---|
| 26 | Demo 数据 | [DemoSamples.kt](../app/src/main/java/com/example/gsyvideoplayer/compose/host/DemoSamples.kt) | 复用与 Java/XML Demo 同一组测试 URL（`data object`，非可运行 Activity） |

---

## 七、发布

`gsyVideoPlayer-compose/build.gradle` 已 `apply` 了：

- `gradle/lib.gradle` —— 标准 `com.android.library` + `singleVariant('release') { withSourcesJar(); withJavadocJar() }`
- `gradle/publish.gradle` —— 发布到 GitHub Packages（`com.shuyu:gsyvideoplayer-compose`）
- `gradle/maven-central-publish.gradle` —— 发布到 Maven Central（`io.github.carguo:gsyvideoplayer-compose`）

### 1) Maven Central（推荐）

仓库根目录打 `vX.Y.Z` tag，触发 [.github/workflows/publish-maven-central.yml](../.github/workflows/publish-maven-central.yml)，会一并发布所有库模块（含 compose）：

```
io.github.carguo:gsyvideoplayer-compose:<PROJ_VERSION>
```

也可手动执行：

```bash
./gradlew :gsyVideoPlayer-compose:publishMavenCentralPublicationToSonatypeRepository \
          closeAndReleaseSonatypeStagingRepository \
          -PPUBLISH_TARGET=mavenCentral
```

### 2) GitHub Packages

推送新的 `vX.Y.Z` tag 触发 [.github/workflows/release.yml](../.github/workflows/release.yml)，tag 应与 `gradle.properties` 中的 `PROJ_VERSION` 一致；已发布 tag 不应移动或重建：

```
com.shuyu:gsyvideoplayer-compose:<PROJ_VERSION>
```

手动执行：

```bash
./gradlew :gsyVideoPlayer-compose:publishReleasePublicationToGsyvideoplayerRepository \
          -PPUBLISH_TARGET=github
```

### 3) JitPack

JitPack 默认会跑 `./gradlew install` / `publishToMavenLocal`（详见根目录 [jitpack.yml](../jitpack.yml)），compose 模块会随聚合发布产出，使用方式：

```groovy
implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-compose:v16.0.0'
```

> 三个渠道都直接复用现有的 GitHub Action 与 jitpack.yml，**无需额外为 compose 模块新增任务**。本地烟雾测试推荐：
> ```
> ./gradlew :gsyVideoPlayer-compose:assembleRelease publishToMavenLocal
> ```

---

## 八、模块结构速览

```text
gsyVideoPlayer-compose/src/main/java/com/shuyu/gsyvideoplayer/
├── builder/
│   └── ControllerOptions.kt               # 合并控制器默认值与 Builder 显式参数
└── compose/
    ├── common/
    │   └── LifecycleBridge.kt             # Lifecycle 与 Compose 桥接
    ├── wrapper/
    │   ├── GSYVideoPlayerView.kt          # 包装 StandardGSYVideoPlayer
    │   └── GSYAnyVideoPlayerView.kt       # 包装 NormalGSYVideoPlayer 及其子类
    └── native_/
        ├── GSYComposeHostPlayer.java      # 仅保留渲染容器的宿主播放器
        ├── GSYPlayerController.kt         # 控制器与状态同步
        ├── GSYPlayerState.kt              # 播放状态与快照
        ├── GSYPlayerEvent.kt              # 一次性播放事件
        ├── GSYPlayerSurface.kt            # 播放画面与 rememberGSYPlayerController
        ├── GSYGestureModifier.kt          # 进度、亮度、音量手势
        └── GSYDefaultControls.kt          # GSYComposePlayer 与默认控制条
```

---

## 九、能力矩阵：何时选 Wrapper / 何时选 Native

下表帮助 0~1 接入业务在两种模式之间快速决策。**列**是常见诉求，**行**是模式：

| 诉求 | Wrapper（`GSYVideoPlayerView` / `GSYAnyVideoPlayerView`） | Native（`GSYComposePlayer` / `GSYPlayerController` + `GSYPlayerSurface`） |
|---|---|---|
| 几乎零成本接入、与 Java demo 一一对应 | ✅ 推荐 | ⚠️ 需要自己写 UI / 状态订阅 |
| 复用所有 `GSYVideoOptionBuilder` 链式选项（~30+ 项，含字幕、回调、缓存、滤镜） | ✅ 直接 `.build(player)` | ⚠️ 仅常用项有 controller 直挂入口（其余仍可通过 `controller.setUp(builder)` 完整透传，或 `controller.withHost { player -> ... }` 直访 host API） |
| 内置全屏（`startWindowFullscreen`）、SwitchUtil 无缝切换 | ✅ 完整 | ✅ `controller.enterFullscreen(activity)` / `controller.exitFullscreen(activity)`（SwitchUtil 仍建议 Wrapper 或自定义切换） |
| 列表多 item 各自独立播放（每行一个 player） | ✅ 但每个都是完整 View 树，性能略重 | ✅ 推荐：单 controller + LazyColumn 复用 surface |
| 多窗口"真并行"（同屏多路同时出声） | ⚠️ 受 GSYVideoManager 互斥 | ✅ D7 多 CustomManager 实例 |
| Compose 原生订阅 events / state（流式驱动 UI） | ❌ 内部仍是命令式 callback | ✅ 推荐：`controller.events`（SharedFlow） + `controller.snapshot`（Compose `State<GSYPlayerSnapshot>`，`val s by controller.snapshot`） / `controller.stateFlow`（StateFlow） |
| 完全自定义控件层（手势、按钮、字幕、画中画…） | ⚠️ 需要继承 `StandardGSYVideoPlayer` 重写 | ✅ 推荐：`GSYPlayerSurface` + 自绘 |
| 播完接力下一段 | Wrapper 可使用 SwitchUtil | 不同媒体仍需准备新源。旧片自然结束不会取消保护期内等待的下一条请求。 |
| 列表与详情共享同一播放实例 | 由宿主管理 View 的挂载与释放 | 在两处 UI 的共同父级保留一个控制器，两个画面互斥挂载。`remember` 无法跨 Activity 重建保留播放器 |

**简化决策：**
- **新业务、需要 Compose 原生 UI 流式驱动** → Native
- **存量业务想最快从 Java/XML demo 平移过来** → Wrapper
- **拿不准** → 先 Wrapper 跑通，再按需局部替换为 Native（两条链路可共用同一份 Builder 配置）

---

## 十、Cookbook：从 Java/XML 迁移 Compose

下面 5 个常见场景给出"Java demo → Compose demo"的最小改造模板，仓库中均有对应 Activity 可直接对照。

### 1) 最小播放（基本播放）

**Java**：`DetailPlayer` 里 `findViewById(R.id.detail_player)` + `GSYVideoOptionBuilder().setUrl(...).build(player)`。

**Compose**：

```kotlin
GSYVideoPlayerView(
    modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
    setUp = { player ->
        GSYVideoOptionBuilder()
            .setUrl(url)
            .setVideoTitle(title)
            .setIsTouchWiget(true)
            .build(player)
        player.startPlayLogic()
    },
)
```

对照：[BasicWrapperActivity.kt](../app/src/main/java/com/example/gsyvideoplayer/compose/host/BasicWrapperActivity.kt)（同时演示 setVideoAllCallBack / setSeekRatio / setShowPauseCover / setReleaseWhenLossAudio 等 5 个高频 builder 选项）

### 2) 全屏（含横竖屏 + 锁屏）

**Java**：`DetailPlayer` 里 `setRotateViewAuto(true).setLockLand(true).setNeedLockFull(true)` + `onBackPressed` 兜底。

**Compose（Wrapper）**：保持上方 builder 不变，把这三项打开即可，全屏由内部 `OrientationUtils` 接管；返回键拦截在 `BackHandler { ... }` 内调用 `player.onBackFullscreen()`。

**Compose（Native）**：可直接调用 `controller.enterFullscreen(activity)` / `controller.exitFullscreen(activity)`（参考 [DetailNativeActivity.kt](../app/src/main/java/com/example/gsyvideoplayer/compose/host/DetailNativeActivity.kt) 与 [ListWithFullscreenActivity.kt](../app/src/main/java/com/example/gsyvideoplayer/compose/host/ListWithFullscreenActivity.kt)），由内核接管 `startWindowFullscreen`；如需自定义全屏布局，也可监听 `controller.snapshot` 状态自行组合。

### 3) 列表内播放

**Java**：`ListNormalAdapter` 里手动管理"出屏 release / 入屏 setUp"。

**Compose**：单实例 `controller` + `LazyColumn` + `snapshotFlow { firstVisible to lastVisible }` 自动暂停。

```kotlin
val controller = rememberGSYPlayerController()
LaunchedEffect(listState, playingIndex) {
    snapshotFlow { listState.firstVisibleItemIndex to (listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1) }
        .distinctUntilChanged()
        .collect { (first, last) ->
            if (playingIndex !in first..last) controller.pause()
        }
}
```

对照：[ListPlayNativeActivity.kt](../app/src/main/java/com/example/gsyvideoplayer/compose/host/ListPlayNativeActivity.kt)（含离屏 `pause` vs `setUp 重置` 两种语义切换 + 占位封面）

### 4) 字幕 / 回调 / 自定义封面

**Java**：通过 `builder.setVideoAllCallBack(callback).build(player)` 配置回调，再调用 `player.setSubtitleSource(new GSYSubtitleSource.Builder(srtUrl).build())`。详见[字幕用法](SUBTITLE_CN.md)。

**Compose（Wrapper）**：直接复用同一份 builder。

```kotlin
builder.setVideoAllCallBack(object : GSYSampleCallBack() {
    override fun onPrepared(url: String?, vararg objects: Any?) {
        super.onPrepared(url, *objects)
        // ... 上报埋点 / 更新 UI state
    }
}).build(player)
player.setSubtitleSource(GSYSubtitleSource.Builder(srtUrl).build())
player.setSubtitleEnabled(true)
```

**Compose（Native）**：把 callback 替换为 `controller.events`（hot SharedFlow） / `controller.stateFlow`（StateFlow） / `controller.snapshot`（Compose `State<GSYPlayerSnapshot>`），用 `LaunchedEffect(controller) { controller.events.collect { ... } }` 即可订阅，**完全不依赖 callback 接口**。

### 5) 切源（同 player 切流 / 接力）

| 场景 | 路径 | 说明 |
|---|---|---|
| 暴力切源（允许一次黑屏 + 重新 prepare） | `controller.setUp(newUrl, autoPlay = true)` | [SwitchUrlActivity.kt](../app/src/main/java/com/example/gsyvideoplayer/compose/host/SwitchUrlActivity.kt) |
| 同一媒体在列表和详情间换位 | 保留同一 controller，替换 Surface 时移交播放会话、暂停状态和输出。新 Surface 首次出图的耗时取决于设备和内核。 | [SwitchSeamlessComposeActivity.kt](../app/src/main/java/com/example/gsyvideoplayer/compose/host/SwitchSeamlessComposeActivity.kt) |
| 列表自动接力下一段 | `controller.events.collect { if (it is GSYPlayerEvent.AutoComplete) controller.setUp(nextUrl, autoPlay = true) }` | [AutoPlayListActivity.kt](../app/src/main/java/com/example/gsyvideoplayer/compose/host/AutoPlayListActivity.kt) （顶部 KDoc 注释了 surface 接管取舍） |

换位时将控制器和发起播放的 `LaunchedEffect` 留在稳定的父组件中。用媒体身份作为切源条件，仅在子组件内读取当前展示位置。即使 `AnimatedVisibility` 的进出动画有重叠，也只让一处创建 `GSYPlayerSurface`。将列表滚动状态保存在动画外，返回时原视频才能继续显示。暂停后继续原进度用 `resume()`。主动调用 `play()` 会发起播放准备。

[真机换位用例](../tests/r8-consumer/src/composeSmoke/kotlin/com/shuyu/gsy/fulltest/ComposeSmokeActivity.kt)同时检查会话、准备次数、输出变化、进度和新画面采样。新画面有内容不能证明所有过渡帧连续，也不能用于统计网络请求次数。

> **通用原则**：Java 里"链式 builder + callback"的写法，**Wrapper 路径几乎等价复用**；
> Native 路径把 callback 换成 `events` / `stateFlow` / `snapshot` 订阅，把 fullscreen 等粘性 View 行为改成"一个 Composable 状态切换"。


---

## 附录：16.0.0 状态与生命周期说明

- `controller.playbackSnapshot`：返回只读 `PlaybackSnapshot?`（未绑定或非 `GSYVideoBaseManager` 时为 `null`），包含 `sessionId`、`attemptId`、`outputId`、`playRound`、`seekId`、`eventSeq`、`phase`、`playRequested`、`suppressions`、`actualPlaying`、`waitingFor`、`totalWaitingMs` 与 `hardwareDecoderObserved`。
- `GSYPlayerSnapshot` 包含 `state`、`isPlaying`、`currentPosition`、`duration`、`bufferPercent`、`videoWidth`、`videoHeight`、`videoSarNum`、`videoSarDen`、`netSpeed`、`netSpeedText`、`isCacheReady`、`speed`、`isLocked`、`errorWhat`、`errorExtra`。
- `detachHost()` 仅卸载回调并暂停内联播放，保留 `host` 供 `dispose()` 统一释放；全屏/小窗态销毁会同步释放克隆窗口并移除黑底遮罩。
- 在每次 `setUp` 前设置 `controller.setHeaders(headers)`，只供下一次配置使用。延迟期间再次切源只保留最后一次，`release()` 取消待执行请求。重用 Builder 时可变的业务扩展字段需由子类在 `snapshotForPlayback()` 中自行复制。
- `setUp(url)` 和 `setUp(builder)` 都保留控制器设置的循环、准备后是否起播、扩展名、暂停封面和音频失焦策略。Builder 明确设置的字段会覆盖对应的旧值，显式传入 `false` 或 `null` 也生效。无后缀的 HLS、DASH 地址可先调用 `controller.setOverrideExtension("m3u8")` 或 `controller.setOverrideExtension("mpd")`。
- `controller.setSeekOnStart(positionMs)` 只作用于一次起播。当前请求排队、准备或预加载暂停时，位置属于该请求，切源后失效。尚未配置媒体或已经起播时，位置留给下一次 `setUp`。传入 `0` 可取消起播定位。播放中立即跳转请用 `seekTo`。
- 后台待播带有原请求身份。通过 `withHost` 直接释放、重置或换源会取消原待播。切换宿主时仅由当前输出持有播放回调。

## 宿主编译矩阵

16.0.0 在 JDK 21 上用本地 Maven 产物做两种检查。表中为 `:r8-consumer:verifyKotlinHost`，使用 AGP 的完整 Release 编译依赖和 Android SDK。聚合包调用 Java Builder，另两组调用 Compose 控制器。

| 发布依赖 | Kotlin 标准库（编译） | 1.9.20 | 2.0.21 | 2.1.0 | 2.2.10 |
|---|---|---|---|---|---|
| 聚合包 | 2.0.20 | 通过 | 通过 | 通过 | 通过 |
| 聚合包 + Compose | 2.0.21 | 通过 | 通过 | 通过 | 通过 |
| Compose + 基础库 | 2.0.21 | 通过 | 通过 | 通过 | 通过 |

14 个纯 Java / 原生发布模块没有直接声明 `kotlin-stdlib`。Compose 输出 `mv=[2,0,0]`。`gsyvideoplayer-exo2` 仅在运行时引入 `media3-cast`，保留原版 Cast Framework 22.1.0。直接调用 Google Cast API 的宿主要显式声明对应 SDK。Cast 依赖边排除其传递的 `kotlin-stdlib`，避免旧 Android Gradle 插件把运行时的 2.1.0 对齐回编译图。默认条件下每组的编译与运行时标准库版本一致。直接引入 `androidx.media3:media3-cast:1.10.1` 会把 Cast Framework 的 2.1 元数据重新放进编译依赖，不适用本表的 1.9.20 结论。

[统一验证](../tests/verify-release.sh)还保留 `verifyKotlinConsumerMatrix` 的 12 次小范围标准库组合检查，独立执行一次真正的 Kotlin 2.2.10 Compose 界面编译与 R8 压缩。另有[独立旧宿主](../tests/kotlin-legacy-host/build.gradle)覆盖 Kotlin 1.9.20 和 Compose Compiler 1.5.5 的 Android 应用打包。不同业务库和宿主自定义混淆配置仍需项目自行验证。真机验证见[开发记录](DEVELOPMENT.md#真机样本)。
