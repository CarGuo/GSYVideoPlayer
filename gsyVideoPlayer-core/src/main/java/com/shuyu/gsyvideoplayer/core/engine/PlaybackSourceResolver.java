package com.shuyu.gsyvideoplayer.core.engine;

import android.content.Context;

import com.shuyu.gsyvideoplayer.core.PlaybackItem;

import java.io.IOException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 17.0.0. Resolve a request off the UI thread. Each call owns one independent lease.
 * The engine closes it after native release, even if the selection has already changed.
 */
public interface PlaybackSourceResolver {
    Source resolve(Context application, PlaybackItem item) throws IOException;

    final class Source implements AutoCloseable {
        public final String url;
        public final Map<String, String> headers;
        /** True only when a cache provider has acquired a complete local entry. */
        public final boolean cacheHit;
        private final Runnable cleanup;
        private final AtomicBoolean closed = new AtomicBoolean();

        public Source(String url, Map<String, String> headers, Runnable cleanup) {
            this(url, headers, cleanup, false);
        }

        public Source(String url, Map<String, String> headers, Runnable cleanup, boolean cacheHit) {
            this.cacheHit = cacheHit;
            if (url == null || url.isEmpty()) throw new IllegalArgumentException("Missing playback URL");
            this.url = url;
            this.headers = headers == null ? Collections.emptyMap()
                : Collections.unmodifiableMap(new LinkedHashMap<>(headers));
            this.cleanup = cleanup;
        }

        @Override public void close() {
            if (cleanup != null && closed.compareAndSet(false, true)) cleanup.run();
        }
    }
}
