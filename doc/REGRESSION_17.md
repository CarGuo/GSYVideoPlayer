# 17 回归场景与验收证据

[English](REGRESSION_17_EN.md) · [文档目录](GSYVIDEO_PLAYER_PROJECT_INFO.md)

下表按风险列出可执行入口。单测、真机脚本和人工验收解决不同问题。此页不以文件存在或测试数量作为通过结论。

| 风险 | 可执行入口 | 必查结果 |
| --- | --- | --- |
| 现有 Java 调用方 | [Builder](../gsyVideoPlayer-java/src/test/java/com/shuyu/gsyvideoplayer/BuilderContractTest.java) · [窗口交接](../gsyVideoPlayer-java/src/test/java/com/shuyu/gsyvideoplayer/LegacyWindowHandoffTest.java) · [View 实测](JAVA_TEST_PLAYBOOK.md) | 保留现有配置、回调和跨窗口的暂停意图 |
| Compose | [控制器](../gsyVideoPlayer-compose/src/test/java/com/shuyu/gsyvideoplayer/compose/native_/ControllerSessionTest.kt) · [输出归属](../gsyVideoPlayer-compose/src/test/java/com/shuyu/gsyvideoplayer/render/view/OutputOwnershipTest.kt) · [真机步骤](COMPOSE_TEST_PLAYBOOK.md) | 重组不重新起播，旧输出销毁不影响当前画面 |
| IJK 起播 | [原生判断](../tests/verify-ijk-priming.py) · [测试信号](VIDEO_URLS.md) | 切换 SoundTouch、定位和切轨后进度持续推进 |
| 选择与生命周期 | [PlaybackController](../gsyVideoPlayer-core/src/test/java/com/shuyu/gsyvideoplayer/core/PlaybackControllerTest.java) · [NativePlaybackEngine](../gsyVideoPlayer-core/src/test/java/com/shuyu/gsyvideoplayer/core/engine/NativePlaybackEngineTest.java) | 旧回调被隔离，超时和关闭后不会重新启动 |
| 竖屏 HEVC 定位 | [竖滑实测](../tests/verify-feed.py) · [本地片源](../app/src/main/res/raw/test5.mp4) | 切换内核后恢复进度，第一帧必须出现有效画面。替换视频时核对 MP4 同步样本表与实际关键帧，错误标记会让解码器从缺少参考帧的位置起播 |
| 竖滑与资源限制 | [FeedEngineFactory](../gsyVideoPlayer-core/src/test/java/com/shuyu/gsyvideoplayer/core/FeedEngineFactoryTest.java) · [FeedPolicy](../app/src/test/java/com/example/gsyvideoplayer/compose/host/FeedPolicyTest.kt) | 候选只保留一个，禁用时释放，反向滑动保持正确画面 |
| 输出、广告、弹幕 | [PlayerView](../gsyVideoPlayer-ui/src/test/java/com/shuyu/gsyvideoplayer/ui/PlayerViewTest.java) · [AdSchedule](../gsyVideoPlayer-ui/src/test/java/com/shuyu/gsyvideoplayer/ui/AdScheduleTest.java) | 旧窗口退出不影响新画面，广告失败回正片，弹幕跟随暂停和定位 |
| 内核适配 | [IjkPlaybackEngine](../gsyVideoPlayer-ijk/src/test/java/com/shuyu/gsyvideoplayer/ijk/IjkPlaybackEngineTest.java) · [SystemPlaybackEngine](../gsyVideoPlayer-system/src/test/java/com/shuyu/gsyvideoplayer/system/SystemPlaybackEngineTest.java) · [AliPlaybackEngine](../gsyVideoPlayer-ali/src/test/java/com/shuyu/gsyvideoplayer/ali/AliPlaybackEngineTest.java) · [Media3Engine](../gsyVideoPlayer-media3/src/test/java/com/shuyu/gsyvideoplayer/media3/Media3EngineTest.java) | 检查定位、命令可用性、轨道变化与释放 |
| 网络与隔离 | [LocalOrigin](../gsyVideoPlayer-proxy_cache/src/test/java/com/danikula/videocache/LocalOriginTest.java) · [ProxyContracts](../gsyVideoPlayer-proxy_cache/src/test/java/com/danikula/videocache/ProxyContractsTest.java) · [ProxyPlaybackSourceResolver](../gsyVideoPlayer-proxy_cache/src/test/java/com/shuyu/gsyvideoplayer/proxy/ProxyPlaybackSourceResolverTest.java) | 请求头隔离、范围响应、短读、关闭与代理资源回收 |
| 流缓存与离线 | [PlaybackCacheRouting](../gsyVideoPlayer-media3/src/test/java/com/shuyu/gsyvideoplayer/media3/PlaybackCacheRoutingTest.java) · [CacheIntegrity](../gsyVideoPlayer-media3/src/test/java/com/shuyu/gsyvideoplayer/media3/CacheIntegrityTest.java) | 缺失媒体禁止回源，失败不应误报可离线 |
| 无后缀清单的下载与删除 | [Media3OfflineStore](../gsyVideoPlayer-media3/src/test/java/com/shuyu/gsyvideoplayer/media3/Media3OfflineStoreTest.java) | 同地址 HLS、DASH 双向验证。拒绝类型冲突的下载和删除，保留原记录与分片。同类型的 MIME 和扩展名可互认，正常删除无需回源 |
| 投屏路由 | [CastRoute](../gsyVideoPlayer-cast/src/test/java/com/shuyu/gsyvideoplayer/cast/CastRouteTest.java) · [JupnpDlnaSession](../gsyVideoPlayer-cast/src/test/java/com/shuyu/gsyvideoplayer/cast/dlna/JupnpDlnaSessionTest.java) · [JupnpDiscovery](../gsyVideoPlayer-cast/src/test/java/com/shuyu/gsyvideoplayer/cast/dlna/JupnpDiscoveryTest.java) | 回切后确认单一发声方，异常明确可观察 |
| 列表与窗口 | [LibraryPolicy](../app/src/test/java/com/example/gsyvideoplayer/session/library/LibraryPolicyTest.kt) | 切换剧集和展示方式时保留正确选择 |
| 列表、工具箱与双 Compose 入口 | [停稳选片](../app/src/test/java/com/example/gsyvideoplayer/session/ListDetailActivityTest.kt) · [示例检查](../tests/verify-showcase.py) | 详情和画中画沿用原选择，两个 Compose 入口可见画面，核实字幕、滤镜像素及实际导出的帧 |
| IJK、系统和 Ali 音频输出 | [真机音频检查](../tests/r8-consumer/run-audio.py) | 两条音轨均需验证测试进程的 AudioFlinger 消费帧数。缺少授权或系统未提供计数时不得标为通过 |
| Media3 音频输出 | [播放实验应用](../tests/r8-consumer/run-audio.py) | 非零 PCM、1 秒和 0.5 秒脉冲、静音、增益变化以及 AudioTrack 播放头持续前进 |

## 设备证据

- [独立 R8 应用](../tests/session-consumer/README.md)逐个内核跑协议、直播和离线场景。[共享探针](../tests/session-consumer/src/shared/java/com/shuyu/gsy/sessioncheck/SessionProbeActivity.java)检查可见画面、真实进度、暂停定位、倍速、选轨和重播。
- [Demo 脚本](DEVELOPMENT.md)通过实际控件操作，保留内核、场景和结果。投屏发现不能替代电视端的播放与停止确认。实际折叠、展开和 16 KiB 页需匹配设备。
- [API 迁移](MIGRATION_17.md)要求检查公开签名与继承。再编译并实际运行调用方，尤其是自定义组件和反射调用。
- [性能基线](review-v15/VALIDATION.md)将首帧、拖动和画面交接分别统计。只运行一次时不报告 P95。
