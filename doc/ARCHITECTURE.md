# 播放架构

[English](ARCHITECTURE_EN.md) · [项目首页](../README_CN.md) · [文档目录](GSYVIDEO_PLAYER_PROJECT_INFO.md)

## 一次播放由谁负责

```mermaid
flowchart TD
    A[PlayerView] --> C[PlaybackController]
    B[Compose Player] --> C
    V[GSYVideoManager] --> C
    C --> D[PlaybackEngine]
    C --> E[AdSchedule]
    C --> F[CastRoute]
    D --> G[Media3Engine]
    D --> H[NativePlaybackEngine]
    H --> I[System]
    H --> J[IJK]
    H --> K[AliPlayer]
    D --> M[ManagerPlaybackEngine]
    M --> H
    M --> P[IPlayerManager]
```

1. 页面持有控制器，View 或 Compose 负责画面和输入。前台宿主与视频输出分别登记。回收一个列表项时，仅归还该项的输出。
2. `core` 管理队列、选择序号、音频焦点、错误、超时、前后台与可用命令。引擎由 `PlaybackEngine.Factory` 在创建会话时提供。
3. System、IJK、Ali 通过 `NativePlaybackEngine` 对接各自的异步驱动。Media3 实现 `PreloadingEngine`，直接管理自己的媒体源。更换引擎无需修改控制器和控件。
4. 广告复用媒体选择和进度，投屏通过 `CastRoute` 安装到会话，弹幕读取播放时钟，GL 只负责纹理输出。

## 换窗口时发生什么

```mermaid
sequenceDiagram
    participant A as 原窗口
    participant C as PlaybackController
    participant B as 新窗口
    participant E as PlaybackEngine
    A->>C: setSurface(A)
    C->>E: setSurface(A)
    B->>C: setForeground(B, true)
    B->>C: setSurface(B)
    C->>E: setSurface(B)
    A->>C: detachSurface(A)
    A->>C: setForeground(A, false)
    Note over C,E: 继续使用 B
```

新窗口先认领前台并交付自己的有效 Surface。旧窗口销毁时带上原来的持有者和 Surface，迟到的清理不能撤销新窗口。`selection` 只应随换源、重播或重新选择变化。

## 依赖边界

`GSYVideoBaseManager` 将管理器入口接到同一个控制器约定。`base` 保留公开协议，`java` 和 `compose` 提供高层控件。新页面直接使用 `ui` 或 `ui-compose` 时，不依赖这些高层控件。

核心接口不需要 IJK、Media3、AliPlayer、jUPnP 或 Compose。`ui-compose` 可以通过 `VideoSurface` 接入同一自定义输出。聚合包将 Media3、系统、IJK、标准控件和原生库组合起来，并导出 `exo_player2` 的公开适配接口。普通会话直接调用 `Media3Engine`。Ali、Compose、DLNA 独立选用。

## 模块组合

图中保留主要依赖。`ui` 与 `ui-compose` 不会替调用方选定一个播放内核。`cast` 的设备发现和网络依赖只由选择该模块的宿主引入。

```mermaid
flowchart TD
    A[ui-compose] --> B[ui]
    B --> C[core]
    D[media3] --> C
    D --> E[rtmp]
    F[system] --> G[proxy_cache]
    H[ijk] --> G
    I[ali] --> G
    G --> C
    J[cast] --> C
```

[查看扩展约定](EXTENSIONS.md) · [缓存分流](CACHE.md) · [竖滑准备时序](SHORT_VIDEO.md)

## 从 16 的管理器到 17 的控制器

| 关注点 | 16 | 17 |
| --- | --- | --- |
| 请求与状态 | 共享管理器保存播放请求、监听器和窗口状态 | `PlaybackController` 持有队列、播放意图、焦点和选择序号。标准控件和独立 UI 各自绑定会话 |
| 播放内核 | `IPlayerManager` 适配播放器接口 | 新内核实现 `PlaybackEngine`。原有插件通过 `ManagerPlaybackEngine` 进入同一控制层 |
| 并行播放 | 依赖管理器的实例和监听器归属 | 每路独立控制器。前台按宿主登记，最后一个宿主离开才撤销前台 |
| 缓存与预加载 | 通过管理器配置边播边存 | [预加载](SHORT_VIDEO.md)、流式缓存和[持久下载](CACHE.md)分别管理。可复用既有缓存插件 |
| 扩展 | 常在控件子类和管理器中加入业务逻辑 | [能力查询与扩展](EXTENSIONS.md)负责选轨、投屏等可选行为，画面交给 `VideoOutput` |

视频页面默认等待有效输出。纯音频或需要在输出暂时销毁后继续播放的独立会话，可在选源前调用 `session.setSurfaceRequired(false)`。仍要满足前台与音频焦点条件。自管 GL 输出在 `detachSurface(surface, onDetached)` 回执后释放资源，异步内核负责实现 `whenOutputDetached`。
