package com.shuyu.gsyvideoplayer.media3;

import androidx.annotation.Nullable;
import androidx.media3.datasource.DataSink;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.TransferListener;
import androidx.media3.exoplayer.source.MediaSource;

import java.io.File;
import java.util.Map;

/**
 * 17.0.0. Source hooks for one engine, invoked on background workers for current and
 * speculative items. Implementations must be thread-safe. Strict offline items bypass
 * every hook. Returning null delegates that step to the built-in, header-scoped route.
 */
public interface Media3SourceInterceptor {
    /** A replacement source owns its data policy. Use the HTTP hook to retain built-in routing. */
    @Nullable default MediaSource getMediaSource(String url, boolean preview, boolean cache,
                                                 boolean looping, @Nullable File directory) {
        return null;
    }

    @Nullable default DataSource.Factory getHttpDataSourceFactory(
        String userAgent, @Nullable TransferListener listener, int connectTimeoutMs, int readTimeoutMs,
        @Nullable Map<String, String> headers, boolean allowCrossProtocolRedirects) {
        return null;
    }

    @Nullable default DataSink.Factory cacheWriteDataSinkFactory(String cachePath, String url) {
        return null;
    }
}
