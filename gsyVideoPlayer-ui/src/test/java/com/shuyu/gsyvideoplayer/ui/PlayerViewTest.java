package com.shuyu.gsyvideoplayer.ui;

import android.app.Activity;
import android.view.Surface;
import android.view.View;
import android.graphics.SurfaceTexture;
import android.graphics.Canvas;
import android.graphics.Color;
import java.util.Arrays;
import android.widget.FrameLayout;

import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.LifecycleRegistry;
import androidx.lifecycle.ViewTreeLifecycleOwner;

import com.shuyu.gsyvideoplayer.core.PlaybackController;
import com.shuyu.gsyvideoplayer.core.PlaybackEngine;
import com.shuyu.gsyvideoplayer.core.PlaybackItem;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
@LooperMode(LooperMode.Mode.PAUSED)
public class PlayerViewTest implements LifecycleOwner {
    private final LifecycleRegistry lifecycle = new LifecycleRegistry(this);
    private ActivityController<Activity> screen;
    private FrameLayout root;
    private PlaybackController controller;
    private Engine engine;

    @Override public Lifecycle getLifecycle() { return lifecycle; }

    @Before public void setup() {
        screen = Robolectric.buildActivity(Activity.class).create();
        root = new FrameLayout(screen.get());
        ViewTreeLifecycleOwner.set(root, this);
        screen.get().setContentView(root);
        screen.start().resume().visible().windowFocusChanged(true);
        // Robolectric 4.15 on API 33 attaches a window but omits this system visibility callback.
        Object rootWindow = org.robolectric.util.ReflectionHelpers.callInstanceMethod(root, "getViewRootImpl");
        org.robolectric.util.ReflectionHelpers.callInstanceMethod(rootWindow, "handleAppVisibility",
            org.robolectric.util.ReflectionHelpers.ClassParameter.from(boolean.class, true));
        lifecycle.setCurrentState(Lifecycle.State.RESUMED);
        engine = new Engine();
        controller = new PlaybackController(engine);
        controller.setMediaItem(new PlaybackItem("1", "file:///demo"));
    }

    @After public void cleanup() {
        controller.close();
        lifecycle.setCurrentState(Lifecycle.State.DESTROYED);
        screen.pause().stop().destroy();
    }

    private PlayerView attach() {
        PlayerView view = new PlayerView(root.getContext());
        view.setController(controller);
        root.addView(view);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(32));
        assertTrue("Android must attach the view", view.isAttachedToWindow());
        assertTrue("Android must show the view", view.isShown());
        assertEquals("Activity must have a visible window", android.view.View.VISIBLE, view.getWindowVisibility());
        return view;
    }

    @Test public void lifecycleDoesNotOverwriteUserIntentOrApplicationObserver() {
        int[] changes = {0};
        controller.setObserver(s -> changes[0]++);
        PlayerView view = attach();
        assertTrue(controller.state().foreground);
        view.setVisibility(android.view.View.INVISIBLE);
        assertFalse(controller.state().foreground);
        view.setVisibility(android.view.View.VISIBLE);
        assertTrue(controller.state().foreground);
        controller.pause();
        lifecycle.setCurrentState(Lifecycle.State.STARTED);
        assertFalse(controller.state().foreground);
        lifecycle.setCurrentState(Lifecycle.State.RESUMED);
        assertTrue(controller.state().foreground);
        assertFalse(controller.state().requested);
        view.setController(null);
        assertFalse(controller.state().foreground);
        int before = changes[0];
        controller.play();
        assertTrue(changes[0] > before);
        assertEquals(1, engine.selections);
        assertEquals(0, engine.releases);
    }

    @Test public void removingOldViewCannotRevokeCurrentOutputOrPlayback() {
        PlayerView old = attach();
        PlayerView current = attach();
        assertTrue(controller.state().foreground);
        root.removeView(old);
        assertTrue(controller.state().foreground);
        assertTrue(controller.state().requested);
        assertEquals(1, engine.selections);
        controller.close();
        root.removeView(current);
        assertEquals(1, engine.releases);
    }

    @Test public void glTextureSurvivesWindowReplacementUntilDecoderAndDrawFinish() {
        PlayerView view = attach();
        VideoOutput.Callback[] handles = new VideoOutput.Callback[1];
        view.setVideoOutput((context, callback) -> {
            handles[0] = callback;
            return new View(context);
        });
        GlVideoOutput.Input input = new GlVideoOutput.Input(0, 1);
        handles[0].available(input.surface);
        assertSame(input.surface, engine.output);
        assertTrue(input.beginDraw());
        engine.delay = true;
        view.setVideoOutput(VideoOutput.DIRECT);
        input.retire(handles[0]);
        assertTrue(input.surface.isValid());
        engine.detached.run();
        assertTrue(input.surface.isValid());
        input.release();
        assertFalse(input.surface.isValid());
        assertFalse(input.beginDraw());
    }

    @Test public void onlyTheLastControllerCanAcquireTheSameSurfaceAfterDetach() {
        Engine skipped = new Engine(), last = new Engine();
        PlaybackController middle = new PlaybackController(skipped);
        PlaybackController next = new PlaybackController(last);
        VideoOutput.Callback[] output = new VideoOutput.Callback[1];
        VideoSurface view = new VideoSurface(root.getContext(), (context, callback) -> {
            output[0] = callback;
            return new View(context);
        });
        GlVideoOutput.Input input = new GlVideoOutput.Input(0, 1);
        try {
            root.addView(view);
            view.setController(controller);
            output[0].available(input.surface);
            assertSame(input.surface, engine.output);
            engine.delay = true;
            view.setController(null);
            view.setController(middle);
            output[0].available(input.surface);
            view.setController(next);
            assertNull(engine.output);
            assertEquals(0, skipped.attachments);
            assertEquals(0, skipped.detachments);
            assertNull(last.output);
            engine.detached.run();
            assertSame(input.surface, last.output);
            assertEquals(1, last.attachments);
            view.setController(null);
            assertNull("A synchronous detach must not reattach its caller", last.output);
            assertEquals(1, last.attachments);
        } finally {
            input.retire(output[0]);
            middle.close();
            next.close();
        }
    }

    @Test public void returningToSameDecoderDoesNotWaitButReplacementWaitsForBothDetaches() {
        Engine replacement = new Engine();
        PlaybackController next = new PlaybackController(replacement);
        VideoOutput.Callback[] output = new VideoOutput.Callback[1];
        VideoSurface view = new VideoSurface(root.getContext(), (context, callback) -> {
            output[0] = callback;
            return new View(context);
        });
        GlVideoOutput.Input input = new GlVideoOutput.Input(0, 1);
        try {
            root.addView(view);
            view.setController(controller);
            output[0].available(input.surface);
            engine.delay = true;
            view.setController(null);
            Runnable first = engine.detached;
            view.setController(controller);
            assertSame(input.surface, engine.output);
            view.setController(next);
            engine.detached.run();
            assertNull(replacement.output);
            first.run();
            assertSame(input.surface, replacement.output);
        } finally {
            input.retire(output[0]);
            next.close();
        }
    }

    @Test public void destroyedOutputCannotDelayOrReplaceANewSurface() {
        Engine replacement = new Engine();
        PlaybackController next = new PlaybackController(replacement);
        VideoOutput.Callback[] output = new VideoOutput.Callback[1];
        VideoSurface view = new VideoSurface(root.getContext(), (context, callback) -> {
            output[0] = callback;
            return new View(context);
        });
        GlVideoOutput.Input old = new GlVideoOutput.Input(0, 1);
        GlVideoOutput.Input current = new GlVideoOutput.Input(0, 2);
        try {
            root.addView(view);
            view.setController(controller);
            output[0].available(old.surface);
            engine.delay = true;
            view.setController(next);
            old.retire(output[0]);
            assertTrue(old.surface.isValid());
            output[0].available(current.surface);
            assertSame(current.surface, replacement.output);
            engine.detached.run();
            assertFalse(old.surface.isValid());
            assertSame(current.surface, replacement.output);
            assertEquals(1, replacement.attachments);
        } finally {
            current.retire(output[0]);
            next.close();
        }
    }

    @Test public void aRetiredOutputCannotStealANewerTargetFromTheSameView() {
        PlayerView view = attach();
        VideoOutput.Callback[] handles = new VideoOutput.Callback[2];
        SurfaceTexture texture = new SurfaceTexture(0);
        Surface first = new Surface(texture), second = new Surface(texture);
        try {
            view.setVideoOutput((context, callback) -> {
                handles[0] = callback;
                return new View(context);
            });
            handles[0].available(first);
            assertSame(first, engine.output);
            view.setVideoOutput((context, callback) -> {
                handles[1] = callback;
                return new View(context);
            });
            handles[1].available(second);
            handles[0].available(first);
            handles[0].destroyed(first);
            assertSame(second, engine.output);
            handles[1].destroyed(second);
            assertNull(engine.output);
            assertTrue(first.isValid() && second.isValid());
            assertEquals(1, engine.selections);
        } finally {
            first.release();
            second.release();
            texture.release();
        }
    }

    @Test public void commentsUseMediaTimeAndCanSeekBackWhilePaused() {
        PlayerView view = attach();
        DanmakuView comments = new DanmakuView(root.getContext());
        comments.setTimeline(new DanmakuView.Timeline(Arrays.asList(
                new DanmakuView.Cue(5000, "late", Color.CYAN),
                new DanmakuView.Cue(1000, "early", Color.WHITE))));
        comments.setController(controller);
        view.getOverlayContainer().addView(comments);
        comments.layout(0, 0, 600, 400);
        Canvas canvas = new Canvas();
        controller.pause();
        controller.seekTo(5200);
        comments.draw(canvas);
        assertEquals(5200, comments.getRenderedPositionMs());
        assertTrue(comments.getVisibleCueCount() > 0);
        controller.seekTo(500);
        comments.draw(canvas);
        assertEquals(0, comments.getVisibleCueCount());
        controller.seekTo(1200);
        comments.draw(canvas);
        assertEquals(1, comments.getVisibleCueCount());
        comments.setController(null);
        comments.draw(canvas);
        assertEquals(0, comments.getVisibleCueCount());
    }

    private static final class Engine implements PlaybackEngine {
        private long position;
        private Surface output;
        boolean delay;
        Runnable detached;
        int attachments, detachments;
        @Override public void whenOutputDetached(Surface previous, Runnable done) {
            detachments++;
            if (delay) detached = done;
            else done.run();
        }
        int releases, selections;
        private Listener listener;
        @Override public void select(PlaybackItem item, int index, boolean play) {
            selections++;
            listener.onReady(item);
        }
        @Override public void release() { releases++; }
        @Override public void stop() {}
        @Override public void setVolume(float left, float right) {}
        @Override public void setListener(Listener value) { listener = value; }
        @Override public void setSurface(Surface value) {
            if (value != null) attachments++;
            output = value;
        }
        @Override public void setPlayWhenReady(boolean value) {}
        @Override public void setMuted(boolean value) {}
        @Override public void setSpeed(float speed) {}
        @Override public void seekTo(long ms) { position = ms; }
        @Override public long getCurrentPosition() { return position; }
        @Override public long getDuration() { return 9000; }
        @Override public boolean isPlaying() { return false; }
    }
}
