package com.example.gsyvideoplayer.video;

import android.content.Context;
import android.util.AttributeSet;

import com.example.gsyvideoplayer.utils.DemoVideoUrls;

import java.util.Random;

public class RequestListADVideoPlayer extends ListADVideoPlayer {

    public RequestListADVideoPlayer(Context context, Boolean fullFlag) {
        super(context, fullFlag);
    }

    public RequestListADVideoPlayer(Context context) {
        super(context);
    }

    public RequestListADVideoPlayer(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    // 16.0.0: the simulated response must not create a decoder in the background.
    private int requestId;
    private boolean paused;
    private Runnable deferred;

    @Override public void onHostPause() {
        paused = true;
        super.onHostPause();
    }

    @Override public void onHostResume() {
        paused = false;
        super.onHostResume();
        Runnable response = deferred;
        deferred = null;
        if (response != null) response.run();
    }

    @Override public void release() {
        requestId++;
        deferred = null;
        super.release();
    }

    @Override
    public void startPlayLogic() {
        //模拟请求
        deferred = null;
        int request = ++requestId;
        Object binding = mPlaybackBinding;
        com.shuyu.gsyvideoplayer.listener.GSYMediaPlayerListener owner = getGSYVideoManager().listener();
        postDelayed(new Runnable() {
            @Override
            public void run() {
                if (request != requestId || !canContinueStart(binding, owner)) return;
                if (paused) {
                    deferred = this;
                    return;
                }
                int min = 1;
                int max = 10;
                Random random = new Random();
                int i = random.nextInt(max) % (max - min + 1) + min;
                if (i % 3 == 0) {
                    mOriginUrl = DemoVideoUrls.HLS_MUX;
                    mUrl = DemoVideoUrls.HLS_MUX;
                    mTitle = "ggg2";
                } else if (i % 4 == 0) {
                    //模拟请求失败
                    onError(0, 0);
                    return;
                } else {
                    mOriginUrl = DemoVideoUrls.MP4_BBB;
                    mUrl = DemoVideoUrls.MP4_BBB;
                    mTitle = "ffff1";
                }
                mMapHeadData = new java.util.HashMap<>();
                mCache = false;
                RequestListADVideoPlayer.super.startPlayLogic();
            }
        }, 2000);
    }
}
