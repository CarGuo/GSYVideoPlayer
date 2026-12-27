# 版本记录

[English](UPDATE_VERSION_EN.md) · [文档目录](GSYVIDEO_PLAYER_PROJECT_INFO.md)

<a id="v17"></a>

## 17.0.0 源码版 · 破坏性更新

> **已有整包用户沿用原依赖。** 等原渠道发布 17.0.0 后只改版本号，仓库、组名和模块名保持不变。原有 View、Builder 与 Compose 页面直接使用新核心，无需手动创建会话。请核对下方例外和 [15 / 16 迁移指南](MIGRATION_17.md)。

### 升级前必读

- `gsyvideoplayer-cast` 改为依赖 `gsyvideoplayer-core`。以前通过投屏模块间接引入标准控件的应用，请显式添加 `gsyvideoplayer-java` 或整包。
- 移除独立的 IJK `gsyvideoplayer-armv5` 和 `gsyvideoplayer-x86`。整包在运行时引入 `gsyvideoplayer-ex_so`，支持 `arm64-v8a`、`armeabi-v7a` 和 `x86_64`。
- `AnimatedGifEncoder.setTransparent(-1)` 现在将白色设为透明。要关闭透明色，请调用 `clearTransparent()`。

### 架构与播放变化

以 [PlaybackController](USE.md) 管理播放、队列、焦点和画面，不再要求页面通过某个特定内核才能实现通用功能。

- [四种内核](ENGINES_17.md) 分别创建播放实例。高层控件通过会话入口接入，既有调用方的适配边界见 [API 迁移](MIGRATION_17.md)。
- [竖滑列表](SHORT_VIDEO.md) 对 Media3 使用内核预加载，对系统、IJK 和 Ali 使用独立候选。新增 [离线存储接口](CACHE.md)。
- 继续使用 `ProxyCacheManager` 的页面仍用 `gsy-proxy-v2`。系统、IJK 和阿里云独立内核的默认代理使用 `gsy-proxy-v3`。切换路径后用 `inspect` 核对离线内容，缺失时按需重新下载。
- [视频效果](EFFECTS.md) 使用可替换输出和媒体时钟。投屏通过 [CastRoute](CAST_TEST_PLAYBOOK.md) 接入会话。
- AliPlayer 从 7.5.0-full 升级到 7.20.0-full，授权按宿主应用配置。
- IJK 在三个 ABI 上更新了 `libijkplayer.so`。修复切换 SoundTouch 模式时，首批音频数据不足以启动 AudioTrack 导致播放停滞的问题。通用管理器保留初始音频模式，除非宿主明确请求切换。FFmpeg n6.1.7、OpenSSL 3.5.10 和 SDL 沿用 16.0.0 版本。升级时请核对[原生库清单](IJK_FFMPEG6_NATIVE.md#files)，避免宿主打入旧库。
- [设备测试](DEVELOPMENT.md) 与 [回归矩阵](REGRESSION_17.md) 列出验证方法。是否可发布需结合候选产物和设备结果确认。

## 已发布版本

<a id="v16"></a>
<a id="v1600-2026-12-26"></a>

### v16.0.0 (2026-12-27)

#### 从 v15 升级

1. 把所有 GSY 模块统一到 `16.0.0`。Maven Central 整包使用 `implementation("io.github.carguo:gsyvideoplayer:16.0.0")`。使用 Compose 时再加 `implementation("io.github.carguo:gsyvideoplayer-compose:16.0.0")`。核心最低 API 23，可选 DLNA 模块最低 API 26。
2. 整包已含 `ex_so`。分模块接入 IJK 时，在 `ex_so` 和[独立 ABI 包](https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/doc/DEPENDENCIES.md)中选一种，同时检查应用的 `jniLibs`，避免旧库覆盖新版。64 位原生库已核对 16 KiB ELF 对齐，还需检查宿主最终 APK 及其他 SDK 的原生库。
3. 按下表核对请求头、IJK 初始化回调、Compose 起播定位和自定义播放器。用开启 R8 的正式构建回归切源、前后台、全屏和带鉴权的播放。

#### 核心重构与修复

- 三个 ABI 的 IJK、SDL、FFmpeg 需成套更新。[新原生库](https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/doc/IJK_FFMPEG6_NATIVE.md)沿用 FFmpeg n6.1.7 和 OpenSSL 3.5.10，缩短音轨结束时不必要的循环等待，修复 SoundTouch 整数采样溢出。
- Android 8.0 及以上的可见硬件加速窗口使用系统内核和默认 TextureView 时，在首次起播前绑定视频输出。避免先启动音频再补视频触发重新定位及连续丢帧。布局、切源及全屏移交仍只认当前输出。音频专用控件不等待视频画面。
- 系统内核提前绑定的画面在非空布局后才通知宿主。在开始播放回调中立即进入全屏时，起播定位与网络监听跟随当前会话。释放或换源会取消旧回调。
- 系统播放器跨窗口移动 TextureView 时沿用原画面队列。普通 SurfaceView 重建时仍重新绑定。全屏移交后，永久失焦交给同一播放请求的当前宿主处理。
- 详情与列表的广告在回前台时检查正片归属、手动暂停和全屏意图。旧列表行的异步请求不能抢占新内容。
- 旧宿主直接复用代理对象时重新核对地址、请求头和目录。Media3 预热用同一份请求头快照构造缓存键和网络请求。


1. **PlaybackSession 与只读快照（S01–S14）**
   - 每次 `prepare` 拥有独立的 `PlaybackSession`，冻结后端工厂、请求头、选项、倍速及硬解策略。
   - 新增 `GSYVideoBaseManager.getPlaybackSnapshot()` 与 Compose `controller.playbackSnapshot`，暴露 `sessionId`、`attemptId`、`outputId`、`playRound`、`seekId`、`eventSeq`、`phase`、`playRequested`、`suppressions`、`actualPlaying`、`waitingFor`、`totalWaitingMs` 与 `hardwareDecoderObserved`（不含 URL 或请求头）。
   - 新增配对工厂入口 `GSYVideoManager.instance().setPlaybackFactories(playerClass, cacheClass)`（传 `null, null` 恢复全局默认）；已准备的会话不再受全局工厂或邻近列表项绑定影响。
   - 每次定位有独立 `seekId`。无请求编号的内核按顺序执行并合并中间目标。重播更新 `playRound`，旧完成事件不能结束新一轮。使用自定义线程时，在 `releaseMediaPlayer(callback)` 成功回执后再退出线程。队列不可用时报告 `-193`，不会跨线程调用旧内核。
   - Builder 使用候选标记检查能否切源。Compose 只为已接纳的地址启动播放，窗口过渡期间仅保留最后一次请求。点击回调中的释放或换源会取消原动作，播放期间每次变速只下发一条命令。
2. **多内核与投屏契约（E01–E07、T01–T04）**
   - Media3 (`IjkExo2MediaPlayer`) 分离 `onPlaybackStateChanged` 与 `onPlayWhenReadyChanged(playWhenReady, reason)`，不再将失焦或远端操作误报为缓冲或播放结束。
   - `Exo2PlayerManager` 与 `AliPlayerManager` 转发 `setSpeedPlaying` 到 `setSpeed`；`Exo2PlayerManager` 改为按需懒加载 `PlaceholderSurface`；`AliMediaPlayer.seekTo` 越界时钳位或通知完成，避免 `seeking` 永久挂起。
   - `getNetSpeed()` 全内核统一为 **B/s**（Media3 按实例统计真实网络传输，缓存命中与 RTSP 为 0；System 按 UID 采样近似值）。
   - 发现回调绑定本轮监听器。投屏写操作串行执行，位置查询失败不覆盖播放状态。操作被拒时保留控制权，示例须确认电视已停止且页面在前台才恢复本地播放。手动 IP 仅匹配实时发现的唯一设备。
3. **缓存、请求头隔离与离线导出（N01–N11）**
   - 代理、播放与下载切换至隔离目录 **`gsy-proxy-v2`**、**`exo-v2`**、**`gsy-download-v2`**，请求头按请求冻结并做 SHA-256 作用域隔离；过滤 `null` key/value 防止 NPE。
   - 代理订阅复用健康写入器，失败后在途请求排空，下一次请求可重建。续片和直跳都检查强 ETag 与已知总长。分块 206 核对实际片长，未知总长需后续响应确认结尾。
   - 主线程 `cachePreview` 查询内存，冷目录先返回未命中。可使用 `probeCacheAsync` 预热。清理、淘汰和旧回调共享失效规则。关闭缓存或播放分片清单时不因旧命中跳过移动网络提示。
   - Media3 区分播放缓存和保留下载。`CacheHelper.inspect` 在后台检查可读性。导出选取单个完整副本。缺块时严格离线导出失败，允许联网时从头回源，流量可能增加。独立 MP4 发布前检查视频轨、样本表或分片和媒体数据，不接受纯填充盒。
   - IJK 按 `content://` 描述符的实际定位能力选择读取方式。普通文件和文件片段可前后定位，即使管道声明了长度，也按流读取并限制回读范围。Media3 支持 `assets://目录/文件` 与三斜杠路径。无后缀 HLS 或 DASH 可用 `setOverrideExtension`，例如 `m3u8`、`.m3u8`、`mpd` 或 `.mpd`。
   - `ListGSYVideoPlayer` 接受单源或延迟单源后解除旧队列。设置失败时保留原队列。Compose 的 `seekRelative` 对超大正偏移做加法前限幅，避免前进变成跳到开头。
   - `RawDataSourceProvider` 支持两斜杠与三斜杠 `assets://`；`StreamDataSourceProvider` 使用无名临时磁盘环形缓冲（默认 512 MiB）。
4. **渲染、截图、GIF、字幕与 Compose（R01–R06、U01–U08）**
   - `createGif` 不删除调用方源图，修正采样放大。实时录制最多采样 60 秒，单个暂存文件上限 64 MiB。末帧过大时保留之前的完整帧，输出仍需单独空间。
   - `FileUtils.SHOT_WRITER` 与 `GSYSurfaceView.COPIER` 改为 `corePoolSize=1` + `allowCoreThreadTimeOut(true)`，消除并发截图误拒。
   - `GSYSubtitleController` 使用区间索引与媒体时钟边界调度（最小间隔 16ms）；`GSYSubtitleLoader` 支持 `assets://`、`file:///android_asset/` 及安全重定向剥离跨域头，限制 4 MiB / 100k 条。
   - Compose 解绑暂停内联播放，永久销毁时释放保留的 Host。全屏窗口和原页面共享入场状态，正常退出和动画中释放只恢复一次系统栏并移除遮罩。
5. **R8 Full Mode、工具链与依赖隔离（B01–B08）**
   - 基础库内置 IJK 的 JNI 规则，覆盖 `IjkMediaException` 和 `FFmpegApi`。Java 库保留窗口切换所需的播放器构造方法及工厂调用的公开无参构造方法。宿主通过类名反射加载的类型仍需自行保留。先验证压缩包，再清理旧版大范围 `-keep` 和 `-dontwarn`。
   - 本仓库使用 Gradle `9.6.0`、AGP `9.5.3`、Kotlin `2.2.10`、R8 `9.5.29`。`gsyvideoplayer-exo2` 仅在运行时引入 `media3-cast`，保留原版 Cast Framework 22.1.0。直接调用 Google Cast API 的宿主要显式声明对应 SDK。[宿主编译矩阵](https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/doc/COMPOSE_USE.md#宿主编译矩阵)覆盖三种接入方式。

#### Breaking Changes 与迁移指南

| 场景 | 旧用法（≤ 15.0.0） | 16.0.0 迁移方式 |
|---|---|---|
| **请求头与账号隔离** | 设置全局头或切源后再设置 | 写入 `ProxyCacheUserAgentHeadersInjector.mMapHeadData` 不再注入请求头。每次配置地址前给出本次请求头，即使 URL 相同。普通 `setUp` 可用 View 的 `setMapHeadData` 预置，拒绝时仅同址重试沿用。显式重载、Lazy、Builder、列表均使用本次传入的头，传空表示无头。Compose 的 `setHeaders` 只交给下一次 `setUp`。 |
| **IJK 断流** | 重试回调可能反复放行，断流可能触发重播 | 终止读取错误在循环模式下也会报错。对支持 Range、返回强 ETag 的稳定资源可显式使用 `ijkhttphook:`。默认回调在每个播放器内最多批准一次符合条件的重连，已有 FFmpeg 重连策略优先。宿主仍需配置超时并处理失败。详见[弱网测试](https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/tests/r8-consumer/DEVICE.md)。 |
| **IJK 初始化** | 直接强转或 `instanceof IjkMediaPlayer` | IJK 初始化回调通过代理记录左右声道，`player instanceof IjkMediaPlayer`（Kotlin `is IjkMediaPlayer`）会返回 `false`。用回调参数的 `setVolume` 或 `IPlayerManager.setVolume` 调整音量。调用 IJK 专用方法前先用 `IPlayerInitSuccessListener.unwrap(player)` 获取原对象。旧代码可在注册时传入 `IPlayerInitSuccessListener.withRawPlayer(oldListener)`。解包后直接改原生音量无法读回。 |
| **清晰度切换** | 依赖原管理器上的初始化回调 | `tmpInstance` 创建的候选在接管前跟随原管理器的回调变更。候选显式设置回调或传入 null 后独立管理。接管后保留当时的注册。初始化逻辑可能在候选准备时执行，请按传入的播放器区分实例。 |
| **Google Cast** | 通过聚合包间接导入 Cast 类型 | 如使用 Media3 Cast，添加 `implementation("androidx.media3:media3-cast:1.10.1")`。其 Cast Framework 22.1.0 带 Kotlin 2.1 元数据，直接接入时需兼容的编译器。独立 DLNA 模块的接入方式不变。 |
| **Compose 换位** | 退出详情时重新配置同一视频 | 保持同一个 controller，仅替换 `GSYPlayerSurface`。切换媒体才调用 `setUp`。用户暂停与宿主暂时离开分别处理。 |
| **缓存目录与清理** | `video-cache/`、`exo/` | 主线程调用 `clearAllDefaultCache(context)` 时只异步清理当前后端可确认归属的条目。保留未知文件和独立下载。Java 与代理库须配套升级 |
| **生命周期暂停/恢复** | `GSYVideoManager.onPause()` / `onResume()` | 非 `GSYBaseActivityDetail` 页面改调 `player.getCurrentPlayer().onHostPause()` / `onHostResume()`，避免回前台强行恢复用户手动暂停 |
| **音频焦点 CanDuck** | 默认无操作 | 内置后端将左右声道目标值乘以 0.2。通过 `IPlayerManager.setVolume` 调整，静音或降音期间的新值在恢复时保留。选择 `setPauseWhenAudioDucked(true)`、使用不支持相对增益的内核，或自定义初始化后没有可追踪音量时采用暂停。 |
| **静音** | 列表修改全局静音 | `setMuteWhenInline(true)` 用于列表。`setSessionMuted(true)` 在 prepare 后用于当前会话。`setNeedMute` 是跨会话偏好 |
| **自定义 `IjkExo2MediaPlayer`** | 重写 `prepareAsyncInternal()` | 改重写 `createTrackSelector()` / `bindMediaSource(ExoPlayer)`，否则会破坏释放取消与预静音 |
| **自定义 `GSYVideoView`** | 重写 `startPrepare()` | 改重写 `prepareSource(GSYVideoViewBridge, Map)`，保留绑定/焦点/预加载抑制 |
| **自定义 `GSYVideoBaseManager`** | 直接调用 `playerManager.xxx()` | 显示绑定用 `setDisplayOutput(Surface, Object)`，无返回命令用 `executePlayerCommand(...)`，源事件用 `postSourceEvent(...)`，`HANDLER_PREPARE` 的 `msg.obj` 仍需为 `GSYModel`。释放后 `getPlayer()`、`getCurPlayerManager()` 和 `getCurCacheManager()` 可返回 `null`。跨线程释放需等待 `releaseMediaPlayer(callback)` 确认成功。 |
| **`ListGSYVideoPlayer` 自定义实体** | 传入 `List<CustomModel>` 后强转 | 重写 `copyPlaylistItem(GSYVideoModel)` 保留子类类型与字段 |
| **Media3 导出与 GIF** | 4 参 `export`，依赖 `createGif` 删源图 | 4 参导出仍可能联网。严格离线请用 `Media3CacheExportUtils.export(context, url, cacheDir, headers, targetFile, false, callback)`。使用 `createGif` 后自行清理临时帧文件。 |
| **Compose 配置** | 混用控制器 setter 和 Builder | `setUp(url)` 和 `setUp(builder)` 沿用控制器的循环、预加载、扩展名、暂停封面和失焦策略。Builder 明确设置的字段覆盖并清除对应旧设置，包括显式的 `false` 和 `null`。 |
| **Compose 起播定位** | 复用上一次的起播进度 | `setSeekOnStart(ms)` 仅生效一次。排队、准备或预加载暂停时归当前请求，换源即失效。尚未配置媒体或已起播时归下一次 `setUp`。传 `0` 取消。播放中立即跳转用 `seekTo`。 |
| **Compose `setCachePath`** | 更新待用配置 | 在 `setUp` 前设置目录，后续请求沿用，直到更改或传 `null` 清空。已排队或正在播放的请求不变。 |
| **阿里云网速** | 将 `getNetSpeed()` 按 bit/s 换算 | 已统一返回 B/s，请移除自行除以 8 的逻辑。初始值和重置值为 0。 |
| **3-ABI 与 RTMP** | 未设 `abiFilters` | 聚合包含 `x86` 的 `librtmp-jni.so` 而 `ex_so` 仅含 3 ABI，建议宿主显式配置 `ndk { abiFilters "arm64-v8a", "armeabi-v7a", "x86_64" }` |

详细验证矩阵与遗留边界见[开发与验证记录](https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/doc/DEVELOPMENT.md)。

<a id="v15"></a>

### v15.0.0 (2026-12-16)

本次大版本将 IJK 升级到 **FFmpeg n6.1.7 和 OpenSSL 3.5.10**。从 `v14.1.0` 升级时，将所有 GSY 模块统一到 `15.0.0`。Java、Compose API、内核选择和最低 Android 版本保持不变。

#### 原生库变化

- [#4273](https://github.com/CarGuo/GSYVideoPlayer/pull/4273) 修复 AudioTrack 重开时因内部记录容量不足而放弃音轨的问题。按协商结果分配记录空间，最多 131,072 项，不改变系统缓冲大小或音频路由。
- [#4275](https://github.com/CarGuo/GSYVideoPlayer/pull/4275) 避免小幅 AAC 时间戳舍入误差反复刷新 SoundTouch。拖动、格式切换和真正的时间戳跳变仍会重置处理状态。
- [#4278](https://github.com/CarGuo/GSYVideoPlayer/pull/4278) 和 [#4279](https://github.com/CarGuo/GSYVideoPlayer/pull/4279) 同步三种架构的 FFmpeg、player 和 SDL，保留以上音频修复。最终构建恢复 RTSP 首次连接时 OPTIONS、DESCRIBE、SETUP、PLAY 的重定向和超时、中断处理，恢复 FFmpeg 内部符号本地绑定和 OpenSSL 静态构建配置，移除运行路径中的主机构建目录。

#### 升级前检查

1. 默认整包包含 `arm64-v8a`、`armeabi-v7a` 和 `x86_64`。分模块接入请选择 `ex_so` 或所需独立 ABI，移除应用中残留的旧版库。旧 `armeabi`、`x86` 和 RTMP 沿用原有实现。体积增量和选型见[依赖指南](https://github.com/CarGuo/GSYVideoPlayer/blob/v15.0.0/doc/DEPENDENCIES.md)。
2. **HLS** 播放列表地址没有 `.m3u8` 或 `.m3u` 后缀时，请让服务器返回 `Content-Type: application/vnd.apple.mpegurl`。返回 `application/octet-stream` 可能导致 FFmpeg 6 无法自动识别。需要验证 HTTPS 服务端时，显式设置 FORMAT `tls_verify=1` 和可信 PEM 文件 `ca_file`，默认仍为 0。
3. **MP4/MOV 旋转** 请保留 PLAYER 默认值 `find_stream_info=1`。关闭流探测后，带显示矩阵的视频可能返回 0°。
4. **已知问题** [#4280](https://github.com/CarGuo/GSYVideoPlayer/issues/4280) 跟踪旧版和本版都能复现的 SoundTouch 整数采样计算异常，可能影响软件倍速的拼接点。此问题与 #4275 的时间戳抖动修复相互独立。

#### 验证范围

Android 13 真机分别运行 ARM64 和 ARMv7 进程，通过 GSY 管理器加载最终原生库，每种架构 19 项通过。覆盖拖动与结束、倍速、AudioTrack 重开、MP4 默认旋转、HTTP、HTTPS、HLS、RTSP 四阶段重定向和网络超时。Java、Cast、Compose 的 Debug 与 Release 单测共 52 次执行通过，48 项会话回归通过。签名 Release APK 通过 16 KiB ZIP 对齐检查。真机测试静音且未绑定渲染表面，未评估听感和实际画面，也未在 x86_64 或 16 KiB 页设备上运行。

源码、文件哈希与验证范围见[三 ABI 清单](https://github.com/CarGuo/GSYVideoPlayer/blob/v15.0.0/doc/IJK_FFMPEG6_NATIVE.md)。如需定制，请按[构建指南](https://github.com/CarGuo/GSYVideoPlayer/blob/v15.0.0/doc/BUILD_SO.md)成套重编。查看[全部变更](https://github.com/CarGuo/GSYVideoPlayer/compare/v14.1.0...v15.0.0)。

### v14.1.0 (2026-11-11)

本版覆盖 `v14.0.0..v14.1.0` 的 IJK 成套原生库更新及两个 Compose 播控修复。当时的依赖版本统一为 `14.1.0`；FFmpeg **n5.1.10**、OpenSSL **3.5.9** 和默认 ABI 组合保持不变。

#### IJK 三 ABI 原生库

- `gsyvideoplayer-ex_so` 与独立 arm64 / armv7a / x64 模块同步成套 `libijkffmpeg.so` / `libijkplayer.so` / `libijksdl.so`，同一 ABI 的两份产物字节一致；当前九库哈希与固定源码对应关系见 [原生库说明](https://github.com/CarGuo/GSYVideoPlayer/blob/v14.1.0/doc/IJK_THREE_ABI_SO_UPDATE.md)。
- 修复 MediaCodec 输出格式事件中的 H.264 可见尺寸传播，覆盖 crop-only 和单轴尺寸变化；该修复依赖设备实际发出输出格式事件，不会自行重建解码器。
- 新增可选 PLAYER `mediacodec-h264-crop-workaround`，**默认 0 关闭**。在受支持的 H.264 SPS/PPS+IDR crop 变化下，排空旧解码器代、重建并重放一次；仅适用于受限 H.264 输入的异步 MediaCodec 路径，不适用于 HEVC、软件解码或同步输入。既有 `mediacodec-handle-resolution-change=1` 可保留。
- 修复异步 MediaCodec 的 EOS 输入等待：等待输入槽位时允许输出继续推进，避免占用输出 codec 互斥锁阻塞排空。该修复自动生效，也适用于关闭 crop 选项时的 AVC/HEVC，不改变同步输入路径或默认选项。
- 保留 HTTPS/OpenSSL；服务端身份验证仍需显式设置 FORMAT `tls_verify=1` 和可信 `ca_file`，默认值为 0。ARM64/x86_64 保持 16 KiB ELF 布局，ARMv7 保持 4 KiB；最终 APK/AAB 的原生库打包对齐仍需正确配置。

#### Compose 与共享播放器状态

- 修复 [#4267](https://github.com/CarGuo/GSYVideoPlayer/issues/4267)：删除 Controller 的重复倍速缓存，`snapshot.speed` 与 `stateFlow.speed` 统一读取 Host 配置；应用新 builder 或挂载 Host 后立即同步，保留新 builder 的倍速优先级。
- 修复 [#4268](https://github.com/CarGuo/GSYVideoPlayer/issues/4268)：缓冲通知只包装当前播放态，重复 START 不覆盖原状态，迟到 START/END 不覆盖后续暂停/恢复意图。逻辑播放态和缓冲态均可暂停，即使后端瞬时返回 `isPlaying=false`；保留准备阶段延迟暂停、预加载和 `seek=false` 的既有行为。修复位于 Java 公共核心，同时适用于 Compose、Wrapper 和传统 View 调用。
- 新增 8 条 Robolectric 回归用例，使用真实 Host 状态方法，覆盖倍速配置、切源、挂载、直接 Host 修改，以及暂停/恢复与缓冲通知交错；纳入现有 Compose 单测任务。

#### 发布验证范围

2026-11-11，Java、cast 与 Compose 模块的 Debug/Release 单测共 **52 次执行（26 个独立用例 × 两种构建）**全部通过，**48 项会话回归**通过；Demo Debug/Release 构建、15 模块的 GitHub Packages / Maven Central 双渠道坐标本地发布及投屏依赖隔离 POM 检查通过。Release APK 已核对版本为 `14.1.0`，并通过 16 KiB 原生库打包对齐检查。

新增倍速用例在旧代码全部失败；新增生命周期用例中的 3 条问题回归在旧代码失败，2 条兼容性用例在修复前后通过。

当前三 ABI 共九个库文件已核对成套哈希，聚合模块与独立 ABI 模块的对应文件一致。本轮未对这些最终字节重新进行真机播放验证；下方 v14.0.0 的设备结果和早期候选库记录不能替代本版原生库实机验证。选项范围、源码固定点和文件哈希见 [原生库说明](https://github.com/CarGuo/GSYVideoPlayer/blob/v14.1.0/doc/IJK_THREE_ABI_SO_UPDATE.md)。

### v14.0.0 (2026-10-10)

本版覆盖 `v13.2.1..v14.0.0` 的全部 27 条提交（含两次合并），完整变更及逐提交对应关系见 [发布核对记录](https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/doc/V14_RELEASE_REVIEW.md)。`ffmpeg-5.0` 是迁移分支名，实际 FFmpeg 基线为 **n5.1.10**。

#### IJK、音频与网络播放

- `gsyvideoplayer-ex_so` 与独立 `gsyvideoplayer-arm64` / `gsyvideoplayer-armv7a` / `gsyvideoplayer-x64` 统一使用 **FFmpeg n5.1.10 + OpenSSL 3.5.9**，每个 ABI 的 `libijkffmpeg.so` / `libijkplayer.so` / `libijksdl.so` 成套更新，整包与独立模块的库字节一致。
- 默认 `gsyvideoplayer` 和 `gsyvideoplayer-ex_so` 只打包 `arm64-v8a` / `armeabi-v7a` / `x86_64`。旧 `armeabi` / `x86` 仅由按需引入的 `gsyvideoplayer-armv5` / `gsyvideoplayer-x86` 提供，未升级到 FFmpeg 5。新版独立 ABI 模块与 `ex_so` 使用相同编解码配置，选择依据是 ABI 和包体积。
- 按 FFmpeg 5 的 `AVCodecParameters` / `AVChannelLayout` 等 API 重编 IJK/SDL，更新 HLS、字幕和 HEVC 参数处理；增加 HTTP multipart MJPEG demuxer 和 raw MJPEG parser，修复 MJPEG EOF、MOV/HEVC seek/replay 及切码率参数集处理。
- `arm64-v8a` / `x86_64` 保持 16 KiB ELF 段对齐；`armeabi-v7a` 保留 `__stack_chk_fail` 链接。ELF 对齐与 APK 对齐检查已通过，设备运行范围见下方验证说明。
- 新增 `GSYIjkMediaCodecSelector`：优先保留 IJK 原有解码器选择；Android 10+（API 29+）在原选择为空时，筛选平台报告的普通 `c2.*` 硬件解码器，排除纯软件、安全模式必需和隧道模式必需的解码器。
- 支持 API 23+ `AudioTrack` 平台倍速及倍速感知的 EOF 完成判定。`soundtouch=1` 使用 **0.25×–4×** 软件变速（含 3×）；`soundtouch=0` 的平台支持范围取决于设备。
- 修复重采样、非音频主时钟和已提交音频的时间线/完成处理；运行中切换音频变速引擎等待旧音频排空，保留 seek 或取消切换时的最新倍速请求。仅含起播静音且未接收真实 PCM 的队列不再阻塞起播。
- 平台拒绝倍速请求后，只有确认恢复原状态才继续播放；无法确认恢复则停止输出。异步终止错误在通知监听器前进入 Error，后续 seek/start/pause 必须先 reset 或重建播放器，避免失败 seek 留住缓冲状态。
- RTSP 支持初始化阶段 `OPTIONS` / `DESCRIBE` / `SETUP` / 初次 `PLAY` 的 `3xx` 重定向，透传 FORMAT `timeout`（**微秒**）和 `rtsp_transport`。`ijklivehook` 按实际打开的内部流识别 RTSP 直播能力。
- 新增可选 PLAYER `rtsp-live-max-buffer-ms`：默认 `0` 关闭；有效范围为 `500..60000` 毫秒，用于正常 1× RTSP 直播队列堆积恢复，可能丢弃旧媒体并产生跳跃或音频间隙。它不提供播放中 REDIRECT、多控制连接或自动重连。
- `GSYVideoBaseManager` 以播放器实例和会话代次隔离回调、已排队消息及缓冲超时，防止快速切流、端口复用、release/prepare 和初始化失败时旧会话干扰新会话。
- **已修复 ARMv7 HTTPS 证书加载崩溃**：NDK r22b / Clang 11 的 OpenSSL 构建关闭导致错误代码生成的循环展开，并把编译选项纳入 TLS 缓存标识；OpenSSL 上游源码保持不变。
- FFmpeg 为嵌套 HLS playlist、segment、key、init 等请求及 keepalive 重连保留显式 TLS 校验、CA、主机名和代理配置，修复策略在子请求中丢失的问题。默认校验策略保持原行为，详见 [TLS 回归记录](https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/tests/tls-native/README.md)。

#### GL 渲染与滤镜

- 新增 `GLFrameBuffer` 和 `GSYVideoGLViewMultiPassRender`，支持 OES 输入转换、FBO ping-pong、多尺寸 FBO 池和降采样金字塔；复合 pass 可同时采样原始场景。
- 新增 `GaussianBlurMultiPassEffect`（横/纵双 pass 高斯）、`IterativeBlurPyramidEffect`（Kawase 金字塔迭代模糊）和 `BloomEffect`（亮部提取、模糊和原图合成）。
- 新增 `LookupEffect`，以 512×512 / 8×8 展开的 64³ LUT 调色并控制混合强度；`TextureShaderInterface` 在 GL 线程统一管理纹理创建、绑定和释放。Demo 内置 identity、teal_orange、cyberpunk 三套 LUT。
- 新增 `BeautyEffect`，提供保边磨皮与暖色美白，Demo 展示自然和强力两档。
- 渲染器自动注入按秒计的 `uTime`，新增 `GlitchEffect`、`CrtEffect`、`OldTvSignalEffect`，分别展示数字故障、CRT 扫描线和老电视模拟信号干扰。
- 修正已有 shader 的零除、未使用变量、采样步长和 alpha 处理，并移除自定义 render 中多余的 `glFinish`。`DetailFilterActivity` 补齐多 pass、金字塔、Bloom、LUT 和新单 pass 滤镜入口；用法见 [近期能力说明](https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/doc/RECENT_FEATURES.md)。

#### 折叠屏 Demo

- 新增 XML `FoldDetailActivity` 和 Compose `FoldComposeActivity`，基于 Jetpack WindowManager 1.3.0 的 `FoldingFeature` 区分 FLAT / BOOK / TABLETOP，按真实铰链尺寸分隔内容。
- XML 全屏克隆支持 BOOK 左右布局和 TABLETOP 上下布局；Compose 用稳定的自定义 `Layout` 保持姿态切换时播放器节点身份。旋转/展开时重新应用折叠状态，修复全屏按钮监听被 builder 覆盖的问题，并支持返回退出全屏。
- 新增可选测试参数 `extra_posture=0/1/2`，分别注入 FLAT / BOOK / TABLETOP；未传入时使用真实折叠信息。主页面和 Compose 列表均有入口，Compose Demo 总数由 24 增至 **25**。注入姿态矩阵与实体折叠屏传感器验证的范围分别记录。

#### Compose 与缓冲进度

- 修复 #4259：分离 `detachHost` 与 `dispose`，保留 host 直到内核资源统一释放；通过 attached 状态限制对已卸载 View 的操作，避免 MediaPlayer、Surface 和音频焦点遗漏释放。
- 修复 #4261：把 Exo/Ali 等内核轮询缓冲值合并到 `snapshot.bufferPercent` 和 `BufferingProgress` 事件；传统 View 的 `mBufferPoint`、二级进度和进度回调使用同一缓冲值，播放/暂停/缓冲/完成状态均可同步。
- `GSYTextureRenderView.changeTextureViewShowType()` 改为 public，Compose 暴露 `controller.changeTextureViewShowType()`，配合 `GSYVideoType.setShowType()` 更新内嵌及全屏画面的显示比例；完整控件 Demo 新增比例选项并在退出时恢复原设置。
- 缓存 Demo 支持 IJK + ProxyCache / EXO + ExoCache 切换、长短样片切换、缓存进度和命中状态，并在退出时恢复原播放器/缓存工厂；Exo 多源 Demo 补充缓冲百分比。

#### 构建、R8、文档与回归

- Gradle Wrapper 从 8.7 升至 **8.12**，AGP 从 8.6.1 升至 **8.9.1**，在 `settings.gradle` 固定 R8 **9.4.14**；Kotlin **2.0.21**，本地 JDK **17** / CI JDK **21**。
- 精简 Demo 的 R8 规则及 FAQ 示例：保留 IJK JNI、播放器全屏/小窗反射构造器、PlayerFactory / CacheFactory 无参构造器和必要第三方规则，移除 GSY/Media3 整包保留、未使用 ButterKnife 规则及重复项。历史评分与体积对比见 [R8 报告](https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/doc/R8_ANALYZER_REPORT.md)，不代表 v14 APK 体积。
- 新增 [13 个 GSYVideoPlayer 接入 skills](https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/skills/README.md)，覆盖接入、Builder、全屏、内核、列表、缓存、渲染、字幕、直播、投屏、Compose、自定义 View 和 R8；补齐直接引入方式的可选投屏依赖说明。
- `app/test_evidence` 改为本地忽略目录，历史截图、dump 和临时验证文件不再进入版本控制；增加 GL 实现计划及执行记录。
- CI 纳入 `48` 项会话回归和 Compose 单测；增加独立 native CA 加载检查。两种发布渠道统一使用 `14.0.0`，默认整包保持可选投屏依赖隔离。

#### 发布验证范围

2026-10-10，已修复的 ARMv7 和 ARM64 库在原问题设备 Redmi M2104K10AC / API 33 上分别通过 CA 加载及 **15 项 GSY/JNI 播放检查**，覆盖默认/显式校验 HTTPS、嵌套 HLS 错误 CA/SAN 拒绝、RTSP 初始化重定向、seek/完成、1×/3× 音频和 96 kHz 重采样。Debug/Release 构建、48 项会话回归、36 次单测执行（18 个独立用例 × 两种构建）、三 ABI 静态/打包检查和双渠道本地发布均通过。

当前 x86_64 与 16 KiB 页设备运行、硬解画面及新库的完整声学回归仍未覆盖；旧库的历史测试不能替代新库验证。源码、九库 SHA-256、逐提交清单和详细结果见 [发布核对记录](https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/doc/V14_RELEASE_REVIEW.md)，历史崩溃对照保留在 [TLS 记录](https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/tests/tls-native/README.md#historical-controls-and-investigation)。

### v13.2.1 (2026-08-19)

- 新增独立发布的可选 `gsyvideoplayer-cast` 模块，将 `JupnpDlnaProvider`、`JupnpDlnaSession`、jUPnP 3.0.3 与 Jetty 9.4.53 从 `gsyvideoplayer-java` 迁出。
- 默认 `gsyvideoplayer` / `gsyvideoplayer-java` 不再传递 jUPnP/Jetty，最低版本保持 Media3 1.10.1 要求的 API 23；只有显式添加投屏模块时要求 API 26。
- 投屏模块自动合并 jUPnP Service、网络/组播权限与反射安全的 R8 consumer rules，并加入发布 POM 隔离和 Release/R8 回归检查。
- 修复 DLNA 起播阶段短暂 `STOPPED` 被误判为播放结束的竞态；主动断开会先向接收端发送 `Stop`，且只执行一次本地恢复。

### v13.2.0 (2026-08-19)

- 新增可独立发布的 `gsyvideoplayer-rtmp` 模块：基于固定上游提交和项目现用 NDK r22b 重建 Media3 RTMP 原生客户端，并通过官方双 linker 参数验证 16 KB PT_LOAD/RELRO 布局；同时将 AliPlayer 升至首个官方适配 16 KB 的 7.5.0。
- 新增基于 jUPnP 3.0.3 的 DLNA/UPnP 投屏内核能力、标准 SPI 和单机 Loopback Receiver 测试链路。

### v13.1.0 (2026-06-30)

- 发布 `gsyvideoplayer-compose` artifact，支持 Maven Central / GitHub Packages 双渠道坐标。
- 新增 `gsyVideoPlayer-compose` 模块，提供 Wrapper（AndroidView 包装）和 Native（Compose 自绘控制层）两种接入模式。
- App Demo 新增 24 个 Compose Activity，覆盖基础播放、列表、自动连播、多窗口、切流、缓存下载、字幕、广告、弹幕、滤镜、WebView 混合、纯音频、本地文件、MediaCodec 切换等场景。
- 新增智能 MediaCodec 硬解失败自动降级软解 Demo，并补充调研文档说明硬解相关错误的判定边界。
- 优化自动播放列表 Demo 的生命周期处理，减少滑动复用场景中的播放状态错乱。
- 优化 Exo cache 生命周期与最大缓存配置，补充导出和配置相关回归测试。
- 补充 Java / Compose 回归测试 playbook，统一双渠道发布文档和依赖示例到 v13.1.0。

### v13.0.0 (2026-05-07)

- 新增 Exo HLS master / DASH MPD 自适应清晰度 Demo，支持查看 video track 列表、恢复 TrackSelector 自动选择、固定某个清晰度 track。
- 新增近期播放能力说明文档，汇总 WebVTT 进度条预览、通用字幕、完成保留最后一帧、截图、GL 效果、多 URL 清晰度切换和 Exo 自适应清晰度 Demo。
- 通用外挂字幕支持 SRT/WebVTT，可跨 IJK、System、Media3 内核使用；字幕异常不影响主播放。
- 进度条预览改为 WebVTT 缩略图轨道方案，支持独立图片和 sprite 坐标裁剪。
- 截图能力补齐 SurfaceView、TextureView、GLSurfaceView 回调，并新增包含播放器 UI 的组合截图 API。
- GL 渲染 Demo 增加多种效果场景，强化 GL renderer 生命周期、截图和释放安全性。
- 多 URL 清晰度切换优化位置同步、超时、失败回退和临时 manager 释放，降低切换回 0 的风险。
- 新增完成后保留最后一帧 Demo 和专题文档，方便验证自然播放完成后的封面和 Surface 保留策略。
- 播放器内核创建和初始化失败时走错误回调与资源清理，降低直接 crash 风险。
- 优化 Exo cache 生命周期处理和 GIF 生成结束/失败后的清理流程。
- 修复字幕 detach/全屏/小窗切换时 loader 释放和恢复逻辑，避免线程泄漏、字幕状态丢失和加载中断后不恢复。
- Exo cache 目录被锁时播放回退到非缓存路径，并避免 hadCached 状态误报。
- 修复 SurfaceView 截图失败时 bitmap 未释放的问题。
- 修复预览 VTT 旧异步任务覆盖已清空或已替换 provider 的问题。

### v12.1.0 (2026-04-01)

- update media3 1.10.0
- ex_so: fix ex_so (x86_64) https #4238

### v12.0.0 (2026-03-13)

- ex_so: update ffmpeg 4.3
- ex_so: x86_64 support 16k page size
- ex_so: armv7a update ffmpeg n4.3
- ex_so: #4224 add common-page-size for 64-bit linker flags for Stack Canary
- fix #4225 ff_hevc_sao_band_filter_neon_8+100)
- #4178 exo player rtmp fix 16k
- #4226 Fix NPE in Kotlin implementations of ExoMediaSourceInterceptListener
- #4228 Fix fullscreen player requiring two clicks to resume from paused state
- Update mediaVersion to 1.9.2
- fix #4218 support export exo cache
- Update minSdk to 23 and media version to 1.9

### v11.3.0 (2025-12-05)
- link #3019
- fix #4211

### v11.2.0 (2025-11-25)
- fix #4169
- fix #4174
- fix #4171
- add new function with clearVideoSurface [IjkExo2MediaPlayer]
- fix #4199
- fix #4204


### v11.1.0 (2025-08-04)

- update media3 1.8.0

### v11.0.0 (2025-07-10)

- 更新和迁移底层依赖
- fix #4140


### v10.2.0 (2025-06-03)
- update media 1.7.1
- update aliyun player

###  v10.1.0 (2025-04-01)
- update media 1.6.0
- fix #4078
- link 4075 fix glsurface adapter video rotate info
- 增加 exo 切换轨道
- miniSdk 21 ，compileSdk 35


###  v10.0.0 (2024-11-01)
- update media3 1.4.1
- update FFMpeg 4.1.6
- update openssl-1.1.1w
- support 16k page size
- fix #3999 & #3649
- fix #4014
- fix #4019
- fix #4023
- fix #4021
- update AGP

###  v9.0.0-release-jitpack (2024-07-29)
* ex_so support 16k page size
* update media3 1.4.0
* fix #4014
* fix #3999 & #3649 system mediaPlayer setSpeed cause play
* fix #3972  ListGSYVideoPlayer 轮播场景焦点未移除导致播放器状态错误


###  v8.6.0-release-jitpack (2024-03-07)
* update media 1.3.0
* update exo source intercept listener
* fix #3900


###  v8.5.0-release-jitpack (2023-11-20)
* update media 1.2.0 &  compileSdk 34
* update exoplayer to androidx media
* fix #3874
* fix issues 3855 (#3856)
* add #3843


###  v8.4.0-release-jitpack (2023-07-17)
* update exoplayer to androidx media
* fix #3824 with ExoPlaybackException
* update aliyun sdk version
* fix AGP8
* support exoplayer file sink
* fix  #3798


### v8.3.5-release-jitpack (2023-03-15)
* update exo 2.18.4
* fix #3773
* fix #3756
* fix #3683

### v8.3.4-release-jitpack (2022-09-01)
* update exo 2.18.1
* fix #3673
* fix #3677
* fix #3676
*
### v8.3.3-release-jitpack (2022-07-14)
* ijk 增加支持 assets 播放支持
* fix #3625
* fix #3615


### v8.3.2-release-jitpack (2022-06-24)
* update exo 2.18.0
* fix #3608 兼容副屏幕

### v8.3.1-release-jitpack (2022-06-23)
* fix #3609
* fix #3600

### v8.3.0-release-jitpack (2022-06-06)
* fix #3559 ProxyCacheManager
* remove dependencies: transitionsEverywhere
* fix #3568 HttpProxyCache &  HttpUrlSource
* support AliPlayer
* surfaceView 支持截图
* fix #3580
* feat(Media DataSource): Video playback data source supports data input stream.(Currently only IJK kernel is supported) (#3582)


### v8.2.0-release-jitpack (2022-04-15)
* fix #3542 break change progress time int 2 long
* fix #3546
* fix #3531 clearCache custom path
* update exoplayer  sdk 2.17.1

### v8.1.9-release-jitpack(2022-02-14)
* fix #3496
* exo support rtsp

### v8.1.6-jitpack(2021-09-13)

* 增加支持横屏幕全屏和竖屏变化，屏幕不旋转，[SimpleActivity](https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/app/src/main/java/com/example/gsyvideoplayer/simple/SimpleActivity.java) [SimpleDetailActivityMode2](https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/app/src/main/java/com/example/gsyvideoplayer/simple/SimpleDetailActivityMode2.java)
* 修复设置了超时，重试后失效的问题
* 增加针对某些dataBinding的场景， 当context detach activity被回收会出现。
* exo player 2.14.2
* fix DataSource error

### v8.1.4-jitpack(2021-06-16)

* update #3294 fix StorageUtils
* update fix #3275
* update exo '2.14.0'
* update fix #3241

### 8.1.3

* update exoplayer 2.14.0
* 修复已知问题
* #3241
* #3275
* ExoSoucrcManager 增加 `setDatabaseProvider` 方法
* 修改 ExoMediaSourceInterceptListener

```
       ExoSourceManager.setExoMediaSourceInterceptListener(new ExoMediaSourceInterceptListener() {
            @Override
            public MediaSource getMediaSource(String dataSource, boolean preview, boolean cacheEnable, boolean isLooping, File cacheDir) {
                //如果返回 null，就使用默认的
                return null;
            }

            /**
             * 通过自定义的 HttpDataSource ，可以设置自签证书或者忽略证书
             * demo 里的 GSYExoHttpDataSourceFactory 使用的是忽略证书
             * */
            @Override
            public DataSource.Factory getHttpDataSourceFactory(String userAgent, @Nullable TransferListener listener, int connectTimeoutMillis, int readTimeoutMillis,
                                                               Map<String, String> mapHeadData, boolean allowCrossProtocolRedirects) {
                //如果返回 null，就使用默认的
                GSYExoHttpDataSourceFactory factory = new GSYExoHttpDataSourceFactory(userAgent, listener,
                        connectTimeoutMillis,
                        readTimeoutMillis, allowCrossProtocolRedirects);
                factory.setDefaultRequestProperties(mapHeadData);
                return factory;
            }
        });
```


## 8.1.2 (2021-03-29)

* update support  exo_player2 = '2.13.2'
* ijk uri.getScheme #3194
* fix error cache server when HostnameVerifier &  TrustManager null


## 8.1.1 (2021-03-15)

* #3174 fix HostnameVerifier for google play

## 8.1.0 (2021-02-02)

* fix  #3126 crash arm64 with Android11
* update support #3128 pass MotionEvent
* update target 30


## 8.0.0 (2020-12-01)

* fix #3040 CommonUtil 获取网络信息空指针异常
* update ijk to FFMPEG 4.0

## 7.1.8 (2020-10-26)

* update support exoplayer 2.12.1
* fix #3016、[#3009](https://github.com/CarGuo/GSYVideoPlayer/issues/3009)


## 7.1.6 (2020-09-08)

* fix #2922 deprecated SkipSSLChain ，support api custom dataSource
* 因为忽略证书会导致一些 Google Play 的审核问题所以改为自定义支持
* 如果需要使用 SkipSSLChain ，可以参考 demo 里面的 exosource
* 另外通过 getHttpDataSourceFactory 也可以自定义需要的 HttpDataSource 逻辑

```
ExoSourceManager.setExoMediaSourceInterceptListener(new ExoMediaSourceInterceptListener() {
    @Override
    public MediaSource getMediaSource(String dataSource, boolean preview, boolean cacheEnable, boolean isLooping, File cacheDir) {
        //如果返回 null，就使用默认的
        return null;
    }

    /**
     * 通过自定义的 HttpDataSource ，可以设置自签证书或者忽略证书
     * demo 里的 GSYExoHttpDataSourceFactory 使用的是忽略证书
     * */
    @Override
    public HttpDataSource.BaseFactory getHttpDataSourceFactory(String userAgent, @Nullable TransferListener listener, int connectTimeoutMillis, int readTimeoutMillis, boolean allowCrossProtocolRedirects) {
        //如果返回 null，就使用默认的
        return new GSYExoHttpDataSourceFactory(userAgent, listener,
                connectTimeoutMillis,
                readTimeoutMillis, allowCrossProtocolRedirects);
    }
});
```


## 7.1.5 (2020-07-30)

* fix #2625 add WeakReference<Activity>
* fix auto full issue
* fix #2813、#2753、#2766


## 7.1.4 (2020-05-14)

* fix #2719 support Exo User-Agent
* fix #2559
* update ex_so lib
* fix proxy cache support Android Q
* proxy cache skip ssl error
* add ProxyCacheManager support DEFAULT_MAX_SIZE
* add ProxyCacheManager FileNameGenerator support custom cache file name
* add touchLongPress Api


## 7.1.3 (2020-03-19)

* update exoplayer 2.11.3
* fix #2588 setOverrideExtension 方法全屏失效问题
* fix #2570 add OrientationOption 增加旋转灵敏度调节
* add isShowDragProgressTextOnSeekBar 判断拖动进度条时，是否在 seekbar 开始部位显示拖动进度
* exo 内核增加外挂字幕的支持
* fix #2456 and update from [1869#issuecomment-569615314](https://github.com/CarGuo/GSYVideoPlayer/issues/1869#issuecomment-569615314)
* fix #2489 优化网络监听
* fix #2480 修复屏幕旋转问题

### 7.1.2(2019-12-02)

* fix #2436 增加 exo 的 http timeout
```
ExoSourceManager

 public static void setHttpReadTimeout(int httpReadTimeout)

 public static void setHttpConnectTimeout(int httpConnectTimeout)

```
* 优化视频尺寸显示计算
* 增加 exo 支持 raw 文件播放

```
String url =  RawResourceDataSource.buildRawResourceUri(R.raw.test).toString();
```
* 增加模拟下载共用缓存例子 DetailDownloadPlayer
* 适配 android 10 的全屏
* fix #2382、#2411、#2343、#2379、#2350、#2328
* 增加设置自定义显示比例的支持

```
GSYVideoType.setScreenScaleRatio
```
* 增加外挂字幕例子 [exo2模式下支持自定增加外挂字幕](https://github.com/CarGuo/GSYVideoPlayer/tree/v16.0.0/app/src/main/java/com/example/gsyvideoplayer/exosubtitle)




### 7.1.1(2019-10-12)

* fix #2244、#2252(resolveFullVideoShow 不执行情况)、#2279、#2280
* fix #2303(去除 TimerTask)、#2306（某些机型退到后台返回不显示）
* 增加 setNeedAutoAdaptation
```
    /**
     * 是否需要适配在竖屏横屏时，由于刘海屏或者打孔屏占据空间，导致标题显示被遮盖的问题
     *
     * @param needAutoAdaptation 默认false
     */
    public void setNeedAutoAdaptation(boolean needAutoAdaptation)
```


### 7.1.0(2019-09-01)

* update ExoPlayer to 2.10.4
* 添加沉浸式支持
* 增加 IPlayerInitSuccessListener 播放器初始化成果回调
```
GSYVideoManager
    .instance()
    .setPlayerInitSuccessListener(new IPlayerInitSuccessListener() {
        ///播放器初始化成果回调，可用于播放前的自定义设置
        @Override
        public void onPlayerInitSuccess(IMediaPlayer player, GSYModel model) {
            if (player instanceof IjkExo2MediaPlayer) {
                ((IjkExo2MediaPlayer) player).setTrackSelector(new DefaultTrackSelector());
                ((IjkExo2MediaPlayer) player).setLoadControl(new DefaultLoadControl());
            }
        }
    });
```
* fix #2142
* 增加硬解码不花屏幕 [RecyclerView3Activity](https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/app/src/main/java/com/example/gsyvideoplayer/RecyclerView3Activity.java)



### 7.0.2(2019-07-01)
* update ExoPlayer 到 2.10.0
* 增加 allowCrossProtocolRedirects

```
Map<String, String> header = new HashMap<>();
        header.put("allowCrossProtocolRedirects", "true");

 xxx.setMapHeadData(header)
```

* 调整 onVideoResume 内部方法
* 修改默认亮度布局和布局兼容问题
* 升级一些依赖
* exo player setSeekParameter

```
 //设置 seek 的临近帧。
if(detailPlayer.getGSYVideoManager().getPlayer() instanceof Exo2PlayerManager) {
    ((Exo2PlayerManager) detailPlayer.getGSYVideoManager().getPlayer()).setSeekParameter(SeekParameters.NEXT_SYNC);
    Debuger.printfError("***** setSeekParameter **** ");
}
```

### 7.0.1(2019-04-07)
* 升级 ExoPlayer 到 2.9.6
* ExoPlayer 增加 SSL 证书忽略支持
```
ExoSourceManager.setSkipSSLChain(true);
```
* 修复全屏动画过程中按下返回键问题 #1938
* 修复全屏下的弹窗消失问题 #1927
* 修复全屏切换过程过程中的音频焦点问题 #1912
* 修复按键判空问题 #1919
* 修复全屏切换surface的release问题


### 7.0.0-beta1(2019-03-03)
* orientation 增加 pause
```
 orientationUtils.setIsPause(true);
```
* update exoPlayer to 2.9.5。
* exoPlayer 和 mediaPlayer 支持网速显示。
* 修复一些问题。
* 支持库切换到 androidx


### 6.0.3(2019-01-15)

* update exoPlayer to 2.9.3
* update gradle 3.3.0
* update build sdk 28
* update support sdk 27.1.1
* 修復exoplayer内核的一些问题。



### 6.0.2(2018-12-21)

* update exoPlayer to 2.9.1
* Deprecated setupLazy
* fix exoPlayer looper
* add `overrideExtension` to exoPlayer


### 6.0.1 (2018-10-14)
* 正式发布6.0版本，调整player和cache加载模式。

```
PlayerFactory.setPlayManager(Exo2PlayerManager.class);//EXO模式
PlayerFactory.setPlayManager(SystemPlayerManager.class);//系统模式
PlayerFactory.setPlayManager(IjkPlayerManager.class);//ijk模式

CacheFactory.setCacheManager(ExoPlayerCacheManager.class);//exo缓存模式，支持m3u8，只支持exo
CacheFactory.setCacheManager(ProxyCacheManager.class);//代理缓存模式，支持所有模式，不支持m3u8等
```
* 修复 ProxyCacheManager header设置无效问题。
* 去除无用资源。
* 修复某种场景下的内存泄漏问题。

### 6.0.0-beta (2018-08-22)
* 升级 ExoPlayer 到 2.8.4。
* 修复代理缓存时头部信息不存在问题。
* 调整代码结构，移除 GSYVideoType 中的内核切换，直接通过 PlayerFactory 装载。
* 调整代码结构，ExoPlayer可单独依赖，通过 PlayerFactory 装载，更方便自定义PlayerManager。

```
//PlayerFactory.setPlayManager(new Exo2PlayerManager());//EXO模式
//PlayerFactory.setPlayManager(new SystemPlayerManager());//系统模式
//PlayerFactory.setPlayManager(new IjkPlayerManager());//ijk模式
```

* 调整代码结构，CacheFactory 更方便自定义，默认 ProxyCacheManager。

```
//CacheFactory.setCacheManager(new ExoPlayerCacheManager());//exo缓存模式，支持m3u8，只支持exo
//CacheFactory.setCacheManager(new ProxyCacheManager());//代理缓存模式，支持所有模式，不支持m3u8等
```

* 增加 ExoMediaSourceInterceptListener，方便 Exo 模式下使用自定义的 MediaSource。

```
ExoSourceManager.setExoMediaSourceInterceptListener(new ExoMediaSourceInterceptListener() {
           /**
            * @param dataSource  链接
            * @param preview     是否带上header，默认有header自动设置为true
            * @param cacheEnable 是否需要缓存
            * @param isLooping   是否循环
            * @param cacheDir    自定义缓存目录
            * @return 返回不为空时，使用返回的自定义mediaSource
            */
            @Override
            public MediaSource getMediaSource(String dataSource, boolean preview, boolean cacheEnable, boolean isLooping, File cacheDir) {
                return null;
            }
});
```



### 5.0.2（2018-08-01）
* Fix跟随屏幕旋转存在的问题。
* 修改对于Audio冲突时候的处理，子类可以复写方法自行另外处理.
* fix #1300
* 默认暂停图片修改为false



### 5.0.1(2018-07-01)
* Update ListGSYVideoPlayer
* ijkPlayer的ex_so增加avi支持
* update ExoPlayer to 2.8.2
* ExoPlayer模式的问题修复

### 5.0.0-beta(2018-05-24)
* 调整cache机制，抽离cache管理器。
* update ExoPlayer to 2.8.0，全面针对ExoPlayer进行优化
* 优化ExoPlayer的问题
* 增加ExoPlayer循环播放支持
* 增加ExoPlayer自定义DEMO，演示ExoPlayer实现无缝切换
* ijk的`logLevel`、`ijkLibLoader`直接通过IJKPlayerManager静态方法设置
* 进一步调整框架结构和内部耦合度


### 4.1.3(2018-05-11)
* 优化单双击
* update support and build sdk to 27
* 增加是否根据视频尺寸，自动选择竖屏全屏或者横屏全屏，注意，这时候默认旋转无效。
```
/**
  * 是否根据视频尺寸，自动选择竖屏全屏或者横屏全屏，注意，这时候默认旋转无效
  * @param autoFullWithSize 默认false
  */
 public void setAutoFullWithSize(boolean autoFullWithSize)
```


### 4.1.2(2018-04-14)
* 修复已知问题。
* 增加ijkplayer的raw播放支持。
```
String url = "android.resource://" + getPackageName() + "/" + R.raw.test;
GSYVideoManager.instance().enableRawPlay(getApplicationContext());
```
* danmku分支提供网络弹幕demo

### 4.1.1 (2018-04-01)
* 1、update support lib to 26.0.2
* 2、修复了渲染层在某些条件下，截图时返回大小不对问题。
* 3、一些细节的优化处理。
* 4、增加Manager的isFullState方法
```
 /*
  * 当前是否全屏状态
  *
  * @return 当前是否全屏状态， true代表是。
  */
 public static boolean isFullState(Activity activity)
```

### 4.1.0 (2018-02-26)
* 1、update to ijk 0.8.8
* 2、去除cache模块的log库依赖
* 3、去除exo模块的无用依赖
* 4、增加恢复播放方法参数
```
 XXXXManager相关
/**
  * 恢复暂停状态
  *
  * @param seek 是否产生seek动作,直播设置为false
  */
 public static void onResume(String key, boolean seek)

 Video相关
 /**
  * 恢复暂停状态
  *
  * @param seek 是否产生seek动作
  */
 @Override
 public void onVideoResume(boolean seek)

```

### 4.0.0-beat1（2018-02-06）
* 1、新增简单片头广告支持。
`GSYSampleADVideoPlayer 与 DetailADPlayer`
* 2、优化了ListGSYVideoPlayer、增加`playNext()`接口。
* 3、优化代码结构，调整部分API接口（稍微调整下，偶尔有和旧版本不兼容的，参考源码和demo修改下方法名即可）。
* 4、增加GSYVideoHelper视频帮助类，更加节省资源。
* 5、增加GSYSampleCallBack节省继承，优化GSYVideoProgressListener的回调。
* 6、增加GSYVideoViewBridge、重载`getGSYVideoManager()`方法实现自己的Manager。
* 7、支持自定义渲染层，demo中`CustomRenderVideoPlayer`演示如何设置自定义渲染层。
* 8、`ListMultiVideoActivity`和`MultiSampleVideo`演示如何同时播放多个视频。
* 9、`DetailADPlayer2`和`ListADVideoActivity`演示广告与中间插入广告支持。
* 10、增加音频焦点方法。
```
/**
  * 长时间失去音频焦点，暂停播放器
  *
  * @param releaseWhenLossAudio 默认true，false的时候只会暂停
  */
 public void setReleaseWhenLossAudio(boolean releaseWhenLossAudio)

```


### 3.0.0（2018-01-14）

1、增肌PlayerManager，更新为ExoPlayer2，优化对ExoPlayer2的支持。

2、增加系统播放器AndroidMediaPlayer支持

3、增对列表增加setUpLazy方法，优化列表中可能的滑动卡顿
```
    /**
     * 在点击播放的时候才进行真正setup
     */
    public boolean setUpLazy(String url, boolean cacheWithPlay, File cachePath, Map<String, String> mapHeadData, String title)

```
4、优化GL渲染和处理切换渲染效果崩溃。



5、DEMO增加SamllVideoHelper实现小窗口逻辑，更新demo



6、优化触摸的音量、亮度、进度的弹出框，优化可自定义程度
```
    /**
     * 触摸进度dialog的layoutId
     * 继承后重写可返回自定义
     * 有自定义的实现逻辑可重载showProgressDialog方法
     */
    protected int getProgressDialogLayoutId()
    /**
     * 触摸进度dialog的进度条id
     * 继承后重写可返回自定义，如果没有可返回空
     * 有自定义的实现逻辑可重载showProgressDialog方法
     */
    protected int getProgressDialogProgressId()

    /**
     * 触摸进度dialog的当前时间文本
     * 继承后重写可返回自定义，如果没有可返回空
     * 有自定义的实现逻辑可重载showProgressDialog方法
     */
    protected int getProgressDialogCurrentDurationTextId()

    /**
     * 触摸进度dialog全部时间文本
     * 继承后重写可返回自定义，如果没有可返回空
     * 有自定义的实现逻辑可重载showProgressDialog方法
     */
    protected int getProgressDialogAllDurationTextId()

    /**
     * 触摸进度dialog的图片id
     * 继承后重写可返回自定义，如果没有可返回空
     * 有自定义的实现逻辑可重载showProgressDialog方法
     */
    protected int getProgressDialogImageId()

    /**
     * 音量dialog的layoutId
     * 继承后重写可返回自定义
     * 有自定义的实现逻辑可重载showVolumeDialog方法
     */
    protected int getVolumeLayoutId()
    /**
     * 音量dialog的百分比进度条 id
     * 继承后重写可返回自定义，如果没有可返回空
     * 有自定义的实现逻辑可重载showVolumeDialog方法
     */
    protected int getVolumeProgressId()

    /**
     * 亮度dialog的layoutId
     * 继承后重写可返回自定义
     * 有自定义的实现逻辑可重载showBrightnessDialog方法
     */
    protected int getBrightnessLayoutId()

    /**
     * 亮度dialog的百分比text id
     * 继承后重写可返回自定义，如果没有可返回空
     * 有自定义的实现逻辑可重载showBrightnessDialog方法
     */
    protected int getBrightnessTextId()

```


### 2.1.3（2017-12-24）
* update demo gradle to 4.1
* 增加对CollapsingToolbarLayout的支持与demo
* 多窗体下（包括桌面）的小窗口播放（WindowActivity）。
* 增加播放进度回调
```
/**
 * 进度回调
 */
public void setGSYVideoProgressListener(GSYVideoProgressListener videoProgressListener)
```

### 2.1.2(2017-12-08)
* 增加针对Prepared之前调用OnVideoPause的处理
* 背景视频模糊铺满，前方视频正常播放
```
DetailFilterActivity中注释的
//高斯拉伸视频铺满背景，替换黑色，前台正常比例播放
```


### 2.1.1(2017-10-29)
* videoCache模式支持增加header
* 增加无缝切换视频DEMO SmartPickVideo
* 调整部分代码路径，优化代码
* log输入等级接口
```
GSYVideoManager.instance().setLogLevel(IjkMediaPlayer.IJK_LOG_SILENT);
```

### 2.1.0(2017-10-10)
* 增加了视频帧合成gif功能（DEMO DetailControlActivity中）。
* update ijkplayer 0.84

### 2.0.9(2017-10-02)
* 增加顶层效果渲染的动画效果。
* 增加截图功能。
* 增加自定义render支持。
* 增加水印、多重播放等。


### 2.0.8（2017-09-17）
* 增加GSYBaseActivityDetail抽象类，方便detail模式集成。
* 内部增加一些优化。
* 增加简单滤镜功能支持。
```
1、全局设置
GSYVideoType.setRenderType(GSYVideoType.GLSURFACE);
2、设置滤镜
player.setEffectFilter(new BarrelBlurEffect());
```


### 2.0.7(2017-09-13）

* 优化增加了断网自动续连，需要为http前加上 "ijkhttphook:http://ssss"
* update ijk to 0.8.3
* 增加了demo中seekto精准定位，解决某些视频seek之后从头播放

### 2.0.6(2017-08-31)
* 调整了返回按键显示的问题。
* 修改了全屏可能出现缓冲不消失问题。
* 优化了双击问题。

### 2.0.5(2017-08-26)
* 增加双击暂停开始。
* 增加了SurfaceView的支持:GSYVideoType.setRenderType(GSYVideoType.SURFACE)。
* 优化了触摸问题、内存问题、dismisstime问题。

### 2.0.4(2017-08-08)
* 增加了空播放ui支持。
* 调整了GSYVideoOptionBuilder。
* 修改了已知问题。
* 增加了播放中调整播放速度接口。
```
public void setSpeedPlaying(float speed, boolean soundTouch)
```

### 2.0.3(2017-08-06)
* update ijk to 0.8.2
* fix rtsp 播放问题
* fix 小窗口播放问题
* 调整了部分代码逻辑与结构。

### 2.0.2(2017-07-16)
* 完美实现播放、暂停、前后台切换、画面调整等情况不黑屏不突变，删除coverImageView类。
* 增加了6.0下变调不变速接口
* update ijkPlayer to 0.8.1

### 2.0.1(2017-07-11)
* 优化了TextureView显示
* 修复SampleView的暂停问题


### 2.0.0(2017-07-10)
* 项目结构调整，增加了新的so支持。

### 1.6.9(2017-07-08)

* 修改setup的设置参数。
* 升级修改所有回调接口，回调接口中返回当前播放器。
* 修正播放本地文件错误，会错删文件问题。
* 兼容Appbar中使用，感谢[@loveRose](https://github.com/loveRose)
* 非全屏播放器可获取全屏播放器对象。
```
/**
 * 获取全屏播放器对象
 *
 * @return GSYVideoPlayer 如果没有则返回空。
 */
public GSYVideoPlayer getFullWindowPlayer()
```

### 1.6.8(2017-06-27)
* fix listVideoUtils title错乱问题
* fix setSpeed无法重置的问题
* fix 切换网络无法继续播放问题
* 增加旋转使能后是否跟随系统设置
```
/**
 * 是否跟随系统旋转，false的话，系统禁止旋转也会跟着旋转
 * @param rotateWithSystem 默认true
 */
public void setRotateWithSystem(boolean rotateWithSystem)
```

### 1.6.7(2017-06-16)
* fix bug #265，全屏按返回按键之后的虚拟按键显示问题
* so编译配置增加protocol crypto
* 增加设置触摸显示控制ui的消失时间接口
```
StandardGSYVideoPlayer.java
/**
 * 设置触摸显示控制ui的消失时间
 * @param dismissControlTime 毫秒，默认2500
 */
public void setDismissControlTime(int dismissControlTime)
```
* 调整触摸滑动快进的比例
```
/**
 * 调整触摸滑动快进的比例
 * @param seekRatio 滑动快进的比例，默认1。数值越大，滑动的产生的seek越小
 */
public void setSeekRatio(float seekRatio)
```
* 增加了拉伸填充的配置
```
GSYVideoType.java
//全屏拉伸显示，使用这个属性时，surface_container建议使用FrameLayout
public final static int SCREEN_MATCH_FULL = -4;
```

### 1.6.6(2017-05-24)
* update ijkplayer to 0.8.0
* update videocache to 2.7.0

### 1.6.5(2017-05-05)
* 增加镜像旋转demo SampleVideo
* 修改了循环播放的UI问题
* 修改了本地文件或者已缓存文件，显示进度问题
* 修复了横竖屏的问题
* GSYVideoType增加SCREEN_TYPE_FULL类型，通过按照比例裁减放大视频，达到全屏
* 增加setShowPauseCover接口

```
/**
 * 是否需要加载显示暂停的cover图片
 * 打开状态下，暂停退到后台，再回到前台不会显示黑屏，但可以对某些机型有概率出现OOM
 * 关闭情况下，暂停退到后台，再回到前台显示黑屏
 *
 * @param showPauseCover 默认true
 */
public void setShowPauseCover(boolean showPauseCover)
```

### 1.6.4(2017-04-20)
* update ijk to 0.7.9 (增加了soundTouch，调速后声音变调问题得到解决)
* 修复了可能出现的判空问题，修复了ListGSYVideoPlayer的同步问题
* 修复了可移动小窗口播放结束无法移动的问题

### 1.6.3(2017-04-15)
* 修改了播放器全屏时的选择90度问题
* 修改了播放器可能存在的拉伸问题
* 增加旋转播放画面的demo和库支持

### 1.6.2(2017-04-05)
* 移除无用代码
* 修复了动态播放按键的显示小白点问题
* 增加了 NormalGSYVideoPlayer（使用正常图片做播放按键、系统loading的播放器）
* 增加了动态加载so的方法
* 增加了setIsTouchWigetFull方法，全屏的时候也可以禁止滑动产生的快进，声音，亮度调节逻辑
```
/**
 * 设置自定义so包加载类
 * 需要在instance之前设置
 */
public static void setIjkLibLoader(IjkLibLoader libLoader)
```
```
/**
 * 是否可以全屏滑动界面改变进度，声音等
 * 默认 true
 */
public void setIsTouchWigetFull(boolean isTouchWigetFull)
```
### 1.6.1(2017-03-23)
* setSpeed接口修改为支持播放中设置
* 内存优化
* update ijk to 0.7.8.1
* 增加超时接口 GSYVideoManager
```
/**
 * 是否需要在buffer缓冲时，增加外部超时判断，目前对于刚开始超时还没效果
 *
 * 超时后会走onError接口，播放器通过onPlayError回调出
 *
 * 错误码为 ： BUFFER_TIME_OUT_ERROR = -192
 *
 * 由于onError之后执行GSYVideoPlayer的OnError，如果不想触发错误，
 * 可以重载onError，在super之前拦截处理。
 *
 * public void onError(int what, int extra){
 *     do you want before super and return;
 *     super.onError(what, extra)
 * }
 *
 * @param timeOut          超时时间，毫秒 默认8000
 * @param needTimeOutOther 是否需要延时设置，默认关闭
 */
public void setTimeOut(int timeOut, boolean needTimeOutOther) {
    this.timeOut = timeOut;
    this.needTimeOutOther = needTimeOutOther;
}

```

### 1.6.0 (2017-02-19)
* update ijkplayer to 0.7.7.1。
* 增加了弹幕demo，主要演示如何快速集成弹幕功能。
* 修改了播放时可能出现loading不消失问题。
* 修复了全屏和退出全屏图片显示错误问题。
* 全屏切换按键的图片资源支持自定义。

```
/**
 * 设置右下角 显示切换到全屏 的按键资源
 * 必须在setUp之前设置
 * 不设置使用默认
 */
public void setEnlargeImageRes(int mEnlargeImageRes)


/**
 * 设置右下角 显示退出全屏 的按键资源
 * 必须在setUp之前设置
 * 不设置使用默认
 */
public void setShrinkImageRes(int mShrinkImageRes)

```


### 1.5.9
* update ijkplayer to 0.7.7
* update build.gradle to 2.2.3

### 1.5.8
* 修改了锁定屏幕触摸功能再播放结束后的问题。

### 1.5.7
* change AudioManger get。

### 1.5.6
* 修复了mUrl再error后为空的问题。
* 增加了GSYVideoManager的option配置接口。

```
/**
 * 设置IJK视频的option
 */
public void setOptionModelList(List<VideoOptionModel> optionModelList)
```

### 1.5.5
* update ijk 0.7.6。
* 快播与慢播接口支持M以下。


### 1.5.4
* 增加了静音播放接口。

GSYVideoManager下
可参考：ListNormalAdapter
```
/**
 * 是否需要静音
 */
public void setNeedMute(boolean needMute)
```

### 1.5.3
* 修改了在缓冲的时候，默认loading点击会重置的问题。
* 虚拟按键在弹出的后，过一段时间自动隐藏。

## 1.5.2
* 增加了Error的回调接口。
* 修复了Demo的PlayActivity兼容问题

### 1.5.1
* 全屏滑动弹出虚拟按键会影响进度问题。
* 优化了滑动的弹出dialog。
* 修改了一些问题。

### 1.5.0
* 增加了全屏和普通播放下使用两套布局的支持，增加demo：LandLayoutVideo。
* 修改了DEMO的recyclerView的一个问题。
* 修改了一些bug。
* 增加了WebView滑动demo。

```

/**
 * 如果需要使用到：全屏和普通播放下使用两套布局的支持。
 * 那么重载播放器请记得重载下方构造方法
 */
public XXXXXXXXXX(Context context, Boolean fullFlag) {
    super(context, fullFlag);
}

····

//这个必须配置最上面的构造才能生效
@Override
public int getLayoutId() {
    if (mIfCurrentIsFullscreen) {
        return R.layout.sample_video_land;
    }
    return R.layout.sample_video;
}

```
### 1.4.9
* 增加了连续播放列表的支持 ListGSYVideoPlayer。
* 增加了列表播放的demo  DetailListPlayer。
* 减小了https版本的so的大小。


### 1.4.8
* 锁定屏幕按键增加锁定屏幕旋转功能。
* 锁定屏幕按键增加回调接口。
* 修复了横屏的一个问题。

### 1.4.7
* 修复直接横屏有闪动的问题。
* 修改了流量提示的接口。
* 增加了HTTPS支持。

```
/**
 * 是否需要显示流量提示,默认true
 */
public void setNeedShowWifiTip(boolean needShowWifiTip)
```

### 1.4.6
* 修改了某些虚拟按键手机下，全屏后返回导致界面显示不正的问题。
* 增加测试版CustomGSYVideoPlayer，实现滑动进度条预览效果（测试效果）。
* 修改了出现除以0的的问题，全屏时候调整UI样式无效的情况。
* 注：CustomGSYVideoPlayer目前对已完全缓存的视频，或者本地文件支持好一些，对纯网络视频支持“较”差。

```
/**
 * 如果是需要进度条预览的设置打开，默认关闭
 */
public void setOpenPreView(boolean localFile)
```

### 1.4.5
* 支持切换IJKPlayer和EXOPlayer,不过EXOPlayer后台播放回到前台黑的问题除了seekto无解啊。

GSYVideoManager

```
/**
 * 设置了视频的播放类型
 * GSYVideoType IJKPLAYER = 0 or IJKEXOPLAYER = 1;
 */
public void setVideoType(Context context, int videoType)
```

### 1.4.4

* 调整lib，DEMO中SampleVideo增加了调整清晰度的支持,DEMO借用了jjdxm_ijkplayer的URL。
* 优化了Cache缓存和IJK 缓存之间的显示。


### 1.4.3

* 增加了设置显示比例GSYVideoType。
* DEMO增加SampleVideo，在PlayActivity使用，调节显示比例效果。
* 增加了开启和关闭硬解码的接口GSYVideoType。

GSYVideoType
```
/**
 * 设置显示比例
 */
public static void setShowType(int type)

/**
 * 使能硬解码，播放前设置
 */
public static void enableMediaCodec() {
    MEDIA_CODEC_FLAG = true;
}

/**
 * 关闭硬解码，播放前设置
 */
public static void disableMediaCodec()
```

### 1.4.2

* 修改了暂停画面在对旋转视频/竖屏播放时变形的问题。
* 调整了亮度的灵敏度，优化了亮度调节。

### 1.4.1

* 增加了全屏锁开关，锁定后屏幕点击无效。
* 增加了全局暂停和播放，支援列表状态。
* 修正了亮度调节的问题。

StandardGSYVideoPlayer/ListVideoUtil

```
/**
 * 是否需要全屏锁定屏幕功能
 * 如果单独使用请设置setIfCurrentIsFullscreen为true
 */
public void setNeedLockFull(boolean needLoadFull)
```

GSYVideoManager

```
/**
 * 暂停播放
 */
public static void onPause()

/**
 * 恢复播放
 */
public static void onResume()
```


### 1.4.0 (3.8和3.9难产了)

* 添加了lib封面对复用封面的支持和demo。
* 修复了缓冲进度条；
* 增加了recyclerViewDemo。
* update VideoCache，去除error out put log输出。
* 修正了列表中隐藏虚拟键盘与actionbar的冲突。



### 1.3.7
* 优化了弹出框。
* 优化了暂停的时候(全屏/恢复全屏/退到)会是黑色的问题。
* 解决了暂停的时候拖动进度条问题。


### 1.3.6
* 区分了没有网络和没有wifi的提示。
* 更新了Demo detailPlayer直接旋转全屏。
* 返回正常的详情效果。


### 1.3.5
* 增加了全屏隐藏虚拟按键。
* 修复了缓冲过程中加载动画就停止了。

```
/**
 * 全屏隐藏虚拟按键，默认打开
 */
public void setHideKey(boolean hideKey)
```

### 1.3.4
* 增加了清除默认缓存接口。
* 增加了播放偏移。
* 优化了拖动进度条或者缓存导致播放时间跳动的问题。

GSYVideoManager

```
/**
 * 删除默认所有缓存文件
 */
public static void clearAllDefaultCache(Context context)

/**
 * 删除url对应默认缓存文件
 */
public static void clearDefaultCache(Context context, String url)
```

GSYVideoPlayer

```

/**
 * 清除当前缓存
 */
public void clearCurrentCache()

/**
 * 从哪里开始播放
 * 目前有时候前几秒有跳动问题
 */
public void setSeekOnStart(int seekOnStart)

```

### 1.3.3

* 优化了一些内存泄漏问题。
* 更新了demo。

### 1.3.2

* 解决了因为兼容FragmentActivity导致actionbar隐藏失败问题。

### 1.3.1
* 更新了lastListener的判空问题。

### 1.3.0
* 支持配置缓存路径，添加了ListVideoUtils的一些接口。

正常模式

```
//默认缓存路径方式
holder.gsyVideoPlayer.setUp(url, true , "");

···

//一个列表的视频缓存路径相同
holder.gsyVideoPlayer.setUp(url, true, new File(FileUtils.getTestPath(), ""));

···

//如果一个列表里的缓存路径不同，需要用下方的方式

//避免全屏返回的时候不可用了，只初始化不是当前位置的ui
if (playPosition < 0 || playPosition != position ||
        !GSYVideoManager.instance().getPlayTag().equals(ListNormalAdapter.TAG)) {
    holder.gsyVideoPlayer.initUIState();
}

//如果设置了点击封面可以播放，如果缓存列表路径不一致，还需要设置封面点击
holder.gsyVideoPlayer.setThumbPlay(true);

holder.gsyVideoPlayer.getStartButton().setOnClickListener(new View.OnClickListener() {
    @Override
    public void onClick(View v) {
        //需要切换缓存路径的
        holder.gsyVideoPlayer.setUp(url, true, new File(FileUtils.getTestPath(), ""));
        holder.gsyVideoPlayer.startPlayLogic();
    }
});

holder.gsyVideoPlayer.getThumbImageViewLayout().setOnClickListener(new View.OnClickListener() {
    @Override
    public void onClick(View v) {
        //需要切换缓存路径的
        holder.gsyVideoPlayer.setUp(url, true, new File(FileUtils.getTestPath(), ""));
        holder.gsyVideoPlayer.startPlayLogic();
    }
});
```
ListVideoUtils

```
public void setCachePath(File cachePath)

public void setObjects(Object[] objects)

public void setMapHeadData(Map<String, String> mapHeadData)

```


### 1.2.9

* 增加了下载速度的接口。

```
/**
 * 网络速度
 * 注意，这里如果是开启了缓存，因为读取本地代理，缓存成功后还是存在速度的
 * 再打开已经缓存的本地文件，网络速度才会回0.因为是播放本地文件了
 */
public long getNetSpeed()

/**
 * 网络速度
 * 注意，这里如果是开启了缓存，因为读取本地代理，缓存成功后还是存在速度的
 * 再打开已经缓存的本地文件，网络速度才会回0.因为是播放本地文件了
 */
public String getNetSpeedText()

```

### 1.2.8

* 升级IJKPlayer到0.7.5。
* 增加了改变播放速度(0-2左右的速度)，但只支持6.0以上。

```
/**
 * 播放速度
 */
public void setSpeed(float speed)
```

### 1.2.7
* 修改了循环播放的时候，重新播放不弹出控制UI。
* 修改了FragmentActivity的actionBar问题。


### 1.2.6

* 修正了StandardGSYVideoPlayer的接口全屏回调问题。
* 增加了循环播放的接口。

```

public void setLooping(boolean looping)

```


### 1.2.5

* 增加了新接口，支持直接横屏锁住界面。
* 关闭全屏动画，组合接口使用。

##### GSYVideoPlayer

```
/**
 * 全屏动画
 *
 * @param showFullAnimation 是否使用全屏动画效果
 */
public void setShowFullAnimation(boolean showFullAnimation)

/**
 * 是否开启自动旋转
 */
public void setRotateViewAuto(boolean rotateViewAuto)

/**
 * 一全屏就锁屏横屏，默认false竖屏，可配合setRotateViewAuto使用
 */
public void setLockLand(boolean lockLand)
```

##### ListVideoUtil

```
/**
 * 是否自动旋转
 *
 * @param autoRotation 是否要支持重力旋转
 */
public void setAutoRotation(boolean autoRotation) {
    this.autoRotation = autoRotation;
}

/**
 * 是否全屏就马上横屏
 *
 * @param fullLandFrist 如果是，那么全屏的时候就会切换到横屏
 */
public void setFullLandFrist(boolean fullLandFrist) {
    this.fullLandFrist = fullLandFrist;
}

/**
 * 全屏动画
 *
 * @param showFullAnimation 是否使用全屏动画效果
 */
public void setShowFullAnimation(boolean showFullAnimation) {
    this.showFullAnimation = showFullAnimation;
}
```


### 1.2.4

* 兼容API修改至16,全屏动画兼容全API。


### 1.2.3

*增加了X86类型的依赖，个人可根据爱好在APP的build里面添加自己要的支持类型。

arm64和-86_64的没有加入，如果需要自己添加即可，因为编译最低需要API21

```
android {
···
defaultConfig {
    ···
    ndk {
        //设置支持的SO库架构
        abiFilters 'armeabi', 'armeabi-v7a', 'x86'
    }
}

```


### 1.2.2

*开放了取时长和总时长的接口。
*增加了VideoAllCallBack的准备视频完成的回调onPrepared。

```

 listVideoUtil.getDuration()
 listVideoUtil.getCurrentPositionWhenPlaying();

 GSYVideoPlayer.getDuration()
 GSYVideoPlayer.getCurrentPositionWhenPlaying();

```


### 1.2.1

* 调整了小窗口回调拦截错误的情况。
* 增加了SampleListener在列表小窗口点击关闭的时候更新页面。

```
//小窗口关闭被点击的时候回调处理回复页面
listVideoUtil.setVideoAllCallBack(new SampleListener(){
    @Override
    public void onQuitSmallWidget(String url, Object... objects) {
        super.onQuitSmallWidget(url, objects);
        //大于0说明有播放,//对应的播放列表TAG
        if (listVideoUtil.getPlayPosition() >= 0 && listVideoUtil.getPlayTAG().equals(ListVideoAdapter.TAG)) {
            //当前播放的位置
            int position = listVideoUtil.getPlayPosition();
            //不可视的是时候
            if ((position < firstVisibleItem || position > lastVisibleItem)) {
                //释放掉视频
                listVideoUtil.releaseVideoPlayer();
                listVideoAdapter.notifyDataSetChanged();
            }
        }
    }
});
```

### 1.2.0

* 去除了一些无用的依赖库，升级IJKPlayer到0.7.4。

更容易导入，减少了无用的依赖情况，去除了import的时候需要配置gradle.properties的问题。

### 1.1.9

* 修正了回调接口VideoAllCallBack的回调结果，添加了注释，可以根据需要继承后覆写。

有全屏到非全屏，有小窗口到非小窗口，结束播放错误触摸等等的接口回调，增加了Debuger，可以使能或者关闭调试输出。

### 1.1.8

* 增加了如果Cache文件出现播放异常，就清除缓存文件的处理（预防）。
* StandardGSYVideoPlayer增加了一些UI配置接口。

```
/**
 * 底部进度条-弹出的
 */
public void setBottomShowProgressBarDrawable(Drawable drawable, Drawable thumb)


/**
 * 底部进度条-非弹出
 */
public void setBottomProgressBarDrawable(Drawable drawable)

/**
 * 声音进度条
 */
public void setDialogVolumeProgressBar(Drawable drawable)


/**
 * 中间进度条
 */
public void setDialogProgressBar(Drawable drawable)

/**
 * 中间进度条字体颜色
 */
public void setDialogProgressColor(int highLightColor, int normalColor)

```

### 1.1.7

* 增加了第二种列表 ListVideoUtil可拖动小窗口支持。

```
@Override
public void onScroll(AbsListView view, int firstVisibleItem, int visibleItemCount, int totalItemCount) {
    int lastVisibleItem = firstVisibleItem + visibleItemCount;
    //大于0说明有播放,//对应的播放列表TAG
    if (listVideoUtil.getPlayPosition() >= 0 && listVideoUtil.getPlayTAG().equals(ListVideoAdapter.TAG)) {
        //当前播放的位置
        int position = listVideoUtil.getPlayPosition();
        //不可视的是时候
        if ((position < firstVisibleItem || position > lastVisibleItem)) {
            //如果是小窗口就不需要处理
            if (!listVideoUtil.isSmall()) {
                //小窗口
                int size = CommonUtil.dip2px(ListVideo2Activity.this, 150);
                listVideoUtil.showSmallVideo(new Point(size, size), false, true);
            }
        } else {
            if (listVideoUtil.isSmall()) {
                listVideoUtil.smallVideoToNormal();
            }
        }
    }
}
```

### 1.1.6
* 优化了第二种列表ListVideoUtil的全屏效果，和列表一的全屏效果一致，两种全屏效果增加是否打开关闭接口。

```
/**
 * 全屏动画
 *
 * @param showFullAnimation 是否使用全屏动画效果
 */
public void setShowFullAnimation(boolean showFullAnimation)
```

### 1.1.5

* 优化了一些UI，增加了一些有趣的动画，比如播放按键。
* 推荐这个动画效果[ENViews](https://github.com/codeestX/ENViews)。
* 增加自定义继承模板**SampleExtendsPlayer**，个人建议直接拷贝**StandardGSYVideoPlayer**修改也行。

### 1.1.4
* 优化了第一种列表的全屏动画,5.0以上展开和返回过渡顺畅，支持自动旋转的开启与关闭。
* 修改了全屏下的滑动接口不正常问题，全屏下自动变为滑动的，非全屏可以设置。

```
/**
 * 是否可以滑动界面改变进度，声音等
 */
public void setIsTouchWiget(boolean isTouchWiget)

```


### 1.1.2
* 增加了TAG和position来实现第一种list列表（非ListVideoUtil模式的列表实现）的滑动错位问题。

```

videoList.setOnScrollListener(new AbsListView.OnScrollListener() {
    @Override
    public void onScrollStateChanged(AbsListView view, int scrollState) {
    }

    @Override
    public void onScroll(AbsListView view, int firstVisibleItem, int visibleItemCount, int totalItemCount) {
        int lastVisibleItem = firstVisibleItem + visibleItemCount;
        //大于0说明有播放
        if (GSYVideoManager.instance().getPlayPosition() >= 0) {
            //当前播放的位置
            int position = GSYVideoManager.instance().getPlayPosition();
            //对应的播放列表TAG
            if (GSYVideoManager.instance().getPlayTag().equals(ListNormalAdapter.TAG)
                    && (position < firstVisibleItem || position > lastVisibleItem)) {
                //如果滑出去了上面和下面就是否，和今日头条一样
                GSYVideoPlayer.releaseAllVideos();
                listNormalAdapter.notifyDataSetChanged();
            }
        }
    }
});

····

holder.gsyVideoPlayer.setPlayTag(TAG);
holder.gsyVideoPlayer.setPlayPosition(position);

```

### 1.1.1
* 增加了ListVideoUtil全屏是否显示横屏，全屏是否自动旋转。
* 增加了ListVideoUtils隐藏状态栏和title的接口。
