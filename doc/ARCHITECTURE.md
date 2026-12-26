# GSYVideoPlayer 架构与维护入口

## 一、直接执行

[接入依赖](DEPENDENCIES.md) · [Java 使用](USE.md) · [Compose 使用](COMPOSE_USE.md) · [源码构建与 R8](R8_ANALYZER_REPORT.md) · [开发版验证](DEVELOPMENT.md)

Maven 示例采用工作树目标版本 16.0.0。源码依赖和隔离的本地 Maven 产物分别验证，外部可用性以实际仓库为准。发布历史见[更新记录](UPDATE_VERSION.md)，两条发布通道的操作见[发布说明](DUAL_CHANNEL_PUBLISH.md)。不要把工作树中的能力当作已发布接口。

| 层级 | 入口与责任 | 扩展约束 |
|---|---|---|
| 调用与界面 | Java Builder、StandardGSYVideoPlayer、Compose Host 与 Controller | 配置、绑定、播放意图分别处理。全屏和小窗沿用同一播放，保留自定义构造器 |
| 管理 | GSYVideoViewBridge、GSYVideoBaseManager、默认及广告 Manager | 管理请求、内核身份和超时。监听迁移区别于切源，过期工作只允许收尾 |
| 适配器 | IPlayerManager 对接 IJK、系统、Media3、AliPlayer | 声明线程与能力差异，准备、允许播放、渲染首帧和自然结束独立处理 |
| 输入与缓存 | 代理处理可寻址文件，Media3 处理分片和下载，IJK 支持资源与流 | 代理不用于 HLS。未知长度与部分命中不承诺离线。缓存使用专用目录，调用方保留原始文件所有权 |
| 输出 | GSYRenderView 对接 Texture、Surface、GL | UI 负责 View 生命周期。GPU 操作留在 GL 上下文，编码、落盘和数据读取移出 UI |
| 附属能力 | 外挂字幕、预览、截图、GIF、投屏 | 任务跟随媒体，暂停、解绑和永久关闭分开。DLNA 在可选 Cast 库，接收端为 Demo |
| 交付 | 聚合包、独立库、三种当前 IJK ABI 与两种历史单包 | [原生版本与哈希](IJK_FFMPEG6_NATIVE.md)，[RTMP 构建与静态验证](../third_party/rtmp-client/README.md)。核心 minSdk 23，Cast 与示例 26 |

主要路径为 Builder → View → Manager → 内核适配器。解码回调经 Manager 分发给当前控件。Compose 复用 Java Host，另外公开状态与事件。列表多实例、清晰度切换、折叠屏和投屏接收器的产品策略仍在示例应用。更详细的扩展入口见[项目结构](GSYVIDEO_PLAYER_PROJECT_INFO.md)和[能力清单](RECENT_FEATURES.md)。

## 二、深度交互

[架构评审](review-v15/README.md)、[问题清单](review-v15/FINDINGS.md)和[基线验证](review-v15/VALIDATION.md)固定在 9d37a8f。它们保存复现输入和改造依据。当前进展以[开发版记录](DEVELOPMENT.md)为准。验证应同时覆盖新旧自定义类、不同后端、全屏交接、弱网、资源回收和实际缩减后的应用。主机测试不覆盖真机声音和像素。
