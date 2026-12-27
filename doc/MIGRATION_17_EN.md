# Migration

[中文](MIGRATION_17.md) · [Project](../README.md) · [API and examples](GSYVIDEO_PLAYER_PROJECT_INFO_EN.md)

## Upgrade to 17.0.0

Start with the same version of each module in a test app. Keep the existing View, builder and Compose calls while checking playback. The shared API now delegates transport to `PlaybackController`. A custom `IPlayerManager` supplies the driver. Check its real instance, callbacks, owner thread and release result after shrinking.

Adopt the independent session APIs below screen by screen. Existing shared screens and independent screens can coexist. For ARMv5 and 32-bit x86 deployments, check your device requirements before upgrading. The IJK bundle targets arm64-v8a, armeabi-v7a and x86_64.

| Existing pattern | Version 17 approach |
| --- | --- |
| Process-wide playback configuration | Build a session from a screen-specific `PlaybackEngine.Factory`. Choose focus and decoder policy explicitly |
| Player subclasses and copied fullscreen players | Bind `PlayerView` or `Player` and move outputs between windows with a single controller |
| Global event listener | Retain and close the subscription returned by `addObserver` |
| URL-only cache checks | Pair the full request with `OfflineMediaStore`, `inspect` and `offlineOnly` |
| Resident player in every row | A foreground session and a single candidate prepared within resource limits |
| Ad, filter or routing logic in a decoder | Use `AdSchedule`, `VideoOutput` and `CastRoute` separately |

## Migration order

1. Start with a [minimal View](DEPENDENCIES_EN.md). Confirm playback, pause, audio focus and release. For built-in fullscreen controls use the [standard widget](WIDGET_EN.md).
2. Centralize request construction. Distinguish live from VOD, account identity, source version, subtitle selection and cache policy. Keep credentials out of logs and test artifacts.
3. Check commands, tracks, rate, seeking and failures for each engine. Migrate [feeds](SHORT_VIDEO_EN.md), [effects](EFFECTS_EN.md) and [casting](CAST_TEST_PLAYBOOK_EN.md) in turn.
4. Check a minified release, its AAB and installed splits. Verify required ABIs, 64-bit native libraries and final APK alignment. Remove obsolete adapters and dependencies after validation.

[Verification](DEVELOPMENT_EN.md) · [Module boundaries](ARCHITECTURE_EN.md)

## Check existing integrations

[Shared manager](MANAGER_API_EN.md) · [Static configuration](DISPLAY_EN.md) · [Orientation listeners](ORIENTATION_EN.md)

For versions 15 and 16 compare public signatures, protected members, inheritance and actual behavior. Build local reference and candidate repositories, then use the [API comparison](../tests/verify-api.py) to export unresolved entries. Matching signatures still require consumer compilation, minification and device playback checks.

```sh
python3 -B tests/verify-api.py --baseline "$REFERENCE_REPO" --candidate "$LOCAL_REPO" --csv build/api-report.csv
```

### GIF transparency

In 15 and 16 the GIF encoder used `-1` for an unset transparent color. Android also represents `Color.WHITE` as `-1`. Version 17 matches palette entries by RGB, so `setTransparent(Color.WHITE)` makes white transparent. Replace any use of `setTransparent(-1)` to disable transparency with `clearTransparent()`. An encoder with no color key still produces opaque frames by default.

### Custom playback engines from 16

You can pass a 16 `PlaybackEngine` to the 17 `PlaybackController`. Calling `stop()` retires the session and clears its time readings. A subsequent `play()` selects the same item again. Older engines stop output through `setPlayWhenReady(false)`. A `PreloadingEngine` also cancels its candidate. An older engine may keep decoder resources until the next `select()` or `release()`. To free them immediately, override `stop()` and keep the engine available for selection.

Mute remains available. Check `controller.state().can(PlaybackController.Command.CHANGE_VOLUME)` before changing volume. Engines that support adjustable gain must implement both `supportsVolume()` and `setVolume(left, right)`. A volume request on a mute-only engine throws `UnsupportedOperationException`. The built-in focus policy pauses that engine for transient ducking and respects the latest play request when focus returns.
