package com.shuyu.gsyvideoplayer.player;

/**
 * Optional for engines that resume asynchronously after accepting a start command.
 * Recheck ownership and playback intent on the engine Looper just before starting.
 */
public interface PlaybackStartGuard {
    interface Permission {
        boolean allowed();
    }

    /** 17.0.0. Prepared decoders that implement their own stop/start reprepare cycle. */
    default boolean canRestartAfterStop() { return false; }

    void bindStartPermission(Permission permission);
}
