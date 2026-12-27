# Keeping a picture during handoff

[中文](KEEP_LAST_FRAME.md) · [Guides](GSYVIDEO_PLAYER_PROJECT_INFO_EN.md)

A vertical feed needs a placeholder until the next picture arrives. The Demo's [ShortFeedPlayback](../app/src/main/java/com/example/gsyvideoplayer/compose/host/ShortFeedPlayback.kt) tracks selection and visible output. [FeedOutput](../app/src/main/java/com/example/gsyvideoplayer/compose/host/FeedOutput.kt) manages each page's texture.

1. Prepare an authorized cover on a worker. Discard old imagery when account, item or permission changes.
2. Update selection and output when the page settles. Match callbacks to the item, selection sequence and target.
3. Wait for a texture update before removing the cover. `ready` and a warm handoff can both precede the first frame.
4. Detach output in the background and preserve pause intent. Close the controller and dispose covers and subscriptions when the host ends.

The page owns its placeholder. A released Surface cannot guarantee retention of the last frame. For saved screenshots separately check output type, content rights and the write result.
