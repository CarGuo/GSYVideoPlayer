# 17 的功能入口

[English](RECENT_FEATURES_EN.md) · [文档目录](GSYVIDEO_PLAYER_PROJECT_INFO.md)

| 需求 | SDK 入口 | 运行与验证 |
| --- | --- | --- |
| 接管现有播放 | `PlayerView.setController`、`Player` | [窗口移交](WINDOWS.md) |
| 多内核竖滑 | `FeedEngineFactory` | [候选命中、反向滑动和后台取消](SHORT_VIDEO.md) |
| 严格离线 | `OfflineMediaStore` | [下载、进度、取消和缺失](CACHE.md) |
| GL 管线与滤镜 | `GlVideoOutput`、`VideoOutput` | [暂停帧像素比较](EFFECTS.md) |
| 前贴与中插 | `AdSchedule` | [跳过和进度恢复](EFFECTS.md) |
| 弹幕与字幕 | `DanmakuView`、`getOverlayContainer` | [字幕示例](SUBTITLE_CN.md) |
| 接收端播放 | `CastRoute` | [连接、断开与回切](CAST_TEST_PLAYBOOK.md) |
| 折叠屏和小窗 | 单一宿主的输出移交 | [场景索引](DEMO_COVERAGE_17.md) |

## WebVTT 进度预览

打开[截图、GIF、预览、字幕与特效](../app/src/main/java/com/example/gsyvideoplayer/session/ToolkitActivity.kt)，拖动进度条。[ToolkitPlayer](../app/src/main/java/com/example/gsyvideoplayer/session/ToolkitPlayer.kt) 读取内置缩略图轨并裁切拼图。松手后预览消失，此时可截图对比定位结果。

使用 [GSYVideoPreviewVttParser](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/preview/GSYVideoPreviewVttParser.java) 的 `parse` 读取缩略图轨道，第二个参数给出相对图片地址的基准。业务负责下载图片、解码和裁切。解析出缩略图时间区间不能直接证明当前画面已到达对应的定位点。

```text
WEBVTT

00:00:00.000 --> 00:00:01.000
sprite.jpg#xywh=0,0,284,160
```

```java
GSYVideoPreviewProvider previews = GSYVideoPreviewVttParser.parse(vttText, vttUrl);
GSYVideoPreviewFrame frame = previews.getPreviewFrame(positionMs);
```

在后台解析一次，拖动时按毫秒查表。`frame == null` 时隐藏预览，否则读取 `getImageUrl()`。独立图片直接显示，`hasCrop()` 为真时按 `getCropX()`、`getCropY()`、`getCropWidth()` 和 `getCropHeight()` 裁切雪碧图。复用同一张雪碧图，图片加载完成时核对当前媒体和拖动位置，避免旧请求覆盖新图。切换片源时释放旧的 `previews.release()`。

## 截图能力

[StandardGSYVideoPlayer](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/video/StandardGSYVideoPlayer.java) 提供下列四种调用，按需选择。带 `WithView` 的版本会合成控件和字幕层。

```java
player.taskShotPic(frameListener);
player.taskShotPicWithView(frameListener);
player.saveFrame(frameFile, saveListener);
player.saveFrameWithView(compositeFile, saveListener);
```

[帧回调](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/listener/GSYVideoShotListener.java)可能收到 `null`，[保存回调](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/listener/GSYVideoShotSaveListener.java)要检查 `success`。换源、输出失效和受保护内容都需要处理取帧失败。录制 GIF 时给 [GifCreateHelper](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/utils/GifCreateHelper.java) 传入独立的临时目录，`startGif(dir)` 开始，`stopGif(file)` 结束并编码，取消时调用 `cancelTask()`，退出时调用 `release()`。

## 多 URL 清晰度切换

同一节目的两个独立地址使用「切换片源与直播」。记录当前播放意图和点播进度，打开新请求，目标支持定位时再恢复进度。参见 [MediaActivity.changeSource](../app/src/main/java/com/example/gsyvideoplayer/session/media/MediaActivity.kt)。不同节目和直播不要沿用旧位置。需要切换失败回退时，宿主应保留原请求和位置。

## Exo 自适应清晰度

在「音轨与画质」用 Media3 选择在线 HLS 或 DASH。对于单个清单中的多码率轨道，先用 `session.capability(TrackSelection.class)` 查找[选轨能力](../gsyVideoPlayer-core/src/main/java/com/shuyu/gsyvideoplayer/core/TrackSelection.java)。只展示 `tracks()` 中 `supported` 的视频轨。用 `select(track.id)` 固定档位，`canAuto(TrackSelection.VIDEO)` 允许时调用 `auto(TrackSelection.VIDEO)` 恢复自动。换源后重新查询轨道 ID。

## 播放器初始化失败安全处理

监听 [`state.error`](EVENTS.md) 并保留重试操作。仅 `preloadError` 失败时仍可继续播当前项。退出页面时解绑观察者，关闭自己持有的会话。另见[通用外挂字幕](SUBTITLE_CN.md)、[完成后保留最后一帧](KEEP_LAST_FRAME.md)、[GL 滤镜](EFFECTS.md)、[DLNA 投屏](CAST_TEST_PLAYBOOK.md)与[完整版本记录](UPDATE_VERSION.md)。
