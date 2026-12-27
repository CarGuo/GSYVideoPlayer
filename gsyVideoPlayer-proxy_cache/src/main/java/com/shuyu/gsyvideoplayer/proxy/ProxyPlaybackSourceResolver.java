package com.shuyu.gsyvideoplayer.proxy;

import android.content.Context;
import android.net.Uri;

import com.danikula.videocache.HttpProxyCacheServer;
import com.danikula.videocache.ProxyRequest;
import com.danikula.videocache.StorageUtils;
import com.danikula.videocache.file.FileCache;
import com.danikula.videocache.file.Md5FileNameGenerator;
import com.shuyu.gsyvideoplayer.core.PlaybackItem;
import com.shuyu.gsyvideoplayer.core.engine.PlaybackSourceResolver;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 17.0.0. Progressive VOD only. A manifest can reference other URLs and cannot be
 * made offline by caching the top-level file. Never proxy a live stream or a playlist.
 */
public final class ProxyPlaybackSourceResolver implements PlaybackSourceResolver {
    private static final Map<File, Server> SERVERS = new HashMap<>();
    private static final Md5FileNameGenerator NAMES = new Md5FileNameGenerator();

    private static final class Server {
        final HttpProxyCacheServer proxy;
        int clients;
        Server(Context app, File directory) {
            proxy = new HttpProxyCacheServer.Builder(app).cacheDirectory(directory)
                .fileNameGenerator(NAMES).build();
        }
    }

    private static Server acquire(Context app, File dir) {
        synchronized (SERVERS) {
            Server server = SERVERS.get(dir);
            if (server == null) {
                server = new Server(app, dir);
                SERVERS.put(dir, server);
            }
            server.clients++;
            return server;
        }
    }

    private static void release(File directory, Server server) {
        synchronized (SERVERS) {
            if (--server.clients != 0) return;
            SERVERS.remove(directory);
            server.proxy.shutdown();
        }
    }

    /** 17.0.0. Tests whether this source can use the proxy, independent of user opt-in.
     * Does not start a server, read the disk or promise that any bytes have been cached. */
    public static boolean supportsCaching(PlaybackItem item) {
        return supportsCaching(item, Uri.parse(item.url));
    }

    private static boolean supportsCaching(PlaybackItem item, Uri uri) {
        return !item.live && ("https".equals(uri.getScheme()) || "http".equals(uri.getScheme()))
            && progressive(item, uri);
    }

    static File directory(Context app, PlaybackItem item) throws IOException {
        File parent = item.cacheDir != null ? item.cacheDir : StorageUtils.getIndividualCacheDirectory(app);
        return new File(parent, "gsy-proxy-v3").getCanonicalFile();
    }

    static File target(Context app, PlaybackItem item) throws IOException {
        ProxyRequest request = new ProxyRequest(item.url, item.headers);
        return new File(directory(app, item), request.fileName(NAMES));
    }

    @Override public Source resolve(Context app, PlaybackItem item) throws IOException {
        Uri uri = Uri.parse(item.url);
        if (!item.cache || !supportsCaching(item, uri)) {
            // 17.0.0. Packaged resources often end in an integer ID, not a file extension.
            // Keep the playlist and manifest checks even for a packaged URL.
            boolean local = item.url.startsWith("/") || "file".equals(uri.getScheme()) || packaged(uri);
            if (item.offlineOnly && (!local || item.live || !progressive(item, uri))) {
                throw new FileNotFoundException("No offline representation for this source");
            }
            return new Source(item.url, item.headers, null);
        }
        File dir = directory(app, item);
        ProxyRequest request = new ProxyRequest(item.url, item.headers);
        if (item.offlineOnly) {
            File file = new File(dir, request.fileName(NAMES));
            FileCache.Lease lease = FileCache.retainIfComplete(file);
            if (lease == null) throw new FileNotFoundException("No complete cached file for this request");
            return new Source(Uri.fromFile(file).toString(), null, lease::close, true);
        }
        Server server = acquire(app, dir);
        try {
            HttpProxyCacheServer.Subscription route = server.proxy.subscribe(request, null);
            // The origin headers belong to the proxy. Never send them to the local socket.
            String url = route.getPlaybackUrl();
            return new Source(url, null, () -> {
                try { route.close(); } finally { release(dir, server); }
            }, "file".equals(Uri.parse(url).getScheme()));
        } catch (RuntimeException | Error e) {
            release(dir, server);
            throw e;
        }
    }

    private static boolean packaged(Uri uri) {
        return "assets".equals(uri.getScheme()) || "android.resource".equals(uri.getScheme());
    }

    private static boolean progressive(PlaybackItem item, Uri uri) {
        String path = uri.getLastPathSegment();
        if (path != null) {
            path = path.toLowerCase(Locale.US);
            if (path.endsWith(".m3u8") || path.endsWith(".m3u") || path.endsWith(".mpd")
                || path.endsWith(".ism") || path.endsWith(".isml") || path.equals("manifest")) return false;
        }
        String suffix = item.overrideExtension;
        if (suffix == null || suffix.isEmpty()) {
            int dot = path == null ? -1 : path.lastIndexOf('.');
            suffix = dot < 0 ? "" : path.substring(dot + 1);
        }
        if (suffix.startsWith(".")) suffix = suffix.substring(1);
        String type = item.mimeType == null ? "" : item.mimeType.toLowerCase(Locale.US);
        if (type.contains("mpegurl") || type.contains("dash+xml") || type.contains("sstr+xml")) return false;
        switch (suffix.toLowerCase(Locale.US)) {
            case "mp4": case "m4v": case "m4a": case "mp3": case "mov": case "mkv":
            case "webm": case "ogg": case "opus": case "wav": case "flac": case "aac":
            case "3gp": case "ts": case "flv": case "avi": return true;
            case "": return packaged(uri) || type.startsWith("audio/") || type.startsWith("video/");
            default: return false;
        }
    }
}
