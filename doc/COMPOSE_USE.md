# 原生 Compose

[English](COMPOSE_USE_EN.md) · [项目首页](../README_CN.md) · [文档目录](GSYVIDEO_PLAYER_PROJECT_INFO.md)

## 谁负责释放

`gsyVideoPlayer-ui-compose` 提供 `Player`、`PlayerSurface` 和 `rememberPlaybackState`。下面的示例由页面上层持有控制器，Composable 移出组合时仅释放输出和前台权。只有持有者退出才调用 `close()`。

```kotlin
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.shuyu.gsyvideoplayer.core.PlaybackController
import com.shuyu.gsyvideoplayer.ui.compose.Player
import com.shuyu.gsyvideoplayer.ui.compose.rememberPlaybackState

@Composable
fun DetailVideo(session: PlaybackController) {
    val state = rememberPlaybackState(session).value
    Player(
        controller = session,
        modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
        seekEnabled = state.can(PlaybackController.Command.SEEK)
    )
}
```

`Player` 默认使用 `AndroidExternalSurface`。`showControls = false` 适合自定义按钮。若只展示画面，直接放置 `PlayerSurface(session, modifier)`。`overlay` 插槽位于视频之上、控制栏之下。

[Player.kt](../gsyVideoPlayer-ui-compose/src/main/java/com/shuyu/gsyvideoplayer/ui/compose/Player.kt) 的两条输出路径都在播放激活时保持亮屏，暂停或移除输出后释放自己的亮屏请求。若上层先关闭控制器，状态观察返回无可用命令的停止快照。异步回调发命令前仍需检查 `isReleased`。

## 滤镜和重组

`GlVideoOutput` 应通过 `remember` 持有，在按钮事件里修改 `filter`。用 `videoOutput` 参数交给 `Player`。自定义输出复用 View 的 `VideoSurface`，播放状态和按钮仍在 Compose 中。广告播放时传 `seekEnabled = false` 防止随意拖动进度。

创建新控制器时先记录原来的 `requested`、静音和可恢复位置。不要在每次重组里重新创建播放器或反复调用 `setMediaItem`。

[接入标准控件](WIDGET.md) · [竖滑短视频](SHORT_VIDEO.md)

## 已有 Compose 页面怎么升级

原来的 `rememberGSYPlayerController()` 在 `setUp` 时读取共享播放器和缓存配置。请先设置 `PlayerFactory` 和 `CacheFactory`。准备完成后，`GSYVideoManager.instance().getPlayer()` 对应当前会话使用的驱动。共享入口只适合同时由一个页面控制。

多路播放时，给 `rememberGSYPlayerController(factory = factory)` 传入稳定的工厂实例，从 `controller.session` 读取各自的状态。全屏切换时沿用同一个控制器。结束播放后由持有者调用 `release()`。

## 如何选择 Compose 入口

| 页面 | 模块和用法 |
| --- | --- |
| 新页面 | `gsyVideoPlayer-ui-compose` 的 `Player` 使用外部会话，参见 [StandardComposeActivity](../app/src/main/java/com/example/gsyvideoplayer/session/StandardComposeActivity.kt) |
| 已经有标准控件或自定义 View | `gsyVideoPlayer-compose` 的 [GSYVideoPlayerView](../gsyVideoPlayer-compose/src/main/java/com/shuyu/gsyvideoplayer/compose/wrapper/GSYVideoPlayerView.kt) 或 [GSYAnyVideoPlayerView](../gsyVideoPlayer-compose/src/main/java/com/shuyu/gsyvideoplayer/compose/wrapper/GSYAnyVideoPlayerView.kt)，复用现有 Builder 和回调 |
| 原生控制器与自绘控件 | `gsyVideoPlayer-compose` 的 [GSYPlayerController](../gsyVideoPlayer-compose/src/main/java/com/shuyu/gsyvideoplayer/compose/native_/GSYPlayerController.kt) 提供状态、事件与全屏操作 |

[选择依赖](DEPENDENCIES.md)时同时带上使用的内核。下面两个例子使用 `gsyVideoPlayer-system`。

## AndroidView 包装与 setUpKey

在 Composable 内调用 `com.shuyu.gsyvideoplayer.compose.wrapper.GSYVideoPlayerView`。`url` 和 `title` 来自页面参数。

```kotlin
GSYVideoPlayerView(
    modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
    setUpKey = url to title,
    setUp = { player ->
        player.setEngineFactory { SystemPlaybackEngine(it) }
        if (player.setUp(url, false, title)) player.startPlayLogic()
    }
)
```

首次创建时执行 `setUp`，之后仅在非空的 `setUpKey` 改变时重配。授权或清晰度改变时把业务版本也纳入键。`onPlayerCreated` 只在 View 创建时回调。`autoPauseResume` 和 `autoReleaseOnDispose` 默认开启，关闭后由宿主负责对应生命周期。

## 原有控制器、状态与全屏

```kotlin
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.shuyu.gsyvideoplayer.compose.native_.GSYDefaultControls
import com.shuyu.gsyvideoplayer.compose.native_.GSYComposePlayer
import com.shuyu.gsyvideoplayer.compose.native_.rememberGSYPlayerController
import com.shuyu.gsyvideoplayer.core.PlaybackEngine
import com.shuyu.gsyvideoplayer.system.SystemPlaybackEngine

@Composable
fun ExistingVideo(url: String) {
    val factory = remember { PlaybackEngine.Factory { SystemPlaybackEngine(it) } }
    val controller = rememberGSYPlayerController(url = url, autoPlay = true, factory = factory)
    GSYComposePlayer(controller, Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
        GSYDefaultControls(controller, Modifier.fillMaxSize())
    }
}
```

自定义控制栏放在 `GSYComposePlayer` 的尾部插槽中，行内和全屏都会显示。直接使用 `GSYPlayerSurface` 时，给 `fullscreenControls` 传入全屏窗口的控件。左上角退出按钮和系统返回键都可以回到行内。两种接入可在 [ComposeWidgetsActivity](../app/src/main/java/com/example/gsyvideoplayer/session/ComposeWidgetsActivity.kt) 中操作。

- [rememberGSYPlayerController](../gsyVideoPlayer-compose/src/main/java/com/shuyu/gsyvideoplayer/compose/native_/GSYPlayerSurface.kt) 会在 URL、缓存选项、标题或自动播放参数改变时重新设置媒体，移出组合时自动清理。需自定义 Builder 时省略 `url`，在 `LaunchedEffect(controller, mediaId)` 里调用 `controller.setUp(builder, autoPlay = true)`。
- 用 `controller.snapshot.value` 读取当前状态，`stateFlow` 适合持续订阅。`events` 提供准备、定位、出错和全屏等一次性事件，在 `LaunchedEffect(controller)` 内收集，避免重复注册。
- 在按钮回调里调用 `controller.enterFullscreen(activity)` 和 `controller.exitFullscreen(activity)`。让 `GSYPlayerSurface` 负责全屏窗口，返回时保留原会话。新 `Player` 页面由宿主调整布局并保留同一会话。
- [竖滑短视频](SHORT_VIDEO.md)把控制器放在列表宿主中。停稳后才选页，旧行回收只解绑自己的画面。需要双路同时播放时分开持有会话。
