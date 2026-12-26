package com.example.gsyvideoplayer.video.manager;

import com.shuyu.gsyvideoplayer.GSYVideoBaseManager;
import com.shuyu.gsyvideoplayer.player.IPlayerManager;
import com.shuyu.gsyvideoplayer.player.IjkPlayerManager;

/** 16.0.0：接收窗口独占其播放内核，窗口销毁后不再由进程级单例持有。 */
public final class CastReceiverManager extends GSYVideoBaseManager {

    public CastReceiverManager() {
        init();
    }

    @Override
    protected IPlayerManager getPlayManager() {
        return new IjkPlayerManager();
    }

    public void releaseReceiver() {
        releaseCurrentPlayback();
    }
}
