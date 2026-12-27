# 广告、弹幕与视频滤镜

[English](EFFECTS_EN.md) · [项目首页](../README_CN.md) · [文档目录](GSYVIDEO_PLAYER_PROJECT_INFO.md)

## 广告插入与恢复

`AdSchedule` 让前贴和中插与正片共用同一个会话。它需要可定位的点播内容和按时间递增的广告。下面的第一个广告最多播放 6 秒，满 2 秒可以跳过。正片播放到第 8 秒时插入第二条，最长 5 秒。

```java
AdSchedule schedule = new AdSchedule(session, content, java.util.Arrays.asList(
    new AdSchedule.Ad(intro, 0, 6_000, 2_000),
    new AdSchedule.Ad(intermission, 8_000, 5_000, 1_000)
), listener);
schedule.start();
```

在 `onChange` 里更新倒计时并调用 `player.setSeekEnabled(!schedule.isPlayingAd())`。`canSkip()` 为真时才允许 `skip()`。回放定位、暂停和切到后台都遵循视频时钟。中插保存正片进度，跳过、正常结束或广告失败时恢复正片。`onAdFailure` 单独报告失败原因。

旋转前保存 `getContentPositionMs()`、`getNextAdIndex()` 和 `getAdPositionMs()`，新页面用带三个参数的 `start` 恢复。切换业务内容前关闭广告计划。此实现只调度应用提供的媒体，并不包含广告竞价或上报服务。

## 滚动弹幕

创建 `DanmakuView`，通过 `setController(session)` 绑定同一控制器，添加到 `player.getOverlayContainer()`。用 `DanmakuView.Cue(timeMs, text, color)` 填充 `Timeline`。大文件应在工作线程解析并排序，再回主线程调用 `setTimeline`。暂停后拖动进度条，画面应直接显示目标时间的弹幕。

## GL 输出

```java
GlVideoOutput output = new GlVideoOutput(error -> showRenderError());
player.setVideoOutput(output);
output.setFilter(GlVideoOutput.Filter.MONO);
```

`GlVideoOutput` 在 GLES 线程采样解码器的外部纹理，支持原图、黑白、暖色、反色、马赛克和高对比度。暂停后更换滤镜会重绘当前帧。需要安全输出的受保护内容应选用能满足安全要求的目标。滤镜示例仅面向明文视频。

[Demo 真机断言](DEVELOPMENT.md) · [自定义输出接口](EXTENSIONS.md)
