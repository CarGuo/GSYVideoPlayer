package com.shuyu.gsy.fulltest;

import android.os.Bundle;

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
}
