package com.shuyu.gsyvideoplayer.player;

import com.shuyu.gsyvideoplayer.model.GSYModel;

import tv.danmaku.ijk.media.player.IMediaPlayer;

/**
 播放器初始化成果回调
 */
public interface IPlayerInitSuccessListener {
    /** 16.0.0: IJK 的 setVolume 是 final 类中的原生方法，回调参数通过代理记录目标声道。 */
    interface WrappedPlayer {
        IMediaPlayer getInternalMediaPlayer();
    }

    /** 仅在访问内核特有 API 时解包。音量应使用回调传入的 player 或 IPlayerManager 设置。 */
    static IMediaPlayer unwrap(IMediaPlayer player) {
        return player instanceof WrappedPlayer ? ((WrappedPlayer) player).getInternalMediaPlayer() : player;
    }

    /**
     * 16.0.0: 旧回调仍需直接强转 IjkMediaPlayer 时，在注册处适配一次。
     * 原生 IJK 不提供音量读回，使用原对象时请通过 IPlayerManager.setVolume 修改音量。
     */
    static IPlayerInitSuccessListener withRawPlayer(IPlayerInitSuccessListener listener) {
        return listener == null ? null : (player, model) -> listener.onPlayerInitSuccess(unwrap(player), model);
    }

    void onPlayerInitSuccess(IMediaPlayer player, GSYModel model);
}
