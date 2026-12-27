# 内核与业务扩展

[English](EXTENSIONS_EN.md) · [项目首页](../README_CN.md) · [文档目录](GSYVIDEO_PLAYER_PROJECT_INFO.md)

## 先判断改动属于哪一层

| 目标 | 接口 | 约束 |
| --- | --- | --- |
| 增加新的播放内核 | `PlaybackEngine.Factory` 和 `PlaybackEngine` | 工厂每次提供独立实例，主线程交付事件，释放后丢弃旧回调 |
| 预先准备下一条 | `PreloadingEngine` 或 `FeedEngineFactory` | 仅一条候选，取消不能停止前台内容 |
| 替换媒体源解析 | `PlaybackSourceResolver` 或 `Media3SourceInterceptor` | 根据对应模块对接，关闭已借用的资源，勿把源站凭据发给代理和接收端 |
| 可选业务能力 | `PlaybackController.Extension` 和 `capability` | 仅属于当前会话。不存在时 UI 不提供该操作 |
| 自定义渲染 | `VideoOutput` | 创建独立输出，交付有效 Surface，释放前先发出销毁回调 |
| 弹幕、字幕或交互 | `getOverlayContainer()` 或 Compose `overlay` | 读取媒体时间，暂停和定位后重新同步 |

## 给一个会话增加能力

```java
PlaybackController.Extension analytics = session ->
    session.addObserver(state -> updateStatus(state.selection, state.firstFrameMs));
PlaybackController session = new PlaybackController.Builder(context, factory)
    .withAudioFocus()
    .addExtension(analytics)
    .build();
```

示例为每次播放创建一个观察者。返回的订阅随控制器一起释放。如果业务还需要提供可调用的服务，使用 `controller.install(Service.class, service, cleanup)` 注册，从 `controller.capability(Service.class)` 获取。重复注册同一类型会失败。引擎或条目变化后重新查询当前能力。

## 新内核验收

给相同 URL 的两个选择分别安排延迟回调，确保旧回调不能污染新选择。验证输出反复挂载、失去焦点、取消准备、暂停定位、倍速拒绝、选轨失败、准备超时和关闭。设备没有第二路解码资源时，候选失败应由 `preloadError` 单独报告。用真实首帧回执验证新内核。
