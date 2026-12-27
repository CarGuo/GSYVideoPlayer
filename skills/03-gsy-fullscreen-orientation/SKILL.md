---
name: gsy-fullscreen-orientation
description: 在 GSYVideoPlayer 17 中交接窗口，处理横竖屏、返回键和宿主生命周期。
when_to_use: 全屏不退出、横向视频方向错误、竖屏画面被强制旋转，或切后台还有声音。
inputs:
  - name: activity
    description: 承载 player 的 Activity
    required: true
  - name: player
    description: GSYBaseVideoPlayer 或其子类
    required: true
outputs:
  - 保持原会话的全屏进入和退出路径，以及方向、锁屏与后台检查结果。
references:
  - file: gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/video/StandardGSYVideoPlayer.java
  - file: gsyVideoPlayer-ui/src/main/java/com/shuyu/gsyvideoplayer/ui/PlayerView.java
  - file: gsyVideoPlayer-compose/src/main/java/com/shuyu/gsyvideoplayer/compose/native_/GSYPlayerSurface.kt
  - file: app/src/main/java/com/example/gsyvideoplayer/session/WidgetActivity.kt
  - file: gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/video/SessionWidget.java
  - file: gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/utils/OrientationUtils.java
  - file: gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/utils/OrientationOption.java
  - file: doc/WINDOWS.md
  - file: gsyVideoPlayer-java/src/test/java/com/shuyu/gsyvideoplayer/WidgetSessionTest.java
  - file: gsyVideoPlayer-compose/src/test/java/com/shuyu/gsyvideoplayer/compose/native_/GSYPlayerLifecyclePauseTest.kt
---

# 全屏、返回与屏幕方向

## 确认是哪一种窗口

| 入口 | 进入或切换 | 返回和资源归属 |
| --- | --- | --- |
| [StandardGSYVideoPlayer](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/video/StandardGSYVideoPlayer.java) | `startWindowFullscreen(activity, true, true)`。布尔值分别控制操作栏和状态栏 | 返回先调用 `GSYVideoManager.backFromWindowFull(activity)`，处理成功后消费事件。独立控件也可调用 `player.backFromWindowFull()` |
| [PlayerView](../../gsyVideoPlayer-ui/src/main/java/com/shuyu/gsyvideoplayer/ui/PlayerView.java) | 在目标布局绑定原会话，解绑旧输出 | 恢复行内布局，保持同一 `PlaybackController` |
| [GSYPlayerSurface](../../gsyVideoPlayer-compose/src/main/java/com/shuyu/gsyvideoplayer/compose/native_/GSYPlayerSurface.kt) | `controller.enterFullscreen(activity)` | `controller.exitFullscreen(activity)`。自定义控件用 `GSYComposePlayer` 的控件插槽 |
| Compose `Player` | 页面调整布局并保留同一会话 | 退出全屏时恢复窗口和原方向 |

### 标准控件

```java
player.setNeedLockFull(true);
player.setRotateWithSystem(true);
player.setLockLand(true);
player.startWindowFullscreen(activity, true, true);
```

以上适合横向视频。横竖混排可用 `setAutoFullWithSize(true)`，等待真实宽高与旋转信息。页面自己管理方向时调用 `setNeedOrientationUtils(false)`。参考 [WidgetActivity](../../app/src/main/java/com/example/gsyvideoplayer/session/WidgetActivity.kt)。

- 独立会话由 [SessionWidget](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/video/SessionWidget.java) 负责输出，行内和全屏保留同一个控件所有者。经典共享路径可能切到全屏副本。业务对当前窗口操作时先取 `getCurrentPlayer()`，生命周期只发给自己的播放实例。
- [OrientationUtils](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/utils/OrientationUtils.java) 的 `resolveByClick()` 用于主动切换，`setEnable` 管理传感器，退出时 `releaseListener()`。自建监听器需要页面负责释放。
- [OrientationOption](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/utils/OrientationOption.java) 分别提供 `NormalLand`、`ReverseLand` 和 `NormalPortrait` 的起止角度。定制前先记录目标机型的方向事件，避免判定区间重叠。系统锁定、分屏和折叠屏都可能限制实际方向。

### 验证

记录进入前的暂停选择、会话号与位置。检查横屏、竖屏、反向横屏、锁屏手势与操作栏恢复。按一次返回只退出全屏，切后台音频停止，手动暂停后返回仍暂停。设备重建时按 [窗口指南](../../doc/WINDOWS.md) 恢复条目和可定位进度。参考 [WidgetSessionTest](../../gsyVideoPlayer-java/src/test/java/com/shuyu/gsyvideoplayer/WidgetSessionTest.java)、[GSYPlayerLifecyclePauseTest](../../gsyVideoPlayer-compose/src/test/java/com/shuyu/gsyvideoplayer/compose/native_/GSYPlayerLifecyclePauseTest.kt)。
