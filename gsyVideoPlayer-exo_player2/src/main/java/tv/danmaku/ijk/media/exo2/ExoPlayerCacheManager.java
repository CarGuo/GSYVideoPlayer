package tv.danmaku.ijk.media.exo2;

import android.content.Context;
import android.net.Uri;
import android.os.Looper;

import com.shuyu.gsyvideoplayer.cache.ICacheManager;
import com.shuyu.gsyvideoplayer.cache.CachePreparation;
import com.shuyu.gsyvideoplayer.model.GSYModel;

import java.io.File;
import java.util.Map;

import tv.danmaku.ijk.media.player.IMediaPlayer;

/**
 * ExoPlayer专用
 * Created by guoshuyu on 2018/5/21.
 */

public class ExoPlayerCacheManager implements ICacheManager, CachePreparation {

    protected volatile ExoSourceManager mExoSourceManager;
    private ExoSourceManager.PreparedCache prepared;
    private boolean released;

    @Override
    public void prepareCache(Context context, GSYModel request) {
        ExoSourceManager.PreparedCache result = new ExoSourceManager.PreparedCache(
            context.getApplicationContext(), request.getCachePath(), request.getUrl(),
            request.getOverrideExtension(), request.getMapHeadData());
        synchronized (this) {
            if (released || prepared != null) result.close();
            else prepared = result;
        }
    }

    @Override
    public void doCacheLogic(Context context, IMediaPlayer mediaPlayer, String url, Map<String, String> header, File cachePath) {
        if (!(mediaPlayer instanceof IjkExo2MediaPlayer)) {
            throw new UnsupportedOperationException("ExoPlayerCacheManager only support IjkExo2MediaPlayer");
        }
        IjkExo2MediaPlayer exoPlayer = ((IjkExo2MediaPlayer) mediaPlayer);
        synchronized (this) {
            if (released) throw new IllegalStateException("Cancelled cache request");
            mExoSourceManager = exoPlayer.getExoHelper();
            if (prepared != null) {
                mExoSourceManager.attach(prepared);
                prepared = null; // the player now owns this lease until reset/release
            }
        }
        //通过自己的内部缓存机制
        exoPlayer.setCache(true);
        exoPlayer.setCacheDir(cachePath);
        exoPlayer.setDataSource(context, Uri.parse(url), header);
    }

    @Override
    public void clearCache(Context context, File cachePath, String url) {
        ExoSourceManager.clearCache(context, cachePath, url);
    }

    @Override
    public synchronized void release() {
        released = true;
        if (prepared != null) prepared.close();
        prepared = null;
        mExoSourceManager = null;
    }

    @Override
    public boolean hadCached() {
        ExoSourceManager source = mExoSourceManager;
        return source != null && source.hadCached();
    }

    @Override
    public boolean cachePreview(Context context, File cacheDir, String url) {
        return cachePreview(context, cacheDir, url, null);
    }

    @Override
    public boolean cachePreview(Context context, File cacheDir, String url, Map<String, String> headers) {
        return ExoSourceManager.cachePreView(context, cacheDir, url, headers);
    }

    @Override
    public void probeCacheAsync(Context context, File cacheDir, String url, Map<String, String> headers) {
        ExoSourceManager.probeCacheAsync(context, cacheDir, url, headers);
    }

    @Override
    public void setCacheAvailableListener(ICacheAvailableListener cacheAvailableListener) {

    }
}
