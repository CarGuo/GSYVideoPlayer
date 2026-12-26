package com.example.gsyvideoplayer.video;

import android.content.Context;
import android.util.AttributeSet;

import com.example.gsyvideoplayer.video.manager.CastReceiverManager;
import com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer;
import com.shuyu.gsyvideoplayer.video.base.GSYVideoViewBridge;

/** 16.0.0：接收端在悬浮窗口内播放，创建和释放均不得触碰发送端的全局 Manager。 */
public class CastReceiverPlayer extends StandardGSYVideoPlayer {
    private CastReceiverManager receiver;

    public CastReceiverPlayer(Context context, Boolean fullFlag) {
        super(context, fullFlag);
    }

    public CastReceiverPlayer(Context context) {
        super(context);
    }

    public CastReceiverPlayer(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    public GSYVideoViewBridge getGSYVideoManager() {
        if (receiver == null) {
            receiver = new CastReceiverManager();
            receiver.initContext(getContext().getApplicationContext());
        }
        return receiver;
    }

    @Override
    protected void releaseVideos() {
        if (receiver != null) receiver.releaseReceiver();
    }
}
