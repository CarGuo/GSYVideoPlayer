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

使用 [GSYVideoPreviewVttParser](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/preview/GSYVideoPreviewVttParser.java) 的 `parse` 读取缩略图轨道，第二个参数给出相对图片地址的基准。业务负责下载图片、解码和裁切。解析出缩略图时间区间不能直接证明当前画面已到达对应的定位点。

```text
WEBVTT

00:00:00.000 --> 00:00:01.000
sprite.jpg#xywh=0,0,284,160
```
