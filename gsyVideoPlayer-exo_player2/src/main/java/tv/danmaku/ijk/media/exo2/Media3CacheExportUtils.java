package tv.danmaku.ijk.media.exo2;

import android.content.Context;

import java.io.File;
import java.util.Map;

/** 17.0.0. The nested v16 callback is part of both compiled export descriptors. */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public class Media3CacheExportUtils {
    public interface ExportCallback extends com.shuyu.gsyvideoplayer.media3.Media3CacheExportUtils.ExportCallback {}

    public static void export(Context context, String url, File target, ExportCallback callback) {
        com.shuyu.gsyvideoplayer.media3.Media3CacheExportUtils.export(context, url, target, callback);
    }

    public static void export(Context context, String url, File dir, Map<String, String> headers,
                              File target, boolean allowNetwork, ExportCallback callback) {
        com.shuyu.gsyvideoplayer.media3.Media3CacheExportUtils.export(
            context, url, dir, headers, target, allowNetwork, callback);
    }

    public static void copyToSystemGallery(Context context, File file, String name) {
        com.shuyu.gsyvideoplayer.media3.Media3CacheExportUtils.copyToSystemGallery(context, file, name);
    }
}
