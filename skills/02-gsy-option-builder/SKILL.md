---
name: gsy-option-builder
description: 用 GSYVideoOptionBuilder 配置 17 标准控件，核对数据源、手势、全屏和回调的生效时机。
when_to_use: 已有标准控件需要统一配置，或列表复用时出现封面、进度、请求头和监听器串用。
inputs:
  - name: player
    description: StandardGSYVideoPlayer / GSYBaseVideoPlayer 实例
    required: true
outputs:
  - 按媒体与页面分别配置的 Builder，以及换源和重建后的检查结果。
references:
  - file: gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/builder/GSYVideoOptionBuilder.java
  - file: gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/video/StandardGSYVideoPlayer.java
  - file: doc/CACHE.md
  - file: gsyVideoPlayer-core/src/main/java/com/shuyu/gsyvideoplayer/core/PlaybackItem.java
  - file: gsyVideoPlayer-compose/src/main/java/com/shuyu/gsyvideoplayer/builder/ControllerOptions.kt
  - file: app/src/main/java/com/example/gsyvideoplayer/session/WidgetActivity.kt
  - file: gsyVideoPlayer-java/src/test/java/com/shuyu/gsyvideoplayer/BuilderContractTest.java
---

# 配置标准播放器和 Builder

## 接入顺序

先选内核，再用 [GSYVideoOptionBuilder](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/builder/GSYVideoOptionBuilder.java) 设置当前视频的选项，最后开始播放。以下示例中的 `player` 是 [StandardGSYVideoPlayer](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/video/StandardGSYVideoPlayer.java)，`headers` 是本次请求的头部快照。

```java
new GSYVideoOptionBuilder()
    .setUrl(url).setVideoTitle(title).setMapHeadData(headers)
    .setCacheWithPlay(true).setCachePath(cacheDir)
    .setStartAfterPrepared(true).setSeekOnStart(positionMs)
    .setIsTouchWiget(true).setIsTouchWigetFull(true)
    .setNeedLockFull(true).setLockLand(true)
    .build(player);
player.startPlayLogic();
```

## 按功能选参数

| 用途 | 方法与约束 |
| --- | --- |
| 片源 | `setUrl`、`setVideoTitle`、`setMapHeadData`、`setOverrideExtension`。无后缀的清单按真实格式填写扩展名 |
| 缓存 | `setCacheWithPlay`、`setCachePath`。仅对所选内核支持的来源有效。离线使用 [下载接口](../../doc/CACHE.md) |
| 准备和起点 | `setSetUpLazy` 推迟设置。`setStartAfterPrepared(false)` 允许准备后等待。`setSeekOnStart` 使用毫秒，直播不用点播进度 |
| 列表 | `setPlayTag`、`setPlayPosition` 区分列表和位置。重排后同时核对媒体 ID |
| 播放 | `setLooping`、`setSpeed`、`setSoundTouch`。检查内核是否支持目标倍速与音频处理模式 |
| 手势 | `setIsTouchWiget` 与 `setIsTouchWigetFull` 分开控制行内和全屏。`setSeekRatio`、`setShowDragProgressTextOnSeekBar` 控制拖动反馈 |
| 窗口 | `setAutoFullWithSize`、`setRotateViewAuto`、`setRotateWithSystem`、`setLockLand`、`setOnlyRotateLand`、`setNeedOrientationUtils`。选择一个方向管理者 |
| 全屏样式 | `setFullHideActionBar`、`setFullHideStatusBar`、`setShowFullAnimation`、`setEnlargeImageRes`、`setShrinkImageRes`、`setHideKey` |
| 交互 | `setNeedLockFull` 搭配 `setLockClickListener`。`setNeedShowWifiTip`、`setSurfaceErrorPlay`、`setReleaseWhenLossAudio` 分别决定流量提示、出错点击和音频焦点策略 |
| 封面与渲染 | `setThumbImageView`、`setThumbPlay`、`setShowPauseCover`、`setEffectFilter`。不要把同一 View 同时挂到不同列表项 |
| 进度及弹窗 | `setBottomShowProgressBarDrawable`、`setBottomProgressBarDrawable`、`setDialogVolumeProgressBar`、`setDialogProgressBar`、`setDialogProgressColor`、`setDismissControlTime` |
| 回调 | `setVideoAllCallBack`、`setGSYStateUiListener`、`setGSYVideoProgressListener`。切源后丢弃旧条目的异步结果 |

## 换源和复用

- 用新 Builder 表达新来源。复用时显式更新头部、封面、起点与回调，不能把账号 A 的参数带到账号 B。检查旧引用是否已清除。
- 借用已由上层管理的会话时，在持有者处设置 [PlaybackItem](../../gsyVideoPlayer-core/src/main/java/com/shuyu/gsyvideoplayer/core/PlaybackItem.java)。不要让每个重组或列表绑定都重复发起 `setUp`。
- Compose 的 `GSYPlayerController.setUp(builder, autoPlay)` 通过 [ControllerOptions](../../gsyVideoPlayer-compose/src/main/java/com/shuyu/gsyvideoplayer/builder/ControllerOptions.kt) 冻结本次配置。检查显式零值、显式关闭与未设置之间的区别。

参照 [WidgetActivity](../../app/src/main/java/com/example/gsyvideoplayer/session/WidgetActivity.kt) 验证全屏和进度恢复。[BuilderContractTest](../../gsyVideoPlayer-java/src/test/java/com/shuyu/gsyvideoplayer/BuilderContractTest.java) 覆盖回调清理、封面与进度样式。
