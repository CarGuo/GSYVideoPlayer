# Display, output and decoding

[中文](DISPLAY.md) · [Project](../README.md) · [API and examples](GSYVIDEO_PLAYER_PROJECT_INFO_EN.md)

## Configure each concern at its owner

| Goal | Session or UI entry |
| --- | --- |
| Preserve aspect ratio | The container sets layout bounds. The player fits the video using its reported dimensions |
| Direct output | `player.setVideoOutput(VideoOutput.DIRECT)` |
| Change filters | Update the same `GlVideoOutput` instance's `filter` without reopening media |
| Request decoder preference | Use a factory appropriate for the [selected engine](ENGINES_17_EN.md) |
| Cache and live settings | Configure each `PlaybackItem.Builder` |

For applications using `GSYVideoType`, inventory calls to `getShowType()`, `getRenderType()` and `isMediaCodec()`. These static values cannot express different choices for concurrent sessions. Configure each new screen's widgets and factories individually. Verify decoder use independently of static flags.

Test two windows concurrently, one with direct output and one with a filter. Switching effects should leave the other session's position intact.

[Custom outputs](EXTENSIONS_EN.md) · [Filter example](EFFECTS_EN.md)
