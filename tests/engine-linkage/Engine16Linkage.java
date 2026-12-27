package com.shuyu.gsyvideoplayer.core;

/** 17.0.0 caller. Engine16 and its preloader are separate binaries compiled against 16. */
public final class Engine16Linkage {
    public static void main(String[] args) {
        Engine16 basic = new Engine16();
        check(basic);
        Engine16.Preloader feed = new Engine16.Preloader();
        check(feed);
        if (feed.cancellations != 1) throw new AssertionError("Missing candidate cancellation");
    }

    private static void check(PlaybackEngine engine) {
        engine.setPlayWhenReady(true);
        if (!engine.isPlaying()) throw new AssertionError("16 engine did not start");
        engine.stop();
        if (engine.isPlaying()) throw new AssertionError("Stop left the old engine playing");
        try {
            engine.setVolume(.3f, .8f);
            throw new AssertionError("Mute-only engine accepted a stereo gain");
        } catch (UnsupportedOperationException expected) {
            engine.setMuted(true);
            if (!((Engine16) engine).muted) throw new AssertionError("Mute no longer works");
        }
        engine.release();
        if (((Engine16) engine).releases != 1) throw new AssertionError("Stop released the engine");
    }
}
