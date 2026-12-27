---
name: gsy-compose-integration
description: 选择 17 原生 Compose UI、已有 Compose 控制器或 AndroidView 包装器，处理重组与生命周期。
when_to_use: Compose 播放、嵌入标准 View、自定义控制条、切换全屏，或排查退后台出声与亮屏。
inputs:
  - name: url
    description: 视频 URL
    required: true
outputs:
  - 明确持有者的 Compose 页面，验证重组、窗口切换和释放行为。
references:
  - file: gsyVideoPlayer-ui-compose/src/main/java/com/shuyu/gsyvideoplayer/ui/compose/Player.kt
  - file: gsyVideoPlayer-compose/src/main/java/com/shuyu/gsyvideoplayer/compose/native_/GSYPlayerSurface.kt
  - file: gsyVideoPlayer-compose/src/main/java/com/shuyu/gsyvideoplayer/compose/native_/GSYPlayerController.kt
  - file: gsyVideoPlayer-compose/src/main/java/com/shuyu/gsyvideoplayer/compose/native_/GSYDefaultControls.kt
  - file: gsyVideoPlayer-compose/src/main/java/com/shuyu/gsyvideoplayer/compose/wrapper/GSYVideoPlayerView.kt
  - file: gsyVideoPlayer-compose/src/main/java/com/shuyu/gsyvideoplayer/compose/wrapper/GSYAnyVideoPlayerView.kt
  - file: gsyVideoPlayer-compose/src/main/java/com/shuyu/gsyvideoplayer/compose/common/LifecycleBridge.kt
  - file: doc/COMPOSE_USE.md
  - file: app/src/main/java/com/example/gsyvideoplayer/session/StandardComposeActivity.kt
  - file: gsyVideoPlayer-compose/src/test/java/com/shuyu/gsyvideoplayer/compose/native_/PublishedHostContractTest.kt
  - file: gsyVideoPlayer-ui-compose/src/test/java/com/shuyu/gsyvideoplayer/ui/compose/PlayerTest.kt
---

# Compose 会话、传统 View 与全屏控件

## 按项目选入口

| 入口 | 模块 | 谁持有会话 |
| --- | --- | --- |
| `Player`、`PlayerSurface` | `gsyvideoplayer-ui-compose` 加所选内核 | 调用方创建并关闭 `PlaybackController` |
| `rememberGSYPlayerController` 和 `GSYComposePlayer` | `gsyvideoplayer-compose` | 组合管理控制器，移出组合时释放 |
| `GSYVideoPlayerView`、`GSYAnyVideoPlayerView` | `gsyvideoplayer-compose` | 包装器管理原有 View，关闭自动释放后改由调用方清理 |

## 外部会话

```kotlin
@Composable
fun Clip(session: PlaybackController) {
    val state = rememberPlaybackState(session).value
    Player(
        controller = session,
        modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
        seekEnabled = state.can(PlaybackController.Command.SEEK),
    )
}
```

[Player](../../gsyVideoPlayer-ui-compose/src/main/java/com/shuyu/gsyvideoplayer/ui/compose/Player.kt) 默认走 `AndroidExternalSurface`，自定义输出传入稳定的 `VideoOutput` 实例。`PlayerSurface` 只绘制视频。`Player` 支持 `overlay`、`showControls` 和 `seekEnabled`。控件跟随会话状态，播放时保持亮屏。移除输出释放前台权，外部会话的所有者仍负责 `close()`。

## 已有 Compose 页面

```kotlin
val controller = rememberGSYPlayerController(url = url, autoPlay = true)
GSYComposePlayer(controller, Modifier.fillMaxSize()) {
    GSYDefaultControls(controller, Modifier.matchParentSize())
}
```

- [GSYPlayerSurface](../../gsyVideoPlayer-compose/src/main/java/com/shuyu/gsyvideoplayer/compose/native_/GSYPlayerSurface.kt) 保留原有默认工厂。独立实例传入稳定的 `factory`，不要在每次重组创建新工厂。通过 [GSYPlayerController](../../gsyVideoPlayer-compose/src/main/java/com/shuyu/gsyvideoplayer/compose/native_/GSYPlayerController.kt) 的 `snapshot` 或 `stateFlow` 观察进度，`events` 接收单次事件。
- 自定义控件放在 [GSYComposePlayer 的控件插槽](../../gsyVideoPlayer-compose/src/main/java/com/shuyu/gsyvideoplayer/compose/native_/GSYDefaultControls.kt)，使按钮随行内和全屏窗口迁移。直接使用 `GSYPlayerSurface` 时，`fullscreenControls` 只负责全屏层。用 `enterFullscreen(activity)` 和 `exitFullscreen(activity)` 控制窗口。
- 手动配置 Builder 时省略 `url`，在以媒体标识为键的 `LaunchedEffect` 调用 `setUp`。不要每次重组重新起播。`release()` 可释放当前会话，下一次设置新源时再创建。

## 保留已有 View

[GSYVideoPlayerView](../../gsyVideoPlayer-compose/src/main/java/com/shuyu/gsyvideoplayer/compose/wrapper/GSYVideoPlayerView.kt) 负责标准控件。[GSYAnyVideoPlayerView](../../gsyVideoPlayer-compose/src/main/java/com/shuyu/gsyvideoplayer/compose/wrapper/GSYAnyVideoPlayerView.kt) 使用 `factory` 创建 `NormalGSYVideoPlayer` 的子类。`setUpKey` 变化才重新提交源。管理生命周期时使用 [LifecycleBridge](../../gsyVideoPlayer-compose/src/main/java/com/shuyu/gsyvideoplayer/compose/common/LifecycleBridge.kt) 将暂停发给实际窗口，不能绕过控件状态直接暂停共享控制器。

验证列表重组、暂停后全屏、退出全屏、锁屏、后台恢复、横竖屏和关闭后重组。参阅 [Compose 使用说明](../../doc/COMPOSE_USE.md)、[StandardComposeActivity](../../app/src/main/java/com/example/gsyvideoplayer/session/StandardComposeActivity.kt)、[PublishedHostContractTest](../../gsyVideoPlayer-compose/src/test/java/com/shuyu/gsyvideoplayer/compose/native_/PublishedHostContractTest.kt) 和 [两个输出的亮屏测试](../../gsyVideoPlayer-ui-compose/src/test/java/com/shuyu/gsyvideoplayer/ui/compose/PlayerTest.kt)。
