package com.example.gsyvideoplayer.exosubtitle;

import android.content.Context;
import android.util.AttributeSet;

import androidx.media3.common.Player;
import androidx.media3.common.text.Cue;
import androidx.media3.common.text.CueGroup;

import com.shuyu.gsyvideoplayer.subtitle.GSYSubtitleMime;
import com.shuyu.gsyvideoplayer.subtitle.GSYSubtitleSource;
import com.shuyu.gsyvideoplayer.video.NormalGSYVideoPlayer;
import com.shuyu.gsyvideoplayer.video.base.GSYBaseVideoPlayer;
import com.shuyu.gsyvideoplayer.video.base.GSYVideoViewBridge;

import java.util.Map;

public class GSYExoSubTitleVideoView extends NormalGSYVideoPlayer implements Player.Listener {

    private String mSubTitle;

    public GSYExoSubTitleVideoView(Context context, Boolean fullFlag) {
        super(context, fullFlag);
    }

    public GSYExoSubTitleVideoView(Context context) {
        super(context);
    }

    public GSYExoSubTitleVideoView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected void init(Context context) {
        super.init(context);
    }

    @Override
    public int getLayoutId() {
        return com.shuyu.gsyvideoplayer.R.layout.video_layout_standard;
    }


    @Override
    protected void prepareSource(GSYVideoViewBridge manager, Map<String, String> headers) {
        if (mSubTitle != null) {
            setSubtitleSource(new GSYSubtitleSource.Builder(mSubTitle)
                .setId("legacy-exo-subtitle")
                .setMimeType(GSYSubtitleMime.infer(mSubTitle, null))
                .setLabel("外挂字幕")
                .setDefault(true)
                .setHeaders(headers)
                .build());
        }
        ((GSYExoSubTitleVideoManager) manager).prepare(mUrl, null, this, headers, mLooping, mSpeed,
            mCache, mCachePath, mOverrideExtension);
    }


    @Override
    public void onCues(CueGroup cueGroup) {
        if (cueGroup == null || cueGroup.cues == null || cueGroup.cues.isEmpty()) {
            clearSubtitleTextFromPlayer();
            return;
        }
        StringBuilder builder = new StringBuilder();
        for (Cue cue : cueGroup.cues) {
            if (cue.text == null) {
                continue;
            }
            if (builder.length() > 0) {
                builder.append('\n');
            }
            builder.append(cue.text);
        }
        setSubtitleTextFromPlayer(builder.toString());
    }

    @Override
    protected void cloneParams(GSYBaseVideoPlayer from, GSYBaseVideoPlayer to) {
        super.cloneParams(from, to);
        if (from instanceof GSYExoSubTitleVideoView && to instanceof GSYExoSubTitleVideoView) {
            ((GSYExoSubTitleVideoView) to).mSubTitle = ((GSYExoSubTitleVideoView) from).mSubTitle;
        }
    }

    public String getSubTitle() {
        return mSubTitle;
    }

    public void setSubTitle(String subTitle) {
        this.mSubTitle = subTitle;
        if (subTitle != null) {
            setSubtitleSource(new GSYSubtitleSource.Builder(subTitle)
                .setId("legacy-exo-subtitle")
                .setMimeType(GSYSubtitleMime.infer(subTitle, null))
                .setLabel("外挂字幕")
                .setDefault(true)
                .build());
        }
    }


    /**********以下重载GSYVideoPlayer的GSYVideoViewBridge相关实现***********/


    @Override
    public GSYExoSubTitleVideoManager getGSYVideoManager() {
        GSYExoSubTitleVideoManager.instance().initContext(getContext().getApplicationContext());
        return GSYExoSubTitleVideoManager.instance();
    }

    @Override
    protected boolean backFromFull(Context context) {
        return GSYExoSubTitleVideoManager.backFromWindowFull(context);
    }

    @Override
    protected void releaseVideos() {
        GSYExoSubTitleVideoManager.releaseAllVideos();
    }

    @Override
    protected int getFullId() {
        return GSYExoSubTitleVideoManager.FULLSCREEN_ID;
    }

    @Override
    protected int getSmallId() {
        return GSYExoSubTitleVideoManager.SMALL_ID;

    }
}
