# Commands and queues

[中文](USE.md) · [Project](../README.md) · [API and examples](GSYVIDEO_PLAYER_PROJECT_INFO_EN.md)

## Main-thread operations

Read and mutate `PlaybackController` on main. Run network resolution, file access and offline inspections on workers. `setItems` takes a nonempty queue followed by its initial index.

```java
PlaybackItem first = new PlaybackItem("a", firstUrl);
PlaybackItem second = new PlaybackItem("b", secondUrl);
session.setItems(java.util.Arrays.asList(first, second), 0);
session.play();
session.select(1);
if (session.state().can(PlaybackController.Command.SEEK)) {
    session.seekTo(6_000L);
}
```

| Operation | Behavior |
| --- | --- |
| `setMediaItem(item)` | Replace the entire queue with one request |
| `setItems(items, index)` | Replace and select atomically. Invalid input leaves playback intact |
| `select(index)` | Switch to an item. Reselecting a healthy, unfinished current item is a no-op |
| `append(items)` | Append entries to the existing queue |
| `pause()` / `play()` | Change user intent. Playing after failure or completion creates a fresh selection |
| `stop()` | Cancel the attempt and candidate. A later `play()` selects from the retained queue |
| `close()` | End the session, releasing its engine and extensions |

## Request identity

Use `PlaybackItem.Builder(id, url)` for headers, format hints, looping, cache directory and live status. Create a new request when credentials, rendition, account or version changes. Equal IDs alone cannot establish media ownership.

Mark live items explicitly with `live(true)`. In large lists, call `select` only after the page settles. See [FeedEngineFactory](SHORT_VIDEO_EN.md) for predictive loading.

[State fields](EVENTS_EN.md) · [Window handoff](WINDOWS_EN.md)

## Upgrade existing screens

1. **Aggregate and builder**　Keep your [distribution channel](DEPENDENCIES_EN.md) and XML layout. Configure the player before calling `startPlayLogic()`. Check item identity and position when recycling list rows. The standard widget owns its title, thumbnail, gestures and fullscreen actions.
2. **Shared manager**　Choose defaults with `PlayerFactory` and `CacheFactory` before first use. For a single manager, use `setPlaybackFactories(...)`. Pass complete request headers per item and respect the manager thread contract when implementing a custom player.
3. **Independent sessions**　Use `setEngineFactory` for a widget-owned session or `setController` to borrow an existing one. Transfer one controller across list, detail and picture-in-picture. Its owner calls `close()` when the session ends.

```java
StandardGSYVideoPlayer player = findViewById(R.id.video);
new GSYVideoOptionBuilder()
    .setUrl(url)
    .setVideoTitle(title)
    .setCacheWithPlay(true)
    .setIsTouchWiget(true)
    .setNeedLockFull(true)
    .build(player);
player.startPlayLogic();
```

For Media3 VOD with the aggregate, configure the following pair before preparing the widget. Switch back to `ProxyCacheManager` for System or IJK. For guaranteed offline access, verify download and disconnected playback using the [cache guide](CACHE_EN.md).

```java
PlayerFactory.setPlayManager(Exo2PlayerManager.class);
CacheFactory.setCacheManager(ExoPlayerCacheManager.class);
```

[Fullscreen and lifecycle](WIDGET_EN.md) · [Compose entry points](COMPOSE_USE_EN.md) · [Autoplay and detail](../app/src/main/java/com/example/gsyvideoplayer/session/ListDetailActivity.kt) · [Display and decoding](DISPLAY_EN.md)
