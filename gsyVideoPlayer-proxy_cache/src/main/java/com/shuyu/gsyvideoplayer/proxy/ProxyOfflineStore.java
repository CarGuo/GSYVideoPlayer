package com.shuyu.gsyvideoplayer.proxy;

import android.content.Context;
import android.os.CancellationSignal;
import android.os.Looper;

import com.danikula.videocache.file.FileCache;
import com.shuyu.gsyvideoplayer.core.OfflineMediaStore;
import com.shuyu.gsyvideoplayer.core.PlaybackItem;
import com.shuyu.gsyvideoplayer.core.engine.PlaybackSourceResolver.Source;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.URL;

/**
 * 17.0.0. Download progressive VOD through the exact playback lease. The caller
 * never opens the origin directly and never sends credentials to the proxy URL.
 * Completed files follow the proxy's disk eviction policy. Check before replay.
 */
public final class ProxyOfflineStore implements OfflineMediaStore {
    @Override public boolean supports(PlaybackItem item) {
        return ProxyPlaybackSourceResolver.supportsCaching(item);
    }

    private File target(Context app, PlaybackItem item) throws IOException {
        if (Looper.myLooper() == Looper.getMainLooper()) throw new IllegalStateException("Use a worker thread");
        if (!supports(item)) throw new IllegalArgumentException("Expected progressive HTTP(S) VOD");
        return ProxyPlaybackSourceResolver.target(app.getApplicationContext(), item);
    }

    @Override public Status inspect(Context app, PlaybackItem item) throws IOException {
        File file = target(app, item);
        if (FileCache.refreshCompletion(file)) return Status.READY;
        return new File(file.getAbsolutePath() + ".download").length() > 0 ? Status.PARTIAL : Status.MISSING;
    }

    @Override public void remove(Context app, PlaybackItem item) throws IOException {
        try {
            if (!FileCache.removeRequestIfIdle(target(app, item), 2000)) throw new IOException("File busy or not writable");
        } catch (InterruptedException cancelled) {
            Thread.currentThread().interrupt();
            throw new java.io.InterruptedIOException("Removal cancelled");
        }
    }

    @Override public void download(Context app, PlaybackItem item, CancellationSignal signal, Progress progress)
        throws IOException, InterruptedException {
        signal.throwIfCanceled();
        if (item.offlineOnly) throw new IllegalArgumentException("Cannot fetch an offline-only item");
        File file = target(app, item);
        PlaybackItem request = new PlaybackItem.Builder(item.id, item.url).headers(item.headers)
            .cacheDir(item.cacheDir).mimeType(item.mimeType).overrideExtension(item.overrideExtension)
            .cache(true).build();
        try (Source lease = new ProxyPlaybackSourceResolver().resolve(app.getApplicationContext(), request)) {
            if (FileCache.refreshCompletion(file)) {
                progress.update(file.length(), file.length());
                return;
            }
            URL url = new URL(lease.url);
            if (!"http".equals(url.getProtocol()) || !"127.0.0.1".equals(url.getHost())) {
                throw new IOException("Missing local cache route");
            }
            HttpURLConnection connection = (HttpURLConnection) url.openConnection(Proxy.NO_PROXY);
            connection.setInstanceFollowRedirects(false);
            connection.setUseCaches(false);
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(15000);
            signal.setOnCancelListener(connection::disconnect);
            try {
                signal.throwIfCanceled();
                if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) throw new IOException("Cache route failed");
                long total = -1;
                String length = connection.getHeaderField("Content-Length");
                if (length != null) {
                    try { total = Long.parseLong(length); }
                    catch (NumberFormatException ignored) { /* indeterminate progress */ }
                }
                try (InputStream input = connection.getInputStream()) {
                    byte[] buffer = new byte[65536];
                    long read = 0;
                    while (true) {
                        signal.throwIfCanceled();
                        if (Thread.interrupted()) throw new InterruptedException();
                        int count = input.read(buffer);
                        if (count < 0) break;
                        read += count;
                        progress.update(read, total);
                    }
                }
                signal.throwIfCanceled();
                if (!FileCache.refreshCompletion(file)) throw new IOException("Incomplete cache entry");
            } finally {
                signal.setOnCancelListener(null);
                connection.disconnect();
            }
        }
    }
}
