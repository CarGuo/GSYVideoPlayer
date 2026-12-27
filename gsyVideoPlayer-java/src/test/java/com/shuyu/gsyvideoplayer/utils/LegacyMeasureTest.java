package com.shuyu.gsyvideoplayer.utils;

import android.view.View;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import static android.view.View.MeasureSpec.AT_MOST;
import static android.view.View.MeasureSpec.EXACTLY;
import static android.view.View.MeasureSpec.makeMeasureSpec;
import static org.junit.Assert.*;

/** 17.0.0. A sample aspect ratio belongs to the video, a display preference to its output. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class LegacyMeasureTest {
    private int saved;
    private MeasureHelper output;

    @Before public void prepare() {
        saved = GSYVideoType.getShowType();
        GSYVideoType.setShowType(GSYVideoType.SCREEN_TYPE_DEFAULT);
        View view = new View(RuntimeEnvironment.getApplication());
        output = new MeasureHelper(view, null);
        assertSame(view, output.getView());
    }

    @After public void restore() { GSYVideoType.setShowType(saved); }

    private void measure(int w, int h, int mode, int expectedW, int expectedH) {
        output.doMeasure(makeMeasureSpec(w, mode), makeMeasureSpec(h, mode));
        assertEquals(expectedW, output.getMeasuredWidth());
        assertEquals(expectedH, output.getMeasuredHeight());
    }

    @Test public void anamorphicVideoUsesSampleRatioOnceInBothLayoutModes() {
        output.setVideoSize(720, 576);
        output.setVideoSampleAspectRatio(16, 15);
        measure(800, 800, EXACTLY, 800, 600);
        measure(800, 800, AT_MOST, 800, 600);
        output.setVideoSampleAspectRatio(0, 0);
        measure(800, 800, AT_MOST, 800, 640);
    }

    @Test public void localRatioSurvivesGlobalChangesButAnUnconfiguredViewTracksThem() {
        output.setVideoSize(320, 240);
        GSYVideoType.setShowType(GSYVideoType.SCREEN_TYPE_16_9);
        measure(800, 800, AT_MOST, 800, 450);
        output.setAspectRatio(GSYVideoType.SCREEN_TYPE_4_3);
        GSYVideoType.setShowType(GSYVideoType.SCREEN_TYPE_18_9);
        measure(800, 800, AT_MOST, 800, 600);
        output.setAspectRatio(GSYVideoType.SCREEN_TYPE_DEFAULT);
        output.setVideoSize(320, 320);
        measure(800, 800, AT_MOST, 800, 800);
    }

    @Test public void fillUsesPixelsAndSwapsBoundsBeforeQuarterTurn() {
        output.setVideoSize(720, 576);
        GSYVideoType.setShowType(GSYVideoType.SCREEN_MATCH_FULL);
        measure(640, 320, EXACTLY, 640, 320);
        output.setVideoRotation(90);
        measure(640, 320, AT_MOST, 320, 640);
    }

    @Test public void largeSampleRatiosCannotOverflowWidthHeightComparison() {
        output.setVideoSize(16384, 8192);
        output.setVideoSampleAspectRatio(32, 1);
        measure(8192, 8192, EXACTLY, 8192, 128);
    }
}
