# 旋转与全屏生命周期

[English](ORIENTATION_EN.md) · [项目首页](../README_CN.md) · [文档目录](GSYVIDEO_PLAYER_PROJECT_INFO.md)

方向由 Activity 或窗口宿主决定，播放器负责渲染和媒体状态。能直接改变布局时优先保留同一会话。旋转引发重建时，先保存条目、暂停意图、静音和可恢复的点播进度。

已有工程通过 `OrientationUtils` 管理标准控件的方向传感器时，构造函数需要当前 Activity 和 `GSYBaseVideoPlayer`，普通 `PlayerView` 使用宿主布局策略。

- `setEnable` 控制方向监听。窗口不可见或不应响应旋转时关闭。
- `resolveByClick()` 用于用户主动点击旋转控件。避免同时对同一次操作发起系统方向切换和第二次全屏跳转。
- `setRotateWithSystem` 指定是否跟随系统旋转策略。测试锁定方向、分屏和大屏窗口时分别记录实际结果。
- 销毁 Activity 时调用 `releaseListener()`，解除传感器监听并释放页面持有的订阅。

[窗口切换代码](WINDOWS.md) · [标准控件](WIDGET.md)
