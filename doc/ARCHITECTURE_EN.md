# Playback architecture

[中文](ARCHITECTURE.md) · [Project](../README.md) · [API and examples](GSYVIDEO_PLAYER_PROJECT_INFO_EN.md)

## Who owns playback?

```mermaid
flowchart TD
    A[PlayerView] --> C[PlaybackController]
    B[Compose Player] --> C
    V[GSYVideoManager] --> C
    C --> D[PlaybackEngine]
    C --> E[AdSchedule]
    C --> F[CastRoute]
    D --> G[Media3Engine]
    D --> H[NativePlaybackEngine]
    H --> I[System]
    H --> J[IJK]
    H --> K[AliPlayer]
    D --> M[ManagerPlaybackEngine]
    M --> H
    M --> P[IPlayerManager]
```

1. The screen owns the controller. View or Compose manages input and video. A recycled list row returns only its own output.
2. `core` owns the queue, selection sequence, focus, errors, timeouts, visibility and commands. `PlaybackEngine.Factory` supplies the engine when a session starts.
3. System, IJK and Ali use `NativePlaybackEngine` for asynchronous drivers. Media3 implements `PreloadingEngine` and manages its own media sources. The same controller and controls work with each engine.
4. Ads use the session timeline. `CastRoute` attaches to the session, comments read its media clock and the GL renderer owns the texture path.

## What happens during a window handoff?

```mermaid
sequenceDiagram
    participant A as Inline
    participant C as PlaybackController
    participant B as Fullscreen
    participant E as PlaybackEngine
    A->>C: setSurface(A)
    C->>E: setSurface(A)
    B->>C: setForeground(B, true)
    B->>C: setSurface(B)
    C->>E: setSurface(B)
    A->>C: detachSurface(A)
    A->>C: setForeground(A, false)
    Note over C,E: Keep B active
```

The incoming window claims the foreground and supplies a valid Surface. The retiring window returns its original owner token and Surface. Late cleanup cannot displace the new window. Expect `selection` to change on a new selection, source replacement or replay.

## Dependencies

`GSYVideoBaseManager` adapts manager calls to the same controller contract. `base` provides public interface types. `java` and `compose` supply higher-level widgets. Screens using `ui` or `ui-compose` directly can omit both widget modules.

The core contract has no IJK, Media3, AliPlayer, jUPnP or Compose dependency. `ui-compose` can share a custom output through `VideoSurface`. The aggregate combines Media3, System, IJK, the standard widget and native libraries. It also exports the public `exo_player2` adapter. Regular Media3 sessions call `Media3Engine` directly. Add Ali, Compose and DLNA individually.

## Module combinations

Arrows show key dependencies. Both `ui` and `ui-compose` leave engine selection to the caller. Only hosts opting into `cast` receive its discovery and networking dependencies.

```mermaid
flowchart TD
    A[ui-compose] --> B[ui]
    B --> C[core]
    D[media3] --> C
    D --> E[rtmp]
    F[system] --> G[proxy_cache]
    H[ijk] --> G
    I[ali] --> G
    G --> C
    J[cast] --> C
```

[Extension contract](EXTENSIONS_EN.md) · [Cache routing](CACHE_EN.md) · [Feed preparation](SHORT_VIDEO_EN.md)

## From the 16 manager to the 17 controller

| Concern | 16 | 17 |
| --- | --- | --- |
| Intent and state | The shared manager retains requests, listeners and window state | `PlaybackController` owns the queue, intent, focus and selection. Widgets and standalone UI bind sessions |
| Engines | `IPlayerManager` adapts player APIs | New engines implement `PlaybackEngine`. Existing plugins use `ManagerPlaybackEngine` to reach the same controller |
| Concurrent playback | Ownership follows the manager instance and listener | One controller per stream. Foreground claims are independent until the last host leaves |
| Cache and preload | Managers choose a streaming cache | [Preloading](SHORT_VIDEO_EN.md), streaming cache and [persistent downloads](CACHE_EN.md) have separate lifetimes. Existing cache plugins still work |
| Extensions | Custom widgets and managers often own feature logic | [Capabilities and extensions](EXTENSIONS_EN.md) provide optional track and cast support. `VideoOutput` owns the image |

Video screens wait for a valid output by default. For audio-only playback or to survive temporary output loss, call `session.setSurfaceRequired(false)` before selecting the item. Foreground and audio focus rules still apply. For custom GL output, release resources in the callback to `detachSurface(surface, onDetached)`. Asynchronous engines implement `whenOutputDetached`.
