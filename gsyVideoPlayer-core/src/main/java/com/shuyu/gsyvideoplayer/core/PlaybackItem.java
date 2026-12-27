package com.shuyu.gsyvideoplayer.core;

import android.net.Uri;

import java.io.File;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 17.0.0. An immutable request. Reuse the same instance for promotion. Create a new
 * request when credentials, rendition, account or resource version changes.
 */
public final class PlaybackItem {
    public final String id, url;
    public final Map<String, String> headers;
    public final boolean cache, looping, live, offlineOnly;
    public final File cacheDir;
    public final String overrideExtension, mimeType;

    public PlaybackItem(String id, String url) {
        this(new Builder(id, url));
    }

    public PlaybackItem(String id, String url, Map<String, String> headers, boolean cache,
                        File cacheDir, String overrideExtension, boolean looping) {
        this(new Builder(id, url).headers(headers).cache(cache).cacheDir(cacheDir)
            .overrideExtension(overrideExtension).looping(looping));
    }

    private PlaybackItem(Builder b) {
        if (b.id == null || b.id.isEmpty() || b.url == null || b.url.isEmpty()) {
            throw new IllegalArgumentException("Missing media ID or URL");
        }
        if (b.live && b.offlineOnly) throw new IllegalArgumentException("A live source cannot be offline only");
        id = b.id;
        // Normalize only the scheme. Host-specific paths, query order and signatures are opaque.
        url = Uri.parse(b.url).normalizeScheme().toString();
        Map<String, String> snapshot = new LinkedHashMap<>();
        if (b.headers != null) {
            for (Map.Entry<String, String> entry : b.headers.entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null) snapshot.put(entry.getKey(), entry.getValue());
            }
        }
        headers = Collections.unmodifiableMap(snapshot);
        cache = b.cache || b.offlineOnly;
        cacheDir = b.cacheDir;
        overrideExtension = b.overrideExtension;
        looping = b.looping;
        mimeType = b.mimeType;
        live = b.live;
        offlineOnly = b.offlineOnly;
    }

    public static final class Builder {
        private final String id, url;
        private Map<String, String> headers;
        private boolean cache, looping, live, offlineOnly;
        private File cacheDir;
        private String overrideExtension, mimeType;

        public Builder(String id, String url) { this.id = id; this.url = url; }
        public Builder headers(Map<String, String> value) { headers = value; return this; }
        public Builder cache(boolean value) { cache = value; return this; }
        public Builder cacheDir(File value) { cacheDir = value; return this; }
        public Builder overrideExtension(String value) { overrideExtension = value; return this; }
        public Builder looping(boolean value) { looping = value; return this; }
        public Builder mimeType(String value) { mimeType = value; return this; }
        public Builder live(boolean value) { live = value; return this; }
        public Builder offlineOnly(boolean value) { offlineOnly = value; return this; }
        public PlaybackItem build() { return new PlaybackItem(this); }
    }
}
