## GSYVideoPlayer 16.0.0 播放架构

[English](GSYVIDEO_PLAYER_PROJECT_INFO_EN.md) · [中文 Wiki](https://github.com/CarGuo/GSYVideoPlayer/wiki)

### 从控件到画面输出

[![View 和 Compose 共用的播放管理、内核与画面输出](https://cdn.jsdelivr.net/gh/CarGuo/GSYVideoPlayer@f57edbbcead70d3c62a51e6ef48a9368a4bba272/img/readme/StructureChart2.svg)](../img/readme/StructureChart2.svg)

1. **接收操作**　View 页面可直接使用 `StandardGSYVideoPlayer`。自绘 Compose 控制层通过 `GSYPlayerController` 操作 `GSYComposeHostPlayer`。两条路径都复用 `GSYVideoView` 的播放逻辑。
2. **管理会话**　控件通过 `GSYVideoViewBridge` 请求播放。默认管理器 `GSYVideoManager` 继承 `GSYVideoBaseManager`，并通过 `GSYMediaPlayerListener` 将事件交给当前控件。
3. **选择内核和缓存**　`IPlayerManager` 负责操作内核，`ICacheManager` 负责缓存接入。IJK、系统 MediaPlayer、Media3 和阿里云播放器的配置方式见[内核与缓存](https://github.com/CarGuo/GSYVideoPlayer/wiki/Playback)。
4. **绑定画面**　`GSYTextureRenderView` 通过 `GSYRenderView` 管理 TextureView、SurfaceView 或 GL 渲染。输出 Surface 经管理器传给内核。

[项目结构](../img/readme/project.svg) · [控件继承](../img/readme/views.svg) · [模块依赖](../img/p1.png) · [播放内核](../img/p2.png) · [缓存路径](../img/p4.png)

### 切换全屏时哪些状态会变

下图展示全屏控件接管同一次播放并绑定新 Surface 的过程。`sessionId` 和 `attemptId` 保持不变，`outputId` 更新。仅移动原有渲染控件时，不能单凭窗口变化判断是否产生了新输出。

[![全屏控件接管回调并绑定新 Surface](https://cdn.jsdelivr.net/gh/CarGuo/GSYVideoPlayer@f57edbbcead70d3c62a51e6ef48a9368a4bba272/img/readme/StructureChart3.svg)](../img/readme/StructureChart3.svg)

### 近期能力对应的层级

近期新增和调整的播放能力，可以按下面方式理解：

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
