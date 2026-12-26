package com.danikula.videocache;

import static com.danikula.videocache.Preconditions.checkAllNotNull;
import static com.danikula.videocache.Preconditions.checkNotNull;

import android.content.Context;
import android.net.Uri;

import com.danikula.videocache.file.DiskUsage;
import com.danikula.videocache.file.FileNameGenerator;
import com.danikula.videocache.file.FileCache;
import com.danikula.videocache.file.Md5FileNameGenerator;
import com.danikula.videocache.file.TotalCountLruDiskUsage;
import com.danikula.videocache.file.TotalSizeLruDiskUsage;
import com.danikula.videocache.headers.EmptyHeadersInjector;
import com.danikula.videocache.headers.HeaderInjector;
import com.danikula.videocache.sourcestorage.SourceInfoStorage;
import com.danikula.videocache.sourcestorage.SourceInfoStorageFactory;

import java.io.File;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.TrustManager;

/**
 * Simple lightweight proxy server with file caching support that handles HTTP requests.
 * Typical usage:
 * <pre><code>
 * public onCreate(Bundle state) {
 *      super.onCreate(state);
 *
 *      HttpProxyCacheServer proxy = getProxy();
 *      String proxyUrl = proxy.getProxyUrl(VIDEO_URL);
 *      videoView.setVideoPath(proxyUrl);
 * }
 *
 * private HttpProxyCacheServer getProxy() {
 * // should return single instance of HttpProxyCacheServer shared for whole app.
 * }
 * </code></pre>
 *
 * @author Alexey Danilov (danikula@gmail.com).
 */
public class HttpProxyCacheServer {

    private static final String PROXY_HOST = "127.0.0.1";

    private static final String REQUEST_PREFIX = "request/";
    private final Object clientsLock = new Object();
    private final ExecutorService socketProcessor = new ThreadPoolExecutor(8, 8, 30, TimeUnit.SECONDS,
        new ArrayBlockingQueue<>(32), runnable -> new Thread(runnable, "GSY proxy socket"));
    private final Map<String, HttpProxyCacheServerClients> clientsMap = new HashMap<>();
    private final Map<String, ProxyRequest> routes = new HashMap<>();
    private final Set<Socket> sockets = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final ServerSocket serverSocket;
    private final Config config;
    private volatile boolean closed;

    public HttpProxyCacheServer(Context context) {
        this(new Builder(context).buildConfig());
    }

    // Post-15.0.0 N07/N08: bind before returning. The kernel queues connections
    // before accept() runs. No main-thread latch, probe or global ProxySelector.
    private HttpProxyCacheServer(Config config) {
        this.config = checkNotNull(config);
        try {
            serverSocket = new ServerSocket(0, 16, InetAddress.getByName(PROXY_HOST));
            new Thread(this::waitForRequest, "GSY proxy accept").start();
        } catch (IOException e) {
            socketProcessor.shutdown();
            throw new IllegalStateException("Error starting local proxy server", e);
        }
    }

    /** A playback owns this registration until it replaces or releases its data source. */
    public final class Subscription implements AutoCloseable {
        private final String route;
        private final String playbackUrl;
        private final CacheListener listener;
        private final FileCache.Lease fileLease;

        private Subscription(String route, String playbackUrl, CacheListener listener, FileCache.Lease fileLease) {
            this.fileLease = fileLease;
            this.route = route;
            this.playbackUrl = playbackUrl;
            this.listener = listener;
        }

        public String getPlaybackUrl() {
            return playbackUrl;
        }

        @Override public void close() {
            if (fileLease != null) {
                fileLease.close();
                return;
            }
            synchronized (clientsLock) {
                ProxyRequest request = routes.remove(route);
                if (request == null) return;
                HttpProxyCacheServerClients client = clientsMap.get(request.key());
                client.unsubscribe(listener);
                if (client.idle()) clientsMap.remove(request.key());
            }
        }
    }

    public Subscription subscribe(ProxyRequest request, CacheListener listener) {
        File cached = config.generateCacheFile(request);
        FileCache.Lease lease = FileCache.retainIfComplete(cached);
        if (lease != null) {
            touchFileSafely(cached);
            return new Subscription(null, Uri.fromFile(cached).toString(), null, lease);
        }
        synchronized (clientsLock) {
            if (closed) throw new IllegalStateException("Closed proxy server");
            String route = REQUEST_PREFIX + UUID.randomUUID();
            routes.put(route, request);
            clients(request).subscribe(listener);
            return new Subscription(route, proxyUrl(route), listener, null);
        }
    }

    /** 16.0.0: 供宿主缓存管理器解析当前请求在磁盘上的唯一缓存文件路径。 */
    public File getCacheFile(ProxyRequest request) {
        return config.generateCacheFile(request);
    }

    public String getProxyUrl(String url) {
        return getProxyUrl(url, true);
    }

    /** Compatibility entry point for callers managing the lifetime of their own server. */
    public String getProxyUrl(String url, boolean allowCachedFileUri) {
        ProxyRequest request = legacyRequest(url);
        File file = config.generateCacheFile(request);
        if (allowCachedFileUri && file.isFile()) {
            touchFileSafely(file);
            return Uri.fromFile(file).toString();
        }
        return closed ? url : proxyUrl(ProxyCacheUtils.encode(url));
    }

    private String proxyUrl(String route) {
        return String.format(Locale.US, "http://%s:%d/%s", PROXY_HOST, serverSocket.getLocalPort(), route);
    }

    private ProxyRequest legacyRequest(String url) {
        return new ProxyRequest(url, config.headerInjector.addHeaders(url));
    }

    public void registerCacheListener(CacheListener listener, String url) {
        checkAllNotNull(listener, url);
        ProxyRequest request = legacyRequest(url);
        synchronized (clientsLock) {
            if (!closed) clients(request).registerCacheListener(listener);
        }
    }

    public void unregisterCacheListener(CacheListener listener, String url) {
        checkAllNotNull(listener, url);
        ProxyRequest request = legacyRequest(url);
        synchronized (clientsLock) {
            HttpProxyCacheServerClients client = clientsMap.get(request.key());
            if (client == null) return;
            client.unregisterCacheListener(listener);
            if (client.idle()) clientsMap.remove(request.key());
        }
    }

    public void unregisterCacheListener(CacheListener listener) {
        checkNotNull(listener);
        synchronized (clientsLock) {
            Iterator<HttpProxyCacheServerClients> iterator = clientsMap.values().iterator();
            while (iterator.hasNext()) {
                HttpProxyCacheServerClients client = iterator.next();
                client.unregisterCacheListener(listener);
                if (client.idle()) iterator.remove();
            }
        }
    }

    public boolean isCached(String url) {
        return config.generateCacheFile(legacyRequest(url)).isFile();
    }

    public boolean isShutdown() {
        return closed;
    }

    public void shutdown() {
        synchronized (clientsLock) {
            if (closed) return;
            closed = true;
            routes.clear();
            for (HttpProxyCacheServerClients client : clientsMap.values()) client.shutdown();
            clientsMap.clear();
        }
        try {
            serverSocket.close();
        } catch (IOException ignored) {
        }
        for (Socket socket : sockets) releaseSocket(socket);
        socketProcessor.shutdownNow();
        config.sourceInfoStorage.release();
    }

    private void touchFileSafely(File file) {
        try {
            config.diskUsage.touch(file);
        } catch (IOException error) {
            HttpProxyCacheDebuger.printfError("Cannot update cache access time");
        }
    }

    private void waitForRequest() {
        while (!closed) {
            try {
                Socket socket = serverSocket.accept();
                sockets.add(socket);
                try {
                    if (closed) releaseSocket(socket);
                    else socketProcessor.execute(() -> processSocket(socket));
                } catch (RejectedExecutionException busy) {
                    releaseSocket(socket);
                }
            } catch (IOException error) {
                if (closed || serverSocket.isClosed()) {
                    shutdown();
                    break;
                }
                HttpProxyCacheDebuger.printfWarning("Proxy accept failed: " + error.getClass().getSimpleName());
            }
        }
    }

    private void processSocket(Socket socket) {
        try {
            socket.setSoTimeout(10000);
            GetRequest get = GetRequest.read(socket.getInputStream());
            ProxyRequest request = get.uri.startsWith(REQUEST_PREFIX)
                ? null : legacyRequest(ProxyCacheUtils.decode(get.uri));
            HttpProxyCacheServerClients client;
            synchronized (clientsLock) {
                if (closed) return;
                if (request == null) request = routes.get(get.uri);
                if (request == null) return;
                client = clients(request);
                client.reserve();
            }
            try {
                client.processRequest(get, socket);
            } finally {
                synchronized (clientsLock) {
                    client.finish();
                    if (client.idle()) clientsMap.remove(request.key());
                }
            }
        } catch (ProxyCacheException | IOException | IllegalArgumentException error) {
            if (!closed) HttpProxyCacheDebuger.printfWarning("Proxy request failed: " + error.getClass().getSimpleName());
        } finally {
            releaseSocket(socket);
        }
    }

    private HttpProxyCacheServerClients clients(ProxyRequest request) {
        HttpProxyCacheServerClients client = clientsMap.get(request.key());
        if (client == null) {
            client = new HttpProxyCacheServerClients(request, config);
            clientsMap.put(request.key(), client);
        }
        return client;
    }

    private void releaseSocket(Socket socket) {
        sockets.remove(socket);
        try {
            socket.close();
        } catch (IOException ignored) {
        }
    }

    /**
     * Builder for {@link HttpProxyCacheServer}.
     */
    public static final class Builder {

        private static final long DEFAULT_MAX_SIZE = 512 * 1024 * 1024;

        private final Context context;
        private File cacheRoot;
        private FileNameGenerator fileNameGenerator;
        private DiskUsage diskUsage;
        private final SourceInfoStorage sourceInfoStorage;
        private HeaderInjector headerInjector;
        private HostnameVerifier v;
        private TrustManager[] trustAllCerts;

        public Builder(Context context) {
            this.sourceInfoStorage = SourceInfoStorageFactory.newEmptySourceInfoStorage();
            Context app = context.getApplicationContext();
            this.context = app != null ? app : context;
            this.diskUsage = new TotalSizeLruDiskUsage(DEFAULT_MAX_SIZE);
            this.fileNameGenerator = new Md5FileNameGenerator();
            this.headerInjector = new EmptyHeadersInjector();
        }

        /**
         * Overrides default cache folder to be used for caching files.
         * <p>
         * See {@link StorageUtils#getIndividualCacheDirectory(Context)} for the default root.
         * </p>
         * <b>Note</b> directory must be used <b>only</b> for AndroidVideoCache files.
         *
         * @param file a cache directory, can't be null.
         * @return a builder.
         */
        public Builder cacheDirectory(File file) {
            this.cacheRoot = checkNotNull(file);
            return this;
        }

        /**
         * Overrides default cache file name generator {@link Md5FileNameGenerator} .
         *
         * @param fileNameGenerator a new file name generator.
         * @return a builder.
         */
        public Builder fileNameGenerator(FileNameGenerator fileNameGenerator) {
            this.fileNameGenerator = checkNotNull(fileNameGenerator);
            return this;
        }

        /**
         * Sets max cache size in bytes.
         * <p>
         * All files that exceeds limit will be deleted using LRU strategy.
         * Default value is 512 Mb.
         * </p>
         * Note this method overrides result of calling {@link #maxCacheFilesCount(int)}
         *
         * @param maxSize max cache size in bytes.
         * @return a builder.
         */
        public Builder maxCacheSize(long maxSize) {
            this.diskUsage = new TotalSizeLruDiskUsage(maxSize);
            return this;
        }

        /**
         * Sets max cache files count.
         * All files that exceeds limit will be deleted using LRU strategy.
         * Note this method overrides result of calling {@link #maxCacheSize(long)}
         *
         * @param count max cache files count.
         * @return a builder.
         */
        public Builder maxCacheFilesCount(int count) {
            this.diskUsage = new TotalCountLruDiskUsage(count);
            return this;
        }

        /**
         * Set custom DiskUsage logic for handling when to keep or clean cache.
         *
         * @param diskUsage a disk usage strategy, cant be {@code null}.
         * @return a builder.
         */
        public Builder diskUsage(DiskUsage diskUsage) {
            this.diskUsage = checkNotNull(diskUsage);
            return this;
        }

        /**
         * Add headers along the request to the server
         *
         * @param headerInjector to inject header base on url
         * @return a builder
         */
        public Builder headerInjector(HeaderInjector headerInjector) {
            this.headerInjector = checkNotNull(headerInjector);
            return this;
        }


        public Builder hostnameVerifier(HostnameVerifier v) {
            this.v = v;
            return this;
        }


        public Builder trustAllCerts(TrustManager[] trustAllCerts) {
            this.trustAllCerts = trustAllCerts;
            return this;
        }

        /**
         * Builds new instance of {@link HttpProxyCacheServer}.
         *
         * @return proxy cache. Only single instance should be used across whole app.
         */
        public HttpProxyCacheServer build() {
            Config config = buildConfig();
            return new HttpProxyCacheServer(config);
        }

        private Config buildConfig() {
            // 16.0.0: an explicit directory must not probe or create the default root.
            File root = cacheRoot == null ? StorageUtils.getIndividualCacheDirectory(context) : cacheRoot;
            return new Config(root, fileNameGenerator, diskUsage, sourceInfoStorage, headerInjector, v, trustAllCerts);
        }

    }
}
