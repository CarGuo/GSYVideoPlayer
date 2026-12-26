package com.danikula.videocache;

import static com.danikula.videocache.ProxyCacheUtils.DEFAULT_BUFFER_SIZE;

import com.danikula.videocache.file.FileCache;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

class HttpProxyCache extends ProxyCache {
    private static final double NO_CACHE_BARRIER = .2;
    private final HttpUrlSource source;
    private final FileCache cache;
    private final Set<HttpUrlSource> seeks = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private volatile CacheListener listener;
    private boolean prepared;
    private String mime;
    private long total;

    HttpProxyCache(HttpUrlSource source, FileCache cache) {
        super(source, cache);
        this.cache = cache;
        this.source = source;
    }

    public void registerCacheListener(CacheListener cacheListener) {
        this.listener = cacheListener;
    }

    private synchronized void prepare() throws ProxyCacheException {
        if (isStopped()) throw new ProxyCacheException("Closed media transfer");
        if (prepared) return;
        if (cache.isCompleted()) {
            total = cache.available();
            mime = ProxyCacheUtils.getSupposablyMime(source.getUrl());
        } else {
            try {
                source.prepareCache(cache);
                total = source.length();
                mime = source.getMime();
            } finally {
                // A connection may finish opening concurrently with a server shutdown.
                if (isStopped()) source.close();
            }
        }
        prepared = true;
    }

    public void processRequest(GetRequest request, Socket socket) throws IOException, ProxyCacheException {
        prepare();
        long total = this.total < 0 && cache.isCompleted() ? cache.available() : this.total;
        OutputStream out = new BufferedOutputStream(socket.getOutputStream());
        long offset = request.rangeOffset;
        if (request.partial && total >= 0 && offset >= total) {
            writeHeaders(out, "HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */" + total
                + "\r\nContent-Length: 0\r\n");
            out.flush();
            return;
        }
        // A range cannot be advertised without a known, valid response interval.
        boolean partial = request.partial && total > 0;
        if (!partial) offset = 0;
        long end = partial && request.rangeEnd >= 0 ? Math.min(total - 1, request.rangeEnd) : total - 1;
        long remaining = total >= 0 ? end - offset + 1 : Long.MAX_VALUE;
        String headers = partial ? "HTTP/1.1 206 Partial Content\r\n" : "HTTP/1.1 200 OK\r\n";
        if (total >= 0) headers += "Accept-Ranges: bytes\r\nContent-Length: " + remaining + "\r\n";
        if (partial) headers += "Content-Range: bytes " + offset + "-" + end + "/" + total + "\r\n";
        if (mime != null && !mime.isEmpty()) headers += "Content-Type: " + mime + "\r\n";
        HttpUrlSource direct = null;
        try {
            if (partial && source.supportsIndependentSeek() && offset > cache.available() + total * NO_CACHE_BARRIER) {
                direct = new HttpUrlSource(source);
                seeks.add(direct);
                if (isStopped()) throw new ProxyCacheException("Closed media transfer");
                try {
                    direct.open(offset);
                } catch (ProxyCacheException rejected) {
                    // 16.0.0: the origin may have switched versions during playback.
                    // Continue on the original sequential transfer before writing headers.
                    seeks.remove(direct);
                    direct.close();
                    direct = null;
                    if (isStopped()) throw rejected;
                }
            }
            writeHeaders(out, headers);
            byte[] buffer = new byte[DEFAULT_BUFFER_SIZE];
            while (remaining > 0) {
                int count = direct == null
                    ? read(buffer, offset, (int) Math.min(buffer.length, remaining))
                    : direct.read(buffer);
                if (count == -1) {
                    if (total >= 0 && !isStopped()) throw new ProxyCacheException("Truncated seek response");
                    break;
                }
                int sent = (int) Math.min(count, remaining);
                out.write(buffer, 0, sent);
                offset += sent;
                remaining -= sent;
            }
            out.flush();
        } finally {
            if (direct != null) {
                seeks.remove(direct);
                direct.close();
            }
        }
    }

    @Override
    public void shutdown() {
        super.shutdown();
        // Post-15.0.0 N08: a remote seek owns an independent origin connection.
        for (HttpUrlSource direct : seeks) {
            try {
                direct.close();
            } catch (ProxyCacheException error) {
                onError(error);
            }
        }
    }

    private void writeHeaders(OutputStream out, String headers) throws IOException {
        out.write((headers + "Connection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));
    }

    @Override
    protected void onCachePercentsAvailableChanged(int percents) {
        CacheListener target = listener;
        if (target != null) target.onCacheAvailable(cache.file, source.getUrl(), percents);
    }
}
