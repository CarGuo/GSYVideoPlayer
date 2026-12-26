package com.example.gsyvideoplayer.exosubtitle;

import android.content.Context;

import tv.danmaku.ijk.media.exo2.IjkExo2MediaPlayer;

import androidx.media3.common.Player;
import androidx.media3.common.TrackSelectionParameters;
import androidx.media3.common.text.CueGroup;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector;

public class GSYExoSubTitlePlayer extends IjkExo2MediaPlayer {

    private String mSubTitile;
    private Player.Listener mTextOutput;

    public GSYExoSubTitlePlayer(Context context) {
        super(context);
    }


    @Override
    public void onCues(CueGroup cueGroup) {
        super.onCues(cueGroup);
        /// 这里
    }

    @Override
    protected DefaultTrackSelector createTrackSelector() {
        return new DefaultTrackSelector(mAppContext, new TrackSelectionParameters.Builder(mAppContext)
                .setSelectUndeterminedTextLanguage(true).build());
    }

    @Override
    protected void bindMediaSource(ExoPlayer player) {
        if (mTextOutput != null) player.addListener(mTextOutput);
        super.bindMediaSource(player);
    }

    // Post-15.0.0: invoked on the owning player looper by the subtitle manager.
    void previous() {
        if (mInternalPlayer != null && mInternalPlayer.hasPreviousMediaItem()) {
            mInternalPlayer.seekToPreviousMediaItem();
        }
    }

    void next() {
        if (mInternalPlayer != null && mInternalPlayer.hasNextMediaItem()) {
            mInternalPlayer.seekToNextMediaItem();
        }
    }

    public String getSubTitile() {
        return mSubTitile;
    }

    public void setSubTitile(String subTitile) {
        this.mSubTitile = subTitile;
    }

    public Player.Listener getTextOutput() {
        return mTextOutput;
    }

    public void setTextOutput(Player.Listener textOutput) {
        this.mTextOutput = textOutput;
    }

    public void addTextOutputPlaying(Player.Listener textOutput) {
        if (mInternalPlayer != null) {
            mInternalPlayer.addListener(textOutput);
        }
    }

    public void removeTextOutput(Player.Listener textOutput) {
        if (mInternalPlayer != null) {
            mInternalPlayer.removeListener(textOutput);
        }
    }

}
