# 从现有项目迁移

[English](MIGRATION_17_EN.md) · [项目首页](../README_CN.md) · [文档目录](GSYVIDEO_PLAYER_PROJECT_INFO.md)

## 升级到 17.0.0

先在测试应用里统一各模块版本，保留原有 View、Builder 和 Compose 调用，验证播放。共享入口由 `PlaybackController` 管理播放，自定义 `IPlayerManager` 作为驱动接入。尤其要在混淆后核对实例身份、回调、执行线程与释放结果。

下表供需要独立会话的页面逐步采用。已有共享页面与独立页面可以共存。若仍有 ARMv5 或 32 位 x86 设备，请先核对机型要求。17 的 IJK 合集提供 arm64-v8a、armeabi-v7a 和 x86_64。

| 项目中的用法 | 17 的替换方式 |
| --- | --- |
| 进程级播放器配置 | 用每个页面的 `PlaybackEngine.Factory` 构建会话，显式选择焦点与解码偏好 |
| 自定义控件继承和跨窗口复制播放器 | 绑定 `PlayerView` 或 `Player`，窗口间移动输出，控制器保持唯一 |
| 全局事件监听 | `addObserver` 返回独立订阅，按生命周期关闭 |
| 按 URL 判断缓存命中 | 使用完整请求、匹配的 `OfflineMediaStore`、`inspect` 与 `offlineOnly` |
| 为每个列表项创建常驻播放器 | 前台会话加一个候选，按资源预算启动或取消准备 |
| 在播放内核内叠加广告、滤镜或投屏 | 分别使用 `AdSchedule`、`VideoOutput`、`CastRoute` |

## 迁移顺序

1. 先接通 [最小 View](DEPENDENCIES.md)，确认播放、暂停、音频焦点和退出释放。需要内置全屏操作的页面可选 [标准控件](WIDGET.md)。
2. 将播放请求组装集中到一处。区分直播、点播、账号、来源版本、字幕和缓存策略。禁止凭据出现在日志或测试附件。
3. 每种内核各自检查可用命令、选轨、倍速、定位和失败路径。依次接入 [短视频](SHORT_VIDEO.md)、[特效](EFFECTS.md) 和 [投屏](CAST_TEST_PLAYBOOK.md)。
4. 验证 Release 混淆包、AAB 与实际设备安装包。核对所需 ABI、64 位原生库和最终拆分 APK 的对齐。验证完成后移除项目中多余的适配器和依赖。

[迁移后的验收](DEVELOPMENT.md) · [模块边界](ARCHITECTURE.md)

## 核对既有调用

[共享管理器](MANAGER_API.md) · [静态配置](DISPLAY.md) · [方向监听](ORIENTATION.md)

15、16 工程应同时核对公开签名、受保护成员、继承关系和行为。构建出本地参考库与候选库后，使用 [API 对照脚本](../tests/verify-api.py) 导出未解析项。签名存在仍需使用方编译、混淆和真实播放验证。

```sh
python3 -B tests/verify-api.py --baseline "$REFERENCE_REPO" --candidate "$LOCAL_REPO" --csv build/api-report.csv
```

### GIF 透明色

15 和 16 的 GIF 编码器用 `-1` 表示未设置透明色，但 Android 的 `Color.WHITE` 也等于 `-1`。17 按 RGB 值匹配调色板，`setTransparent(Color.WHITE)` 会将白色设为透明。若旧代码用 `setTransparent(-1)` 关闭透明色，请改用 `clearTransparent()`。从未设置透明色的编码器仍默认输出不透明帧。

### 16 自定义播放内核

16 的 `PlaybackEngine` 实现可以直接交给 17 的 `PlaybackController`。调用 `stop()` 后，控制器立即结束当前会话并清空时间读数，之后 `play()` 会重新选择同一条目。旧内核默认通过 `setPlayWhenReady(false)` 停播，`PreloadingEngine` 同时取消候选项。旧内核可能保留解码资源到下一次 `select()` 或 `release()`。如需立即释放解码资源，请覆写 `stop()`，保留再次选择媒体的能力。

旧内核继续支持静音。调节音量前检查 `controller.state().can(PlaybackController.Command.CHANGE_VOLUME)`。支持音量的扩展需同时实现 `supportsVolume()` 和 `setVolume(left, right)`。仅支持静音时，直接调节音量会抛出 `UnsupportedOperationException`，内置音频焦点策略在临时降音时会暂停，恢复焦点后尊重用户当前的播放意图。
