# Caching and offline playback

[中文](CACHE.md) · [Project](../README.md) · [API and examples](GSYVIDEO_PLAYER_PROJECT_INFO_EN.md)

## Choose the right operation

| Goal | API | Evidence |
| --- | --- | --- |
| Reduce next-page delay | `setPreloadDurationMs` | Prepared candidate, promotion, first frame and visible texture |
| Reduce repeated transfers | `PlaybackItem.Builder.cache(true)` | Disk hit for the same media request |
| Play without a network | `OfflineMediaStore` plus `offlineOnly(true)` | `READY`, successful offline playback and failure on missing data |

```mermaid
flowchart TD
    A[PlaybackItem] --> B{"Live"}
    B -->|Yes| C["Direct source"]
    B -->|No| D{"Engine and source"}
    D -->|Media3| E[Media3OfflineStore]
    D -->|System / IJK / Ali| F[ProxyOfflineStore]
    E --> G["Check cache and index"]
    F --> H["Check complete progressive file"]
```

System, IJK and Ali use `ProxyOfflineStore` for supported progressive HTTP(S) VOD. The proxy bypasses HLS and DASH manifests and live streams. Media3 uses `Media3OfflineStore` with separate streaming cache and download index. Query `supports(item)` for the actual request, particularly when URL suffixes and format hints differ.

## Separate download and playback

```kotlin
// Worker thread with an OfflineMediaStore
val source = PlaybackItem.Builder(id, url).headers(headers).cacheDir(folder).cache(true).build()
require(store.supports(source))
val signal = android.os.CancellationSignal()
store.download(context, source, signal) { bytes, total ->
    // Forward progress to the UI
}
check(store.inspect(context, source) == OfflineMediaStore.Status.READY)
val offline = PlaybackItem.Builder(id, url).headers(headers).cacheDir(folder)
    .offlineOnly(true).build()
```

Depend on `gsyVideoPlayer-proxy_cache` or `gsyVideoPlayer-media3` and create the matching `store`. Use a fresh `CancellationSignal` per job. Progress runs on the worker. A negative total means the size is unknown. Pass `offline` to the controller on main after completing the worker operation.

## Account isolation and removal

Source and request header information contribute to cache identity. Recheck availability when the account, headers, directory or resource version changes. Never share data across accounts using a business ID alone. Data can be evicted. `READY` identifies local data availability. Decoder and DRM checks remain separate. Stop playback and cancel outstanding downloads before calling `remove` on a worker. Avoid deleting active cache directories.

### Extensionless Media3 manifests

Use the same media type for download, inspection, offline playback and removal. Set `mimeType("application/x-mpegURL")` or `overrideExtension("m3u8")` for HLS. For DASH use `mimeType("application/dash+xml")` or `overrideExtension("mpd")`. An explicit extension takes precedence.

Within a directory and request header set, each URL identifies one download record. If an HLS download exists, inspecting a DASH request for the same URL returns `MISSING`. Downloading or removing that DASH request throws `IOException` and leaves the HLS record and segments intact. The same rule applies in reverse. To remove the saved item, reuse the original request in `store.remove(context, source)`.

## Existing widget integration

- Pair `Exo2PlayerManager` with `ExoPlayerCacheManager`. The preparation path checks completed items in `gsy-download-v2` before the streaming cache in `exo-v2`. Use the same account, headers and root directory for `CacheHelper` downloads and playback.
- `ProxyCacheManager` handles progressive VOD. The shared adapter uses `gsy-proxy-v2`. Independent engines use `gsy-proxy-v3`. Keep temporary files with their `.download.etag` sidecars in their own directories.
- For concurrent downloads use `CacheHelper.download(context, dir, preview, userAgent, headers, id, uri)`. Each root and header set owns a queue. The parameterless `getDownloadManager()` and `pause()` target the last selected queue. Use `release(context, dir, headers)` to close one queue and `release()` to close all of them.
- The built-in HTTP source verifies certificates. The deprecated `setSkipSSLChain(true)` logs a warning and `isSkipSSLChain()` returns `false`. Configure trusted certificates for a private CA in the app network security configuration or per request.
- Bypass the single-file proxy for live, HLS and DASH. Disconnect the origin, check picture and progress, then change accounts to verify isolation.
