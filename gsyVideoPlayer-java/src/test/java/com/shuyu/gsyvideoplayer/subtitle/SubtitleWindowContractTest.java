package com.shuyu.gsyvideoplayer.subtitle;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Looper;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** 17.0.0. Resolve real local subtitle bytes, then check timeline and host handoff. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class SubtitleWindowContractTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    private final Context context = new ContextThemeWrapper(RuntimeEnvironment.getApplication(),
            androidx.appcompat.R.style.Theme_AppCompat);

    private static void await(BooleanSupplier ready) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        do {
            shadowOf(Looper.getMainLooper()).idle();
            if (ready.getAsBoolean()) return;
            Thread.sleep(5);
        } while (System.nanoTime() < deadline);
        fail("Timed out loading a local subtitle");
    }

    private GSYSubtitleSource source(String name, String text, boolean preferred) throws Exception {
        File path = folder.newFile(name + ".text");
        String body = "1\n00:00:00,500 --> 00:00:01,000\n" + text + "\n\n"
                + "2\n00:00:01,000 --> 00:00:01,500\nNEXT\n";
        try (FileOutputStream out = new FileOutputStream(path)) {
            out.write(body.getBytes(StandardCharsets.UTF_16LE));
        }
        Map<String, String> headers = new HashMap<>();
        headers.put("Accept", "text/plain");
        GSYSubtitleSource result = new GSYSubtitleSource.Builder(path.toURI().toString())
                .setId(name).setLabel("Track " + name).setLanguage(name + "-lang")
                .setHeaders(headers).setMimeType(GSYSubtitleMime.APPLICATION_SUBRIP)
                .setCharsetName("UTF-16LE").setOffsetMs(80).setDefault(preferred).build();
        headers.clear();
        assertEquals("text/plain", result.getHeaders().get("Accept"));
        assertThrows(UnsupportedOperationException.class, () -> result.getHeaders().clear());
        GSYSubtitleParser parser = GSYSubtitleParserFactory.create(result.getMimeType());
        assertEquals(text, parser.parse(body).get(0).getText());
        return result;
    }

    @Test public void defaultSelectionAndOffsetFollowTheClockAcrossHosts() throws Exception {
        GSYSubtitleSource en = source("en", "First", false);
        GSYSubtitleSource zh = source("zh", "第一句", true);
        GSYSubtitleView inline = new GSYSubtitleView(context, null);
        GSYSubtitleView expanded = new GSYSubtitleView(context, null, android.R.attr.textViewStyle);
        GSYSubtitleController original = new GSYSubtitleController(context, inline);
        GSYSubtitleController fullscreen = new GSYSubtitleController(context, expanded);
        AtomicLong position = new AtomicLong(400);
        try {
            original.setPlaybackClock(position::get, () -> 2f, () -> true);
            original.setOffsetMs(20);
            assertEquals(20, original.getOffsetMs());
            original.setSources(Arrays.asList(en, zh));
            assertEquals(Arrays.asList(en, zh), original.getSources());
            assertThrows(UnsupportedOperationException.class, () -> original.getSources().clear());
            assertEquals("zh", original.snapshot().getSelectedId());
            await(() -> "第一句".contentEquals(inline.getText()));

            // At 2x speed a remaining 500 ms of media time should take exactly 250 ms.
            position.set(900);
            shadowOf(Looper.getMainLooper()).idleFor(249, TimeUnit.MILLISECONDS);
            assertEquals("第一句", inline.getText().toString());
            shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.MILLISECONDS);
            assertEquals("NEXT", inline.getText().toString());

            original.setEnabled(false);
            assertFalse(original.isEnabled());
            assertEquals(View.GONE, inline.getVisibility());
            original.setEnabled(true);
            assertTrue(original.isEnabled());
            assertFalse(original.selectSubtitle("unavailable"));
            assertEquals("zh", original.snapshot().getSelectedId());
            assertTrue(original.selectSubtitle("Track en"));
            position.set(400);
            await(() -> "First".contentEquals(inline.getText()));
            fullscreen.setPlaybackClock(position::get, () -> 1f, () -> true);
            fullscreen.restore(original.snapshot());
            original.releaseLoader();
            assertEquals("en", fullscreen.snapshot().getSelectedId());
            assertEquals(20, fullscreen.getOffsetMs());
            assertEquals("First", expanded.getText().toString());
            assertFalse(fullscreen.selectSubtitle(""));
            assertNull(fullscreen.snapshot().getSelectedId());
            assertFalse(fullscreen.hasExternalSubtitle());
            assertEquals(View.GONE, expanded.getVisibility());
        } finally {
            original.release();
            fullscreen.release();
        }
    }

    @Test public void pausedClockRedrawsSwitchedTrackAndOffsetWithoutSchedulingBoundaries() throws Exception {
        GSYSubtitleView view = new GSYSubtitleView(context);
        GSYSubtitleController controller = new GSYSubtitleController(context, view);
        AtomicLong position = new AtomicLong(600);
        try {
            controller.setPlaybackClock(position::get, () -> 1f, () -> false);
            controller.setSources(Arrays.asList(source("a", "First track", true),
                source("b", "Second track", false)));
            await(() -> "First track".contentEquals(view.getText()));
            assertTrue(controller.selectSubtitle("b"));
            await(() -> "Second track".contentEquals(view.getText()));
            controller.setOffsetMs(400);
            assertEquals("NEXT", view.getText().toString());
            controller.setOffsetMs(0);
            assertEquals("Second track", view.getText().toString());
            position.set(1100);
            shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS);
            assertEquals("Second track", view.getText().toString());
        } finally { controller.release(); }
    }

    @Test public void newerRequestOwnsTheOnlyTerminalCallback() throws Exception {
        GSYSubtitleLoader loader = new GSYSubtitleLoader();
        GSYSubtitleSource missing = new GSYSubtitleSource.Builder(
                new File(folder.getRoot(), "missing.srt").getAbsolutePath()).build();
        GSYSubtitleSource valid = source("data", "Café", false);
        StringBuilder results = new StringBuilder();
        GSYSubtitleLoader.Callback callbacks = new GSYSubtitleLoader.Callback() {
            @Override public void onLoaded(GSYSubtitleSource loaded, GSYSubtitleProvider provider) {
                assertSame(Looper.getMainLooper(), Looper.myLooper());
                assertSame(valid, loaded);
                results.append(provider.findText(500));
            }
            @Override public void onFailed(GSYSubtitleSource failed, Exception error) {
                assertSame(Looper.getMainLooper(), Looper.myLooper());
                assertSame(missing, failed);
                assertTrue(error instanceof java.io.FileNotFoundException);
                results.append("/missing");
            }
        };
        try {
            loader.load(context, missing, callbacks);
            loader.load(context, valid, callbacks);
            await(() -> results.length() > 0);
            assertEquals("Café", results.toString());
            loader.load(context, missing, callbacks);
            await(() -> results.toString().endsWith("/missing"));
            assertEquals("Café/missing", results.toString());
        } finally { loader.release(); }
    }

    @Test public void stylingUpdatesPlacementAndRemovesPreviousMargins() {
        GSYSubtitleView subtitle = new GSYSubtitleView(context, null);
        FrameLayout host = new FrameLayout(context);
        host.addView(subtitle);
        float density = context.getResources().getDisplayMetrics().density;
        GSYSubtitleStyle top = new GSYSubtitleStyle.Builder()
                .setTextColor(Color.YELLOW).setBackgroundColor(Color.BLUE).setTextSizeSp(21)
                .setShadow(Color.GRAY, 4, 2, 3).setHorizontalMarginDp(7)
                .setVerticalMarginDp(12).setLayoutGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL).build();
        subtitle.applyStyle(top);
        assertEquals(Color.YELLOW, subtitle.getCurrentTextColor());
        assertEquals(Color.BLUE, ((ColorDrawable) subtitle.getBackground()).getColor());
        assertEquals(21f * context.getResources().getDisplayMetrics().scaledDensity, subtitle.getTextSize(), .01f);
        assertEquals(4f, subtitle.getShadowRadius(), .01f);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) subtitle.getLayoutParams();
        assertEquals((int) (7 * density), lp.leftMargin);
        assertEquals(lp.leftMargin, lp.rightMargin);
        assertEquals((int) (12 * density), lp.topMargin);
        assertEquals(0, lp.bottomMargin);
        assertEquals(Gravity.TOP | Gravity.CENTER_HORIZONTAL, lp.gravity);

        subtitle.applyStyle(new GSYSubtitleStyle.Builder().setBottomMarginDp(8).build());
        assertEquals(Gravity.BOTTOM, lp.gravity);
        assertEquals(0, lp.topMargin);
        assertEquals((int) (8 * density), lp.bottomMargin);
        subtitle.applyStyle(new GSYSubtitleStyle.Builder().setPosition(Gravity.CENTER, 4, 9).build());
        assertEquals(Gravity.CENTER, lp.gravity);
        assertEquals(0, lp.topMargin);
        assertEquals(0, lp.bottomMargin);
        assertEquals((int) (4 * density), lp.leftMargin);
    }
}
