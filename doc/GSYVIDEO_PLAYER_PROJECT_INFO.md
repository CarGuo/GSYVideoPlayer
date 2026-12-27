# GSYVideoPlayer 17

[English](GSYVIDEO_PLAYER_PROJECT_INFO_EN.md) · [项目首页](../README_CN.md) · [文档目录](GSYVIDEO_PLAYER_PROJECT_INFO.md)

17.0.0 以一次播放会话为单位组织播放器。页面可以换、窗口可以移，队列、播放意图和音频焦点由同一个 `PlaybackController` 管理。

> **17.0.0 尚未发布，包含破坏性变更。** 已有项目保留原仓库和依赖坐标。整包发布后只需统一版本号，旧 ABI、投屏依赖和 GIF 透明色请核对[迁移清单](MIGRATION_17.md)。[版本记录](UPDATE_VERSION.md#v17)

| 原渠道 | 17 发布后使用 |
| --- | --- |
| [Maven Central](DEPENDENCIES.md) | `io.github.carguo:gsyvideoplayer:17.0.0` |
| [GitHub Packages](DEPENDENCIES.md#github-packages) | `com.shuyu:gsyvideoplayer:17.0.0`，沿用 `read:packages` 读权限 |
| [JitPack](DEPENDENCIES.md#jitpack) | `com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer:v17.0.0`，请确认标签构建状态 |

## 先做哪一步

| 目标 | 入口 |
| --- | --- |
| 在空白页面播第一条视频 | [View 接入](DEPENDENCIES.md) · [原生 Compose](COMPOSE_USE.md) · [标准控件](WIDGET.md) |
| 选择内核或接一个新内核 | [内核与协议](ENGINES_17.md) · [架构](ARCHITECTURE.md) · [扩展](EXTENSIONS.md) |
| 接入业务页面 | [竖滑短视频](SHORT_VIDEO.md) · [广告、弹幕与 GL](EFFECTS.md) · [投屏](CAST_TEST_PLAYBOOK.md) |
| 处理播放器状态 | [控制与队列](USE.md) · [状态与事件](EVENTS.md) · [窗口与多实例](WINDOWS.md) |
| 降低重复加载 | [缓存、离线与账号隔离](CACHE.md) |
| 升级或验收 | [迁移步骤](MIGRATION_17.md) · [Demo 索引](DEMO_COVERAGE_17.md) · [真机测试](DEVELOPMENT.md) |

## 三个可以直接运行的例子

| 标准 View | Compose | 竖滑 |
| --- | --- | --- |
| [![标准 View 的本地播放](../img/readme/v17-view.webp)](../img/readme/v17-view.webp) | [![Compose 播放界面](../img/readme/v17-compose.webp)](../img/readme/v17-compose.webp) | [![竖滑播放页面](../img/readme/v17-feed.webp)](../img/readme/v17-feed.webp) |

截图来自真机。竖滑页自带本地视频，网络策略和播放许可需要另外验证。

## 维护与排障

[原生库构建](BUILD_SO.md) · [IJK 解码器](DECODERS.md) · [回归场景](REGRESSION_17.md) · [版本记录](UPDATE_VERSION.md) · [常见问题](QUESTION.md)
