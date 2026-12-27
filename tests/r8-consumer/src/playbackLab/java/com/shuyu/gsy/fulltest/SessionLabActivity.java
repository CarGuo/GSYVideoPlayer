package com.shuyu.gsy.fulltest;

import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.PixelCopy;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;

import com.shuyu.gsy.sessioncheck.SessionProbeActivity;
import com.shuyu.gsyvideoplayer.core.PlaybackEngine;
import com.shuyu.gsyvideoplayer.ijk.IjkPlaybackEngine;
import com.shuyu.gsyvideoplayer.media3.Media3Engine;
import com.shuyu.gsyvideoplayer.system.SystemPlaybackEngine;
import com.shuyu.gsyvideoplayer.ui.PlayerView;

/**
 * 17.0.0. The instrumented lab accepts an engine index and run marker only.
 * Exercise the independent session API and its actual SurfaceView, without network access.
 */
public final class SessionLabActivity extends SessionProbeActivity {
    private final Handler callbacks = new Handler(Looper.getMainLooper());
    private boolean copying;
    private long captured = -1;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        String engine;
        PlaybackEngine.Factory factory;
        switch (getIntent().getIntExtra("engine", -1)) {
            case 0: engine = "ijk"; factory = IjkPlaybackEngine::new; break;
            case 1: engine = "media3"; factory = Media3Engine::forFeed; break;
            case 2: engine = "system"; factory = SystemPlaybackEngine::new; break;
            default: finish(); return;
        }
        startProbe(engine, new com.shuyu.gsyvideoplayer.core.FeedEngineFactory(factory), "tracks", local(R.raw.dual_audio_test), R.raw.test4, false, true);
    }

    private static SurfaceView output(View root) {
        if (root instanceof SurfaceView) return (SurfaceView) root;
        if (root instanceof ViewGroup) {
            ViewGroup children = (ViewGroup) root;
            for (int i = 0; i < children.getChildCount(); i++) {
                SurfaceView result = output(children.getChildAt(i));
                if (result != null) return result;
            }
        }
        return null;
    }

    @Override protected boolean visibleFrame(PlayerView view, long selection) {
        if (selection == captured) return true;
        if (copying) return false;
        SurfaceView surface = output(view);
        if (surface == null || !surface.isShown() || !surface.getHolder().getSurface().isValid()) return false;
        // Sample the video plane directly. A screenshot could pass on the controls or spinner alone.
        Bitmap sample = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888);
        copying = true;
        try {
            PixelCopy.request(surface, sample, result -> {
                copying = false;
                try {
                    if (isDestroyed() || result != PixelCopy.SUCCESS) return;
                    int[] pixels = new int[256];
                    sample.getPixels(pixels, 0, 16, 0, 0, 16, 16);
                    int lit = 0;
                    for (int pixel : pixels) if ((pixel & 0xffffff) != 0) lit++;
                    if (lit > 0) {
                        captured = selection;
                        record("PIXELS selection=" + selection + " nonBlack=" + lit);
                    }
                } finally { sample.recycle(); }
            }, callbacks);
        } catch (IllegalArgumentException invalidatedSurface) {
            copying = false;
            sample.recycle();
        }
        return false;
    }
}
