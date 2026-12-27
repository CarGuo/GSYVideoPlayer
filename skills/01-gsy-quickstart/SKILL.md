---
name: gsy-quickstart
description: 接入 GSYVideoPlayer 17 的会话、标准 View 或已有 Java 控件，明确播放和释放的所有者。
when_to_use: 首次集成、从 15 或 16 升级，或排查页面退出后仍有声音的问题。
inputs:
  - name: play_url
    description: 视频地址（http/https/file/asset/rtmp/rtsp）
    required: true
  - name: container
    description: 承载 View 的容器（一般是 FrameLayout）
    required: true
outputs:
  - 能播放、暂停、恢复和释放的页面，以及实际采用的依赖和内核。
references:
  - file: doc/DEPENDENCIES.md
  - file: doc/MIGRATION_17.md
  - file: doc/COMPOSE_USE.md
  - file: gsyVideoPlayer-core/src/main/java/com/shuyu/gsyvideoplayer/core/PlaybackController.java
  - file: gsyVideoPlayer-ui/src/main/java/com/shuyu/gsyvideoplayer/ui/PlayerView.java
  - file: gsyVideoPlayer-system/src/main/java/com/shuyu/gsyvideoplayer/system/SystemPlaybackEngine.java
  - file: app/src/main/java/com/example/gsyvideoplayer/session/StandardViewActivity.kt
  - file: gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/video/StandardGSYVideoPlayer.java
  - file: doc/WIDGET.md
  - file: app/src/main/java/com/example/gsyvideoplayer/session/WidgetActivity.kt
---

# 在 Android 页面播放第一条视频

## 选择接入方式

17.0.0 有破坏性变化。先查 [依赖表](../../doc/DEPENDENCIES.md) 和 [迁移指南](../../doc/MIGRATION_17.md)，在使用的渠道确认版本可解析。保留原组名和模块名，所有播放器模块用同一版本。播放网络地址时检查合并清单里的 `INTERNET` 和 `ACCESS_NETWORK_STATE`。

| 页面 | 依赖示例 | 生命周期 |
| --- | --- | --- |
| 新 View 页面 | `gsyvideoplayer-ui` 与 `gsyvideoplayer-system` | 页面持有控制器，View 负责输出 |
| 已有控件或 Builder | `gsyvideoplayer` 整包，或 `gsyvideoplayer-java` 配所需内核 | 控件可自行建会话，也可以借用外部会话 |
| Compose | 按 [Compose 接入](../../doc/COMPOSE_USE.md) 选界面模块 | 由持有会话的层关闭 |

## 首次播放

在主线程创建 [PlaybackController](../../gsyVideoPlayer-core/src/main/java/com/shuyu/gsyvideoplayer/core/PlaybackController.java)。以下 Java 片段使用布局中已经挂载的 [PlayerView](../../gsyVideoPlayer-ui/src/main/java/com/shuyu/gsyvideoplayer/ui/PlayerView.java)、有效地址 `url` 和 [SystemPlaybackEngine](../../gsyVideoPlayer-system/src/main/java/com/shuyu/gsyvideoplayer/system/SystemPlaybackEngine.java)。将 `session` 保存为页面字段。

```java
session = new PlaybackController.Builder(this, SystemPlaybackEngine::new)
    .withAudioFocus().build();
view.setController(session);
session.setMediaItem(new PlaybackItem("intro", url));
session.play();
```

普通页面让 `PlayerView` 根据可见性和生命周期处理前后台。暂停按钮调用 `session.pause()`。退出时先执行 `view.setController(null)`，再由持有者执行 `session.close()`。Fragment 的 View 被销毁时先解绑，跨页面保留的会话由上层关闭。参考 [StandardViewActivity](../../app/src/main/java/com/example/gsyvideoplayer/session/StandardViewActivity.kt)。

## 已有页面

[StandardGSYVideoPlayer](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/video/StandardGSYVideoPlayer.java) 继续支持原调用顺序。按实例选内核时先设置工厂。原本依赖共享管理器的页面可以继续使用既有配置。

```java
player.setEngineFactory(SystemPlaybackEngine::new);
if (player.setUp(url, false, "示例")) player.startPlayLogic();
```

`setUp` 的第二个参数决定是否请求边播边缓存。需要自定义目录、请求头或全屏手势时参阅 [标准控件](../../doc/WIDGET.md) 和 [WidgetActivity](../../app/src/main/java/com/example/gsyvideoplayer/session/WidgetActivity.kt)。独立控件退出时用 `player.release()`，传入 `setController(session)` 的外部会话由调用者关闭。

## 验证

先播本地 H.264，再用目标网络源。验证起播、暂停、恢复、拖动、后台静音和退出。手动暂停后切换前后台应保持暂停。黑屏时同时记录当前条目、`requested`、`active`、`ready` 和输出是否有效。只有音频的媒体检查 `audioReady`。
