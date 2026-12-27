package com.shuyu.gsyvideoplayer;

import android.app.Activity;
import android.os.Looper;
import android.widget.FrameLayout;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.After;
import org.junit.Before;
import org.robolectric.Robolectric;
import org.robolectric.shadows.ShadowChoreographer;

import static org.robolectric.Shadows.shadowOf;

/** 17.0.0. Share the real legacy view lifecycle, substituting only the decoder. */
abstract class LegacyUiFixture {
    static final String FIRST = "https://example.org/first.mp4";
    static final String NEXT = "https://example.org/next.mp4";
    final List<ManagerSessionTest.Decoder> decoders = new ArrayList<>();
    Activity activity;
    FrameLayout row;
    private boolean previousFrameClock;

    @Before public void attach() {
        previousFrameClock = ShadowChoreographer.isPaused();
        ShadowChoreographer.setPaused(true);
        GSYVideoManager.changeManager(null);
        GSYVideoManager.instance().setEngineFactory(context -> newDecoder());
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(androidx.appcompat.R.style.Theme_AppCompat);
        row = new FrameLayout(activity);
        activity.setContentView(row);
    }

    ManagerSessionTest.Decoder newDecoder() {
        ManagerSessionTest.Decoder decoder = new ManagerSessionTest.Decoder();
        decoders.add(decoder);
        return decoder;
    }

    void idle() {
        shadowOf(Looper.getMainLooper()).idleFor(32, TimeUnit.MILLISECONDS);
    }

    @After public void detach() {
        try {
            GSYVideoManager.releaseAllVideos();
            GSYVideoManager.changeManager(null);
            activity.finish();
        } finally {
            ShadowChoreographer.setPaused(previousFrameClock);
        }
    }
}
