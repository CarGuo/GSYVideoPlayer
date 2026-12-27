# 竖滑与预加载

[English](SHORT_VIDEO_EN.md) · [项目首页](../README_CN.md) · [文档目录](GSYVIDEO_PLAYER_PROJECT_INFO.md)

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

```java
PlaybackEngine.Factory backend = SystemPlaybackEngine::new;
PlaybackController feed = new PlaybackController.Builder(context, new FeedEngineFactory(backend))
    .withAudioFocus().build();
feed.setPreloadDurationMs(1_500L);
view.setController(feed);
feed.setItems(clips, 0);
feed.play();
// 拖动时预测，停稳后选中
feed.anticipate(targetIndex);
feed.select(settledIndex);
```

## 四个内核的准备策略

| 内核 | 准备方式 | 代价与限制 |
| --- | --- | --- |
| Media3 | `Media3Engine.forFeed` 自带预加载，由内核管理媒体源和缓冲 | 毫秒值是目标，网络和媒体源决定实际效果 |
| System、IJK、Ali | `FeedEngineFactory` 为候选创建单独的静音实例，暂停准备，不绑定前台画面 | 最多多占一个实例。设备解码资源、来源格式与 Ali 授权会影响准备 |

`preloaded` 表示候选已完成准备，`warmSelection` 表示选中时命中已准备的候选。两个字段都不能证明新画面已经显示，仍需首帧与纹理回执。原生候选完成准备也不保证缓存了固定秒数。

## 何时不预加载

- 直播使用 `live(true)`，单条、低内存或不符合网络策略时，将 `setPreloadDurationMs(0)` 作为停止预加载的入口。
- 宿主进入后台交还前台权。重回前台保留原页和暂停意图，避免擅自自动播放。
- Demo 可在设置中切换四个内核、输入多个 HTTP(S) 地址，选择循环或自动下一条，并控制预加载与磁盘缓存。公网点播和直播要分开验证。

[缓存策略](CACHE.md) · [查看真机测试](DEVELOPMENT.md)
