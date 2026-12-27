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

## Aspect ratio and transforms in existing widgets

[MeasureHelper](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/utils/MeasureHelper.java) resolves [GSYVideoType](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/utils/GSYVideoType.java) against video dimensions, sample aspect ratio, rotation and layout constraints. Call `changeTextureViewShowType()` on the active player after changing the ratio.

| Goal | Argument to `setShowType` |
| --- | --- |
| Fit the whole picture at its original ratio | `SCREEN_TYPE_DEFAULT` |
| Specify a ratio | `SCREEN_TYPE_16_9`, `SCREEN_TYPE_4_3` or `SCREEN_TYPE_18_9` |
| Fill while preserving the ratio, allowing crop | `SCREEN_TYPE_FULL` |
| Match the container, allowing stretch | `SCREEN_MATCH_FULL` |
| Custom ratio | Call `setScreenScaleRatio(width / (float) height)` with positive dimensions, then select `SCREEN_TYPE_CUSTOM` |

The standard widget delegates sizing to its built-in renderer. For a custom `PlayerView` output that measures its own content, call `setFitContent(false)` to give it the full viewport. Call `setFitContent(true)` to restore the default fit when switching back to direct output.

### Mirroring, rotation and blur

This Java example mirrors the standard widget’s GL picture while leaving text and controls untouched. Check existing rotation metadata before composing a rotation with the mirror transform.

```java
float[] matrix = new float[16];
android.opengl.Matrix.setIdentityM(matrix, 0);
android.opengl.Matrix.scaleM(matrix, 0, -1f, 1f, 1f);
player.setMatrixGL(matrix);
```

[ToolkitEffects](../app/src/main/java/com/example/gsyvideoplayer/session/ToolkitEffects.kt) shows single-pass shaders and multi-pass rendering. [GaussianBlurMultiPassEffect](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/render/effect/GaussianBlurMultiPassEffect.java) applies horizontal and vertical blur in sequence. For a blurred background, keep the foreground sharp on a separate layer. Recreate textures for the current GL context after a window handoff.

[Custom outputs](EXTENSIONS_EN.md) · [Filter example](EFFECTS_EN.md)
