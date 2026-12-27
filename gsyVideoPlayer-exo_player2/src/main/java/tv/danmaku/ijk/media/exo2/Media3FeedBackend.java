package tv.danmaku.ijk.media.exo2;

import android.content.Context;

import com.shuyu.gsyvideoplayer.media3.Media3Engine;

import androidx.media3.exoplayer.RenderersFactory;

/**
 * Compatibility entry point for the original short-video profile.
 * @deprecated In 17.0.0 use {@link com.shuyu.gsyvideoplayer.media3.Media3Engine#forFeed(Context)}.
 */
@Deprecated
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public final class Media3FeedBackend extends Media3Engine {
    public Media3FeedBackend(Context context) {
        this(context, defaultRenderers(context));
    }

    Media3FeedBackend(Context context, RenderersFactory renderers) {
        super(context, renderers, ExoSourceManager.getExoMediaSourceInterceptListener(), true);
    }
}
