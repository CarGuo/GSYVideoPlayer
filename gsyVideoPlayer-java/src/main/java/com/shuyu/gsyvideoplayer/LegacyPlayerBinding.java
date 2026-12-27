package com.shuyu.gsyvideoplayer;

import android.content.Context;
import android.os.Message;

import com.shuyu.gsyvideoplayer.cache.ICacheManager;
import com.shuyu.gsyvideoplayer.player.BasePlayerManager;
import com.shuyu.gsyvideoplayer.player.IPlayerInitSuccessListener;
import com.shuyu.gsyvideoplayer.player.IPlayerManager;
import com.shuyu.gsyvideoplayer.player.PlaybackStartGuard;

import tv.danmaku.ijk.media.player.IMediaPlayer;

/** Post-16.0.0. Keep IJK-shaped setup and callback wiring at the old plugin boundary. */
final class LegacyPlayerBinding {
    private LegacyPlayerBinding() {}

    static IMediaPlayer initialize(IPlayerManager player, Context context, Message message,
                                   PlaybackSession session, ICacheManager cache,
                                   IPlayerInitSuccessListener initListener) {
        if (player instanceof BasePlayerManager) {
            ((BasePlayerManager) player).setPlayerInitSuccessListener(initListener);
        }
        player.initVideoPlayer(context, message, PlaybackSession.copyOptions(session.options), cache);
        return player.getMediaPlayer();
    }

    static void bind(IPlayerManager player, IMediaPlayer media, GSYVideoBaseManager events,
                     PlaybackSession session, boolean muted, boolean ducked,
                     PlaybackStartGuard.Permission startPermission) {
        if (player instanceof PlaybackStartGuard) {
            ((PlaybackStartGuard) player).bindStartPermission(startPermission);
        }
        // Do not overwrite a custom volume set by the application during initialization.
        if (player instanceof BasePlayerManager.WithVolume) {
            ((BasePlayerManager.WithVolume) player).bindVolume(session.volume, muted, ducked);
        } else if (muted) {
            player.setNeedMute(true);
        }
        media.setOnCompletionListener(events);
        media.setOnBufferingUpdateListener(events);
        media.setScreenOnWhilePlaying(true);
        media.setOnPreparedListener(events);
        media.setOnSeekCompleteListener(events);
        media.setOnErrorListener(events);
        media.setOnInfoListener(events);
        media.setOnVideoSizeChangedListener(events);
    }
}
