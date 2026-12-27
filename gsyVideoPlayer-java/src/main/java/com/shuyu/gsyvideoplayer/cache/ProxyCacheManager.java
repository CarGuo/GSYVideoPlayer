package com.shuyu.gsyvideoplayer.cache;

import android.content.Context;
import android.net.Uri;
import android.os.Looper;

import com.danikula.videocache.CacheListener;
import com.danikula.videocache.HttpProxyCacheServer;
import com.danikula.videocache.ProxyRequest;
import com.danikula.videocache.ProxyCacheUtils;
import com.danikula.videocache.StorageUtils;
import com.danikula.videocache.file.FileNameGenerator;
import com.danikula.videocache.file.FileCache;
import com.danikula.videocache.file.LruDiskUsage;
import com.danikula.videocache.file.TotalCountLruDiskUsage;
import com.danikula.videocache.file.TotalSizeLruDiskUsage;
import com.danikula.videocache.file.Md5FileNameGenerator;
import com.shuyu.gsyvideoplayer.model.GSYModel;

import java.io.File;
import java.io.IOException;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.TrustManager;

import tv.danmaku.ijk.media.player.IMediaPlayer;

/** One active playback per manager. The server is shared only within a cache directory. */
public class ProxyCacheManager implements ICacheManager, CacheListener, CachePreparation {
    public static long DEFAULT_MAX_SIZE = 512 * 1024 * 1024;
    public static int DEFAULT_MAX_COUNT = -1;

    protected HttpProxyCacheServer proxy;
    protected File mCacheDir;
    protected volatile boolean mCacheFile;
    protected ProxyCacheUserAgentHeadersInjector userAgentHeadersInjector = new ProxyCacheUserAgentHeadersInjector();

    private static final ProxyCacheManager INSTANCE = new ProxyCacheManager();
    private static final Map<File, SharedServer> SERVERS = new HashMap<>();
    private static volatile File defaultDirectory;
    private static final Pattern LEGACY_MD5_FILE = Pattern.compile("^[a-f0-9]{32}(\\.[A-Za-z0-9]{1,4})?(\\.download)?$");
    private static final ExecutorService CLEANUP = Executors.newSingleThreadExecutor();
    private static volatile FileNameGenerator fileNameGenerator;

    private volatile ICacheManager.ICacheAvailableListener cacheAvailableListener;
    private volatile HostnameVerifier v;
    private volatile TrustManager[] trustAllCerts;
    private Binding active;
    private boolean preparationCancelled;

    // 16.0.0: a prepared route belongs to one attempt. Legacy callers may also reuse
    // the same manager directly, including the public singleton, across source changes.
    private final class Binding implements CacheListener {
        final String url;
        final Map<String, String> headers;
        final File directory;
        SharedSubscription subscription;
        boolean prepared;

        Binding(String url, Map<String, String> headers, File directory) {
            this.url = url;
            this.headers = headers == null ? null : new HashMap<>(headers);
            this.directory = directory;
        }

        boolean matches(Binding other) {
            return Objects.equals(url, other.url) && Objects.equals(directory, other.directory)
                && Objects.equals(headers, other.headers);
        }

        @Override public void onCacheAvailable(File file, String source, int percent) {
            ICacheAvailableListener target;
            synchronized (ProxyCacheManager.this) {
                if (active != this) return;
                target = cacheAvailableListener;
            }
            if (target != null) target.onCacheAvailable(file, source, percent);
        }
    }

    public static synchronized ProxyCacheManager instance() {
        return INSTANCE;
    }

    @Override
    public void onCacheAvailable(File cacheFile, String url, int percent) {
        // 16.0.0: the writer has already committed the file and index together.
        // A late callback may outlive eviction. It cannot republish a stale hit.
        ICacheAvailableListener target = cacheAvailableListener;
        if (target != null) target.onCacheAvailable(cacheFile, url, percent);
    }

    static String cacheFilePath(Context context, File cacheDir, String url, Map<String, String> headers) {
        return new File(directory(context, cacheDir), new ProxyRequest(url, headers).fileName(generator())).getAbsolutePath();
    }

    private static boolean supports(String url) {
        Uri uri = Uri.parse(url);
        String path = uri.getPath();
        return ("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
            && !"127.0.0.1".equals(uri.getHost())
            && (path == null || (!path.toLowerCase(Locale.US).endsWith(".m3u8")
                && !path.toLowerCase(Locale.US).endsWith(".mpd")));
    }

    @Override
    public void prepareCache(Context context, GSYModel request) throws IOException {
        String url = request.getUrl();
        String type = request.getOverrideExtension();
        if (type != null && type.startsWith(".")) type = type.substring(1);
        boolean proxy = url != null && supports(url) && !"m3u8".equalsIgnoreCase(type) && !"mpd".equalsIgnoreCase(type);
        bind(context, new Binding(url, request.getMapHeadData(), request.getCachePath()), true, proxy);
    }

    /**
     * 16.0.0: Playback and prefetch must share the writer for a directory and request key.
     * Call on a worker thread. Close the subscription after the reader has finished with its URL.
     * Unlike getProxy, this does not transfer permanent ownership to the caller.
     */
    public static SharedSubscription subscribe(Context context, File cacheDir, ProxyRequest request,
                                               CacheListener listener) {
        SharedServer owner = acquire(context.getApplicationContext(), cacheDir, false);
        try {
            return new SharedSubscription(owner, request, listener);
        } catch (RuntimeException | Error failure) {
            releaseOwner(owner);
            throw failure;
        }
    }

    public static final class SharedSubscription implements AutoCloseable {
        private final SharedServer owner;
        private final ProxyRequest request;
        private final HttpProxyCacheServer.Subscription route;
        private boolean closed;

        private SharedSubscription(SharedServer owner, ProxyRequest request, CacheListener listener) {
            this.owner = owner;
            this.request = request;
            route = owner.server.subscribe(request, listener);
        }

        public String getPlaybackUrl() {
            return route.getPlaybackUrl();
        }

        /** Checks the committed file on disk. Call on a worker thread. */
        public boolean isCached() {
            return FileCache.refreshCompletion(owner.server.getCacheFile(request));
        }

        @Override public synchronized void close() {
            if (closed) return;
            closed = true;
            // Both tasks run on CLEANUP in FIFO order. Detach only our route before dropping its owner.
            CLEANUP.execute(route::close);
            releaseOwner(owner);
        }
    }

    private Binding bind(Context context, Binding next, boolean preparing, boolean useProxy) {
        SharedSubscription previous;
        synchronized (this) {
            // A delayed worker must not replace a later direct call, even after release().
            if (preparing && (preparationCancelled || active != null)) {
                throw new IllegalStateException("Cancelled cache preparation");
            }
            if (active != null && active.prepared && active.matches(next)) {
                active.prepared = false;
                return active;
            }
            previous = active == null ? null : active.subscription;
            active = next;
            mCacheFile = false;
        }
        if (previous != null) previous.close();
        SharedSubscription pending = null;
        try {
            if (useProxy) {
                pending = subscribe(context, next.directory, new ProxyRequest(next.url, next.headers), next);
            }
            synchronized (this) {
                if (active != next) throw new IllegalStateException("Cancelled cache request");
                next.subscription = pending;
                next.prepared = preparing;
                mCacheFile = pending != null && pending.getPlaybackUrl().startsWith("file:");
                return next;
            }
        } catch (RuntimeException | Error failure) {
            if (pending != null) pending.close();
            discard(next);
            throw failure;
        }
    }

    @Override
    public void doCacheLogic(Context context, IMediaPlayer player, String url, Map<String, String> headers, File cachePath) {
        Binding binding = bind(context, new Binding(url, headers, cachePath), false, supports(url));
        boolean assigned = false;
        try {
            synchronized (this) {
                if (active != binding) throw new IllegalStateException("Cancelled cache request");
                if (binding.subscription != null) {
                    url = binding.subscription.getPlaybackUrl();
                    headers = Collections.emptyMap();
                } else {
                    headers = binding.headers;
                    mCacheFile = !url.startsWith("http") && !url.startsWith("rtmp") && !url.startsWith("rtsp");
                }
            }
            player.setDataSource(context, Uri.parse(url), headers);
            assigned = true;
        } catch (IOException error) {
            throw new IllegalStateException("Cannot open cached media", error);
        } finally {
            if (!assigned) discard(binding);
        }
    }

    // A late setDataSource failure can only close its own route. Null is an explicit release.
    private void discard(Binding owner) {
        SharedSubscription previous;
        synchronized (this) {
            if (owner != null && active != owner) return;
            if (owner == null) {
                preparationCancelled = true;
                cacheAvailableListener = null;
            }
            previous = active == null ? null : active.subscription;
            active = null;
            mCacheFile = false;
        }
        if (previous != null) previous.close();
    }

    @Override
    public void release() {
        discard(null);
    }

    @Override
    public boolean cachePreview(Context context, File cacheDir, String url) {
        return cachePreview(context, cacheDir, url, null);
    }

    @Override
    public boolean cachePreview(Context context, File cacheDir, String url, Map<String, String> headers) {
        if (url == null || !supports(url)) return false;
        // 16.0.0: resolving a cold default root may mount or create storage.
        // Only background lookups resolve it and validate the disk entry.
        if (Looper.myLooper() == Looper.getMainLooper()) {
            File root = cacheDir == null ? defaultDirectory : directory(context, cacheDir);
            return root != null && FileCache.isKnownComplete(
                new File(root, new ProxyRequest(url, headers).fileName(generator())));
        }
        return FileCache.refreshCompletion(new File(cacheFilePath(context, cacheDir, url, headers)));
    }

    @Override
    public void probeCacheAsync(Context context, File cacheDir, String url, Map<String, String> headers) {
        if (url == null || !supports(url)) return;
        final Context app = context.getApplicationContext();
        final Map<String, String> snapshot = headers == null ? Collections.emptyMap() : new HashMap<>(headers);
        CLEANUP.execute(() -> {
            try {
                String path = cacheFilePath(app, cacheDir, url, snapshot);
                FileCache.refreshCompletion(new File(path));
            } catch (IllegalArgumentException ignored) {
            }
        });
    }

    @Override
    public boolean hadCached() {
        return mCacheFile;
    }

    @Override
    public void setCacheAvailableListener(ICacheAvailableListener listener) {
        cacheAvailableListener = listener;
    }

    private static File directory(Context context, File parent) {
        if (parent != null) return new File(parent, "gsy-proxy-v2").getAbsoluteFile();
        File base = StorageUtils.getIndividualCacheDirectory(context.getApplicationContext());
        File root = new File(base, "gsy-proxy-v2").getAbsoluteFile();
        defaultDirectory = root;
        return root;
    }

    private static FileNameGenerator generator() {
        FileNameGenerator custom = fileNameGenerator;
        FileNameGenerator base = custom == null ? new Md5FileNameGenerator() : custom;
        return url -> {
            String raw = base.generate(url);
            if (raw == null || raw.isEmpty() || raw.contains("/") || raw.equals(".") || raw.equals("..")
                || raw.endsWith(".download") || raw.endsWith(".download.etag")) {
                throw new IllegalArgumentException("Invalid cache file name");
            }
            if (raw.length() > 160) {
                raw = ProxyCacheUtils.computeMD5(raw);
            }
            return "gsy-" + raw;
        };
    }

    @Override
    public void clearCache(Context context, File cachePath, String url) {
        Context application = context.getApplicationContext();
        FileNameGenerator names = generator();
        Runnable clear = () -> {
            File folder = directory(application, cachePath);
            String name = url == null || url.isEmpty() ? null : names.generate(url);
            clearOwnedFiles(folder, name);
            // 16.0.0: 清理默认缓存时同步回收旧版 v1 (<md5> / <md5>.download) 遗留文件，避免升级后空间永久滞留。
            if (cachePath == null) {
                // Reuse the selected volume even if external storage changes during cleanup.
                clearLegacyMd5Files(folder.getParentFile(), url);
            }
        };
        if (Looper.myLooper() == Looper.getMainLooper()) CLEANUP.execute(clear);
        else clear.run();
    }

    static void clearLegacyMd5Files(File legacyRoot, String url) {
        if (legacyRoot == null || !legacyRoot.isDirectory() || !directChild(legacyRoot)) return;
        File[] files = legacyRoot.listFiles();
        if (files == null) return;
        String targetMd5 = url == null || url.isEmpty() ? null : ProxyCacheUtils.computeMD5(url);
        // 16.0.0: v1 retained the media extension. For a single URL require
        // the exact historical spelling, including a possible partial suffix.
        String legacyName = targetMd5 == null ? null : new Md5FileNameGenerator().generate(url);
        for (File file : files) {
            if (!file.isFile() || !directChild(file)) continue;
            String fname = file.getName();
            if (!LEGACY_MD5_FILE.matcher(fname).matches()) continue;
            if (targetMd5 == null || fname.equals(targetMd5) || fname.equals(targetMd5 + ".download")
                || fname.equals(legacyName) || fname.equals(legacyName + ".download")) {
                FileCache.deleteIfIdle(file);
            }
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

    private static String ownedName(File file) {
        String key = file.getName();
        if (key.length() > 65 && key.charAt(64) == '-' && key.substring(0, 64).matches("[a-f0-9]{64}")) {
            key = key.substring(65);
        }
        return key.startsWith("gsy-") && file.isFile() ? key : null;
    }

    // Post-15.0.0 N09 / #3531: never traverse or clear the caller's parent directory.
    static void clearOwnedFiles(File folder, String name) {
        if (!directChild(folder)) return;
        File[] files = folder.listFiles();
        if (files == null) return;
        for (File file : files) {
            String key = ownedName(file);
            if (key == null) continue;
            if (name == null || key.equals(name) || key.equals(name + ".download")
                || key.equals(name + ".download.etag")) {
                FileCache.deleteIfIdle(file);
            }
        }
    }

    private HttpProxyCacheServer buildServer(Context context, File root) {
        HttpProxyCacheServer.Builder builder = new HttpProxyCacheServer.Builder(context.getApplicationContext())
            .cacheDirectory(root).fileNameGenerator(generator()).headerInjector(userAgentHeadersInjector)
            .hostnameVerifier(v).trustAllCerts(trustAllCerts);
        LruDiskUsage eviction = DEFAULT_MAX_COUNT > 0
            ? new TotalCountLruDiskUsage(DEFAULT_MAX_COUNT) : new TotalSizeLruDiskUsage(DEFAULT_MAX_SIZE);
        eviction.setFileFilter(file -> ownedName(file) != null);
        return builder.diskUsage(eviction).build();
    }

    public HttpProxyCacheServer newProxy(Context context, File file) {
        mCacheDir = file;
        return buildServer(context, directory(context, file));
    }

    public HttpProxyCacheServer newProxy(Context context) {
        return newProxy(context, null);
    }

    public void setProxy(HttpProxyCacheServer proxy) {
        this.proxy = proxy;
    }

    protected static HttpProxyCacheServer getProxy(Context context) {
        return getProxy(context, null);
    }

    public static HttpProxyCacheServer getProxy(Context context, File file) {
        return acquire(context, file, true).server;
    }

    private static SharedServer acquire(Context context, File file, boolean external) {
        File root = directory(context, file);
        synchronized (SERVERS) {
            SharedServer shared = SERVERS.get(root);
            if (shared == null || shared.server.isShutdown()) {
                HttpProxyCacheServer custom = file == null ? INSTANCE.proxy : null;
                boolean provided = custom != null && !custom.isShutdown();
                shared = new SharedServer(root, provided ? custom : INSTANCE.buildServer(context, root));
                shared.externallyOwned = provided;
                SERVERS.put(root, shared);
            }
            if (external) shared.externallyOwned = true;
            else shared.references++;
            return shared;
        }
    }

    private static void releaseOwner(SharedServer shared) {
        CLEANUP.execute(() -> {
            synchronized (SERVERS) {
                if (--shared.references == 0 && !shared.externallyOwned) {
                    if (SERVERS.get(shared.root) == shared) SERVERS.remove(shared.root);
                    shared.server.shutdown();
                }
            }
        });
    }

    private static final class SharedServer {
        final File root;
        final HttpProxyCacheServer server;
        boolean externallyOwned;
        int references;

        SharedServer(File root, HttpProxyCacheServer server) {
            this.root = root;
            this.server = server;
        }
    }

    public static void setFileNameGenerator(FileNameGenerator generator) {
        fileNameGenerator = generator;
    }

    public static void clearFileNameGenerator() {
        fileNameGenerator = null;
    }

    public HostnameVerifier getHostnameVerifier() {
        return v;
    }

    public void setHostnameVerifier(HostnameVerifier verifier) {
        v = verifier;
    }

    public TrustManager[] getTrustAllCerts() {
        // 17.0.0. A caller inspecting TLS configuration must not mutate a later request.
        TrustManager[] snapshot = trustAllCerts;
        return snapshot == null ? null : snapshot.clone();
    }

    public void setTrustAllCerts(TrustManager[] managers) {
        trustAllCerts = managers == null ? null : managers.clone();
    }
}
