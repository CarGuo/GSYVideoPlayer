package com.shuyu.gsyvideoplayer.cache;

import android.content.Context;

import com.shuyu.gsyvideoplayer.model.GSYModel;

import java.io.IOException;

/**
 * Optional post-15.0.0 preparation phase for a single playback attempt.
 * Called on an I/O worker before doCacheLogic on the player thread. The owner
 * may call ICacheManager.release() concurrently to cancel this attempt.
 */
public interface CachePreparation {
    void prepareCache(Context context, GSYModel request) throws IOException;
}
