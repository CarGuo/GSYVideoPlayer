package com.shuyu.gsyvideoplayer.media3;

import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.datasource.DataSink;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.cache.Cache;
import androidx.media3.datasource.cache.CacheDataSource;
import androidx.media3.exoplayer.hls.HlsDataSourceFactory;

import java.util.Map;

/**
 * Post-16.0.0. Select one store per source. A partial offline download is not
 * a valid upstream for a different representation in the streaming cache.
 */
final class Media3DataSourceRouter implements HlsDataSourceFactory {
    final DataSource.Factory media;
    final DataSource.Factory manifest;

    private Media3DataSourceRouter(DataSource.Factory media, DataSource.Factory manifest) {
        this.media = media;
        this.manifest = manifest;
    }

    static Media3DataSourceRouter online(DataSource.Factory upstream, @Nullable Cache stream,
                                        Map<String, String> headers, @Nullable DataSink.Factory sink,
                                        NetworkTransferRate rate) {
        DataSource.Factory media = upstream;
        if (stream != null) {
            CacheDataSource.Factory factory = streaming(stream, headers, upstream);
            if (sink != null) factory.setCacheWriteDataSinkFactory(sink);
            media = factory;
        }
        return new Media3DataSourceRouter(rate.observe(media), rate.observe(upstream));
    }

    static CacheDataSource.Factory streaming(Cache stream, Map<String, String> headers,
                                             DataSource.Factory upstream) {
        return new CacheDataSource.Factory().setCache(stream)
            .setCacheKeyFactory(ExoSourceManager.keysFor(headers))
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
            .setUpstreamDataSourceFactory(upstream);
    }

    static CacheDataSource.Factory readOnly(Cache download) {
        return new CacheDataSource.Factory().setCache(download).setCacheWriteDataSinkFactory(null);
    }

    static Media3DataSourceRouter offline(Cache download) {
        DataSource.Factory local = readOnly(download);
        return new Media3DataSourceRouter(local, local);
    }

    // 17.0.0. Even if the LRU evicts a span after validation, a strict offline
    // source must fail locally instead of constructing a network upstream.
    static Media3DataSourceRouter offlineStream(Cache stream, Map<String, String> headers) {
        DataSource.Factory local = readOnly(stream).setCacheKeyFactory(ExoSourceManager.keysFor(headers));
        return new Media3DataSourceRouter(local, local);
    }

    @Override public DataSource createDataSource(@C.DataType int type) {
        // Media3 uses DATA_TYPE_DRM for HLS AES keys. Never read or persist a key
        // or a playlist in the playback LRU, including old entries at the same URI.
        return (type == C.DATA_TYPE_MEDIA || type == C.DATA_TYPE_MEDIA_INITIALIZATION
            ? media : manifest).createDataSource();
    }
}
