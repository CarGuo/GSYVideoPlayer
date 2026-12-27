# Demo 场景索引

[English](DEMO_COVERAGE_17_EN.md) · [项目首页](../README_CN.md) · [文档目录](GSYVIDEO_PLAYER_PROJECT_INFO.md)

先在首页选择内核，再进入场景。19 个播放入口由 8 个页面承载。内核选择器改变后续页面的工厂，已存在的其他会话不受影响。入口数量只描述可导航范围，真实播放与输出需逐项验证。

| 页面源码 | 场景 |
| --- | --- |
| [StandardViewActivity](../app/src/main/java/com/example/gsyvideoplayer/session/StandardViewActivity.kt) | 标准 View |
| [StandardComposeActivity](../app/src/main/java/com/example/gsyvideoplayer/session/StandardComposeActivity.kt) | 原生 Compose |
| [WidgetActivity](../app/src/main/java/com/example/gsyvideoplayer/session/WidgetActivity.kt) | 标准控件、全屏、进度恢复 |
| [VerticalShortVideoComposeActivity](../app/src/main/java/com/example/gsyvideoplayer/compose/host/VerticalShortVideoComposeActivity.kt) | 四内核竖滑与预加载策略 |
| [EffectsActivity](../app/src/main/java/com/example/gsyvideoplayer/session/effects/EffectsActivity.kt) | GL 滤镜、弹幕、广告 |
| [CastActivity](../app/src/main/java/com/example/gsyvideoplayer/session/cast/CastActivity.kt) | DLNA 发现、控制和回切 |
| [MediaActivity](../app/src/main/java/com/example/gsyvideoplayer/session/media/MediaActivity.kt) | 自选来源、缓存、字幕、选轨、解码偏好 |
| [LibraryActivity](../app/src/main/java/com/example/gsyvideoplayer/session/library/LibraryActivity.kt) | 选集、多实例、小窗、TV、折叠屏、Web |

## 推荐的检查顺序

1. 完成本地 H.264、暂停、定位和重播，再尝试另一种内核。
2. 使用双音轨片和本地 SRT、WebVTT 字幕，确认切换对象与屏幕上显示的状态一致。
3. 测试渐进式 MP4、点播 HLS、滚动直播、可用的 RTSP 和 RTMP 源。将直播开关与真实地址相匹配。
4. 竖滑进入下一页后立即反向，再切到后台并恢复。广告中断时记录正片进度。暂停后比较同一帧的滤镜。
5. 连接实际的 DLNA 设备，验证回切后未发生双重发声。

| 标准 View | Compose | 竖滑 |
| --- | --- | --- |
| [![标准 View 的本地播放](../img/readme/v17-view.webp)](../img/readme/v17-view.webp) | [![Compose 播放界面](../img/readme/v17-compose.webp)](../img/readme/v17-compose.webp) | [![竖滑播放页面](../img/readme/v17-feed.webp)](../img/readme/v17-feed.webp) |

[运行真机检查](DEVELOPMENT.md) · [数据与离线](CACHE.md)
