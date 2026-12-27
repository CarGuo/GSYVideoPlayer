# 旋转与全屏生命周期

[English](ORIENTATION_EN.md) · [项目首页](../README_CN.md) · [文档目录](GSYVIDEO_PLAYER_PROJECT_INFO.md)

方向由 Activity 或窗口宿主决定，播放器负责渲染和媒体状态。能直接改变布局时优先保留同一会话。旋转引发重建时，先保存条目、暂停意图、静音和可恢复的点播进度。

已有工程通过 `OrientationUtils` 管理标准控件的方向传感器时，构造函数需要当前 Activity 和 `GSYBaseVideoPlayer`，普通 `PlayerView` 使用宿主布局策略。

- `setEnable` 控制方向监听。窗口不可见或不应响应旋转时关闭。
- `resolveByClick()` 用于用户主动点击旋转控件。避免同时对同一次操作发起系统方向切换和第二次全屏跳转。
- `setRotateWithSystem` 指定是否跟随系统旋转策略。测试锁定方向、分屏和大屏窗口时分别记录实际结果。
- 销毁 Activity 时调用 `releaseListener()`，解除传感器监听并释放页面持有的订阅。

## 标准控件与 Compose 的差别

- [标准控件](WIDGET.md)播放横向视频时可调用 `setLockLand(true)`。横竖混排可选 `setAutoFullWithSize(true)`，结合视频尺寸与旋转元数据确定方向。`setNeedOrientationUtils(false)` 将方向管理交给宿主。
- [OrientationOption](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/utils/OrientationOption.java) 提供正向横屏、反向横屏与竖屏的角度区间。自定义区间前先记录设备实际传感器读数。`setOnlyRotateLand(true)` 可以限制自动旋转的方向。
- [GSYPlayerSurface](../gsyVideoPlayer-compose/src/main/java/com/shuyu/gsyvideoplayer/compose/native_/GSYPlayerSurface.kt) 的全屏窗口提供退出按钮，横向视频请求传感器横屏，已知竖向视频保留页面方向。退出时恢复原方向和原先可见的操作栏。自定义控制层放在全屏插槽中。
- `GSYVideoPlayerView` 包装经典控件时，宿主暂停要传给所属的当前全屏或小窗实例。验证手动暂停、切后台、锁屏和返回，避免恢复用户已经暂停的内容。

[窗口切换代码](WINDOWS.md) · [标准控件](WIDGET.md)
