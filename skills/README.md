# GSYVideoPlayer 17 开发指南与 Skills

每个目录包含一份带 YAML 头的 `SKILL.md`，可以直接阅读。使用支持此格式的开发工具时，按工具自己的技能目录约定加载。`name` 沿用原技能标识，`inputs` 列出业务参数，`references` 使用仓库根目录的相对路径。保留仓库结构，文中的源码链接才能直接打开。

**17.0.0 有破坏性变化。** 升级 15 或 16 项目时先看[迁移指南](../doc/MIGRATION_17.md)、[版本记录](../doc/UPDATE_VERSION.md)与[发布坐标](../doc/DEPENDENCIES.md)。以下示例针对当前 17 源码，使用远程依赖前先检查发布渠道能否解析目标版本。

## 先确定入口

| 项目当前状态 | 选择 |
| --- | --- |
| 自己管理播放器和页面生命周期 | `gsyvideoplayer-core` 提供控制器与媒体模型。选 `gsyvideoplayer-ui` 或 `gsyvideoplayer-ui-compose`，再加所用的内核 |
| 依赖原标准控件、Builder 或共享管理器 | 保留 `gsyvideoplayer-java` 或整包，核对内核和原生库。已有 Compose 包装器继续用 `gsyvideoplayer-compose` |
| 需要切换内核、预加载或离线 | 由业务持有会话，按媒体构建请求，按内核能力显示功能。预加载、流缓存和离线下载分别配置与验收 |
| 需要定制渲染、广告、弹幕或投屏 | [扩展接口](../doc/EXTENSIONS.md)与[场景索引](../doc/DEMO_COVERAGE_17.md)列出实际使用方式 |

## 13 个场景

| 技能 | 适用场景 |
| --- | --- |
| [`gsy-quickstart`](01-gsy-quickstart/SKILL.md) | 接入 GSYVideoPlayer 17 的会话、标准 View 或已有 Java 控件，明确播放和释放的所有者。 |
| [`gsy-option-builder`](02-gsy-option-builder/SKILL.md) | 用 GSYVideoOptionBuilder 配置 17 标准控件，核对数据源、手势、全屏和回调的生效时机。 |
| [`gsy-fullscreen-orientation`](03-gsy-fullscreen-orientation/SKILL.md) | 在 GSYVideoPlayer 17 中交接窗口，处理横竖屏、返回键和宿主生命周期。 |
| [`gsy-kernel-switch`](04-gsy-kernel-switch/SKILL.md) | 让同一 UI 通过统一会话接入系统、IJK、Media3 和阿里云播放器，区分独立内核和已有管理器入口。 |
| [`gsy-list-playback`](05-gsy-list-playback/SKILL.md) | 复用 GSYVideoPlayer 17 会话，处理列表滚动、短视频预加载、封面和详情窗口交接。 |
| [`gsy-cache-and-download`](06-gsy-cache-and-download/SKILL.md) | 根据播放请求选择渐进式代理、Media3 缓存或完整离线下载，核对隔离和清理。 |
| [`gsy-render-and-effects`](07-gsy-render-and-effects/SKILL.md) | 配置 17 输出、传统渲染载体和画面比例，验证 GL 重绘与窗口切换。 |
| [`gsy-subtitle-and-preview`](08-gsy-subtitle-and-preview/SKILL.md) | 按播放时钟同步 SRT 和 WebVTT，解析缩略图轨并处理精灵图裁切。 |
| [`gsy-live-and-ads`](09-gsy-live-and-ads/SKILL.md) | 区分直播和点播定位语义，使用 17 广告调度器或标准控件的列表广告实现。 |
| [`gsy-cast-and-loopback`](10-gsy-cast-and-loopback/SKILL.md) | 为 17 会话安装 CastRoute，核对现有 CastCapability 接口与模拟接收端测试。 |
| [`gsy-compose-integration`](11-gsy-compose-integration/SKILL.md) | 选择 17 原生 Compose UI、已有 Compose 控制器或 AndroidView 包装器，处理重组与生命周期。 |
| [`gsy-custom-view`](12-gsy-custom-view/SKILL.md) | 用 PlayerView 覆盖层、标准控件子类或 Compose 控件插槽实现播放器 UI，确保全屏和复用后事件仍指向当前会话。 |
| [`gsy-proguard-r8`](13-gsy-proguard-r8/SKILL.md) | 定位 GSYVideoPlayer 17 在混淆构建中的反射、JNI 和可选依赖问题。 |

## 从示例核对行为

运行 [Demo 首页](../app/src/main/java/com/example/gsyvideoplayer/MainActivity.kt) 后选目标内核。先播放内置本地样片，再测试业务来源。竖滑交互与缓存检查见[短视频指南](../doc/SHORT_VIDEO.md)，协议和厂商限制见[内核说明](../doc/ENGINES_17.md)，混淆与设备测试见[开发验证](../doc/DEVELOPMENT.md)。

排查问题时保留媒体类型、内核、设备、选择序号、输出窗口和触发顺序。报告中分别写清已验证、尚未验证和受授权限制的场景。不要复制访问令牌、带签名的完整地址或授权文件。
