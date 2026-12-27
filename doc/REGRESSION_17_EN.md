# 17 regression scenarios and evidence

[中文](REGRESSION_17.md) · [Guides](GSYVIDEO_PLAYER_PROJECT_INFO_EN.md)

The table maps risks to runnable checks. Unit tests, device scripts and hands-on checks cover different risks. File presence and test counts cannot establish a pass.

| Risk | Runnable checks | Required observations |
| --- | --- | --- |
| Existing Java callers | [Builder](../gsyVideoPlayer-java/src/test/java/com/shuyu/gsyvideoplayer/BuilderContractTest.java) · [Window handoff](../gsyVideoPlayer-java/src/test/java/com/shuyu/gsyvideoplayer/LegacyWindowHandoffTest.java) · [View tests](JAVA_TEST_PLAYBOOK.md#en) | Keep existing setup, callbacks and pause intent across window changes |
| Compose | [Controller](../gsyVideoPlayer-compose/src/test/java/com/shuyu/gsyvideoplayer/compose/native_/ControllerSessionTest.kt) · [Output ownership](../gsyVideoPlayer-compose/src/test/java/com/shuyu/gsyvideoplayer/render/view/OutputOwnershipTest.kt) · [Device tests](COMPOSE_TEST_PLAYBOOK.md#en) | Recomposition must not restart playback. Old output disposal must leave the active picture intact |
| IJK startup | [Native priming](../tests/verify-ijk-priming.py) · [Test signals](VIDEO_URLS.md#en) | Verify continued progress after a SoundTouch change, seek and audio track switch |
| Selection and lifecycle | [PlaybackController](../gsyVideoPlayer-core/src/test/java/com/shuyu/gsyvideoplayer/core/PlaybackControllerTest.java) · [NativePlaybackEngine](../gsyVideoPlayer-core/src/test/java/com/shuyu/gsyvideoplayer/core/engine/NativePlaybackEngineTest.java) | Stale events cannot restart a retired or timed-out selection |
| Feed and resource limits | [FeedEngineFactory](../gsyVideoPlayer-core/src/test/java/com/shuyu/gsyvideoplayer/core/FeedEngineFactoryTest.java) · [FeedPolicy](../app/src/test/java/com/example/gsyvideoplayer/compose/host/FeedPolicyTest.kt) | Only one candidate is retained and disabling preload releases it. Reversal shows the selected page |
| Outputs, ads and comments | [PlayerView](../gsyVideoPlayer-ui/src/test/java/com/shuyu/gsyvideoplayer/ui/PlayerViewTest.java) · [AdSchedule](../gsyVideoPlayer-ui/src/test/java/com/shuyu/gsyvideoplayer/ui/AdScheduleTest.java) | Safe window handoff, content restoration on ad failure, paused and sought comments |
| Engine contracts | [IjkPlaybackEngine](../gsyVideoPlayer-ijk/src/test/java/com/shuyu/gsyvideoplayer/ijk/IjkPlaybackEngineTest.java) · [SystemPlaybackEngine](../gsyVideoPlayer-system/src/test/java/com/shuyu/gsyvideoplayer/system/SystemPlaybackEngineTest.java) · [AliPlaybackEngine](../gsyVideoPlayer-ali/src/test/java/com/shuyu/gsyvideoplayer/ali/AliPlaybackEngineTest.java) · [Media3Engine](../gsyVideoPlayer-media3/src/test/java/com/shuyu/gsyvideoplayer/media3/Media3EngineTest.java) | Check seeking, command availability, track changes and release |
| Network and isolation | [LocalOrigin](../gsyVideoPlayer-proxy_cache/src/test/java/com/danikula/videocache/LocalOriginTest.java) · [ProxyContracts](../gsyVideoPlayer-proxy_cache/src/test/java/com/danikula/videocache/ProxyContractsTest.java) · [ProxyPlaybackSourceResolver](../gsyVideoPlayer-proxy_cache/src/test/java/com/shuyu/gsyvideoplayer/proxy/ProxyPlaybackSourceResolverTest.java) | Header isolation, ranges, short reads, shutdown and lease cleanup |
| Streaming and offline | [PlaybackCacheRouting](../gsyVideoPlayer-media3/src/test/java/com/shuyu/gsyvideoplayer/media3/PlaybackCacheRoutingTest.java) · [CacheIntegrity](../gsyVideoPlayer-media3/src/test/java/com/shuyu/gsyvideoplayer/media3/CacheIntegrityTest.java) | No upstream request for missing offline data. Failures cannot certify a download |
| Casting | [CastRoute](../gsyVideoPlayer-cast/src/test/java/com/shuyu/gsyvideoplayer/cast/CastRouteTest.java) · [JupnpDlnaSession](../gsyVideoPlayer-cast/src/test/java/com/shuyu/gsyvideoplayer/cast/dlna/JupnpDlnaSessionTest.java) · [JupnpDiscovery](../gsyVideoPlayer-cast/src/test/java/com/shuyu/gsyvideoplayer/cast/dlna/JupnpDiscoveryTest.java) | Safe return and observable failures. Check the actual audio owner separately |
| Lists and windows | [LibraryPolicy](../app/src/test/java/com/example/gsyvideoplayer/session/library/LibraryPolicyTest.kt) | Keep the correct item while changing episode or layout |
| List navigation, toolkit and Compose widgets | [Autoplay rules](../app/src/test/java/com/example/gsyvideoplayer/session/ListDetailActivityTest.kt) · [Demo checks](../tests/verify-showcase.py) | Same selection across detail and PiP, real output from both Compose entry points, captions, filter pixels and distinct exported frames |
| Media3 audio output | [Playback Lab](../tests/r8-consumer/run-audio.py) | Nonzero PCM with 1 s and 0.5 s pulse spacing, mute, gain changes and advancing AudioTrack heads |

## Device evidence

- Run protocol, live and offline cases per engine in the [isolated R8 host](../tests/session-consumer/README.md). Its [shared probe](../tests/session-consumer/src/shared/java/com/shuyu/gsy/sessioncheck/SessionProbeActivity.java) checks visible video, progress, paused seeking, speed, tracks and replay.
- The [Demo scripts](DEVELOPMENT_EN.md) exercise UI and report engine, scenario and result. Discovery alone cannot validate playback and confirmed stop on a TV. Actual hinge transitions and 16 KiB page tests require suitable hardware.
- [API migration](MIGRATION_17_EN.md) checks public signatures and inheritance. Also compile and run consumer code, particularly custom views and reflective calls.
- Separate first-frame, seek and handoff measurements. A single run cannot support a P95 conclusion.
