# Windows, lists and multiple sessions

[中文](WINDOWS.md) · [Project](../README.md) · [API and examples](GSYVIDEO_PLAYER_PROJECT_INFO_EN.md)

## Move the same item between windows

The caller owns the session bound to `PlayerView`. Pass the same controller to the new fullscreen, inline or compact view before unbinding the old one. Only the final owner closes the session.

```java
fullscreenView.setController(session);
inlineView.setController(null);
// Return to the inline view
inlineView.setController(session);
fullscreenView.setController(null);
```

When providing your own target, use `setSurface` and `detachSurface(previous)`. Each host calls `setForeground(owner, visible)` with its own identity. A retiring window must never clear the new window's output unconditionally.

## Run multiple videos

- A list typically uses one foreground session. Select the chosen item and unbind each recycled row's own output.
- For concurrent pictures create two controllers and provide each a valid target. Designate an audible session before requesting exclusive focus. Handle decoder limits on resource-constrained devices.
- Keep the session through picture-in-picture, fold changes and rotation when possible. Restore the media, mute state, position and pause intent when recreation is necessary. Verify system picture-in-picture and hinge layouts on suitable hardware.
- The TV example maps direction keys to episode changes and seeking, with the center key for playback. The web example routes page actions to the host controller.

[Fullscreen widget](WIDGET_EN.md) · [Demo screens](DEMO_COVERAGE_17_EN.md)
