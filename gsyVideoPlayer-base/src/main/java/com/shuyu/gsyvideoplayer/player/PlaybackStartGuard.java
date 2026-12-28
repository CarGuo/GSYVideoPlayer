package com.shuyu.gsyvideoplayer.player;

/**
 * Optional for engines that resume asynchronously after accepting a start command.
 * Recheck ownership and playback intent on the engine Looper just before starting.
 */
public interface PlaybackStartGuard {
    interface Permission {
        boolean allowed();
    }

    /** @deprecated 17.0.0. PlaybackController retires the decoder on stop. Only
     * callers driving an old manager directly can reuse its stop/start cycle. */
    @Deprecated
    default boolean canRestartAfterStop() { return false; }

    void bindStartPermission(Permission permission);
}
