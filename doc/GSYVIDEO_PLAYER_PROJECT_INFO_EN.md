# GSYVideoPlayer 17

[中文](GSYVIDEO_PLAYER_PROJECT_INFO.md) · [Project](../README.md) · [API and examples](GSYVIDEO_PLAYER_PROJECT_INFO_EN.md)

A `PlaybackController` keeps one queue, playback intent and audio focus together. The screen and output can change while playback stays in the same session.

> **17.0.0 is upcoming and includes breaking changes.** Keep your existing repository and coordinates. Update the aggregate version after publication. Check the [migration guide](MIGRATION_17_EN.md) for retired ABIs, cast dependencies and GIF transparency. [Release notes](UPDATE_VERSION_EN.md#v17)

| Channel | Use after publication |
| --- | --- |
| [Maven Central](DEPENDENCIES_EN.md) | `io.github.carguo:gsyvideoplayer:17.0.0` |
| [GitHub Packages](DEPENDENCIES_EN.md#github-packages) | `com.shuyu:gsyvideoplayer:17.0.0` with `read:packages` |
| [JitPack](DEPENDENCIES_EN.md#jitpack) | `com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer:v17.0.0` once the tag build succeeds |

## Choose a task

| Goal | Guide |
| --- | --- |
| Play the first video | [View](DEPENDENCIES_EN.md) · [Native Compose](COMPOSE_USE_EN.md) · [Standard widget](WIDGET_EN.md) |
| Pick or implement an engine | [Engines and protocols](ENGINES_17_EN.md) · [Architecture](ARCHITECTURE_EN.md) · [Extensions](EXTENSIONS_EN.md) |
| Build a screen | [Short videos](SHORT_VIDEO_EN.md) · [Ads, timed comments and GL](EFFECTS_EN.md) · [Casting](CAST_TEST_PLAYBOOK_EN.md) |
| Keep playback state consistent | [Commands and queues](USE_EN.md) · [Events and state](EVENTS_EN.md) · [Windows and multiple players](WINDOWS_EN.md) |
| Reduce repeated transfers | [Caching, offline playback and account isolation](CACHE_EN.md) |
| Upgrade or verify | [Migration](MIGRATION_17_EN.md) · [Demo index](DEMO_COVERAGE_17_EN.md) · [Device tests](DEVELOPMENT_EN.md) |

## Three examples to run

| View | Compose | Feed |
| --- | --- | --- |
| [![View playing a local video](../img/readme/v17-view.webp)](../img/readme/v17-view.webp) | [![Compose player](../img/readme/v17-compose.webp)](../img/readme/v17-compose.webp) | [![Vertical feed](../img/readme/v17-feed.webp)](../img/readme/v17-feed.webp) |

Screenshots come from a physical phone. The feed ships with local clips. Test network policy and vendor authorization separately.

## Maintenance

[Native builds](BUILD_SO_EN.md) · [IJK decoders](DECODERS_EN.md) · [Regression scenarios](REGRESSION_17_EN.md) · [Changelog](UPDATE_VERSION_EN.md) · [Troubleshooting](QUESTION_EN.md)
