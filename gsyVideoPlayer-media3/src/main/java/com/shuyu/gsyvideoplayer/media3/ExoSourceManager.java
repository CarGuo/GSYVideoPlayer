package com.shuyu.gsyvideoplayer.media3;



import android.content.Context;
import android.net.Uri;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.IntDef;
import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.util.Util;
import androidx.media3.database.DatabaseProvider;
import androidx.media3.database.StandaloneDatabaseProvider;
import androidx.media3.datasource.AssetDataSource;
import androidx.media3.datasource.DataSink;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.datasource.RawResourceDataSource;
import androidx.media3.datasource.cache.Cache;
import androidx.media3.datasource.cache.CacheEvictor;
import androidx.media3.datasource.cache.CacheSpan;
import androidx.media3.datasource.cache.CacheKeyFactory;
import androidx.media3.datasource.cache.NoOpCacheEvictor;
import androidx.media3.datasource.cache.ContentMetadata;
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor;
import androidx.media3.datasource.cache.SimpleCache;
import androidx.media3.datasource.rtmp.RtmpDataSource;
import androidx.media3.exoplayer.dash.DashMediaSource;
import androidx.media3.exoplayer.dash.DefaultDashChunkSource;
import androidx.media3.exoplayer.hls.HlsMediaSource;
import androidx.media3.exoplayer.offline.DownloadRequest;
import androidx.media3.exoplayer.rtsp.RtspMediaSource;
import androidx.media3.exoplayer.smoothstreaming.DefaultSsChunkSource;
import androidx.media3.exoplayer.smoothstreaming.SsMediaSource;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.source.ProgressiveMediaSource;
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter;
import androidx.media3.extractor.DefaultExtractorsFactory;

import android.text.TextUtils;

import com.shuyu.gsyvideoplayer.core.PlaybackItem;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.util.regex.Pattern;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;


/**
 * Created by guoshuyu on 2018/5/18.
 */

public class ExoSourceManager {

    private static final String TAG = "ExoSourceManager";

    public static final long DEFAULT_CACHE_MAX_SIZE = 512L * 1024L * 1024L;

    private static final ExecutorService CACHE_IO = Executors.newSingleThreadExecutor();

    private static long sCacheMaxSize = DEFAULT_CACHE_MAX_SIZE;

    public static final int TYPE_RTMP = 14;

    // 17.0.0. This router can return the GSY RTMP transport as well as Media3 content types.
    @IntDef({C.CONTENT_TYPE_DASH, C.CONTENT_TYPE_SS, C.CONTENT_TYPE_HLS, C.CONTENT_TYPE_RTSP,
            C.CONTENT_TYPE_OTHER, TYPE_RTMP})
    @Retention(RetentionPolicy.SOURCE)
    public @interface SourceType {}

    private static final Map<String, CacheHolder> sCacheHolderMap = new HashMap<>();
    private static final Set<String> KNOWN_COMPLETE = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private static final int MAX_KNOWN_COMPLETE = 4096;
    private static volatile File defaultCacheRoot;
    private static volatile File defaultDownloadRoot;
    private static final Pattern LEGACY_UID = Pattern.compile("[0-9a-f]{1,16}\\.uid");
    private static final Pattern LEGACY_SPAN = Pattern.compile("[0-9]+\\.[0-9]+\\.[0-9]+\\.v3\\.exo");
    /**
     * 忽律Https证书校验
     *
     * @deprecated 如果需要忽略证书，请直接使用 Media3SourceInterceptor 的 getHttpDataSourceFactory
     */
    @Deprecated
    private static boolean sSkipSSLChain = false;

    private static int sHttpReadTimeout = -1;

    private static int sHttpConnectTimeout = -1;

    private static int sRtspTimeout = -1;

    private static boolean isForceRtspTcp = true;

    private Context mAppContext;

    private Map<String, String> mMapHeadData;

    private static volatile Media3SourceInterceptor legacyInterceptor;
    private final PlaybackItem request;
    private final Media3SourceInterceptor sessionInterceptor;
    private static volatile DatabaseProvider sDatabaseProvider;
    private static DatabaseProvider defaultDatabase;

    private volatile boolean isCached = false;
    private PreparedCache preparedCache;
    private volatile NetworkTransferRate transferRate = new NetworkTransferRate();

    protected long getTransferBytesPerSecond() {
        return transferRate.sample(android.os.SystemClock.elapsedRealtime());
    }
    private String mCurrentCachePath;

    public static ExoSourceManager newInstance(Context context, @Nullable Map<String, String> mapHeadData) {
        return new ExoSourceManager(context, mapHeadData, null, null);
    }

    // 17.0.0. Preserve dynamic global hooks only for the legacy public factory.
    // New playback sessions never mutate or fall back to another session's hooks.
    static ExoSourceManager forItem(Context context, PlaybackItem item,
                                    @Nullable Media3SourceInterceptor interceptor) {
        return new ExoSourceManager(context, item.headers, item, item.offlineOnly ? null : interceptor);
    }

    /** For the v16 adapter. Session engines use forItem and their own interceptor. */
    protected ExoSourceManager(Context context, Map<String, String> headers) {
        this(context, headers, null, null);
    }

    private ExoSourceManager(Context context, Map<String, String> mapHeadData,
                             @Nullable PlaybackItem request,
                             @Nullable Media3SourceInterceptor interceptor) {
        mAppContext = context.getApplicationContext();
        mMapHeadData = mapHeadData;
        this.request = request;
        this.sessionInterceptor = interceptor;
    }

    private Media3SourceInterceptor interceptor() {
        return request == null ? legacyInterceptor : sessionInterceptor;
    }

    static int typeOf(PlaybackItem item) {
        int type = inferContentType(item.url, item.overrideExtension);
        if (type == TYPE_RTMP || type == C.CONTENT_TYPE_RTSP || !TextUtils.isEmpty(item.overrideExtension)
            || TextUtils.isEmpty(item.mimeType)) return type;
        return Util.inferContentTypeForUriAndMimeType(Uri.parse(item.url), item.mimeType);
    }

    /** Called by the engine on a source worker. The engine owns this manager until detach. */
    MediaSource prepareSource(boolean shortVideo) throws IOException {
        PlaybackItem item = java.util.Objects.requireNonNull(request);
        int type = typeOf(item);
        boolean http = supportsHttpCache(item.url, item.overrideExtension);
        boolean cache = item.cache && !item.live && http;
        if (item.offlineOnly && !http) {
            String scheme = Uri.parse(item.url).getScheme();
            // An adaptive local playlist can contain remote variants and encryption keys.
            if (type != C.CONTENT_TYPE_OTHER || !(TextUtils.isEmpty(scheme)
                || "file".equals(scheme) || "asset".equals(scheme) || "assets".equals(scheme)
                || "android.resource".equals(scheme) || "rawresource".equals(scheme)
                || "content".equals(scheme) || "data".equals(scheme))) {
                throw new IOException("Unsupported offline source");
            }
        }
        if (cache) {
            PreparedCache cached = new PreparedCache(mAppContext, item.cacheDir, item.url, type,
                item.headers, true);
            attach(cached);
            if (item.offlineOnly && !cached.complete && !cached.useDownloads()) {
                // 17.0.0 Match the file proxy. A cache miss must be distinguishable from
                // unrelated failures such as a rejected license or a network error.
                throw new FileNotFoundException("Incomplete offline source");
            }
        }
        return getMediaSource(item.url, !item.headers.isEmpty(), cache, item.looping,
            item.cacheDir, item.overrideExtension, shortVideo);
    }

    /**
     * @param dataSource  链接
     * @param preview     是否带上header，默认有header自动设置为true
     * @param cacheEnable 是否需要缓存
     * @param isLooping   是否循环
     * @param cacheDir    自定义缓存目录
     */
    public MediaSource getMediaSource(String dataSource, boolean preview, boolean cacheEnable, boolean isLooping, File cacheDir, @Nullable String overrideExtension) {
        return getMediaSource(dataSource, preview, cacheEnable, isLooping, cacheDir, overrideExtension, false);
    }

    MediaSource getMediaSource(String dataSource, boolean preview, boolean cacheEnable, boolean isLooping,
                               File cacheDir, @Nullable String overrideExtension, boolean shortVideo) {
        isCached = false;
        MediaSource mediaSource = null;
        Media3SourceInterceptor interceptor = interceptor();
        if (interceptor != null) {
            mediaSource = interceptor.getMediaSource(dataSource, preview, cacheEnable, isLooping, cacheDir);
        }
        if (mediaSource != null) {
            return mediaSource;
        }
        Uri contentUri = Uri.parse(dataSource);
        if ("assets".equals(contentUri.getScheme())) {
            contentUri = assetUri(contentUri);
        }
        MediaItem mediaItem = request == null || TextUtils.isEmpty(request.mimeType)
            ? MediaItem.fromUri(contentUri)
            : new MediaItem.Builder().setUri(contentUri).setMimeType(request.mimeType).build();
        int contentType = request == null ? inferContentType(dataSource, overrideExtension) : typeOf(request);

        Map<String, String> headers = mMapHeadData == null ? null : CacheHelper.snapshotHeaders(mMapHeadData);
        String userAgent = headers == null ? null : headers.get("User-Agent");
        if ("android.resource".equals(contentUri.getScheme())) {
            DataSource.Factory factory = new DataSource.Factory() {
                @Override
                public DataSource createDataSource() {
                    try {
                        return new RawResourceDataSource(mAppContext);
                    } catch (Exception e) {
                        e.printStackTrace();
                        throw e;
                    }
                }
            };
            return new ProgressiveMediaSource.Factory(factory).createMediaSource(mediaItem);

        } else if ("assets".equals(contentUri.getScheme())) {
            DataSource.Factory factory = new DataSource.Factory() {
                @Override
                public DataSource createDataSource() {
                    try {
                        return new AssetDataSource(mAppContext);
                    } catch (Exception e) {
                        e.printStackTrace();
                        throw e;
                    }
                }
            };
            return new ProgressiveMediaSource.Factory(factory).createMediaSource(mediaItem);
        }

        if (contentType == C.CONTENT_TYPE_RTSP) {
            RtspMediaSource.Factory rtsp = new RtspMediaSource.Factory();
            if (userAgent != null) rtsp.setUserAgent(userAgent);
            // Keep the legacy connect timeout as fallback for existing callers.
            int timeout = sRtspTimeout > 0 ? sRtspTimeout : sHttpConnectTimeout;
            if (timeout > 0) rtsp.setTimeoutMs(timeout);
            return rtsp.setForceUseRtpTcp(isForceRtspTcp).createMediaSource(mediaItem);
        }
        if (contentType == TYPE_RTMP) {
            return new ProgressiveMediaSource.Factory(transferRate.observe(new RtmpDataSource.Factory()),
                new DefaultExtractorsFactory()).createMediaSource(mediaItem);
        }

        PreparedCache prepared = cacheEnable ? preparedCache : null;
        if (prepared != null && !prepared.matches(dataSource, cacheDir, contentType, headers)) {
            // A changed URL or account must not inherit the previous download or its selected tracks.
            prepared = null;
            cacheEnable = false;
        }
        if (prepared != null && prepared.adaptiveDownload != null) {
            mediaItem = mediaItem.buildUpon().setStreamKeys(prepared.adaptiveDownload.streamKeys).build();
        }
        Media3DataSourceRouter route = route(dataSource, cacheEnable, preview, cacheDir, headers, contentType, prepared);
        switch (contentType) {
            case C.CONTENT_TYPE_SS:
                return new SsMediaSource.Factory(new DefaultSsChunkSource.Factory(route.media), route.manifest)
                    .createMediaSource(mediaItem);
            case C.CONTENT_TYPE_DASH:
                return new DashMediaSource.Factory(new DefaultDashChunkSource.Factory(route.media), route.manifest)
                    .createMediaSource(mediaItem);
            case C.CONTENT_TYPE_HLS:
                return new HlsMediaSource.Factory(route).setAllowChunklessPreparation(true).createMediaSource(mediaItem);
            default:
                ProgressiveMediaSource.Factory progressive =
                    new ProgressiveMediaSource.Factory(route.media, new DefaultExtractorsFactory());
                // Post-16.0.0. Check after an allocator segment instead of a full MiB for short
                // progressive feeds. Keep regular playback and adaptive protocol defaults intact.
                if (shortVideo) progressive.setContinueLoadingCheckIntervalBytes(C.DEFAULT_BUFFER_SEGMENT_SIZE);
                return progressive.createMediaSource(mediaItem);
        }
    }

    // 16.0.0: IJK treats the authority of assets://dir/clip as part of the asset
    // name. Media3 reads only the path. Decode once before checking path segments,
    // then let Uri.Builder escape literal %, # and ? without changing the query.
    private static Uri assetUri(Uri uri) {
        String authority = uri.getAuthority();
        String path = uri.getPath();
        String name = (authority == null ? "" : authority) + (path == null ? "" : path);
        int start = 0;
        while (start < name.length() && name.charAt(start) == '/') start++;
        name = name.substring(start);
        if (name.isEmpty() || name.indexOf('\\') >= 0 || name.indexOf('\0') >= 0
                || ("/" + name + "/").contains("/../")) {
            throw new IllegalArgumentException("Invalid asset path");
        }
        return uri.buildUpon().authority("").path("/" + name).build();
    }


    /**
     * 设置ExoPlayer 的 MediaSource 创建拦截
     */
    protected static void setLegacyInterceptor(Media3SourceInterceptor exoMediaSourceInterceptListener) {
        legacyInterceptor = exoMediaSourceInterceptListener;
    }

    protected static void resetLegacyInterceptor() {
        legacyInterceptor = null;
    }

    protected static Media3SourceInterceptor getLegacyInterceptor() {
        return legacyInterceptor;
    }

    /**
     * Returns the max bytes used by new Exo {@link SimpleCache} instances.
     */
    public static synchronized long getCacheMaxSize() {
        return sCacheMaxSize;
    }

    /**
     * Sets the max bytes used by new Exo {@link SimpleCache} instances.
     * <p>
     * This must be called before any Exo cache instance is acquired. Existing
     * Media3 cache evictors cannot be resized after the cache is created.
     */
    public static synchronized void setCacheMaxSize(long cacheMaxSize) {
        if (cacheMaxSize <= 0) {
            throw new IllegalArgumentException("cacheMaxSize must be greater than 0");
        }
        if (!sCacheHolderMap.isEmpty()) {
            throw new IllegalStateException("Exo cache max size must be set before cache is created");
        }
        sCacheMaxSize = cacheMaxSize;
    }

    /**
     * Restores the default Exo cache max size.
     */
    public static synchronized void resetCacheMaxSize() {
        if (!sCacheHolderMap.isEmpty()) {
            throw new IllegalStateException("Exo cache max size must be reset before cache is created");
        }
        sCacheMaxSize = DEFAULT_CACHE_MAX_SIZE;
    }


    @SourceType
    public static int inferContentType(String fileName, @Nullable String overrideExtension) {
        return inferContentType(Uri.parse(fileName), overrideExtension);
    }

    @SourceType
    public static int inferContentType(Uri uri, @Nullable String overrideExtension) {
        // 17.0.0. Both public overloads must select the RTMP transport before
        // inspecting a stream key that happens to end in a manifest suffix.
        if ("rtmp".equalsIgnoreCase(uri.getScheme())) return TYPE_RTMP;
        // 16.0.0: Media3 expects a bare extension. Match the proxy's .m3u8 / .mpd handling.
        if (overrideExtension != null && overrideExtension.startsWith(".")) {
            overrideExtension = overrideExtension.substring(1);
        }
        return TextUtils.isEmpty(overrideExtension) ? Util.inferContentType(uri.normalizeScheme())
            : Util.inferContentTypeForExtension(overrideExtension);
    }

    /**
     * 本地缓存目录
     */
    public static synchronized Cache getCacheSingleInstance(Context context, File cacheDir) {
        return getOrCreateCacheHolder(context, cacheDir, false, false).cache;
    }

    public static synchronized Cache acquireCacheSingleInstance(Context context, File cacheDir) {
        return getOrCreateCacheHolder(context, cacheDir, true, false).cache;
    }

    public static synchronized Cache acquireCacheSingleInstance(Context context, File cacheDir, boolean fallbackWhenLocked) {
        CacheHolder cacheHolder = getOrCreateCacheHolder(context, cacheDir, true, fallbackWhenLocked);
        return cacheHolder != null ? cacheHolder.cache : null;
    }

    public static synchronized void releaseCacheSingleInstance(Context context, File cacheDir) {
        releaseCacheHolder(buildCachePath(context, cacheDir));
    }

    public static String getCachePath(Context context, File cacheDir) {
        return buildCachePath(context, cacheDir);
    }

    protected synchronized void attach(PreparedCache prepared) {
        if (preparedCache != null && preparedCache != prepared) preparedCache.close();
        preparedCache = prepared;
    }

    public synchronized void release() {
        transferRate = new NetworkTransferRate();
        isCached = false;
        if (preparedCache != null) {
            preparedCache.close();
            preparedCache = null;
        }
        if (!TextUtils.isEmpty(mCurrentCachePath)) {
            releaseCacheHolder(mCurrentCachePath);
            mCurrentCachePath = null;
        }
    }

    /**
     * Cache需要release之后才能clear
     */
    public static void clearCache(Context context, File cacheDir, String url) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            Context app = context.getApplicationContext();
            CACHE_IO.execute(() -> clearCache(app, cacheDir, url));
            return;
        }
        Cache cache = null;
        try {
            cache = acquireCacheSingleInstance(context, cacheDir, true);
            if (cache == null) return;
            String path = buildCachePath(context, cacheDir);
            synchronized (cache) {
                for (String key : cache.getKeys()) {
                    if (matchesResource(key, url)) cache.removeResource(key);
                }
                // Also discard observations of entries that disappeared while closed.
                invalidateFolder(path, url);
            }
            if (cacheDir == null && TextUtils.isEmpty(url)) {
                // 16.0.0: clean only the sibling of the root actually opened by this request.
                clearLegacyExoDir(new File(new File(path).getParentFile(), "exo"));
            }
        } catch (Exception e) {
            Log.w(TAG, "Cache removal failed: " + e.getClass().getSimpleName());
        } finally {
            if (cache != null) {
                releaseCacheSingleInstance(context, cacheDir);
            }
        }
    }

    private static boolean matchesResource(String key, String url) {
        return url == null || url.isEmpty() || key.equals(url)
            || (key.length() > 65 && key.charAt(64) == '|' && key.substring(65).equals(url));
    }

    // 16.0.0: never open a possibly shared legacy folder as a SimpleCache.
    // Initialization itself may delete unrecognized files. Require its UID
    // and only remove v3 spans at the exact levels used by the old cache.
    static void clearLegacyExoDir(File root) {
        if (root == null || !root.isDirectory() || !directChild(root)
            || SimpleCache.isCacheFolderLocked(root)) return;
        File[] files = root.listFiles();
        if (files == null) return;
        boolean identified = false;
        for (File file : files) {
            if (LEGACY_UID.matcher(file.getName()).matches() && file.isFile()
                && file.length() == 0 && directChild(file)) {
                if (identified) return;
                identified = true;
            }
        }
        if (!identified) return;
        for (File file : files) {
            String name = file.getName();
            if (name.length() == 1 && name.charAt(0) >= '0' && name.charAt(0) <= '9'
                && file.isDirectory() && directChild(file)) {
                File[] spans = file.listFiles();
                if (spans != null) {
                    for (File span : spans) removeLegacySpan(root, span);
                }
            } else {
                removeLegacySpan(root, file);
            }
        }
    }

    private static void removeLegacySpan(File root, File file) {
        if (!LEGACY_SPAN.matcher(file.getName()).matches() || !file.isFile() || !directChild(file)) return;
        synchronized (SimpleCache.class) {
            if (!SimpleCache.isCacheFolderLocked(root)) file.delete();
        }
    }

    private static boolean directChild(File file) {
        try {
            File parent = file.getAbsoluteFile().getParentFile();
            return parent != null && new File(parent.getCanonicalFile(), file.getName()).equals(file.getCanonicalFile());
        } catch (IOException cannotVerify) {
            return false;
        }
    }

    public static void removeCache(Cache cache, String url) {
        cache.removeResource(buildCacheKey(url));
    }

    public static String buildCacheKey(String url) {
        return CacheKeyFactory.DEFAULT.buildCacheKey(new DataSpec(Uri.parse(url)));
    }

    /** Post-15.0.0 N01: identical URIs may represent different account or rendition data. */
    public static String buildCacheKey(String url, Map<String, String> headers) {
        return cacheScope(headers) + buildCacheKey(url);
    }

    static String cacheScope(Map<String, String> headers) {
        if (headers == null || headers.isEmpty()) return "";
        TreeMap<String, String> clean = new TreeMap<>();
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            if (entry.getKey() != null && entry.getValue() != null) {
                clean.put(entry.getKey(), entry.getValue());
            }
        }
        if (clean.isEmpty()) return "";
        try {
            MessageDigest hash = MessageDigest.getInstance("SHA-256");
            for (Map.Entry<String, String> entry : clean.entrySet()) {
                for (String value : new String[]{entry.getKey(), entry.getValue()}) {
                    byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
                    for (int shift = 24; shift >= 0; shift -= 8) hash.update((byte) (bytes.length >>> shift));
                    hash.update(bytes);
                }
            }
            char[] digits = "0123456789abcdef".toCharArray();
            StringBuilder key = new StringBuilder();
            for (byte value : hash.digest()) key.append(digits[(value & 255) >>> 4]).append(digits[value & 15]);
            return key.append('|').toString();
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    static CacheKeyFactory keysFor(Map<String, String> headers) {
        String scope = cacheScope(headers);
        return spec -> scope + CacheKeyFactory.DEFAULT.buildCacheKey(spec);
    }

    // 16.0.0: keep streaming and retained copies distinct. SimpleCache
    // serializes commits, removals and evictor callbacks on its own monitor.
    // Publish under that same monitor so a stale probe cannot win after eviction.
    static boolean refreshCompletion(Cache cache, String path, String key) {
        synchronized (cache) {
            boolean ready = complete(cache, key);
            String token = path + '\0' + key;
            if (ready) {
                if (KNOWN_COMPLETE.size() >= MAX_KNOWN_COMPLETE) KNOWN_COMPLETE.clear();
                KNOWN_COMPLETE.add(token);
            } else {
                KNOWN_COMPLETE.remove(token);
            }
            return ready;
        }
    }

    static boolean knownComplete(String path, String key) {
        return KNOWN_COMPLETE.contains(path + '\0' + key);
    }

    private static void invalidateFolder(String path, String url) {
        String prefix = path + '\0';
        for (String token : KNOWN_COMPLETE) {
            if (token.startsWith(prefix) && matchesResource(token.substring(prefix.length()), url)) {
                KNOWN_COMPLETE.remove(token);
            }
        }
    }

    static File knownDownloadRoot() {
        return defaultDownloadRoot;
    }

    static void clearKnownCompleteForDownloads(Context context, File cacheDir, Map<String, String> headers) {
        File parent = cacheDir == null ? defaultDownloadRoot : cacheDir;
        if (parent != null) invalidateFolder(downloadFolder(parent, headers).getAbsolutePath(), null);
    }

    static final class IndexedEvictor implements CacheEvictor {
        private final CacheEvictor delegate;
        private final String path;
        private boolean initialized;

        IndexedEvictor(String path, CacheEvictor delegate) {
            this.path = path;
            this.delegate = delegate;
        }

        @Override public boolean requiresCacheSpanTouches() {
            return delegate.requiresCacheSpanTouches();
        }

        @Override public void onCacheInitialized() {
            delegate.onCacheInitialized();
            initialized = true;
        }

        @Override public void onStartFile(Cache cache, String key, long position, long length) {
            delegate.onStartFile(cache, key, position, length);
        }

        @Override public void onSpanAdded(Cache cache, CacheSpan span) {
            delegate.onSpanAdded(cache, span);
            if (initialized) refreshCompletion(cache, path, span.key);
        }

        @Override public void onSpanRemoved(Cache cache, CacheSpan span) {
            KNOWN_COMPLETE.remove(path + '\0' + span.key);
            delegate.onSpanRemoved(cache, span);
        }

        @Override public void onSpanTouched(Cache cache, CacheSpan oldSpan, CacheSpan newSpan) {
            delegate.onSpanTouched(cache, oldSpan, newSpan);
        }
    }

    public static boolean cachePreView(Context context, File cacheDir, String url) {
        return cachePreView(context, cacheDir, url, null);
    }

    public static boolean cachePreView(Context context, File cacheDir, String url, Map<String, String> headers) {
        if (TextUtils.isEmpty(url) || !isProgressive(url, null)) return false;
        if (Looper.myLooper() == Looper.getMainLooper()) {
            // Never resolve default directories, wait on initialization, or
            // enter SimpleCache from a synchronous UI availability check.
            File stream = cacheDir == null ? defaultCacheRoot : cacheDir;
            if (stream != null && knownComplete(new File(stream, "exo-v2").getAbsolutePath(),
                buildCacheKey(url, headers))) return true;
            File retained = cacheDir == null ? defaultDownloadRoot : cacheDir;
            return retained != null && knownComplete(downloadFolder(retained, headers).getAbsolutePath(),
                buildCacheKey(url));
        }
        try (PreparedCache caches = new PreparedCache(context, cacheDir, url, null, headers)) {
            return caches.complete;
        }
    }

    public static void probeCacheAsync(Context context, File cacheDir, String url, Map<String, String> headers) {
        if (TextUtils.isEmpty(url) || !isProgressive(url, null)) return;
        final Context app = context.getApplicationContext();
        final Map<String, String> snapshot = headers == null ? Collections.emptyMap() : new HashMap<>(headers);
        CACHE_IO.execute(() -> {
            try (PreparedCache caches = new PreparedCache(app, cacheDir, url, null, snapshot)) {
                // PreparedCache refreshes the matching index under the cache monitor.
            } catch (RuntimeException ignored) {
            }
        });
    }

    public boolean hadCached() {
        return isCached;
    }

    /**
     * 忽律Https证书校验
     *
     * @deprecated 如果需要忽略证书，请直接使用 Media3SourceInterceptor 的 getHttpDataSourceFactory
     */
    @Deprecated
    public static boolean isSkipSSLChain() {
        return sSkipSSLChain;
    }

    /**
     * 设置https忽略证书
     *
     * @param skipSSLChain true时是hulve
     * @deprecated 如果需要忽略证书，请直接使用 Media3SourceInterceptor 的 getHttpDataSourceFactory
     */
    @Deprecated
    public static void setSkipSSLChain(boolean skipSSLChain) {
        sSkipSSLChain = skipSSLChain;
    }


    public static int getHttpReadTimeout() {
        return sHttpReadTimeout;
    }

    /**
     * 如果设置小于 0 就使用默认 8000 MILLIS
     */
    public static void setHttpReadTimeout(int httpReadTimeout) {
        ExoSourceManager.sHttpReadTimeout = httpReadTimeout;
    }

    public static int getHttpConnectTimeout() {
        return sHttpConnectTimeout;
    }

    /**
     * 如果设置小于 0 就使用默认 8000 MILLIS
     */
    public static void setHttpConnectTimeout(int httpConnectTimeout) {
        ExoSourceManager.sHttpConnectTimeout = httpConnectTimeout;
    }

    static synchronized DatabaseProvider database(Context context) {
        if (sDatabaseProvider != null) return sDatabaseProvider;
        if (defaultDatabase == null) defaultDatabase = new StandaloneDatabaseProvider(context.getApplicationContext());
        return defaultDatabase;
    }

    public static DatabaseProvider getDatabaseProvider() {
        return sDatabaseProvider;
    }

    public static void setDatabaseProvider(DatabaseProvider databaseProvider) {
        ExoSourceManager.sDatabaseProvider = databaseProvider;
    }

    public static void setRtspTimeout(int timeoutMs) {
        sRtspTimeout = timeoutMs;
    }

    public static boolean isForceRtspTcp() {
        return isForceRtspTcp;
    }

    public static void setForceRtspTcp(boolean isForceRtspTcp) {
        ExoSourceManager.isForceRtspTcp = isForceRtspTcp;
    }

    static boolean supportsHttpCache(String url, @Nullable String overrideExtension) {
        if (TextUtils.isEmpty(url)) return false;
        Uri uri = Uri.parse(url);
        if (!"http".equalsIgnoreCase(uri.getScheme()) && !"https".equalsIgnoreCase(uri.getScheme())) return false;
        int type = inferContentType(url, overrideExtension);
        return type == C.CONTENT_TYPE_OTHER || type == C.CONTENT_TYPE_HLS
            || type == C.CONTENT_TYPE_DASH || type == C.CONTENT_TYPE_SS;
    }

    private Media3DataSourceRouter route(String url, boolean cacheEnable, boolean preview, File dir,
                                         Map<String, String> headers, int contentType, PreparedCache prepared) {
        CacheHolder stream = null;
        DataSink.Factory sink = null;
        if (request != null && request.offlineOnly && prepared != null && prepared.useStreamingOnly) {
            isCached = true;
            return Media3DataSourceRouter.offlineStream(prepared.streaming.cache, headers);
        }
        if (cacheEnable) {
            if (prepared != null) {
                isCached = prepared.complete || prepared.useDownloads();
                if (prepared.useDownloads()) {
                    return Media3DataSourceRouter.offline(prepared.downloads.cache);
                }
                stream = prepared.streaming;
            } else {
                stream = acquireCacheHolder(mAppContext, dir);
                isCached = contentType == C.CONTENT_TYPE_OTHER && stream != null
                    && complete(stream.cache, buildCacheKey(url, headers));
            }
            Media3SourceInterceptor interceptor = interceptor();
            if (stream != null && interceptor != null) {
                sink = interceptor.cacheWriteDataSinkFactory(stream.cachePath, url);
            }
        }
        if (request != null && request.offlineOnly && supportsHttpCache(request.url, request.overrideExtension)) {
            throw new IllegalStateException("Missing verified offline route");
        }
        return Media3DataSourceRouter.online(getDataSourceFactory(mAppContext, preview, null, headers, interceptor()),
            stream == null ? null : stream.cache, headers, sink, transferRate);
    }

    private synchronized CacheHolder acquireCacheHolder(Context context, File cacheDir) {
        String cachePath = buildCachePath(context, cacheDir);
        if (!TextUtils.isEmpty(mCurrentCachePath) && mCurrentCachePath.equals(cachePath)) {
            return getOrCreateCacheHolder(context, cacheDir, false, true);
        }
        if (!TextUtils.isEmpty(mCurrentCachePath) && !mCurrentCachePath.equals(cachePath)) {
            releaseCacheHolder(mCurrentCachePath);
            mCurrentCachePath = null;
        }
        CacheHolder cacheHolder = getOrCreateCacheHolder(context, cacheDir, true, true);
        if (cacheHolder == null) {
            return null;
        }
        mCurrentCachePath = cacheHolder.cachePath;
        return cacheHolder;
    }

    private static synchronized CacheHolder getOrCreateCacheHolder(Context context, File cacheDir, boolean incrementRef, boolean fallbackWhenLocked) {
        return getOrCreate(context, buildCachePath(context, cacheDir), incrementRef, fallbackWhenLocked, false);
    }

    static synchronized CacheHolder acquireDownloads(Context context, File dir, Map<String, String> headers, boolean create) {
        File parent = dir == null ? filesRoot(context) : dir;
        if (dir == null) defaultDownloadRoot = parent;
        File folder = downloadFolder(parent, headers);
        if (!create && !folder.isDirectory()) {
            invalidateFolder(folder.getAbsolutePath(), null);
            return null;
        }
        return getOrCreate(context, folder.getAbsolutePath(), true, true, true);
    }

    private static File downloadFolder(File parent, Map<String, String> headers) {
        String scope = cacheScope(headers);
        return new File(new File(parent, "gsy-download-v2"), scope.isEmpty() ? "public" : scope.substring(0, 64));
    }

    private static CacheHolder getOrCreate(Context context, String cachePath, boolean incrementRef,
                                            boolean fallbackWhenLocked, boolean retained) {
        CacheHolder cacheHolder = sCacheHolderMap.get(cachePath);
        if (cacheHolder == null) {
            File cacheFolder = new File(cachePath);
            if (SimpleCache.isCacheFolderLocked(cacheFolder)) {
                if (fallbackWhenLocked) {
                    Log.w(TAG, "Exo cache folder is locked, using upstream");
                    return null;
                }
                throw new IllegalStateException("Exo cache folder is locked");
            }
            CacheEvictor policy = retained ? new NoOpCacheEvictor() : new LeastRecentlyUsedCacheEvictor(sCacheMaxSize);
            Cache cache = new SimpleCache(cacheFolder, new IndexedEvictor(cachePath, policy), database(context));
            cacheHolder = new CacheHolder(cachePath, cache);
            sCacheHolderMap.put(cachePath, cacheHolder);
        }
        if (incrementRef) {
            cacheHolder.refCount++;
        }
        return cacheHolder;
    }

    private static synchronized void releaseCacheHolder(String cachePath) {
        CacheHolder cacheHolder = sCacheHolderMap.get(cachePath);
        if (cacheHolder == null) {
            return;
        }
        if (cacheHolder.refCount > 0) {
            cacheHolder.refCount--;
        }
        if (cacheHolder.refCount == 0) {
            try {
                cacheHolder.cache.release();
            } catch (Exception e) {
                Log.w(TAG, "Cache release failed: " + e.getClass().getSimpleName());
            }
            sCacheHolderMap.remove(cachePath);
        }
    }

    // 16.0.0: never turn storage failure into a relative path during acquisition,
    // index lookup, export or cleanup. Keep the same Android user and volume.
    private static File appRoot(Context context, File root, String child) {
        if (root != null) return root;
        String path = context.getApplicationInfo().dataDir;
        File data = android.os.Build.VERSION.SDK_INT >= 24
            ? context.getDataDir() : (path == null ? null : new File(path));
        if (data == null || !data.isAbsolute()) throw new IllegalStateException("No app data directory");
        return new File(data, child);
    }

    static File filesRoot(Context context) {
        return appRoot(context, context.getFilesDir(), "files");
    }

    private static String buildCachePath(Context context, File cacheDir) {
        File parent = cacheDir;
        if (parent == null) {
            parent = appRoot(context, context.getCacheDir(), "cache");
            defaultCacheRoot = parent;
        }
        return new File(parent, "exo-v2").getAbsolutePath();
    }

    static final class CacheHolder {
        final String cachePath;
        final Cache cache;

        void release() {
            releaseCacheHolder(cachePath);
        }
        private int refCount;

        private CacheHolder(String cachePath, Cache cache) {
            this.cachePath = cachePath;
            this.cache = cache;
        }
    }


    /**
     * 获取SourceFactory
     */
    public static DataSource.Factory getDataSourceFactory(Context context, boolean preview, String uerAgent, Map<String, String> mapHeadData) {
        return getDataSourceFactory(context, preview, uerAgent, mapHeadData, legacyInterceptor);
    }

    private static DataSource.Factory getDataSourceFactory(Context context, boolean preview, String userAgent,
                                                            Map<String, String> headers,
                                                            Media3SourceInterceptor interceptor) {
        DefaultDataSource.Factory factory = new DefaultDataSource.Factory(context,
            getHttpDataSourceFactory(context, preview, userAgent, headers, interceptor));
        if (preview) {
            factory.setTransferListener(new DefaultBandwidthMeter.Builder(context).build());
        }
        return factory;
    }

    public static DataSource.Factory getHttpDataSourceFactory(Context context, boolean preview, String uerAgent, Map<String, String> mapHeadData) {
        return getHttpDataSourceFactory(context, preview, uerAgent, mapHeadData, legacyInterceptor);
    }

    static DataSource.Factory getHttpDataSourceFactory(Context context, boolean preview, String uerAgent,
                                                                Map<String, String> mapHeadData,
                                                                Media3SourceInterceptor interceptor) {
        if (uerAgent == null && mapHeadData != null) uerAgent = mapHeadData.get("User-Agent");
        if (uerAgent == null) uerAgent = Util.getUserAgent(context, TAG);
        int connectTimeout = DefaultHttpDataSource.DEFAULT_CONNECT_TIMEOUT_MILLIS;
        int readTimeout = DefaultHttpDataSource.DEFAULT_READ_TIMEOUT_MILLIS;
        if (sHttpConnectTimeout > 0) {
            connectTimeout = sHttpConnectTimeout;
        }
        if (sHttpReadTimeout > 0) {
            readTimeout = sHttpReadTimeout;
        }
        boolean allowCrossProtocolRedirects = false;
        if (mapHeadData != null && mapHeadData.size() > 0) {
            allowCrossProtocolRedirects = "true".equals(mapHeadData.get("allowCrossProtocolRedirects"));
        }
        DataSource.Factory dataSourceFactory = null;
        if (interceptor != null) {
            dataSourceFactory = interceptor.
                getHttpDataSourceFactory(uerAgent, preview ? null :
                        new DefaultBandwidthMeter.Builder(context.getApplicationContext()).build(),
                    connectTimeout, readTimeout, mapHeadData, allowCrossProtocolRedirects);
        }
        if (dataSourceFactory == null) {
            dataSourceFactory = new DefaultHttpDataSource.Factory()
                .setUserAgent(uerAgent)
                .setAllowCrossProtocolRedirects(allowCrossProtocolRedirects)
                .setConnectTimeoutMs(connectTimeout)
                .setReadTimeoutMs(readTimeout)
                .setTransferListener(preview ? null : new DefaultBandwidthMeter.Builder(context.getApplicationContext()).build());
            if (mapHeadData != null && mapHeadData.size() > 0) {
                Map<String, String> properties = new HashMap<>();
                for (Map.Entry<String, String> entry : mapHeadData.entrySet()) {
                    if (entry.getKey() != null && entry.getValue() != null
                        && !"allowCrossProtocolRedirects".equals(entry.getKey())) {
                        properties.put(entry.getKey(), entry.getValue());
                    }
                }
                if (!properties.isEmpty()) {
                    ((DefaultHttpDataSource.Factory) dataSourceFactory).setDefaultRequestProperties(properties);
                }
            }
        }
        return dataSourceFactory;
    }

    private static boolean isProgressive(String url, String type) {
        return !TextUtils.isEmpty(url) && inferContentType(url, type) == C.CONTENT_TYPE_OTHER;
    }

    static boolean complete(Cache cache, String key) {
        if (cache == null || key == null || key.isEmpty()) return false;
        long length = ContentMetadata.getContentLength(cache.getContentMetadata(key));
        return length > 0 && cache.isCached(key, 0, length);
    }

    // Post-15.0.0 N05–N07: acquire and inspect both indexes on the cache worker.
    // A whole manifest alone is not proof that all selected tracks are offline.
    protected static class PreparedCache implements AutoCloseable {
        final CacheHolder streaming;
        final CacheHolder downloads;
        final boolean complete;
        final boolean useStreamingOnly;
        final DownloadRequest adaptiveDownload;
        private final String source;
        private final File directory;
        private final int contentType;
        private final String scope;
        private boolean closed;

        boolean matches(String url, File dir, int type, Map<String, String> headers) {
            return url.equals(source) && type == contentType && java.util.Objects.equals(directory, dir)
                && scope.equals(cacheScope(headers));
        }

        boolean useDownloads() {
            return (complete && !useStreamingOnly) || adaptiveDownload != null;
        }

        protected PreparedCache(Context context, File dir, String url, String type, Map<String, String> headers) {
            this(context, dir, url, type, headers, true);
        }

        PreparedCache(Context context, File dir, String url, String type, Map<String, String> headers,
                      boolean forPlayback) {
            this(context, dir, url, TextUtils.isEmpty(url) ? C.CONTENT_TYPE_OTHER : inferContentType(url, type),
                headers, forPlayback);
        }

        private PreparedCache(Context context, File dir, String url, int type, Map<String, String> headers,
                              boolean forPlayback) {
            headers = CacheHelper.snapshotHeaders(headers);
            source = url;
            directory = dir;
            scope = cacheScope(headers);
            contentType = type;
            CacheHolder stream = null;
            CacheHolder retained = null;
            try {
                stream = getOrCreateCacheHolder(context, dir, true, true);
                retained = acquireDownloads(context, dir, headers, false);
                boolean progressive = !TextUtils.isEmpty(url) && type == C.CONTENT_TYPE_OTHER;
                boolean downloaded = progressive && retained != null
                    && refreshCompletion(retained.cache, retained.cachePath, buildCacheKey(url));
                // A stale partial download must never overlay a verified complete stream entry.
                useStreamingOnly = progressive && !downloaded && stream != null
                    && refreshCompletion(stream.cache, stream.cachePath, buildCacheKey(url, headers));
                complete = downloaded || useStreamingOnly;
                adaptiveDownload = forPlayback && !progressive && retained != null && !TextUtils.isEmpty(url)
                    ? CacheHelper.completedAdaptive(context, dir, headers, url, contentType, retained.cache) : null;
                streaming = stream;
                downloads = retained;
            } catch (RuntimeException e) {
                if (stream != null) stream.release();
                if (retained != null) retained.release();
                throw e;
            }
        }

        @Override public synchronized void close() {
            // 16.0.0: cancellation and owner release may converge. A second
            // decrement would evict another player's lease on the same path.
            if (closed) return;
            closed = true;
            CACHE_IO.execute(() -> {
                if (streaming != null) streaming.release();
                if (downloads != null) downloads.release();
            });
        }
    }
}
