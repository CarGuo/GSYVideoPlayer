package com.example.gsyvideoplayer.exo;

import android.app.Application;
import android.os.Message;

import androidx.media3.exoplayer.source.SilenceMediaSource;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.File;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import tv.danmaku.ijk.media.exo2.ExoMediaSourceInterceptListener;
import tv.danmaku.ijk.media.exo2.ExoSourceManager;

import static org.junit.Assert.*;

/** 16.0.0: every list item must see the request's cache directory before its MediaSource is built. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = Application.class, manifest = Config.NONE)
public class PlaylistSourceTest {
    @Test public void cacheAndHeadersReachEverySourceAtCreation() {
        File folder = new File(RuntimeEnvironment.getApplication().getCacheDir(), "playlist");
        List<String> urls = Arrays.asList("https://a.invalid/1", "https://a.invalid/2");
        List<String> created = new ArrayList<>();
        ExoMediaSourceInterceptListener previous = ExoSourceManager.getExoMediaSourceInterceptListener();
        GSYExoPlayerManager backend = new GSYExoPlayerManager();
        try {
            ExoSourceManager.setExoMediaSourceInterceptListener((ExoMediaSourceInterceptListener)
                Proxy.newProxyInstance(ExoMediaSourceInterceptListener.class.getClassLoader(),
                    new Class<?>[]{ExoMediaSourceInterceptListener.class}, (proxy, method, args) -> {
                        if (!method.getName().equals("getMediaSource")) return null;
                        assertEquals(Boolean.TRUE, args[1]);
                        assertEquals(Boolean.TRUE, args[2]);
                        assertEquals(folder, args[4]);
                        created.add((String) args[0]);
                        return new SilenceMediaSource.Factory().setDurationUs(1000000).createMediaSource();
                    }));
            Message message = Message.obtain();
            message.obj = new GSYExoModel(urls, Collections.singletonMap("X-Fixture", "test"),
                0, false, 1f, true, folder, null);
            backend.initVideoPlayer(RuntimeEnvironment.getApplication(), message, null, null);
            assertEquals(urls, created);
        } finally {
            ExoSourceManager.setExoMediaSourceInterceptListener(previous);
            backend.release();
        }
    }
}
