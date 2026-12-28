# 缓存与严格离线

[English](CACHE_EN.md) · [项目首页](../README_CN.md) · [文档目录](GSYVIDEO_PLAYER_PROJECT_INFO.md)

## 先区分三种需求

| 目标 | 使用的 API | 判断依据 |
| --- | --- | --- |
| 下一页尽快出画 | `setPreloadDurationMs` | 候选成功准备、选中、首帧、实际纹理回执 |
| 减少边播边下的重复流量 | `PlaybackItem.Builder.cache(true)` | 同一媒体请求的磁盘命中情况 |
| 无网时可用 | `OfflineMediaStore` 加 `offlineOnly(true)` | 离线状态为 `READY`，断网能播放，缺失时报告失败 |

```mermaid
flowchart TD
    A[PlaybackItem] --> B{"直播"}
    B -->|是| C["直连媒体源"]
    B -->|否| D{"内核与请求类型"}
    D -->|Media3| E[Media3OfflineStore]
    D -->|System / IJK / Ali| F[ProxyOfflineStore]
    E --> G["检查缓存和下载索引"]
    F --> H["检查完整的渐进式文件"]
```

系统、IJK 和 Ali 通过 `ProxyOfflineStore` 处理支持的 HTTP(S) 渐进式点播。HLS、DASH 清单和直播跳过这条代理缓存。Media3 使用 `Media3OfflineStore`，流式缓存与下载索引分开。调用 `supports(item)` 确认实际请求可下载，尤其要检查无后缀地址和格式提示。

## 下载与播放分开执行

```kotlin
// 工作线程，store 类型为 OfflineMediaStore
val source = PlaybackItem.Builder(id, url).headers(headers).cacheDir(folder).cache(true).build()
require(store.supports(source))
val signal = android.os.CancellationSignal()
store.download(context, source, signal) { bytes, total ->
    // 转发下载进度
}
check(store.inspect(context, source) == OfflineMediaStore.Status.READY)
val offline = PlaybackItem.Builder(id, url).headers(headers).cacheDir(folder)
    .offlineOnly(true).build()
```

先引入 `gsyVideoPlayer-proxy_cache` 或 `gsyVideoPlayer-media3`，按所选内核创建对应的 `store`。每次下载使用新的 `CancellationSignal`。下载进度在工作线程回调，总大小为负表示未知。下载完成后回到主线程把 `offline` 交给控制器。

## 账号与清理

请求标识包含来源和请求头相关信息。账号、鉴权头、目录或版本改变时重新检查可用性，禁止仅按业务 ID 跨账号复用。缓存可能被清理。`READY` 只表示本地数据满足检查条件，解码器和 DRM 仍然需要验证。停止相关播放并结束下载后，再在后台调用 `remove`。不要直接删除正在使用的缓存目录。

### Media3 无后缀清单

下载、查询、离线播放和删除时都要指定相同的媒体类型。HLS 可用 `mimeType("application/x-mpegURL")` 或 `overrideExtension("m3u8")`，DASH 可用 `mimeType("application/dash+xml")` 或 `overrideExtension("mpd")`。同时设置时优先使用扩展名。

同一目录和请求头下，一个 URL 对应一条下载记录。已有 HLS 下载时，用同一个 URL 查询 DASH 会得到 `MISSING`。下载或删除该 DASH 请求会抛出 `IOException`，原 HLS 的索引和分片保持不变。反向操作也遵循这一规则。需要删除时，可直接复用原请求调用 `store.remove(context, source)`。

## 从已有控件接入

- `Exo2PlayerManager` 搭配 `ExoPlayerCacheManager`。管理器在准备时解析请求，完整下载优先读取 `gsy-download-v2`，流式缓存使用 `exo-v2`。通过 `CacheHelper` 下载时，账号、请求头和缓存根目录要与播放一致。
- `ProxyCacheManager` 处理渐进式点播。共享适配器保留 `gsy-proxy-v2`，独立引擎使用 `gsy-proxy-v3`。不要跨目录复制临时文件或单独删除 `.download.etag`。
- `CacheHelper.download(context, dir, preview, userAgent, headers, id, uri)` 将下载绑定到目录与请求头对应的队列。并行下载时使用这个重载。无参 `getDownloadManager()` 和 `pause()` 指向最近选择的队列。`release(context, dir, headers)` 只释放对应队列，`release()` 释放全部队列。
- 内置 HTTP 源始终校验证书。旧接口 `setSkipSSLChain(true)` 会记录警告，`isSkipSSLChain()` 返回 `false`。私有 CA 应通过应用的网络安全配置或为当前请求配置受信任证书。
- HLS、DASH 和直播不能作为单文件交给代理。离线验收要断开源站、验证画面与进度，再切换账号验证缓存隔离。
