## GSYVideoPlayer 播放架构

[English](GSYVIDEO_PLAYER_PROJECT_INFO_EN.md) · [短视频列表接入](SHORT_VIDEO.md) · [中文 Wiki](https://github.com/CarGuo/GSYVideoPlayer/wiki)

本文图解对应 **v16.0.0 之后仍在开发的源码**。已发布的 `16.0.0` 支持播放会话。使用新的队列 API、Media3 原生短视频引擎和缓存分流逻辑时，需要构建当前源码。

### 选择播放入口

现有页面可以继续使用 `StandardGSYVideoPlayer` 或 Compose 宿主。需要自行管理列表和画面输出的页面，可以直接使用 `PlaybackController`。控制器把选中的播放项、Surface 和播放意图交给引擎。

[![PlaybackController 可接入原有播放管理器或 Media3 原生短视频引擎，现有控件仍走管理器路径](../img/readme/StructureChart2-zh.svg)](../img/readme/StructureChart2-zh.svg)

### 同一套队列接口，两种引擎实现

[PlaybackController](../gsyVideoPlayer-base/src/main/java/com/shuyu/gsyvideoplayer/core/PlaybackController.java) 和 [PlaybackEngine](../gsyVideoPlayer-base/src/main/java/com/shuyu/gsyvideoplayer/core/PlaybackEngine.java) 位于基础模块。宿主创建控制器时传入 `PlaybackItem` 列表并选择引擎。

| 引擎 | 对象归属与能力 |
| --- | --- |
| [ManagerPlaybackEngine](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/player/ManagerPlaybackEngine.java) | 持有独立的 `GSYVideoBaseManager`，通过 `IPlayerManager` 接入 IJK、系统 MediaPlayer、Exo2 或阿里云播放器，无需修改全局工厂。 |
| [Media3FeedBackend](../gsyVideoPlayer-exo_player2/src/main/java/tv/danmaku/ijk/media/exo2/Media3FeedBackend.java) | 实现 [PreloadingEngine](../gsyVideoPlayer-base/src/main/java/com/shuyu/gsyvideoplayer/core/PreloadingEngine.java)。一个 ExoPlayer 播放当前视频，`DefaultPreloadManager` 可预加载一条相邻的点播视频。 |

[![ManagerPlaybackEngine 适配四种 IPlayerManager 实现，Media3FeedBackend 直接实现 PreloadingEngine](../img/readme/p2-zh.svg)](../img/readme/p2-zh.svg)

### 滑动停稳后复用候选媒体源

预加载默认关闭。点播列表可先检查 `supportsPreload()`，再通过 `setPreloadDurationMs()` 设置大于零的目标时长。当前视频就绪、具备播放条件且已显示首帧后，控制器才请求预加载。当前项缓冲时会取消候选项。滑动过程中可以调用 `anticipate()` 调整预判方向。

[![A 显示首帧后，Media3 预加载 B，选中 B 时同一个 ExoPlayer 接管候选媒体源](../img/readme/session-zh.svg)](../img/readme/session-zh.svg)

选中同一个候选 `PlaybackItem` 实例时，`Media3FeedBackend` 可以复用已注册的媒体源。新实例会触发新请求，切换账号、地址或请求头时应更换播放项。直播请关闭预加载。页面生命周期和网络策略见[短视频列表接入](SHORT_VIDEO.md)。

### Media3 从哪里读取数据

原有 Exo2 接入方式与新的短视频引擎都通过 [ExoSourceManager](../gsyVideoPlayer-exo_player2/src/main/java/tv/danmaku/ijk/media/exo2/ExoSourceManager.java) 创建媒体源。内置的 [Media3DataSourceRouter](../gsyVideoPlayer-exo_player2/src/main/java/tv/danmaku/ijk/media/exo2/Media3DataSourceRouter.java) 为当前播放项选择数据来源。

[![HTTP 代理独立存储，Media3 在线清单和密钥直接回源，媒体分片走播放缓存，完整下载可离线读取](../img/readme/p4-zh.svg)](../img/readme/p4-zh.svg)

- **在线播放**　直播清单和 HLS 密钥直接回源。媒体分片和渐进式文件的字节区间可以进入 `exo-v2` 播放缓存。普通 HTTP 代理单独使用 `gsy-proxy-v2` 目录。
- **主动下载**　`gsy-download-v2` 按请求头隔离下载内容。播放器可以直接读取完整离线副本。残缺下载不会覆盖在线播放数据的前半段。HLS 还会检查选中轨道的清单是否结束，以及分片、初始化区间与所需密钥是否齐全。
- **预加载**　`cacheWithPlay` 用于边播边存。短视频控制器会单独请求候选项。`CacheHelper.preCacheVideo()` 只预取单个 URI 的字节区间。

使用**已发布的 v16.0.0** 通过 Media3 播放 HLS 直播时，建议关闭该源的播放缓存，避免重复读取过期清单。

### 原有 View 和 Compose 控件

1. View 页面使用 `StandardGSYVideoPlayer`。自绘 Compose 控制层通过 `GSYPlayerController` 操作 `GSYComposeHostPlayer`。两条路径都复用 `GSYVideoView`。
2. 控件通过 `GSYVideoViewBridge` 请求播放。`GSYVideoManager` 继承 `GSYVideoBaseManager`，通过 `GSYMediaPlayerListener` 将事件交给当前控件。
3. `GSYTextureRenderView` 通过 `GSYRenderView` 管理 TextureView、SurfaceView 或 GL 渲染，管理器将 Surface 交给播放内核。

[![从 FrameLayout 到标准控件，NormalGSYVideoPlayer 与 GSYComposeHostPlayer 均继承 StandardGSYVideoPlayer](../img/readme/views-zh.svg)](../img/readme/views-zh.svg)

### 播放会话与插件回调

v15 通过播放器实例和代次过滤旧回调。从 v16.0.0 开始，`GSYVideoBaseManager` 每接受一次 `prepare()`，就创建一个 `PlaybackSession`。可通过 `PlaybackSnapshot` 读取当前会话及各项操作的标识。开发中源码由 [LegacyPlayerBinding](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/LegacyPlayerBinding.java) 初始化 `IPlayerManager` 并绑定 `IMediaPlayer` 回调。原有 Exo2 适配器通过 `IjkExo2MediaPlayer` 接入。配置方法见[内核与缓存](https://github.com/CarGuo/GSYVideoPlayer/wiki/Playback)。

[![GSYVideoView 经桥接接口发出命令，GSYVideoBaseManager 持有播放会话并向当前监听器分发事件](../img/readme/classes-zh.svg)](../img/readme/classes-zh.svg)

| 操作 | 管理器如何处理 |
| --- | --- |
| 页面控件切到全屏 | 新绑定一个 Surface 时更新 `outputId`，保留 `sessionId` 和 `attemptId`。移动原渲染控件时可能保留输出 |
| IJK 智能硬解回退 | 符合条件时在同一会话内换用软解，增加 `attemptId` |
| 连续拖动到 10、20、30 秒 | 每次请求更新 `seekId`。首次定位未返回时，后两个请求只保留 30 秒 |
| 同一内核播完后重播 | 增加 `playRound`，上轮回调不能结束本轮 |
| 换视频并重新准备 | 建立新会话。内核和缓存工厂在请求入队前确定 |

### 全屏窗口如何接管画面

图中全屏控件接管回调并绑定新的 Surface。仅移动原有渲染控件时，可以保留同一个画面输出。

[![全屏控件接管回调并绑定新 Surface，沿用原播放器和播放会话](../img/readme/StructureChart3-zh.svg)](../img/readme/StructureChart3-zh.svg)

### Gradle 工程与发布产物

演示应用直接依赖整包及三个可选模块。`ManagerPlaybackEngine` 位于 Java 模块，`Media3FeedBackend` 位于 Exo2 模块。

[![演示工程生成 APK，Java 模块提供管理器适配器，Exo2 模块提供 Media3 原生引擎](../img/readme/project-zh.svg)](../img/readme/project-zh.svg)

下图的实线箭头指向 Maven 模块直接依赖的包。按需集成时，可用虚线标出的独立 ABI 包替代 `gsyvideoplayer-ex_so`。

[![整包依赖 Java、Exo2 和原生库，Java 与 Exo2 共享基础模块的播放接口](../img/readme/p1-zh.svg)](../img/readme/p1-zh.svg)

### 播放能力与对应层级

| 能力 | 所在层级 | 说明 |
| --- | --- | --- |
| v16 会话快照 | Manager 层 | 通过 `PlaybackSnapshot` 读取会话、播放尝试和输出标识，区分重新准备与窗口切换。 |
| Compose 自定义控制层 | Controller + View 层 | `GSYPlayerController` 连接自绘控件与播放视图，详见 [Compose 接入](COMPOSE_USE.md)。 |
| 通用外挂字幕 | Video/UI 层 | `GSYSubtitleController` 和 `GSYSubtitleView` 根据播放器进度渲染 SRT/WebVTT，加载失败不影响主视频。 |
| WebVTT 进度条预览 | Demo + Preview Provider | `PreViewGSYVideoPlayer` 消费 `GSYVideoPreviewProvider`，缩略图和 sprite 坐标由业务侧或服务端提供。 |
| 截图 | Render + Video 层 | Render 层负责取视频帧，`StandardGSYVideoPlayer` 新增组合截图 API，用于叠加播放器 UI。 |
| GLSurfaceView 效果 | Render 层 | GL renderer 负责滤镜、纹理、截图和 release，Demo 退出时恢复原全局 render type。 |
| 多 URL 清晰度切换 | Video + Manager 层 | `SmartPickVideo` 使用临时 manager 预加载新 URL，seek 同步后提交，失败时回退原播放。 |
| Exo 自适应清晰度 | Exo Manager 层 | HLS master / DASH MPD 走单个媒体时间线，Media3 TrackSelector 自动选轨，固定清晰度使用 TrackSelectionOverride。 |
| 完成后保留最后一帧 | Demo Video 层 | `KeepLastFrameVideo` 只作为业务语义验证，不改变基础播放器默认完成态。 |
| 播放器初始化失败处理 | Manager + Player 层 | `GSYVideoBaseManager` 和各 `IPlayerManager` 将内核创建/初始化异常收敛到错误回调和资源清理。 |
| Exo cache 与 GIF 清理 | Cache + Utils 层 | `ExoSourceManager` 管理 Exo cache 生命周期，`GifCreateHelper` 负责 GIF 生成状态和临时资源清理。 |
| v14 多 pass / LUT / 动态滤镜 | Render 层 | GL 线程管理 FBO、多尺寸 pass、额外纹理与 uTime；Demo 显式启用 GL 并恢复原配置。 |
| v14 折叠屏 | Demo / View / Compose UI 层 | WindowManager 提供姿态；XML 全屏克隆布局、Compose 稳定 Layout 与铰链分隔由 Demo 管理。 |
| v14 会话隔离 | Manager 层 | 播放器实例 + 会话代次约束回调、已排队消息和超时，内核工作留在原工作线程。 |
| v14 FFmpeg / TLS / 音频 | IJK Native 层 | 三 ABI 成套库承载协议、音频时钟/倍速和 TLS 修复；Java Codec2 selector 提供平台解码器选择。 |
| v14 Compose 释放/缓冲/比例 | Controller + View 层 | detach 与 dispose 分离，合并轮询缓冲并公开显示比例刷新 API。 |

更完整的入口、API、回归清单见 [RECENT_FEATURES.md](RECENT_FEATURES.md)。

### 自定义流程

1. **控制播放**　先查看[播放器 API](https://github.com/CarGuo/GSYVideoPlayer/wiki/%E5%9F%BA%E7%A1%80Player-API)。需要控制当前显示的控件时使用 `player.getCurrentPlayer()`，包括全屏和小窗。
2. **替换界面**　继承 `StandardGSYVideoPlayer`，通过 `getLayoutId()` 指定布局。保留要复用的控件 ID。在 `cloneParams(from, to)` 中先调用父类方法，再复制自定义状态，参考 [SampleCoverVideo](../app/src/main/java/com/example/gsyvideoplayer/video/SampleCoverVideo.java)。
3. **调整手势与弹窗**　[EmptyControlVideo](../app/src/main/java/com/example/gsyvideoplayer/video/EmptyControlVideo.java) 演示了 `touchSurfaceMoveFullLogic` 和 `touchDoubleUp`。可按需重写 `showWifiDialog`、`showProgressDialog` 或 `showVolumeDialog`。
4. **处理全屏切换**　从 `GSYBaseVideoPlayer` 的 `startWindowFullscreen` 和 `resolveNormalVideoShow` 查看控件创建、监听器移交和退出还原流程。
5. **同时播放多个视频**　参考 [ListMultiVideoActivity](../app/src/main/java/com/example/gsyvideoplayer/ListMultiVideoActivity.java)、[CustomManager](../app/src/main/java/com/example/gsyvideoplayer/video/manager/CustomManager.java) 和 [MultiSampleVideo](../app/src/main/java/com/example/gsyvideoplayer/video/MultiSampleVideo.java)，为各路播放分配独立管理器。

[Media3 自定义示例](../app/src/main/java/com/example/gsyvideoplayer/exo) · [更多示例](https://github.com/CarGuo/GSYVideoPlayer/wiki/Examples) · [反馈问题](https://github.com/CarGuo/GSYVideoPlayer/issues)
