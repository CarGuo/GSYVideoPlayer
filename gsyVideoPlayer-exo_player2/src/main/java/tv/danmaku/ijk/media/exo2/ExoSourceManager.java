package tv.danmaku.ijk.media.exo2;

import android.content.Context;

import androidx.annotation.Nullable;

import java.io.File;
import java.util.Map;

/**
 * 17.0.0. Retain the factory and callback descriptors used by compiled v16 clients.
 * Cache instances, settings and lease accounting are shared with the Media3 module.
 */
public class ExoSourceManager extends com.shuyu.gsyvideoplayer.media3.ExoSourceManager {
    private ExoSourceManager(Context context, Map<String, String> headers) {
        super(context, headers);
    }

    public static ExoSourceManager newInstance(Context context, @Nullable Map<String, String> headers) {
        return new ExoSourceManager(context, headers);
    }

    public static void setExoMediaSourceInterceptListener(ExoMediaSourceInterceptListener listener) {
        setLegacyInterceptor(listener);
    }

    public static void resetExoMediaSourceInterceptListener() {
        resetLegacyInterceptor();
    }

    public static ExoMediaSourceInterceptListener getExoMediaSourceInterceptListener() {
        return (ExoMediaSourceInterceptListener) getLegacyInterceptor();
    }

    @Override protected long getTransferBytesPerSecond() {
        return super.getTransferBytesPerSecond();
    }

    static final class PreparedCache extends com.shuyu.gsyvideoplayer.media3.ExoSourceManager.PreparedCache {
        PreparedCache(Context context, File dir, String url, String type, Map<String, String> headers) {
            super(context, dir, url, type, headers);
        }
    }

    void attach(PreparedCache cache) {
        super.attach(cache);
    }
}
