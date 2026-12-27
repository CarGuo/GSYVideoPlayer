---
name: gsy-list-playback
description: 复用 GSYVideoPlayer 17 会话，处理列表滚动、短视频预加载、封面和详情窗口交接。
when_to_use: 需要列表自动播放、竖滑快切、跨窗口续播，或排查错误封面、串音、回滑重开。
inputs:
  - name: adapter
    description: RecyclerView.Adapter / FragmentStateAdapter
    required: true
outputs:
  - 以稳定媒体标识绑定的列表宿主、候选策略与验收记录。
references:
  - file: gsyVideoPlayer-core/src/main/java/com/shuyu/gsyvideoplayer/core/PlaybackController.java
  - file: gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/utils/ListVideoUtil.java
  - file: gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/utils/GSYVideoHelper.java
  - file: gsyVideoPlayer-core/src/main/java/com/shuyu/gsyvideoplayer/core/FeedEngineFactory.java
  - file: doc/SHORT_VIDEO.md
  - file: app/src/main/java/com/example/gsyvideoplayer/compose/host/VerticalShortVideoComposeActivity.kt
  - file: app/src/main/java/com/example/gsyvideoplayer/compose/host/ShortFeedPlayback.kt
  - file: app/src/main/java/com/example/gsyvideoplayer/compose/host/FeedOutput.kt
  - file: app/src/main/java/com/example/gsyvideoplayer/session/ListDetailActivity.kt
---

# 列表、竖滑与下一条预加载

## 分配所有权

- 单路信息流由列表宿主持有一个 [PlaybackController](../../gsyVideoPlayer-core/src/main/java/com/shuyu/gsyvideoplayer/core/PlaybackController.java)，可见页只绑定输出。重复 URL 也使用不同条目 ID，列表重排后按 ID 重新确认当前项。
- 需要同时出画的多个播放器，分别创建控制器和输出。明确由谁申请音频焦点，以及其他实例是否静音。
- 已有 [ListVideoUtil](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/utils/ListVideoUtil.java) 路径保留 `setPlayPositionAndTag`、`addVideoPlayer`、`startPlay` 和 `releaseVideoPlayer` 的调用。跨行移动播放器可参考 [GSYVideoHelper](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/utils/GSYVideoHelper.java)。复用行时先清理旧封面、进度观察和请求头。

## 短视频接入

以下片段中 `clips` 是非空点播列表，`view` 是可见的 `PlayerView`。使用 Media3 时可把工厂换成 `Media3Engine::forFeed`。其他后端由 [FeedEngineFactory](../../gsyVideoPlayer-core/src/main/java/com/shuyu/gsyvideoplayer/core/FeedEngineFactory.java) 适配相邻视频的准备与接管。

```java
PlaybackEngine.Factory backend = SystemPlaybackEngine::new;
PlaybackController feed = new PlaybackController.Builder(context, new FeedEngineFactory(backend))
    .withAudioFocus().build();
feed.setMuted(true);
feed.setPreloadDurationMs(1500L);
view.setController(feed);
feed.setItems(clips, 0);
feed.play();
```

| 事件 | 动作 | 关注点 |
| --- | --- | --- |
| 拖动 | `anticipate(targetIndex)` | 只预测相邻方向，避免每个像素都切源 |
| 停稳 | `select(settledIndex)` | 仅最终页面接管。自建纹理先解绑旧 Surface，再绑定新 Surface |
| 出画 | 确认当前条目和输出的首帧 | 候选就绪、接管与实际纹理更新分开记录 |
| 失去可见性 | 由 View 释放前台权，手动输出调用 `setForeground(owner, false)` | 不改变用户的暂停选择 |
| 退出页面 | 关闭本页订阅、解绑输出，由列表宿主关闭会话 | 回收某一行时不要释放另一行接管的会话 |

## 验收

参照 [短视频示例](../../doc/SHORT_VIDEO.md) 在 [VerticalShortVideoComposeActivity](../../app/src/main/java/com/example/gsyvideoplayer/compose/host/VerticalShortVideoComposeActivity.kt) 连续上滑、快速反向、暂停后切内核，再进入后台。分别关闭预加载和磁盘缓存，核对独立生效。直播关闭候选、磁盘缓存和自动翻页。记录实际设备、内核、媒体和首帧时间。

源码可看 [预加载预算与列表状态](../../app/src/main/java/com/example/gsyvideoplayer/compose/host/ShortFeedPlayback.kt)、[纹理与封面](../../app/src/main/java/com/example/gsyvideoplayer/compose/host/FeedOutput.kt) 和 [列表与详情](../../app/src/main/java/com/example/gsyvideoplayer/session/ListDetailActivity.kt)。
