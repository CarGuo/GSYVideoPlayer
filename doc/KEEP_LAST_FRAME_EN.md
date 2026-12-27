# Keeping a picture during handoff

[中文](KEEP_LAST_FRAME.md) · [Guides](GSYVIDEO_PLAYER_PROJECT_INFO_EN.md)

A vertical feed needs a placeholder until the next picture arrives. The Demo's [ShortFeedPlayback](../app/src/main/java/com/example/gsyvideoplayer/compose/host/ShortFeedPlayback.kt) tracks selection and visible output. [FeedOutput](../app/src/main/java/com/example/gsyvideoplayer/compose/host/FeedOutput.kt) manages each page's texture.

1. Prepare an authorized cover on a worker. Discard old imagery when account, item or permission changes.
2. Update selection and output when the page settles. Match callbacks to the item, selection sequence and target.
3. Wait for a texture update before removing the cover. `ready` and a warm handoff can both precede the first frame.
4. Detach output in the background and preserve pause intent. Close the controller and dispose covers and subscriptions when the host ends.

The page owns its placeholder. A released Surface cannot guarantee retention of the last frame. For saved screenshots separately check output type, content rights and the write result.

## Natural completion and temporary pauses

The [version 16 demo](https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/doc/KEEP_LAST_FRAME.md) implemented `KeepLastFrameVideo` in the example app. In 17, choose what appears on completion in the presentation layer.

| Event | Presentation |
| --- | --- |
| VOD ends naturally | Observe `state.ended` for the selected item. Keep the current output attached or show an authorized final image prepared in advance |
| Pause | Retain the session and output. `setShowPauseCover` on a standard widget concerns the pause screen only |
| Error, explicit stop, source change or release | Clear the old placeholder and callbacks. Show retry controls, the cover or an empty layout as appropriate |
| Window handoff | Carry the presentation policy to the current overlay. If a playlist already advanced, discard the previous item's final image |

For a still image, see the [capture demo](../app/src/main/java/com/example/gsyvideoplayer/session/ToolkitActivity.kt). Request the capture while a valid picture is still available, then confirm the item and window again in the callback.
