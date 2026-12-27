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

## 滤镜和重组

`GlVideoOutput` 应通过 `remember` 持有，在按钮事件里修改 `filter`。用 `videoOutput` 参数交给 `Player`。自定义输出复用 View 的 `VideoSurface`，播放状态和按钮仍在 Compose 中。广告播放时传 `seekEnabled = false` 防止随意拖动进度。

创建新控制器时先记录原来的 `requested`、静音和可恢复位置。不要在每次重组里重新创建播放器或反复调用 `setMediaItem`。

[接入标准控件](WIDGET.md) · [竖滑短视频](SHORT_VIDEO.md)

## 已有 Compose 页面怎么升级

原来的 `rememberGSYPlayerController()` 在 `setUp` 时读取共享播放器和缓存配置。请先设置 `PlayerFactory` 和 `CacheFactory`。准备完成后，`GSYVideoManager.instance().getPlayer()` 对应当前会话使用的驱动。共享入口只适合同时由一个页面控制。

多路播放时，给 `rememberGSYPlayerController(factory = factory)` 传入稳定的工厂实例，从 `controller.session` 读取各自的状态。全屏切换时沿用同一个控制器。结束播放后由持有者调用 `release()`。
