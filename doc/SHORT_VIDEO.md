# 竖滑与预加载

[English](SHORT_VIDEO_EN.md) · [项目首页](../README_CN.md) · [文档目录](GSYVIDEO_PLAYER_PROJECT_INFO.md)

## 运行短视频 Demo

连接 Android 8.0 或更高版本的手机，运行 `./gradlew -Pandroid.builder.sdkDownload=false :app:installDebug`。打开 **GSYVideoPlayer 17 → 竖滑短视频 · 预加载**。默认使用 Media3，静音播放四段内置样片，轮换显示 20 页。也可以先在首页点「播放内核」，为接下来打开的页面选择内核。

[<img src="../img/readme/v17-feed.webp" width="240" alt="17 版竖滑短视频 Demo 真机截图">](../img/readme/v17-feed.webp)

- **上下滑动**切换视频。轻点暂停或继续，双击点赞只改变本页的本地状态。支持倍速时，长按切到 2 倍速，松手恢复。支持定位时可拖动底部进度条。
- **右侧按钮**控制喜欢、声音和画面裁切。点右上角的仪表图标查看当前内核、首帧耗时和下一条的准备状态。
- **播放设置**可以在当前列表内切换内核。试着用 Media3 上滑两次，暂停第 3 条，选择 IJK 并点「应用」。检查页码、静音、暂停和进度，继续播放再上滑。默认循环当前条，打开「播放结束后自动切换」后，最后一条播完会回到第一条。
- **视频地址**每行填一个 HTTP(S) 地址，留空可切回内置样片。直播单独建一组并开启「直播列表」，此时关闭预加载、磁盘缓存和自动切换。

[页面与手势](../app/src/main/java/com/example/gsyvideoplayer/compose/host/VerticalShortVideoComposeActivity.kt) · [列表播放与生命周期](../app/src/main/java/com/example/gsyvideoplayer/compose/host/ShortFeedPlayback.kt) · [纹理和封面](../app/src/main/java/com/example/gsyvideoplayer/compose/host/FeedOutput.kt)

## 停稳后才选中

页面可以复用，播放决策属于列表宿主。每个视频都有独立的 `PlaybackItem`。拖动中预测相邻方向，只有停稳后才调用 `select`，避免快速往返时反复释放解码器。

```mermaid
flowchart TD
    A["当前视频已出首帧"] --> B{"允许预加载"}
    B -->|否| C["取消候选"]
    B -->|是| D["准备一条候选"]
    D --> E{"停稳页命中候选"}
    E -->|是| F["接管候选"]
    E -->|否| G["取消候选并打开目标"]
    F --> H["核对新页首帧和纹理"]
    G --> H
```

在主线程创建一个 [PlaybackController](../gsyVideoPlayer-core/src/main/java/com/shuyu/gsyvideoplayer/core/PlaybackController.java)。下面用系统内核和一个已挂载的 [PlayerView](../gsyVideoPlayer-ui/src/main/java/com/shuyu/gsyvideoplayer/ui/PlayerView.java) 演示，`clips` 是非空的点播列表。使用 Media3 时把工厂换成 `Media3Engine::forFeed`。

```java
PlaybackEngine.Factory backend = SystemPlaybackEngine::new;
PlaybackController feed = new PlaybackController.Builder(context, new FeedEngineFactory(backend))
    .withAudioFocus().build();
feed.setMuted(true);
feed.setPreloadDurationMs(1_500L);
view.setController(feed);
feed.setItems(clips, 0);
feed.play();
```

`PlayerView` 负责前台状态和画面绑定。自绘竖滑页像 Demo 一样自行管理纹理时，按下表处理前台权和输出。

| 宿主事件 | 操作 |
| --- | --- |
| 首次展示、回到前台 | 自管输出时用 `setForeground(owner, true)` 进入前台，调用 `setSurface(surface)` 绑定有效画面。返回时保留用户的暂停意图 |
| 拖动、停稳 | 拖动时调用 `anticipate(targetIndex)` 预测方向。停稳后解绑旧输出，调用 `select(settledIndex)`，再绑定新输出 |
| 追加分页 | 调用 `append(items)`，保留当前播放项和索引 |
| 自动播下一条 | 开启 `setSequentialPreload(true)` 后固定预测循环队列的下一条，忽略拖动预测。收到 `state.ended` 后由宿主翻页，停稳后选中 |
| 暂停、进入后台 | 用户暂停调用 `pause()`。自管前台权时，进入后台用同一宿主调用 `setForeground(owner, false)` |
| 回收页面、退出列表 | 自管输出时用 `detachSurface(oldSurface)` 按对象解绑，再释放自己创建的 Surface。使用标准控件时用 `view.setController(null)` 解绑。列表永久退出时调用 `feed.close()` |
| 播放失败 | 检查 `state.error`，用户重试时调用 `play()`。只有 `preloadError` 时当前条仍可继续播放 |

## 四个内核的准备策略

| 内核 | 准备方式 | 代价与限制 |
| --- | --- | --- |
| Media3 | `Media3Engine.forFeed` 自带预加载，由内核管理媒体源和缓冲 | 毫秒值是目标，网络和媒体源决定实际效果 |
| System、IJK、Ali | `FeedEngineFactory` 为候选创建单独的静音实例，暂停准备，不绑定前台画面 | 最多多占一个实例。设备解码资源、来源格式与 Ali 授权会影响准备 |

`preloaded` 表示候选已完成准备，`warmSelection` 表示选中时命中已准备的候选。两个字段都不能证明新画面已经显示，仍需首帧与纹理回执。原生候选完成准备也不保证缓存了固定秒数。

快速回滑时，播放器可能在新画面接入前就发出了唯一一次首帧通知。使用 TextureView 的自定义界面可以从 `onSurfaceTextureUpdated` 回调调用 `controller.reportPresentedFrame(selection, surface)`。传入产生这一帧的选中序号和输出。控制器会忽略已切走的条目和失效的输出。不要用计时器、播放进度或准备完成事件代替画面更新。

Demo 的目标是 1.5 秒。[Media3 短视频配置](../gsyVideoPlayer-media3/src/main/java/com/shuyu/gsyvideoplayer/media3/Media3Engine.java) 将请求的预加载时长限制在 3 秒以内，预加载缓冲目标为 8 MiB，前台网络播放缓冲目标为 6 至 12 秒。分片、索引和网络缓冲可能产生额外读取。

## 何时不预加载

- 直播使用 `live(true)`，单条、低内存或不符合网络策略时，将 `setPreloadDurationMs(0)` 作为停止预加载的入口。
- 宿主进入后台交还前台权。重回前台保留原页和暂停意图，避免擅自自动播放。
- 网络视频默认仅在已确认的非计费网络预加载。内置样片可直接测试切页，不能用于估算公网首帧耗时。

## 分开验证预加载和磁盘缓存

1. **只测预加载。** 在「播放设置」填入至少两个支持缓存的点播地址，关闭「播放时写入缓存」，打开「预加载下一条」。在第 1 条打开仪表，等「第 2 条已就绪」后上滑，核对「已接管预加载」、新画面和进度。保持内核与地址不变，关闭预加载后下滑回第 1 条，再上滑到第 2 条，确认显示「普通加载」。
2. **只测磁盘缓存。** 保持预加载关闭，用支持缓存的 HTTP(S) 渐进式 MP4 打开「播放时写入缓存」。重复播放同一段，比较源站收到的请求和传输字节。系统、IJK 和 Ali 的代理缓存会跳过 HLS、DASH 清单和直播。不同账号、请求头或媒体版本需要重新验证缓存身份。
3. **复查交接。** 连续上滑后立即反向，确认画面和声音都属于停稳页。退到后台再回来，分别检查播放中和手动暂停两种状态。调试版可用 [真机手势脚本](../tests/verify-feed.py) 对照候选状态、内核首帧和实际纹理回调。

[缓存策略](CACHE.md) · [查看真机测试](DEVELOPMENT.md)
