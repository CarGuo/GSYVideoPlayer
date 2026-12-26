package com.shuyu.gsyvideoplayer.cache;

import com.danikula.videocache.headers.HeaderInjector;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

public class ProxyCacheUserAgentHeadersInjector implements HeaderInjector {
    /** @deprecated Kept for binary compatibility only. Pass a per-request header map. */
    @Deprecated public static final Map<String, String> mMapHeadData = new HashMap<>();

    private final Map<String, String> headers;

    public ProxyCacheUserAgentHeadersInjector() {
        this(Collections.emptyMap());
    }

    public ProxyCacheUserAgentHeadersInjector(Map<String, String> headers) {
        this.headers = Collections.unmodifiableMap(new HashMap<>(headers));
    }

    @Override
    public Map<String, String> addHeaders(String url) {
        return headers;
    }
}
