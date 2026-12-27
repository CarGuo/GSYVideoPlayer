# 16.0.0（基于 15.0.0 重构）开发与验证记录

> **[English version](DEVELOPMENT_EN.md)**

## 一、直接执行

本页记录 **`16.0.0`** 相对 `15.0.0`（`9d37a8f8`）的架构重构、问题修复与验证边界。先固定失败输入，保留 48 个既有主机会话断言，逐项复核修复前后行为。

### 16.0.0 发行候选复核

- **系统内核首播**　Android 8.0 起，可见、硬件加速的默认 TextureView 在系统播放器启动前提供视频输出。在非空布局后才通知宿主画面可用，提前移交或释放会取消旧布局回调。若宿主在开始播放的回调中立即进入全屏，起播定位和网络监听交给同一会话的新窗口，切源和释放会中止旧会话。相关测试见 [WindowTextureTest](../gsyVideoPlayer-compose/src/test/java/com/shuyu/gsyvideoplayer/video/base/WindowTextureTest.java) 和 [PlaybackScreenOnTest](../gsyVideoPlayer-compose/src/test/java/com/shuyu/gsyvideoplayer/compose/native_/PlaybackScreenOnTest.java)。隐藏、音频和自定义渲染路径无需等待一个尚不存在的输出。测试同时核对位置、纹理时间戳和非黑像素。
- **窗口和进度**　屏幕常亮由可见播放器申请。跨窗口移交时新视图接管，旧视图恢复宿主原有设置。多个播放器不再争用同一个窗口标志。拖动、按键和无障碍操作按当前播放请求提交。电视方向键使用独立预览，最后一次按键后提交一次，换源、移交、暂停和退出取消。
- **缓存与网络**　预下载改用 `ProxyCacheManager.subscribe`。同一目录和请求身份共用代理写入器，调用方在后台获取订阅并用 `try-with-resources` 关闭自己的引用。不要主动关闭其他播放正在使用的服务。示例移除跳过证书和主机名校验的客户端，恢复 Media3 默认校验。已创建的数据源下次打开也会读取更新或清空后的默认头。[Android 证书校验风险说明](https://developer.android.com/privacy-and-security/risks/unsafe-trustmanager)
- **示例**　截图或 GIF 编码及写入在后台完成。仅 API 26–28 写相册时按需申请权限，API 29 起仅发布已完成的 MediaStore 记录。投屏接收窗口独立释放，避免关闭正在发送的播放器。详情操作区在短屏可滚动，普通入口不再显示未绑定的操作，音轨切换按当前快照跳过不可用轨道。
- **同一播放的窗口移交**　Galaxy A13 上更换系统播放器 Surface 会重建解码器并造成可见回退。全屏与小窗之间移动原生 TextureView 时只保留本次移交的画面队列，保留暂停意图与画面回调。普通 SurfaceView 即使复用同一个 Java 对象也要重新绑定。永久失焦按当前播放身份跟随窗口，切源后旧事件失效。
- **广告返回**　广告尚未显示时也要成对处理宿主暂停和恢复。后台到达的广告请求在回前台时核对正片和列表行。正常结束时先记住全屏意图，再释放广告，保留用户手动暂停。列表行被复用时撤销原请求。
- **请求归属**　复用同一个 `ProxyCacheManager` 直接调用时，按地址、请求头快照和目录决定本次订阅。已取消的异步准备不能复活。Media3 预热与下载使用同一份冻结的请求头计算缓存身份并发出请求。
- **IJK 原生库**　[三份补丁](../third_party/gsy-ijk/README.md)基于 FFmpeg n6.1.7 和 OpenSSL 3.5.10。IJK 在音频播放头可靠时按剩余采样计算片尾等待，保留暂停、变速和定位时的保护。SoundTouch 使用更宽的中间值计算能量和相关性，避免整型溢出。原生库需按 [SHA-256 清单](IJK_FFMPEG6_NATIVE.md)整组更新。
- **断流策略**　普通 HTTP 直连默认不重连。终止错误在循环播放时也要上报，防止从头重播。对支持 Range 并返回强 ETag 的稳定资源，可显式启用 `ijkhttphook:`。此模式自动续传核对最终地址、强 ETag、总长度和响应偏移。初始建连重试和读中断续传各自处理。普通直连显式开启重试时，已知长度和强 ETag 的可定位内容在非零偏移续传时也会检查资源变化。无强标识的直连沿用原策略。无 ETag 资源仍可主动定位。默认回调在每个播放器实例内最多批准一次符合条件的重试。宿主已有 FFmpeg 重连选项时，管理器不额外批准重试。宿主还需设置超时。
- **可复现性**　[设备手册](../tests/r8-consumer/DEVICE.md)给出旧版工具链、R8 测试包、性能对照、故障注入与长稳运行方法。测试包禁止备份与换机迁移，播放素材和测量数据不进入发布 AAR。[Android 备份配置](https://developer.android.com/identity/data/autobackup)

### 16.0.0 终审追加修复

- **工具链与宿主**　`gsyvideoplayer-exo2` 仅在运行时引入 `media3-cast`，保留原版 Cast Framework 22.1.0。直接调用 Google Cast API 的宿主要显式声明对应 SDK。Cast 自身带有 Kotlin 2.1 模块信息。仅排除标准库仍会导致旧编译器报错，仅移至运行时也可能在 AGP 8 的版本对齐中失效。当前仅在此运行时依赖边排除 `kotlin-stdlib`。保留 Compose 的 `mv=[2,0,0]` 与 `kotlin-stdlib:2.0.21`。见[宿主编译矩阵](COMPOSE_USE.md#宿主编译矩阵)。
- **JNI 与 R8 摇树优化**：`gsyVideoPlayer-base/consumer-rules.pro` 补保 `IjkMediaException` 与 `FFmpegApi`；`gsyVideoPlayer-java/consumer-rules.pro` 将 `IPlayerManager` / `ICacheManager` 改为 `-keepclassmembers`，支持未引用后端被 R8 裁剪。
- **代理与缓存**　代理订阅复用健康写入器，失败后在途请求排空，下一次请求可重建。续片和直跳都检查强 ETag 与已知总长。分块 206 核对实际片长，未知总长需后续响应确认结尾。没有强校验时优先顺序读取，无法验证的跨响应拼接会失败。主线程预览读取内存，外部改动须重新探测。默认清理委托当前后端，主线程调用时异步执行。旧代理仅识别默认专用目录的历史 MD5、短扩展名及临时文件。旧 Exo 目录需有唯一 UID 标记且未上锁，只处理限定层级的 v3 分片。保留陌生文件、符号链接、索引与下载。
- **导出**　Media3 区分播放缓存和保留下载。`CacheHelper.inspect` 在后台检查可读性。导出选取单个完整副本。缺块时严格离线导出失败，允许联网时从头回源，流量可能增加。独立 MP4 发布前检查视频轨、样本表或分片和媒体数据，不接受纯填充盒。容器校验不验证所有帧能解码或 DRM 授权有效。
- **会话与窗口**　旧定位结果和 ±38 只结算原操作。自然播完不会吞掉保护期内的新请求，直接释放、重置和替换源会取消原待播。列表和详情使用同一 Compose controller 时只移交输出。手动暂停保留，暂时离开再接管时不额外定位。全屏退出途中释放仍需恢复系统栏并移除遮罩。
- **投屏**　发现回调绑定本轮监听器。投屏写操作串行执行，位置查询失败不覆盖播放状态。操作被拒时保留控制权，示例须确认电视已停止且页面在前台才恢复本地播放。手动 IP 仅匹配实时发现的唯一设备。
- **CI、签名与 JitPack**：`release.yml` 与 `publish-maven-central.yml` 增加 Tag 与 `PROJ_VERSION` 一致性门禁、可选 `GSY_SIGNING_KEY_BASE64` 解码清理及凭据校验；`settings.gradle` 在 `JITPACK` 环境变量下跳过 `:r8-consumer`；`jitpack.yml` 限定仅发布库模块。

| 历史问题 | 回归边界 |
|---|---|
| [#3808](https://github.com/CarGuo/GSYVideoPlayer/issues/3808)、[#3896](https://github.com/CarGuo/GSYVideoPlayer/issues/3896)、[#4257](https://github.com/CarGuo/GSYVideoPlayer/issues/4257) | R8 full mode 下的默认与自定义管理器、全屏和小窗构造、JNI 调用。消费者不能依赖 Demo 的规则 |
| [#4259](https://github.com/CarGuo/GSYVideoPlayer/issues/4259)、[#4261](https://github.com/CarGuo/GSYVideoPlayer/issues/4261)、[#4267](https://github.com/CarGuo/GSYVideoPlayer/issues/4267)、[#4268](https://github.com/CarGuo/GSYVideoPlayer/issues/4268) | Compose 先解绑再销毁、缓冲进度、倍速状态、准备与缓冲阶段暂停。保留 0fa42143、0a5d4a6a、9141ad2c 的语义 |
| [#4211](https://github.com/CarGuo/GSYVideoPlayer/issues/4211)、[#4219](https://github.com/CarGuo/GSYVideoPlayer/issues/4219)、[#4227](https://github.com/CarGuo/GSYVideoPlayer/issues/4227) | 切全屏后焦点、暂停和输出归属，系统与 Media3 后端分别验证 |
| [#3568](https://github.com/CarGuo/GSYVideoPlayer/issues/3568)、[#4218](https://github.com/CarGuo/GSYVideoPlayer/issues/4218)、[#4253](https://github.com/CarGuo/GSYVideoPlayer/issues/4253) | 长偏移、缓存导出、初始化前容量设置和引用计数 |
| [#4247](https://github.com/CarGuo/GSYVideoPlayer/issues/4247)、[#4252](https://github.com/CarGuo/GSYVideoPlayer/issues/4252) | IJK 智能回退、Exo 错误传递及终态次数 |
| [#4270](https://github.com/CarGuo/GSYVideoPlayer/issues/4270)、[#4274](https://github.com/CarGuo/GSYVideoPlayer/issues/4274)、[#4280](https://github.com/CarGuo/GSYVideoPlayer/issues/4280) | 音频重开、软件倍速与原生整数采样。分开核查 [SoundTouch 原生补丁](../third_party/gsy-ijk/patches/soundtouch.patch)、倍速样本与终端音频效果 |

### 16.0.0 包含的改动

以下编号对应[基线问题清单](review-v15/FINDINGS.md)。表内“待验证”是尚缺的运行证据，不能按问题编号计算修复率。

| 范围 | 本版落地 | 待验证或保留的边界 |
|---|---|---|
| S01–S14 | 每次准备拥有独立 [PlaybackSession](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/PlaybackSession.java)，冻结后端、头、速度和选项。事件区分会话、建核尝试、输出代次。加入暂停原因、累计等待、旧回调失效、列表边界、重试取消和一次软解回退 | 跨线程查询返回上次采样。网络重试产生新会话，软解重建只增加尝试编号。保留直接取内核的兼容入口，自定义后端仍要遵守自身线程约束 |
| E01–E07 | Media3 将播放意图与状态分发分开。管理器创建前先传显式扩展。Exo、Ali 在创建前记住音量和速度，取消排队任务，保留失败原因。播放列表和字幕只扩展建源。系统后端在启动后应用倍速 | 位置跳变回调仍保留原语义。不能当成目标帧已呈现。未修改原生解码器选择与商业授权。实际机型的 profile、位深、RTSP 与音画同步仍需专项 |
| N01–N11 | 代理使用请求级头和缓存身份，按目录管理使用者。支持长偏移和 200、206、416、ETag 变化，写入与结束通知同步。预热可取消，播放与下载分目录。离线导出检查连续覆盖并先写临时文件 | 旧文件不自动迁移或清除。无法证明完整性时保持未知。下载内容不参与播放缓存的淘汰，宿主应管理总容量。弱网、进程被杀、磁盘耗尽需设备验证 |
| R01–R06 | 输出按对象身份交接，区分临时解绑和永久释放。GL 资源跟随上下文。暂停图限定分辨率，截图保存检查实际写入，GIF 顺序编码并只清理本任务文件 | 未覆盖全部 GPU、HDR、安全视频、系统 PixelCopy 和旋转期间的像素结果。保留自定义渲染器扩展 |
| U01–U08 | Controller 解绑、重新绑定、释放和永久销毁分开。全屏与小窗共享状态。字幕按媒体位置、倍速和下一个时间边界刷新。预览按区间索引和最近请求显示。补进度与缓冲的中英文无障碍描述 | 仍需折叠屏实物开合、读屏、手势和真实字幕时差验收 |
| T01–T04 | 新连接取代旧连接。轮询中两路 SOAP 回包各结算一次，超时和迟到可恢复。操作被拒绝不触发本地抢播。清晰度候选保持静音，交接等待输出更新或渲染事件，失败恢复旧源 | 需要真电视确认接收端状态、断连与自然结束。共享输出上的一次更新不能完全排除旧帧残留，不能据此承诺无黑帧 |
| B01–B08 | 加入只读快照，Media3 统计本路网络读取、首帧和掉帧，系统后端采样 UID。R8、测试、原生身份和两套发布元数据由同一入口核验 | 保留聚合包及公开 IJK 类型。直接使用 Google Cast 的宿主需显式添加 SDK。没有上传遥测。16 KiB 实机、外部原生构建及线上指标仍需验证 |

### 追加反例与回归入口

| 失效条件 | 预防机制与验收 |
|---|---|
| 旧线程已退出、交接入队后被清空、旧定位或上一轮播放迟到 | [PlaybackSessionTest](../tests/rtsp-session/PlaybackSessionTest.java) 检查回执、释放对象归属、定位请求与播放轮次。不支持编号的内核只接收当次定位和后续最新目标 |
| A 到 B 被拒后继续切 C，或复用 Builder | [SourceAdmissionTest](../gsyVideoPlayer-compose/src/test/java/com/shuyu/gsyvideoplayer/compose/native_/SourceAdmissionTest.kt) 核对 URL、请求头和标记始终匹配。延迟配置、软释放、Java 重试和 lazy 重绑定均检查 |
| 同址切账号、拒绝后换域或空头误继承 | [RequestHeaderTest](../gsyVideoPlayer-compose/src/test/java/com/shuyu/gsyvideoplayer/compose/native_/RequestHeaderTest.kt) 使用本地 HTTP 服务器收包并核对代理缓存身份。覆盖显式、普通、Lazy、Builder 与列表入口 |
| 旧片自然结束吞掉新片、后台释放后仍起播、移交输出后重复准备 | [ControllerHandoffTest](../gsyVideoPlayer-compose/src/test/java/com/shuyu/gsyvideoplayer/compose/native_/ControllerHandoffTest.kt) 分别检查请求、会话和待播身份。[Compose 压缩应用](../tests/r8-consumer/src/composeSmoke/kotlin/com/shuyu/gsy/fulltest/ComposeSmokeActivity.kt) 检查移交后的画面与进度 |
| 选清晰度后实际媒体未变、播放列表自定义缓存目录失效 | [QualitySourceTest](../app/src/test/java/com/example/gsyvideoplayer/video/QualitySourceTest.java) 检查拒绝后的状态。[PlaylistSourceTest](../app/src/test/java/com/example/gsyvideoplayer/exo/PlaylistSourceTest.java) 检查真实建源参数 |
| 封面、按钮、重试或完成回调内释放，命中旧缓存，重复变速 | [PlaybackCommandTest](../gsyVideoPlayer-compose/src/test/java/com/shuyu/gsyvideoplayer/compose/native_/PlaybackCommandTest.java) 观察真正下发的准备与倍速命令，分别检查缓存开关、分片与完整资源 |
| 小音量被放大，列表静音污染下一页，切清晰度覆盖音量 | [PlaybackAudioTest](../gsyVideoPlayer-compose/src/test/java/com/shuyu/gsyvideoplayer/compose/native_/PlaybackAudioTest.java) 触发失焦与恢复并检查每次左右声道写入。还覆盖 Ali 和 Media3 未初始化时定位 |
| 退出途中页面销毁、重复关闭 | [FullscreenExitTest](../gsyVideoPlayer-compose/src/test/java/com/shuyu/gsyvideoplayer/compose/native_/FullscreenExitTest.java) 覆盖 0、200、410 毫秒和克隆体释放，检查导航标志、全屏标志、遮罩与回调次数 |
| 同长度内容变更、响应早断、未知总长、旧命中复活 | [LocalOriginTest](../gsyVideoPlayer-proxy_cache/src/test/java/com/danikula/videocache/LocalOriginTest.java) 使用真实回环请求。[CacheOwnershipTest](../gsyVideoPlayer-java/src/test/java/com/shuyu/gsyvideoplayer/cache/CacheOwnershipTest.java) 追踪完成、清理、符号链接与回调的磁盘访问 |
| 导出空盒或孤立分片，误删旧目录，GIF 末帧突破预算 | [CacheIntegrityTest](../gsyVideoPlayer-exo_player2/src/test/java/tv/danmaku/ijk/media/exo2/CacheIntegrityTest.java) 检查结构、缓存空洞和文件归属。[GifStagingStreamTest](../gsyVideoPlayer-java/src/test/java/com/shuyu/gsyvideoplayer/utils/GifStagingStreamTest.java) 检查帧回滚与尾标记 |
| 上一轮发现污染当前列表，电视仍播放时本地抢播 | [DLNA 测试](../gsyVideoPlayer-cast/src/test/java/com/shuyu/gsyvideoplayer/cast/dlna) 分别检查查询失败、拒绝、丢失回复与断连。实体接收端需另测 |

### 按问题复核

下表按触发条件列出最短的复查路径。用例名可以在源码和各库 build/test-results 中查找。“代码”表示本轮没有覆盖整条业务路径的专门自动化断言。基线的[源码行号](review-v15/FINDINGS.md)固定在旧提交，当前实现以工作树为准。

| 编号 | 当前证据与可重复动作 | 放量前还要观察什么 |
|---|---|---|
| S01、S02 | PlaybackContractReviewTest 覆盖列表新建邻项、lazy 设置保留请求头。PlaybackSessionTest 覆盖建核前修改外部配置 | 复用同一 View 切换账号和回收列表项，确认活动项不变速 |
| S03、S04 | 在重试倒计时内释放、在 prepared 内释放、错误通知中重新 prepare，确认迟到任务不起播 | 连续切网后立即关闭页面，确认进程内没有音频继续 |
| S05、S09 | 旧焦点通知不能释放新播放器。GSYPlayerLifecyclePauseTest 和 HostOwnershipTest 分开验证手动暂停和宿主恢复 | 电话打断、耳机断开、焦点申请失败及不允许后台播放时不抢播 |
| S06、S07 | pausedSeekSurvivesResume 检查暂停后 seek。adResumeReachesOnlyAd 检查广告恢复路由 | 广告失败后正片应只恢复一次，重入回调内退出不应恢复 |
| S08、S14 | 代码。核对 GSYBaseActivityDetail 首次准备即退出、ListGSYVideoPlayer 索引和目录传递 | 慢准备中退出，空列表、末集、循环和跨页被抢占，不跳错集也不留监听 |
| S10、S11 | [会话用例](../tests/rtsp-session/PlaybackSessionTest.java)有 Looper 交接、旧输出、暂停停表、定位与缓冲重叠、结束和错误乱序 | 自定义线程在释放前退出、主线程繁忙和真实后端频繁定位 |
| S12、S13 | 会话用例检查回退保持暂停与速度、软件失败不再回退、配置复制。独立消费者实际反射创建自定义类 | 定制播放器与缓存组合仍由接入方判断兼容性。更换内核不得沿用旧输出和旧任务 |
| E01、E04 | EngineContractTest 输入播放意图和状态变化。PlaybackContractReviewTest 分开输入远端操作原因和正常结束 | 对照原始异常、播放位置、渲染事件，不能用位置跳变估算可见帧 |
| E02、E03、E06 | EngineContractTest 在排队创建前释放，缺源时只报一次错并留下原因。真机覆盖三种后端的释放 | Ali 真实授权、启动静音、停止后重新准备和不同系统版本的倍速 |
| E05、E07 | 代码。Exo2PlayerManager 在设置源之前下发扩展。保留 IJK 原生选择逻辑 | 同一无后缀 HLS、DASH 地址分别开关缓存。额外验证硬件 profile、位深及软件回退 |
| N01、N02、N08、N09 | ProxyContractsTest 覆盖不同头、跨域重定向。主机用例拒收同地址旧回调。CacheOwnershipTest 检查清理边界 | 多目录、重复打开关闭、长下载并发时核对监听、文件描述符、工作线程归零 |
| N03、N04 | StreamDataSourceProviderTest 检查随机读取、回绕和关闭。LocalOriginTest 检查范围响应、版本变化与末块并发 | 慢输入流、超过窗口的回读、实际超大文件和低磁盘空间 |
| N05、N06 | CacheIntegrityTest 覆盖长度未知、跨度空洞与 MP4 结构。下载、播放目录分离经过代码检查 | 杀进程后断网重开。本地文件、下载索引和授权分别验证，防止伪离线命中 |
| N07、N10、N11 | 预热超时可取消。HttpUrlSource 设置连接和读取期限。代理重定向与 IJK 显式信任选项独立处理 | 错误 CA、域名不匹配、断流及重定向。没有将单次连接期限当成全链路总期限 |
| R01、R02、R03 | OutputOwnershipTest 检查旧 Surface 晚到、框架持有的 Surface、纹理保留和 GL 归属。ReadbackTest 覆盖像素转换 | 上下文丢失、旋转、滤镜切换和释放后重新进入需看真实设备画面 |
| R04、R05、R06 | AtomicFrameWriterTest、FrameCaptureTest、GifOwnershipTest 覆盖失败保留原文件、忙时拒绝、超时、外部帧只读和最后一帧 | 大图、存储写失败与取消交错，观察峰值内存和主线程耗时 |
| U01、U02、U03、U04 | HostOwnershipTest 和 Controller 用例覆盖解绑与销毁、缓冲中暂停、错误码、嵌套 Context 和活动窗口。真机验证 Java 全屏、小窗和 Compose 换位 | Compose 页面反复进退、实际系统返回手势及转场每一帧的连续性 |
| U05、U06、U07、U08 | SubtitleClockTest、SubtitleTimelineTest、PreviewTimelineTest 覆盖短字幕、重叠、上限和空档。HostOwnershipTest 检查小幅拖动。输出切换有设备流程 | 真实字幕漂移、读屏、折叠姿态与暂停封面的画面结果 |
| T01、T02 | latestCastConnectionWins、EngineContractTest、PollRoundTest 复现连接先后颠倒、停止发现和轮询一侧超时后迟到 | 局域网多设备、后台重连和接收端断电 |
| T03、T04 | JupnpDlnaSessionTest 覆盖位置查询失败、设置地址失败、指令拒绝与丢失响应。PlaybackAudioTest 记录切清晰度时的目标音量 | 真电视断开、拒绝和手动恢复。分辨率切换时检查首帧和黑屏 |
| B01、B02 | NetworkTransferRateTest 过滤其他播放器和缓存，HostOwnershipTest 检查只取一次速率。设备计时读取渲染回调 | 统一的线上事件分布与长时性能仍无数据。统计不带 URL 和请求头 |
| B03、B04 | 七库公开成员对照，独立应用分别从源码和打包 AAR 构建。检查反射、JNI 和 R8 映射 | 已验证真实编译依赖和两代 Compose 插件的独立应用。仍需下游老版本二进制直接替换、业务自定义混淆规则组合验证 |
| B05、B06 | [产物检查](../tests/verify-artifacts.py)核对三 ABI、九份 IJK 哈希及 64 位 ELF。RTMP 单独核验四种 ABI | 分发平台的最终拆包、16 KiB 实体机和原生音频专项 |
| B07、B08 | [统一脚本](../tests/verify-release.sh)覆盖测试、Lint、两套发布元数据、最低 API 23 与 26 的构建。工作流复用同一提交的检查 | GitHub 远端执行、正式签名、最低系统上的实际运行均未在本机证明 |

### 宿主迁移

- 现有全局工厂保持可用。可以在下一次准备前调用 `GSYVideoManager.instance().setPlaybackFactories(Exo2PlayerManager.class, ExoPlayerCacheManager.class)` 成对指定。传入 `null, null` 恢复全局配置。已准备的媒体不跟随全局修改。
- [PlaybackSnapshot](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/PlaybackSnapshot.java) 由 `getPlaybackSnapshot()` 读取。Compose 的 `controller.playbackSnapshot` 在未绑定或管理器不支持时为空。比较 `sessionId`、`attemptId`、`outputId` 和 `eventSeq`，再看 `phase`、`playRequested`、`suppressions`、`actualPlaying` 与 `waitingFor`。无采样时位置与时长为未知，实际播放为空。不要把请求播放或准备完成计为首帧。
- 每次配置地址前给出本次请求头，即使 URL 相同。普通 `setUp` 可用 View 的 `setMapHeadData` 预置，拒绝时仅同址重试沿用。显式重载、Lazy、Builder、列表均使用本次传入的头，传空表示无头。Compose 的 `setHeaders` 只交给下一次 `setUp`。
- IJK 初始化回调通过代理记录左右声道。用回调参数的 `setVolume` 或 `IPlayerManager.setVolume` 调整音量。调用 IJK 专用方法前先用 `IPlayerInitSuccessListener.unwrap(player)` 获取原对象。旧代码可在注册时传入 `IPlayerInitSuccessListener.withRawPlayer(oldListener)`。解包后直接改原生音量无法读回。
- 临时降音将已知目标音量乘以 0.2。启用 `setPauseWhenAudioDucked(true)` 或无法保证所有写入受控时改用暂停。静音列表用 `setMuteWhenInline(true)`，临时静音用 `setSessionMuted`，长期偏好用 `setNeedMute`。从全屏退回静音列表只恢复因音频焦点中断的播放。清晰度交接复制目标声道，旧内核不能回写新会话。候选管理器在接管或显式设置前跟随原管理器的初始化回调。管理器拒绝非正数及非有限倍速。
- 自定义线程应在主线程收到 `releaseMediaPlayer(success -> ...)` 成功回执后再退出。失败表示释放未确认，不能跨线程补调。队列不可用对应 `extra=-193`。自定义内核收到定位后需回调完成、报告错误或同步抛出 `IllegalStateException`。没有请求编号时同一时刻只派发一次定位，等待期间只保留最新目标。
- `getNetSpeed()` 统一按 B/s 展示。IJK 使用后端读数。系统播放器只提供应用 UID 的近似值，包含同 UID 其他下载。Media3 内建网络源按实例计算，缓存读取不计入，无传输回调的自定义源或 RTSP 会得到零。带宽估计另以 bit/s 表示。
- 代理、播放和下载分别使用 `gsy-proxy-v2`、`exo-v2`、`gsy-download-v2`。改变鉴权头可能重新拉取。切换账号时宿主要切换配置，不能只按 URL 推断离线可用。旧版静态头字段不再作为跨请求默认值。
- `Media3CacheExportUtils.export(context, url, cacheDir, headers, targetFile, false, callback)` 使用严格离线模式。原重载仍可以联网。完整 MP4 导出与分片下载是两套能力。分片下载可在工作线程使用 `CacheHelper.inspect` 检查字节可读性，DRM 授权状态要单独确认。
- IJK 输入流按需使用磁盘环形缓冲，默认每路最大 512 MiB，三参构造可改。向后读取超过窗口会失败。自定义流需能响应关闭。IJK 的 HTTPS 验证仍需宿主明确提供可信 CA 文件并合并 `IjkPlayerManager.verifiedHttpsOptions(caFile)`，未更改原生默认配置。
- 暂停封面按 1080p 预算处理。字幕与预览 VTT 单次读取各限 4 MiB。实时 GIF 最多采样 60 秒，单个暂存文件上限 64 MiB，含尾标记。发布时的原子副本与内存开销另计。下载任务不随页面销毁而中断，未增加跨进程保活服务。

### 可重复验收

在仓库根目录、JDK 21 和已装的 Android SDK 36 下运行。脚本不会主动安装模拟器、系统镜像、设备应用或发布到外网。首次构建需要公共 Maven 依赖和 Robolectric 的 JVM 测试资源。

```bash
bash tests/verify-release.sh -Pandroid.builder.sdkDownload=false
```

[校验脚本](../tests/verify-release.sh)运行主机用例、Debug/Release 单测、Release Lint、Demo 构建、两套发布元数据与实际 AAR 检查。独立应用分别使用源码和 `build/verification-maven` 的发布依赖执行压缩。真实编译依赖与三库片段分开检查。另用 Kotlin 2.2.10 与 Compose 编译插件打包独立界面。三个 R8 应用均核对 APK、AAB、混淆映射与原生库。

[独立旧版宿主](../tests/kotlin-legacy-host/build.gradle)使用 AGP 8.13.1、Kotlin 1.9.20 和 Compose Compiler 1.5.5。先执行上面的统一脚本。用已有的 Gradle 8.14 运行下面的命令，`GRADLE_814` 指向该版本的 gradle 可执行文件。该工程单独构建，不影响主仓工具链。

```bash
"$GRADLE_814" -p tests/kotlin-legacy-host -Pandroid.builder.sdkDownload=false assembleRelease
```

Java、Compose、旧工具链和实验包共用测试包名 `com.shuyu.gsy.fulltest` 和仓库内的本地 MP4。Java 包在 `tests/r8-consumer/build/outputs/apk/release/`，Compose 包在 `tests/r8-consumer/build/compose-smoke/outputs/apk/release/`。在允许测试的设备上用临时测试签名安装相应版本后运行。脚本只启动测试包并读取专用标签。

```bash
python3 tests/r8-consumer/run-installed.py --runs 6
# 安装 Compose 版后再测跨宿主移交
python3 tests/r8-consumer/run-installed.py --compose --runs 2
# 换装旧工具链的 APK 后运行
python3 tests/r8-consumer/run-installed.py --legacy --runs 2
```

### 2026-12-26 至 27 日的本地记录

工作树从 `9d37a8f8` 演进。以下为修复后的本地验收。使用 JDK 21、Android SDK 36、临时的本机 Maven 目录和 Robolectric API 33 JVM 测试资源。强制单测重跑，保持原有断言。构建期间未安装系统镜像或模拟器，未签正式包，未向外发布。

| 验证 | 实际记录 |
|---|---|
| 主机会话 | 48 个历史用例和 40 个当前用例通过。含释放回执、队列已接收后退出、旧回调、连续定位、重播、预热取消、回退和输出归属 |
| Debug 与 Release | 每种构建 260 项。Java 28、Media3 20、代理 18、投屏 18、Compose 与跨模块 141、示例 35。共 520 次，失败和跳过均为 0 |
| Compose 起播与切源 | [回归用例](../gsyVideoPlayer-compose/src/test/java/com/shuyu/gsyvideoplayer/compose/native_/GSYPlayerLifecyclePauseTest.kt)覆盖 Builder 显式值、起播定位、清零、排队与延迟起播。PLP110 上使用 R8 构建跑了两轮，覆盖无后缀 HLS 预加载、DASH、MP4 切源及滑动窗口 HLS 直播。系统页大小为 4 KiB，16 KiB 仅核对文件对齐 |
| 复核问题 | 额外原样重跑上轮 14 个失败用例和 6 个对照，20 项通过。当前契约测试还加入永久失焦，共 21 项。仓库回归覆盖[拒绝切源与 HTTP 收包](../gsyVideoPlayer-compose/src/test/java/com/shuyu/gsyvideoplayer/compose/native_/RequestHeaderTest.kt)、[延迟请求和宿主移交](../gsyVideoPlayer-compose/src/test/java/com/shuyu/gsyvideoplayer/compose/native_/ControllerHandoffTest.kt)、[初始化、音量与焦点](../gsyVideoPlayer-compose/src/test/java/com/shuyu/gsyvideoplayer/compose/native_/PlaybackAudioTest.java)、[清晰度](../app/src/test/java/com/example/gsyvideoplayer/video/QualitySourceTest.java)和[播放列表缓存](../app/src/test/java/com/example/gsyvideoplayer/exo/PlaylistSourceTest.java) |
| 终态与并发 | 连续定位 2000、8300 时，旧完成事件或 ±38 不得结束第二次等待。代理回环验证跳读复用、截断恢复、未知长度和末块并发。请求头使用合成标记核对实际 HTTP 收包和缓存身份 |
| 公开接口 | 使用同一工具链对照 v15 七库。236 个公开非合成类、2,797 个公开或受保护成员，未发现描述符丢失、访问收窄或可重写方法变为 final。泛型、合成方法及宿主对回调的强转需要独立核查 |
| 宿主兼容 | 聚合包、聚合包加 Compose、单独 Compose 三种编译图各用四个 Kotlin 版本。Gradle 模块元数据与仅 POM 的解析方式各通过 12 组，另有 12 次标准库组合检查。旧版独立应用用 Gradle 8.14、AGP 8.13.1、Kotlin 1.9.20、Compose Compiler 1.5.5 和 R8 Full 8.13.17 生成压缩 APK。设备覆盖见[真机样本](#真机样本) |
| R8 和分发 | Gradle 9.6.0、AGP 9.5.3、Kotlin 2.2.10、R8 Full 9.5.29。示例最低 API 26，Java 和 Compose 消费者最低 API 23。15 个 AAR 与本地 Maven 对应产物逐字节相同，双渠道 POM 和模块元数据通过检查。四组 APK 和 AAB 验证 JNI、ABI、反射入口、压缩规则和对应映射。APK 另过 `zipalign -c -P 16 4`。64 位 ELF 的 LOAD 对齐至少 16 KiB，九份 IJK 库哈希匹配。RTMP 独立检查四种 ABI。Demo 中 Ali 的播放库仅随两种 ARM ABI 提供 |
| Release Lint | 七个代码库、示例和两种消费者共 10 份报告，0 个错误。新增 API 24 实验包是第 11 份，0 错误、0 警告。警告见下方 |

### 16.0.0 原生库复核

以清单中的九份文件为准，独立 ABI 模块与整包按字节核对。追踪源码目录、AAR、本地 Maven、APK 和 AAB 的 138 份 IJK 副本，均符合对应摘要。六个 APK 通过 `zipalign -c -P 16 4`，四个 AAB 的 bundletool 配置为 `PAGE_ALIGNMENT_16K`。64 位 IJK 与随包的其他 64 位库均通过 ELF LOAD 对齐检查。ARMv7 仍按 4 KiB 构建。本地用 bundletool 1.18.3 默认模式对四个 AAB 拆分。12 个 SDK 变体共 36 个含原生库的分包，201 份 SO 的未压缩数据起点均按 16 KiB 对齐，108 份 IJK 文件与清单一致，129 份 64 位 ELF 均满足要求。未验证应用商店实际下发结果。

同一台 PLP110 上，直接调用 arm64 库的 AVIO，固定长度、分块、强标识与无标识、从头与中点重播、未知资源总长共 10 项通过。用大于读取缓冲区的数据验证二次请求的真实偏移及内容摘要。主机另通过 34 项分块、压缩重播、建连重试和资源变化测试。

两个实验包的 506 个文件仅九份 IJK 库不同。旧库复现了循环模式直连断流后重播、同长度文件换 ETag 后仍继续读取、空续传等到管理层超时。新库三项都由内核回调终止，稳定文件在原偏移恢复且有新画面。开启证书验证后，新库完整读取 HTTPS 样片并识别提前截断。错误域名和错误 CA 均在发出 HTTP 请求前被拒绝。

### 真机弱网和 RTSP

在 PLP110 上通过 USB 反向端口连接本机测试源，按[设备手册](../tests/r8-consumer/DEVICE.md)限速约 5 秒、停止供数 4.946–4.986 秒再恢复。对照服务端日志，三内核各跑一次普通 MP4 和一次主动断流，另有 IJK、Media3 的 HLS 以及 Media3 的 DASH，共 9 次恢复。主动断流的 IJK 用 `ijkhttphook:`，三者均从断点准确续传一次。IJK 在续传响应完整结束后另有 3 次其他偏移的 Range 读取。各次被其他页面遮挡超过 2 秒后恢复，暂停位置偏差 0–10 毫秒，恢复后检测到 113–119 次新纹理更新，进度超过 15 秒。

系统播放器两次 MP4 首画面分别用了 10143 和 10156 毫秒。其余 7 次 HTTP 首画面在 90–177 毫秒内。恢复成功不代表停供期间没有卡顿，最大纹理间隔达到 5564 毫秒。IJK 和 Media3 另外各做一次 RTSP 直连、一次初始 302 跳转，四次均有 200–205 次画面更新，进度超过 8 秒。未测移动网络切换、线上 CDN 或长期直播。

### 点播、直播与 SDK 补测

在 PLP110 上用独立的 R8 测试宿主、临时应用内信任的本机证书和本机回环源验证。每场核对实际内核、单次准备、画面、位置和退出。HTTP 与 HTTPS 下三内核均播放 MP4 和 HLS 点播，HLS 直播检查连续画面及滚动播放列表。IJK 与 Media3 另测 RTMP，Media3 另测 DASH。三内核的跳转、暂停恢复、1.5 倍速和播完回调通过。接口兼容检查与行为覆盖分别计数。

- Media3 修复前 `assets://` 的根文件、子目录文件均报 2005，带点的 HLS、DASH 类型覆盖均报 3003。修复后四例均能定位至 6 秒并显示新画面。无索引 FLV 可连续播放，Media3 拒绝不支持的定位并回调 −38，之后画面继续前进。带关键帧索引的 FLV 两种内核均能定位。
- IJK 接收普通文件描述符时会走 `pipe:`，导致 `content://` 跳转后提前结束。修复后普通文件和非零偏移的 APK 文件片段均可前跳至 11 秒并退回 2 秒，两步都有新画面。不可定位管道另测顺序播放。
- Media3 预缓存 64 KiB 后检查部分命中，离线导出必须拒绝并保留原目标。补齐后检查异步预热、请求头隔离、逐字节导出和清除。列表切单源、延迟换源、选集、末集和 Compose 准备选项由自动化用例覆盖。
- 单机受控样片无法证明所有容器、编码器、服务器、厂商系统或 SDK 参数组合均适用。表中云测和旧宿主哈希按各自运行时的构建记录，协议补测使用独立测试包。

### 性能对照

以下为更换原生库后、补测 SDK 选源和定位前的历史数据。性能包与本地 Maven 实验包的 506 个文件中，只有 Git 版本信息不同。

设备 PLP110，API 37，arm64，4 KiB 页面，USB 供电，系统显示模式 2，电池温度 27.1–28.0 °C。使用仓库 test.mp4，H.264/AAC，960×544，30 fps，20.833 秒，文件播放且静音。A 组取 `v15.0.0` 标签的 294 个库主源码与资源文件，B 组取工作区对应的 314 个文件。共用新构建工具链、R8 Full 9.5.29、消费者规则、依赖和测量代码。运行时依赖报告和四个宿主 class 逐字节一致。对照测量的是两版库在相同工具链下的差异。

两轮同版本噪声检查后，按 ABBA、BAAB 交错。每批首个进程样本单列，再预热 5 次，保留 25 条。共 840 条，含 600 条正式热样本，失败 0。每行每版本 100 条热样本。首画面取首次非黑纹理更新，定位取 seek 到 6000 ms 后位置达到 5600 ms 的非黑更新，单位毫秒。P95 取排序后第 95 条，最后一列用各版本四个批次有放回重采样给出差值的近似 95% 区间。

| 内核与指标 | 15.0.0 中位数 / P95 | 16.0.0 中位数 / P95 | P95 变化 | 变化区间 |
|---|---:|---:|---:|---:|
| IJK 首画面 | 77 / 110 | 94 / 107 | −3 | −7 至 +23 |
| IJK 定位 | 55 / 69 | 65 / 82 | +13 | +2 至 +17 |
| Media3 首画面 | 192 / 207 | 193 / 208 | +1 | −7 至 +9 |
| Media3 定位 | 40 / 63 | 31 / 48 | −15 | −29 至 −1 |
| 系统 首画面 | 147.5 / 173 | 120 / 143 | −30 | −37 至 −24 |
| 系统 定位 | 45 / 64 | 47 / 64 | 0 | 0 至 +3 |

6 项中有 6 项符合[预设退化线](review-v15/VALIDATION.md)。IJK 首画面中位数增加 17 ms，P95 减少 3 ms。定位中位数增加 10 ms，P95 增加 13 ms。两批 A/A 的定位 P95 为 66 和 66 ms。旧版 Media3 没有渲染开始回调，对应耗时留空。纹理采样无法精确测定屏幕实际显示时刻或帧 PTS。每版每内核冷进程只有 4 条，未计算冷启动 P95。单机区间不代表机型间差异。

用与 15.0.0 和新版对应的 SoundTouch 源码加相同的 IJK 适配器，固定在 PLP110 的同一核心交错处理 30 秒合成双声道 PCM。0.5× 的线程 CPU 时间中位数从 217.8 ms 增至 459.5 ms，1.5× 从 131.7 ms 增至 235.0 ms，3× 从 111.6 ms 增至 182.0 ms。保留宽整数运算以避免之前的溢出。各版本输出帧数符合预期，各自重复运行的样本摘要稳定，两版本间摘要不同。该项反映倍速算法成本，整机功耗和实际听感仍需单独测量。

### 持续播放和资源释放

此表为换库前记录。同一设备继续按 A、B、B、A 顺序，每批三个内核分别冷启动、播放 100 秒。用 30 秒之后的三次 PSS 中位数，再取同版本两批的中位数。第 90 秒附近读取 gfxinfo，按两批合计的 UI 帧数计算比例。释放后 1 秒与 30 秒检查播放器归属，再读取进程内存。第三列是相对百分数，第五列是百分点。

| 内核 | 稳态 PSS 从 15 到 16（KiB） | 变化 | UI 卡顿帧数 / 总帧数从 15 到 16 | 占比变化 | 最大纹理间隔从 15 到 16（ms） |
|---|---|---:|---|---:|---|
| IJK | 110526.5 → 109967.5 | −0.51% | 10/5090 → 17/5162 | +0.133 | 1689 → 1707 |
| Media3 | 102316.5 → 100262.5 | −2.01% | 4/5579 → 5/5581 | +0.018 | 117 → 116 |
| 系统 | 74089 → 74077.5 | −0.02% | 11/5519 → 9/5499 | −0.036 | 201 → 192 |

换库前的 12 场均完成 100 秒和 4 次循环。16.0.0 六场均通过释放检查，15.0.0 六场均在 30 秒时报告 `not-released`。首次复现的额外一场旧版 IJK 也失败，保留原记录，未混入上表。15.0.0 处理释放时调用内核的 release，但仍保留 playerManager，getPlayer() 仍能返回该引用。16.0.0 在交还播放资源时清空归属。这个断言不能证明旧版原生解码器仍在运行。表内只取释放前已完整采集的播放数据。样本量不足以推断长期泄漏或视频丢帧率，gfxinfo 反映的是 UI 帧。

### 长时间播放与内核切换

IJK 冷启动播放本地样片 600 秒，保留音频解码并静音。15.0.0 记录到 26 次明显画面停顿，中位数 1639.5 毫秒，最长 1673 毫秒，未满足循环次数要求。换库前的 16.0.0 也未通过。换库后完整播放 600129 毫秒，回绕 28 次，最大纹理间隔 350 毫秒、最大进度间隔 462 毫秒，退出后 1 秒和 30 秒检查通过。这一轮不包含之前系统配置变化导致的测试页面重建。首次采集器发现记录被替换后中止，页面重建后重新开始的播放另有完整 600 秒记录，两个片段未拼接。

### 云端实体机与 16 KiB 运行验证

**以下为替换 IJK 之前的设备记录。** 本轮新库的 16 KiB 证据限于对齐与打包检查。

同一对临时签名 R8 Full 测试 APK 在 Google Firebase Test Lab 完成 8 组实体机、3 组 ARM64 虚拟设备测试。每组核对一条通过的 JUnit 记录和同一进程的三内核数据。实体机共 48 次定位、54 次全屏往返，虚拟设备共 18 次定位、21 次往返。测试交替播放横竖视频，分别在进入全屏和返回后检查进度、非黑像素、至少两次不同时间戳的画面更新。表内“画面间隔”是采样距最近画面更新的最大时差，要求 ≤500 ms。共 150 个采样点。末次释放后第 1 秒和第 30 秒复核资源归属。自动失败重跑次数设为 0。

| 设备或配置 | API | 进程位数 | 初始方向 | 页大小 | 定位 / 全屏往返 | 画面间隔 | 结果 |
|---|---:|---:|---|---|---:|---:|---|
| F-01L | 27 | 64 | 竖屏 | 4 KiB | 6 / 6 | 52 ms | 通过 |
| Galaxy A13 | 34 | 32 | 竖屏 | 4 KiB | 6 / 6 | 61 ms | 通过 |
| Lenovo Tab P12 | 35 | 64 | 横屏 | 4 KiB | 6 / 7 | 68 ms | 通过 |
| Galaxy A56 5G | 35 | 64 | 竖屏 | 4 KiB | 6 / 7 | 44 ms | 通过 |
| Xiaomi 14 | 35 | 64 | 竖屏 | 4 KiB | 6 / 7 | 56 ms | 通过 |
| Galaxy A56 5G（SM-A566b） | 36 | 64 | 竖屏 | 4 KiB | 6 / 7 | 54 ms | 通过 |
| Pixel 9 Pro Fold | 36 | 64 | 横屏 | 4 KiB | 6 / 7 | 57 ms | 通过 |
| Pixel 11 | 37 | 64 | 竖屏 | 4 KiB | 6 / 7 | 47 ms | 通过 |
| ARM64 云端虚拟机 | 36 | 64 | 竖屏 | 16 KiB | 6 / 7 | 53 ms | 通过 |
| ARM64 云端虚拟机 | 37 | 64 | 竖屏 | 16 KiB | 6 / 7 | 118 ms | 通过 |
| ARM64 云端虚拟机，兼容配置 | 36 | 64 | 竖屏 | 16 KiB | 6 / 7 | 85 ms | 通过 |

页大小取自实际进程的 `Os.sysconf(OsConstants._SC_PAGESIZE)`。普通和兼容配置分别运行，均为 16384 字节。目录中 205 个实体机条目没有明确标为 16 KiB 的机型，实测的 8 组实体机均为 4096 字节。设备型号、系统版本、ELF 和 APK 对齐均不能证明实际页大小。每组最终构建仅运行一次，无法据此推断线上故障率或转场期间每一帧的状态。[设备与验证命令](../tests/r8-consumer/DEVICE.md) · [Android 页大小验证](https://developer.android.com/guide/practices/page-sizes)

#### 从失败到复测

- Pixel 11 首次启动在测试进程缺少 `androidx.tracing.Trace`，JUnit 执行数为零。修正测试依赖去重并检查 DEX 入口。Xiaomi 14 拒绝后台启动测试页，测试进程改用 [UiAutomation](https://developer.android.com/reference/android/app/UiAutomation#executeShellCommand(java.lang.String)) 启动固定入口。两类测试框架故障单独记账。
- Galaxy A13 的 32 位系统播放器在换 Surface 后进度回退。跨窗口移交沿用原 TextureView 队列，保留原进度与画面断言。
- Galaxy A56 5G 的 API 35 版本在返回时出现进度前进、画面时间戳不变。调整进入全屏的时间、保留父容器或取消导航栏变化都未消除故障。固定窗口中也能重现，预先绑定视频输出的对照组未重现。修复首次起播顺序并补查画面新鲜度。两版 A56 与 A13 在当轮同一个测试包上均通过。后续若复现，需同时保存定位、Surface 切换时间及缓冲时间戳。

### 真机样本

以下为换库后首次运行的宿主记录，早于本页的 SDK 补测。

PLP110、Android API 37、arm64-v8a、4096 字节页面。两款消费者都从本轮本地 Maven 仓库取库，使用临时签名和静音本地 H.264/AAC 视频。每轮依次执行 IJK、Media3 和系统播放器。设备实物合盖时，Java 6 轮、Compose 2 轮。分别临时覆盖系统为 OPENED（2248×2480）各 1 轮。每次均确认恢复 CLOSED（1140×2616）且无残留覆盖。共 30 个后端流程通过，覆盖状态不等同于手动开合或传感器过渡。

- Java 的 21 个后端流程检查两种缓存预览的主线程磁盘访问、工厂与自定义子类、初始化参数解包、准备、首次渲染事件、进度、暂停、定位 1600 与 3000 毫秒、恢复、全屏、短暂失焦回调、返回静音列表和小窗。退出动画开始后 0、220、440 毫秒释放，检查遮罩、全屏标志与退出回调。焦点事件由测试主动调用，未测量扬声器输出或真实来电。
- Compose 的 9 个后端流程共 27 次换位，分别在播放中、暂停后恢复、手动暂停时更换输出。每条媒体只准备一次，检查会话和尝试编号不变、输出编号递增、旧宿主失去回调权、手动暂停保持、恢复后位置前进至少 400 毫秒，且新 TextureView 有非黑像素。只在采样时检查画面，无法据此保证转场每帧连续。

旧版 Kotlin 1.9.20 宿主完成两轮，三种内核共 6 次定位均产生了可区分于自然播放的跳转。实验包在同一设备额外完成 6 次定位与 7 次全屏往返，JUnit 通过。首次 Compose 尝试前，系统在 21:46:06 进入休眠，21:46:10 启动测试，12 秒后等待画面超时。保留这次失败。唤醒后用原安装包重跑，未改超时或画面断言，上述通过数只计完整运行。

| 本地 Maven 消费者 | 未签名 APK 的 SHA-256 | 除签名文件外与已安装包一致的条目 |
|---|---|---:|
| 旧版 Kotlin | `569554d50f6318226b8ccfae9ae40acad14570211dcbfe47fdfafd9076c7fbb0` | 1181 |
| Java | `6988f0d660ada41436fef0bd00ccd92efe9b9c4d864d4be00f9638222fb5607e` | 504 |
| Compose | `201192ec470c676f53abd61cbf4931d08e5dbcc84747437981aa8a65bd70dacc` | 511 |
| 实验包 | `1e7946cb3baa944e70e7b78be6fc96fcbd3c9337ce71f6a5cacfcba04ce001b2` | 506 |

四个临时签名 APK 的 SHA-256 均与对应的设备安装文件一致。下表只统计合盖状态 Java 测试的后 5 轮，单位为毫秒。从创建播放控件前计至准备回调或首次收到渲染开始事件。

| 后端 | 准备中位数 | 5 次首帧事件 | 首帧事件中位数 |
|---|---:|---|---:|
| IJK | 36 | 57、74、65、64、100 | 65 |
| Media3 | 184 | 206、178、223、219、224 | 219 |
| 系统 | 34 | 170、131、111、112、127 | 127 |

以上数据来自固定顺序的 Java 冒烟测试。版本对照请看[性能对照](#性能对照)。渲染事件不能证明实际出屏时间、音质和长期稳定性。

## 二、深度交互

### Lint 警告

按原来的 10 份 Release XML 分别计数，两个测试宿主共用清单仍各算一次。原 888 项中 743 项已消除，145 项保留，新增 0 项。没有添加 Lint 基线或关闭检查。音量弹窗中移除一个容器后，下一层提示的父布局名称变化，仍按原问题保留。

| 模块 | 原始 | 已消除 | 保留 | 剩余判断 |
|---|---:|---:|---:|---|
| 示例应用 | 802 | 675 | 127 | 固定方向 76、背景绘制 27、未引用资源 18、图标 3、画中画自动进入建议 1、明文配置 1、Gradle 更新提示 1 |
| Java 播放器 | 76 | 59 | 17 | 对外 styleable 名称 2、首帧前黑底 5、弹窗定位层 3、密度资源 2、触摸监听 5 |
| 代理 | 1 | 1 | 0 | 不再硬编码用户的外部缓存路径 |
| Compose | 1 | 0 | 1 | 保持既定标准库兼容版本 |
| Java 与 Compose 测试宿主 | 8 | 8 | 0 | 解除竖屏锁定，配置图标和备份策略 |
| 其余四个库 | 0 | 0 | 0 | 无报告项 |

**仍有取舍**　示例允许用户自填 HTTP 地址和访问动态局域网设备。传输有窃听和篡改风险，这项配置只在示例 APK 内，业务宿主应独立配置网络策略。部分大屏系统可能忽略方向限制。示例画中画仅由用户按钮触发，避免用户退出时自动进入。保留已公开的资源名称，避免破坏使用这些资源的宿主。低密度图标、真实读屏和实体设备旋转仍要目检。


### 发布决策与回退

1. 体验包与正式发版统一使用 `16.0.0`（不再复写已有 `15.0.0`）。APK 签名支持环境变量 `GSY_SIGNING_FILE`（或 CI 中 `GSY_SIGNING_KEY_BASE64`），升级前核实签名证书连续性。原仓库或历史中出现过的凭据不能因为删除引用就视为已经失效。相关所有者需要核对使用范围、撤销过期令牌并安排签名材料处置。此次没有更换、删除或读取签名文件。
2. 首批使用独立包名或支持版本回退的宿主内部渠道。记录版本号、ABI、内核、协议、首帧、卡顿、错误与会话编号。禁止收集地址、请求头或设备凭据。遇到串源、误删、重复起播、原生崩溃或无法退出全屏，立即停止扩大范围。
3. 性能按[验收口径](review-v15/VALIDATION.md)在相同设备、文件、网络和温度下用固定版本做对照。单报中位数不能证明 P95、掉帧、长期内存和耗电达标。需补真电视、16 KiB 实机、物理开合和双屏切换、Ali 授权、后台与音频焦点和真实蜂窝弱网。外部原生音频问题保留原始 issue，未宣称关闭。
4. 回退时切回宿主已验证的库版本组合，恢复匹配的宿主混淆规则与签名配置。新旧缓存目录分开，避免互相写入或递归删除。下载索引和已下载文件先保留，迁移要另行验证。不要通过关闭 R8、降低资源优化或全局忽略缺失类来回退。

[历史评审及专业播放器对照](review-v15/README.md) · [问题与原始源码](review-v15/FINDINGS.md) · [用例与设备矩阵](review-v15/VALIDATION.md)
