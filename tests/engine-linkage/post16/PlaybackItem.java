package com.shuyu.gsyvideoplayer.core;

import java.io.File;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Post-16.0.0. An immutable source selection. Use a new item for each media version or
 * account change. A logical ID alone does not give permission to reuse a prepared source.
 * Supply a versioned URL if the bytes at the origin can change.
 */
public final class PlaybackItem {
    public final String id;
    public final String url;
    public final Map<String, String> headers;
    public final boolean cache;
    public final File cacheDir;
    public final String overrideExtension;
    public final boolean looping;

    /** Play once without an on-disk cache or custom request options. */
    public PlaybackItem(String id, String url) {
        this(id, url, null, false, null, null, false);
    }

    public PlaybackItem(String id, String url, Map<String, String> headers, boolean cache,
                        File cacheDir, String overrideExtension, boolean looping) {
        if (id == null || id.isEmpty() || url == null || url.isEmpty()) {
            throw new IllegalArgumentException("Missing media ID or URL");
        }
        this.id = id;
        this.url = url;
        this.headers = headers == null ? Collections.emptyMap()
            : Collections.unmodifiableMap(new LinkedHashMap<>(headers));
        this.cache = cache;
        this.cacheDir = cacheDir;
        this.overrideExtension = overrideExtension;
        this.looping = looping;
    }
}
