package com.danikula.videocache;

import android.os.Handler;
import android.os.Looper;

import com.danikula.videocache.file.FileCache;
import com.danikula.videocache.sourcestorage.SourceInfoStorageFactory;

import java.io.IOException;
import java.net.Socket;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Reservations and listener membership are serialized by the server's clientsLock. */
final class HttpProxyCacheServerClients {
    private final ProxyRequest request;
    private final Config config;
    private final List<CacheListener> listeners = new CopyOnWriteArrayList<>();
    private volatile Handler main;
    private int reservations;
    private int subscriptions;
    private boolean closed;
    private volatile HttpProxyCache proxy;

    HttpProxyCacheServerClients(ProxyRequest request, Config config) {
        this.request = request;
        this.config = config;
    }

    void reserve() {
        // 16.0.0: a bounded reader may finish before the writer fails in the
        // background. Rotate only when no reader still owns this writer.
        if (reservations == 0 && proxy != null && proxy.failed()) closeProxy();
        reservations++;
    }

    synchronized HttpProxyCache begin() throws ProxyCacheException {
        if (closed) throw new ProxyCacheException("Closed proxy request");
        if (proxy == null) {
            // Request-specific headers and origins live only as long as the subscription.
            HttpUrlSource source = new HttpUrlSource(request.url, SourceInfoStorageFactory.newEmptySourceInfoStorage(),
                request, config.v, config.trustAllCerts);
            FileCache cache = new FileCache(config.generateCacheFile(request), config.diskUsage);
            HttpProxyCache writer = new HttpProxyCache(source, cache);
            writer.registerCacheListener((file, url, percent) -> {
                for (CacheListener entry : listeners) {
                    main.post(() -> {
                        // 16.0.0: the same subscription may already have a new writer.
                        if (proxy == writer && listeners.contains(entry)) entry.onCacheAvailable(file, url, percent);
                    });
                }
            });
            proxy = writer;
        }
        return proxy;
    }

    void processRequest(GetRequest getRequest, Socket socket) throws ProxyCacheException, IOException {
        begin().processRequest(getRequest, socket);
    }

    void finish() {
        reservations--;
        if (idle() || (reservations == 0 && proxy != null && proxy.failed())) closeProxy();
    }

    boolean idle() {
        return reservations == 0 && subscriptions == 0 && listeners.isEmpty();
    }

    void subscribe(CacheListener listener) {
        subscriptions++;
        if (listener != null) registerCacheListener(listener);
    }

    void unsubscribe(CacheListener listener) {
        subscriptions--;
        if (listener != null) listeners.remove(listener);
        if (idle()) closeProxy();
    }

    void registerCacheListener(CacheListener listener) {
        if (main == null) main = new Handler(Looper.getMainLooper());
        listeners.add(listener);
    }

    void unregisterCacheListener(CacheListener listener) {
        listeners.remove(listener);
        if (idle()) closeProxy();
    }

    private synchronized void closeProxy() {
        if (proxy != null) {
            proxy.registerCacheListener(null);
            proxy.shutdown();
            proxy = null;
        }
    }

    synchronized void shutdown() {
        closed = true;
        listeners.clear();
        if (main != null) main.removeCallbacksAndMessages(null);
        closeProxy();
    }
}
