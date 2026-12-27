# Manager and session ownership

[中文](MANAGER_API.md) · [Project](../README.md) · [API and examples](GSYVIDEO_PLAYER_PROJECT_INFO_EN.md)

## Determine who created playback

A new screen can own `PlaybackController` directly or access a controller created by the standard widget through `getController()`. Each session has its own queue, listeners, output and focus policy. Closing one screen must leave other sessions intact.

Existing integrations may use the shared `GSYVideoManager.instance()` entry. Verify the scope of `onPause()`, `onResume()` and `releaseAllVideos()` against the object bound to that entry. Do not treat these calls as broadcasts to all independent sessions. Use a separate controller for each concurrent stream and release it individually.

| Task | Session operation |
| --- | --- |
| User pause and resume | `session.pause()`, `session.play()` |
| Activity backgrounding | Let `PlayerView` or `Player` relinquish foreground ownership |
| Current position | `session.getCurrentPosition()` |
| Replace content | `session.setMediaItem(item)` |
| End the session | `session.close()` |

Exercise two concurrent players in one process. Replace the first source, exit fullscreen and release it, then check progress and events from the other session.

[Commands and queues](USE_EN.md) · [Migration](MIGRATION_17_EN.md)
