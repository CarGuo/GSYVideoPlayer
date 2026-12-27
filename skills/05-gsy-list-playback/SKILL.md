---
name: gsy-list-playback
description: RecyclerView / ViewPager2 / ViewPager 列表滑动自动播放，滚动切换、复用绑定、进入详情页时"漂移"到全屏。
when_to_use: 短视频信息流、朋友圈式内嵌播放、抖音/快手类 ViewPager2 竖播、列表进入详情页的无缝续播。
inputs:
  - name: adapter
    description: RecyclerView.Adapter / FragmentStateAdapter
    required: true
outputs:
  - 列表条目具备"进入可视区自动播放，离开释放"的能力，且切换详情页可续播。
references:
  - file: gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/utils/ListVideoUtil.java
  - file: gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/utils/GSYVideoHelper.java
  - file: app/src/main/java/com/example/gsyvideoplayer/utils/ScrollCalculatorHelper.java
  - file: app/src/main/java/com/example/gsyvideoplayer/AutoPlayRecyclerViewActivity.java
  - file: app/src/main/java/com/example/gsyvideoplayer/ViewPager2Activity.java
  - file: app/src/main/java/com/example/gsyvideoplayer/RecyclerViewActivity.java
---

# gsy-list-playback

## 三条实现路线

| 路线 | 特点 | 适用 |
|---|---|---|
| **A. 每 item 内嵌 `StandardGSYVideoPlayer`** | 每条 item 有独立 player 实例，滑到即播 | 大多数场景（含无限缩略页面） |
| **B. `ListVideoUtil` 单例复用** | 全列表共享一个 player 实例，动态 `attachToParent` | 内存敏感、条目多；不能同屏两个视频 |
| **C. `GSYVideoHelper` 悬浮小窗** | 用于详情页返回列表时"漂浮"续播 | 抖音式详情返回 |

## 路线 A：每 item 一个 player

关键点：**在 `onBindViewHolder` 里给每个 player `setPlayPosition(position)` + `setPlayTag(String)`**，防止滚动复用导致 URL 命中错人。

`GSYVideoOptionBuilder`：
- `setPlayTag(String)` [#L406](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/builder/GSYVideoOptionBuilder.java#L406)
- `setPlayPosition(int)` [#L415](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/builder/GSYVideoOptionBuilder.java#L415)

滚动出屏自动释放：`RecyclerView.OnScrollListener` → 当前 firstVisible / lastVisible 之外的 holder 调 `GSYVideoManager.releaseAllVideos()`。

见 [RecyclerViewActivity](../../app/src/main/java/com/example/gsyvideoplayer/RecyclerViewActivity.java)。

## 路线 B：`ListVideoUtil`（跨 item 复用一个 player）

工具类：[ListVideoUtil](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/utils/ListVideoUtil.java)。

| API | 说明 |
|---|---|
| `ListVideoUtil(Context)` | 单例创建（在 Activity/Fragment 里持一份） |
| `addVideoPlayer(int position, ImageView thumb, String tag, ViewGroup container, View playBtn)` | 把 player 移到 `container`；`tag` 与 `position` 用于识别是否是新目标 |
| `setPlayPositionAndTag(int, String)` | 手动更新目标 |
| `startPlay(String url)` | 开始播放 |
| `isCurrentViewPlaying(int pos, String tag)` | 判定当前播放是否在这个 item |
| `releaseVideoPlayer()` | 释放，通常在离开页面时调 |

**自动可视区触发**用 [ScrollCalculatorHelper](../../app/src/main/java/com/example/gsyvideoplayer/utils/ScrollCalculatorHelper.java) 的 `onScrollReleaseAllVideos(...) / onScrollPlayVideo(...)`。见 [AutoPlayRecyclerViewActivity](../../app/src/main/java/com/example/gsyvideoplayer/AutoPlayRecyclerViewActivity.java)。

## 路线 C：`GSYVideoHelper` 小窗漂移

工具类：[GSYVideoHelper](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/utils/GSYVideoHelper.java)。核心思路：**列表 item / 详情页共用同一个 player 实例**，在离开列表时把 player parent 换到浮层容器，进入详情再换回去。

| API | 说明 |
|---|---|
| `GSYVideoHelper(Context, GSYBaseVideoPlayer)` | 携一份 player |
| `setSmall(int width, int height, int gravity, int marginX, int marginY)` | 小窗尺寸 |
| `showSmallVideo(...)` / `smallVideoToNormal()` | 小窗 ↔ 正常 |
| `releaseVideoPlayer()` | 释放 |

Demo：[SmallVideoHelper](../../app/src/main/java/com/example/gsyvideoplayer/utils/SmallVideoHelper.java)（app 层包装） + [ListVideoActivity](../../app/src/main/java/com/example/gsyvideoplayer/ListVideoActivity.java)。

## ViewPager2 竖播

- 设置竖向方向用 `setOrientation(ViewPager2.ORIENTATION_VERTICAL)`（`setUserInputEnabled` 控制是否允许手势滑动）；
- 用 `ViewPager2.OnPageChangeCallback` 合并 `onPageSelected`、`onPageScrollStateChanged(SCROLL_STATE_IDLE)` 与 `RecyclerView.OnChildAttachStateChangeListener`，待滚动停稳后在 `playSettledPage()` 中启动最终页，配合 `onHostPause()` / `onHostResume()` 保留用户暂停意图；
- 离屏回收旧页时通过 `GSYVideoManager.releaseAllVideos()` 释放当前持有者。

Demo：[ViewPager2Activity](../../app/src/main/java/com/example/gsyvideoplayer/ViewPager2Activity.java)（RecyclerView 变体） + Compose 版 [VerticalShortVideoComposeActivity](../../app/src/main/java/com/example/gsyvideoplayer/compose/host/VerticalShortVideoComposeActivity.kt)（使用 `PlaybackController` + `Media3FeedBackend`，见 [doc/SHORT_VIDEO.md](../../doc/SHORT_VIDEO.md)）。

## 常见坑

- **相同 URL 不重播**：忘了 `setPlayTag/setPlayPosition`，`setUp` 内部去重返回 false。
- **切换过快出黑帧**：`setUp` 后立即 `startPlayLogic` 前先隐藏 `thumb`；或用 `KeepLastFrameVideo` 保留上一帧（详见 [doc/KEEP_LAST_FRAME.md](../../doc/KEEP_LAST_FRAME.md)）。
- **同屏多个 item 各自播放**：单例 `GSYVideoManager` 只能有一个 listener；同屏并行需要参考 [CustomManager](../../app/src/main/java/com/example/gsyvideoplayer/video/manager/CustomManager.java)。


## 16.0.0 列表注意事项

- 创建或绑定邻近列表项的 `GSYVideoOptionBuilder` 不再篡改当前正在播放项的速度。
- `releaseAllVideos()` 会保留管理器级 `needMute` 静音偏好。
- 继承 `ListGSYVideoPlayer` 使用自定义 `GSYVideoModel` 子类时，需重写 `copyPlaylistItem(GSYVideoModel)`。
- 多实例 Demo 的 `CustomManager` 提供 `hasCustomManager(key)`，避免未播放行在 `sMap` 泄漏实例。
