# Migrate from 15 or 16 to 17.0.0

[中文](MIGRATION_17.md) · [Project](../README.md) · [API and examples](GSYVIDEO_PLAYER_PROJECT_INFO_EN.md)

> **17.0.0 is a breaking update, currently available as source.** If you already use the aggregate, keep your repository, group ID, artifact names and existing screens. Once 17.0.0 is published on your channel, change only the version. Check the exceptions below before rolling out.

[17 changelog](UPDATE_VERSION_EN.md#v17) · [Additional changes when upgrading from 15](UPDATE_VERSION_EN.md#v16) · [Dependency guide](DEPENDENCIES_EN.md)

## Existing apps can keep their dependencies

For an app using the Maven Central aggregate, the only change to this line after publication is the version number.

```diff
- implementation 'io.github.carguo:gsyvideoplayer:16.0.0'
+ implementation 'io.github.carguo:gsyvideoplayer:17.0.0'
```

If you manage versions in a Gradle property or version catalog, update that value once. Keep any existing Compose, Exo2, AliPlayer and cast modules at the same GSY version. GitHub Packages and JitPack users should retain their current coordinates and version or tag format. Check availability on your channel before upgrading.

`StandardGSYVideoPlayer`, `GSYVideoOptionBuilder` and `rememberGSYPlayerController()` continue to work through the new playback core. Independent sessions are optional.

## Check the exceptions

| Existing integration | What changes in 17 |
| --- | --- |
| Standard widgets imported through `gsyvideoplayer-cast` alone | Cast now depends on `gsyvideoplayer-core` instead of `gsyvideoplayer-java`. Add the aggregate or Java module explicitly for standard widgets. A DLNA-only app can use the cast module alone. It requires API 26. |
| Standalone `gsyvideoplayer-armv5` or `gsyvideoplayer-x86` | Version 17 removes both IJK packages. If you need IJK on `armeabi` or 32-bit `x86`, stay on your verified version while evaluating other engines or device support. A 64-bit library cannot run in a 32-bit process. |
| Aggregate or manually bundled IJK | The aggregate pulls in `gsyvideoplayer-ex_so` via `runtimeOnly` for `arm64-v8a`, `armeabi-v7a` and `x86_64`. For modular builds, choose the bundle or individual ABI artifacts. Check `jniLibs`, ABI filters and installed APKs for stale copies of `libijkplayer.so`. |
| `AnimatedGifEncoder.setTransparent(-1)` to disable transparency | Call `clearTransparent()`. Version 17 interprets `-1` as white. See the GIF section below. |
| Upgrading directly from 15 | Apply the [16 migration steps](UPDATE_VERSION_EN.md#v16) as well. Supply headers on each setup. In an IJK initializer, call `IPlayerInitSuccessListener.unwrap(player)` before checking the raw instance type. |

## Check the cache only if you switch playback paths

- Existing `ProxyCacheManager` integrations still use `gsy-proxy-v2`. A version bump alone requires no file migration.
- Independent System, IJK and AliPlayer engines use `gsy-proxy-v3` for supported progressive HTTP(S) VOD through the default proxy. `ProxyOfflineStore` uses the same directory. These paths do not reuse v2 files automatically. Media3 keeps `exo-v2` for streaming and `gsy-download-v2` for downloads.
- For [offline playback](CACHE_EN.md), retain the original data. Recreate the request for the current account, including headers and the cache directory. Check `store.supports(item)`, then run `store.inspect(context, item)` on a worker thread. Download missing data if needed and check for `READY` before opening with `offlineOnly(true)`. Do not move or rename cache files by hand.

## Adopt independent sessions per screen (optional)

The shared API now delegates playback to `PlaybackController`. A custom `IPlayerManager` can still supply the driver. Keep the `gsyvideoplayer-exo2` or `gsyvideoplayer-aliplay` adapter as long as screens use `Exo2PlayerManager` or `AliPlayerManager`. Screens that construct engines directly can use `gsyvideoplayer-media3` or `gsyvideoplayer-ali`.

Your application may already configure Media3 playback and caching for every shared screen at startup.

```java
PlayerFactory.setPlayManager(Exo2PlayerManager.class);
CacheFactory.setCacheManager(ExoPlayerCacheManager.class);
```

To isolate just the detail screen, set a factory on its `StandardGSYVideoPlayer`. The aggregate already exposes `Media3Engine`. Set the factory once on the main thread before first playback. Pass a `Map<String, String>` named `headers` for this request.

```java
player.setEngineFactory(Media3Engine::new);
new GSYVideoOptionBuilder()
    .setUrl(url)
    .setMapHeadData(headers)
    .setCacheWithPlay(true)
    .build(player);
player.startPlayLogic();
```

Call `player.release()` when the screen goes away permanently. If you pass an external session to `setController(session)`, its owner calls `session.close()` when finished. Do not rely on `GSYVideoManager.releaseAllVideos()` to release independent sessions. Keep application-level initialization while other shared screens use it.

For Compose, pass a stable factory to `rememberGSYPlayerController(factory = factory)` to avoid recreating the controller on recomposition. Screens using `Player` and `PlayerSurface` directly can choose [`gsyvideoplayer-ui-compose`](COMPOSE_USE_EN.md).

| Existing pattern | Version 17 approach |
| --- | --- |
| Process-wide playback configuration | Build a session from a screen-specific `PlaybackEngine.Factory`. Choose focus and decoder policy explicitly |
| Player subclasses and copied fullscreen players | Bind `PlayerView` or `Player` and move outputs between windows with a single controller |
| Global event listener | Retain and close the subscription returned by `addObserver` |
| URL-only cache checks | Pair the full request with `OfflineMediaStore`, `inspect` and `offlineOnly` |
| Resident player in every row | A foreground session and a single candidate prepared within resource limits |
| Ad, filter or routing logic in a decoder | Use `AdSchedule`, `VideoOutput` and `CastRoute` separately |

## Verify and roll back

1. Test playback, pause, audio focus and release on your existing screens. For custom managers, check instance identity, callback threads and release after shrinking.
2. Check live and VOD requests, account changes, source versions, subtitles and cache policies. Keep credentials out of logs and test artifacts.
3. Check commands, tracks, speed, seeking and failures for the engines you use. Retest [feeds](SHORT_VIDEO_EN.md), [effects](EFFECTS_EN.md) and [casting](CAST_TEST_PLAYBOOK_EN.md) where applicable.
4. Check a minified release, its AAB and installed splits. Verify required ABIs, 64-bit native libraries and final APK alignment.

Run `./gradlew :app:dependencies --configuration releaseRuntimeClasspath` in the host project to check resolved modules and versions. Use the actual variant name for product flavors. To roll back, restore the previous GSY module versions, dependency locks and native libraries together. Rebuild and retest playback and offline content with existing user downloads intact.

[Verification](DEVELOPMENT_EN.md) · [Module boundaries](ARCHITECTURE_EN.md)

## Check existing integrations

[Shared manager](MANAGER_API_EN.md) · [Static configuration](DISPLAY_EN.md) · [Orientation listeners](ORIENTATION_EN.md)

For custom components, compile the app against 17 and test the minified build on a device. Check inherited and protected members, callbacks and actual playback. See the [regression matrix](REGRESSION_17_EN.md).

### GIF transparency

In 15 and 16 the GIF encoder used `-1` for an unset transparent color. Android also represents `Color.WHITE` as `-1`. Version 17 matches palette entries by RGB, so `setTransparent(Color.WHITE)` makes white transparent. Replace any use of `setTransparent(-1)` to disable transparency with `clearTransparent()`. An encoder with no color key still produces opaque frames by default.

### Custom engines built from source after 16.0.0

`PlaybackEngine` and `PreloadingEngine` landed in `gsyvideoplayer-base` [after the 16.0.0 tag](https://github.com/CarGuo/GSYVideoPlayer/commit/c306cf4945a4ae29191277bbdad61b5cabec1359). Skip this section if you used only the published 16.0.0 artifacts. Version 17 moves these interfaces to `gsyvideoplayer-core` under the same Java package. Gradle pulls in core through the new `gsyvideoplayer-base` dependency. Apps that copy AARs manually must supply the dependencies too.

You can pass an existing `PlaybackEngine` to the 17 `PlaybackController`. Calling `stop()` retires the session and clears its time readings. A subsequent `play()` selects the same item again. Older engines stop output through `setPlayWhenReady(false)`. A `PreloadingEngine` also cancels its candidate. An older engine may keep decoder resources until the next `select()` or `release()`. To free them immediately, override `stop()` and keep the engine available for selection.

Mute remains available. Check `controller.state().can(PlaybackController.Command.CHANGE_VOLUME)` before changing volume. Engines that support adjustable gain must implement both `supportsVolume()` and `setVolume(left, right)`. A volume request on a mute-only engine throws `UnsupportedOperationException`. The built-in focus policy pauses that engine for transient ducking and respects the latest play request when focus returns.
