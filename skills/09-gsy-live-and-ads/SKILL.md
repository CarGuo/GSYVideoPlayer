---
name: gsy-live-and-ads
description: 区分直播和点播定位语义，使用 17 广告调度器或标准控件的列表广告实现。
when_to_use: 需要 HLS、RTSP、RTMP 直播，或为点播插入可跳过广告并恢复进度。
inputs:
  - name: stream_url
    description: 直播地址（rtmp://.../ rtsp://.../ .m3u8 等）
    required: false
  - name: ad_url
    description: 前贴广告地址
    required: false
outputs:
  - 通过目标流验证的切源规则与可复测的广告恢复路径。
references:
  - file: gsyVideoPlayer-core/src/main/java/com/shuyu/gsyvideoplayer/core/PlaybackItem.java
  - file: doc/ENGINES_17.md
  - file: gsyVideoPlayer-core/src/main/java/com/shuyu/gsyvideoplayer/core/TrackSelection.java
  - file: app/src/main/java/com/example/gsyvideoplayer/session/media/MediaActivity.kt
  - file: doc/KEEP_LAST_FRAME.md
  - file: gsyVideoPlayer-ui/src/main/java/com/shuyu/gsyvideoplayer/ui/AdSchedule.java
  - file: gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/video/GSYSampleADVideoPlayer.java
  - file: gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/video/ListGSYVideoPlayer.java
  - file: app/src/main/java/com/example/gsyvideoplayer/session/effects/EffectsActivity.kt
  - file: gsyVideoPlayer-java/src/test/java/com/shuyu/gsyvideoplayer/WidgetSessionTest.java
---

# 直播、切源与前贴中插广告

## 声明直播

```java
PlaybackItem live = new PlaybackItem.Builder(id, streamUrl)
    .live(true).cache(false).build();
session.setMediaItem(live);
session.play();
```

- HLS 既可能是点播也可能是直播。按业务源设置 [PlaybackItem](../../gsyVideoPlayer-core/src/main/java/com/shuyu/gsyvideoplayer/core/PlaybackItem.java)，不要仅凭扩展名判断可定位性。根据 [内核支持范围](../../doc/ENGINES_17.md) 选择后端。
- 使用 `state().can(Command.SEEK)` 决定是否显示拖动条。`getStreamPositionMs()` 可能在滑动窗口调整时变化，不能把它当成绝对定位目标。
- 直播不恢复上个点播的进度，不预加载下一条，不使用离线下载。旧 View 的 `onVideoResume(false)` 可避免按暂停位置重新定位，调用前仍需确认用户有继续播放的意图。
- 切画质优先查询 [TrackSelection](../../gsyVideoPlayer-core/src/main/java/com/shuyu/gsyvideoplayer/core/TrackSelection.java)。如果实际更换地址，把请求头、媒体标识和切换前暂停状态一起更新。避免承诺无缝切换。参考 [MediaActivity](../../app/src/main/java/com/example/gsyvideoplayer/session/media/MediaActivity.kt) 和 [画面保留](../../doc/KEEP_LAST_FRAME.md)。

## 点播广告

下例的 `content` 为可定位点播，`intro` 和 `middle` 为独立广告素材。广告按插入时间排序，使用毫秒。

```java
AdSchedule schedule = new AdSchedule(session, content, java.util.Arrays.asList(
    new AdSchedule.Ad(intro, 0, 6000, 2000),
    new AdSchedule.Ad(middle, 8000, 5000, 1000)
), listener);
schedule.start();
```

1. [AdSchedule](../../gsyVideoPlayer-ui/src/main/java/com/shuyu/gsyvideoplayer/ui/AdSchedule.java) 与正片共用会话。根据 `isPlayingAd()` 关闭定位，按 `canSkip()` 决定是否启用 `skip()`。倒计时跟随媒体时间。
2. 检查广告结束、跳过、失败三条路径。中插后恢复正片位置。重建前保存 `getContentPositionMs()`、`getNextAdIndex()` 和 `getAdPositionMs()`。换业务内容前关闭旧计划。
3. 原 [GSYSampleADVideoPlayer](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/video/GSYSampleADVideoPlayer.java) 继续支持 `GSYADVideoModel` 列表。通过 [ListGSYVideoPlayer](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/video/ListGSYVideoPlayer.java) 的 `playNext()` 切到下一条。不要为同一段内容再叠加第二个广告调度器。
4. 在 [EffectsActivity](../../app/src/main/java/com/example/gsyvideoplayer/session/effects/EffectsActivity.kt) 测试前贴、中插、跳过和后台暂停。全屏期间也要验证广告跳过按钮、拖动禁用及正片恢复，参考 [WidgetSessionTest](../../gsyVideoPlayer-java/src/test/java/com/shuyu/gsyvideoplayer/WidgetSessionTest.java)。
