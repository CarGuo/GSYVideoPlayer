package com.shuyu.gsyvideoplayer.utils;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Looper;

import com.shuyu.gsyvideoplayer.listener.GSYVideoGifSaveListener;
import com.shuyu.gsyvideoplayer.listener.GSYVideoShotListener;
import com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.FileInputStream;
import java.util.Iterator;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** 17.0.0. Verify GIF stream metadata and frames using an independent decoder. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class GifContractTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    private static Bitmap frame(int color) {
        Bitmap image = Bitmap.createBitmap(32, 16, Bitmap.Config.ARGB_8888);
        image.eraseColor(color);
        return image;
    }

    private static byte[] encode(int background) {
        AnimatedGifEncoder gif = new AnimatedGifEncoder();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        gif.setDispose(3);
        gif.setFrameRate(20);
        gif.setQuality(1);
        gif.setTransparent(background);
        gif.setPosition(0, 0);
        assertTrue(gif.start(bytes));
        Bitmap image = frame(background);
        for (int i = 0; i < 16; i++) {
            for (int j = 0; j < 16; ++j) image.setPixel(i, j, Color.BLUE);
        }
        assertTrue(gif.addFrame(image));
        assertTrue(gif.finish());
        assertFalse(image.isRecycled());
        image.recycle();
        return bytes.toByteArray();
    }

    @Test public void encoderPreservesDelayDisposalAndTransparency() throws Exception {
        byte[] data = encode(Color.RED);
        assertEquals("GIF89a", new String(data, 0, 6, StandardCharsets.US_ASCII));
        int tableSize = 2 << (data[10] & 7);
        int gce = 13 + 3 * tableSize;
        assertEquals(0x21, data[gce] & 255);
        assertEquals(0xf9, data[gce + 1] & 255);
        assertEquals(3, (data[gce + 3] & 28) >> 2);
        assertEquals(1, data[gce + 3] & 1);
        assertEquals(5, data[gce + 4] & 255);
        assertEquals(0, data[gce + 5]);
        assertEquals(0x3b, data[data.length - 1] & 255);
        assertPixels(data);
    }

    @Test public void whiteIsAValidTransparentColor() throws Exception {
        assertPixels(encode(Color.WHITE));
        AnimatedGifEncoder gif = new AnimatedGifEncoder();
        gif.setTransparent(Color.WHITE);
        gif.clearTransparent();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        assertTrue(gif.start(bytes));
        Bitmap white = frame(Color.WHITE);
        assertTrue(gif.addFrame(white));
        assertTrue(gif.finish());
        white.recycle();
        assertEquals(255, decode(new ByteArrayInputStream(bytes.toByteArray()), 1)[0].getPixel(0, 0) >>> 24);
    }

    // AGP's javac boot classpath excludes java.desktop. Keep ImageIO in the host JVM,
    // where it can independently decode each frame, without adding a device dependency.
    private static Bitmap[] decode(InputStream stream, int count) throws Exception {
        Class<?> imageIo = Class.forName("javax.imageio.ImageIO");
        Class<?> readerType = Class.forName("javax.imageio.ImageReader");
        Class<?> imageType = Class.forName("java.awt.image.BufferedImage");
        Iterator<?> readers = (Iterator<?>) imageIo.getMethod("getImageReadersByFormatName", String.class)
                .invoke(null, "GIF");
        Object reader = readers.next();
        try (java.io.Closeable data = (java.io.Closeable) Class.forName("javax.imageio.stream.MemoryCacheImageInputStream")
                .getConstructor(InputStream.class).newInstance(stream)) {
            readerType.getMethod("setInput", Object.class).invoke(reader, data);
            assertEquals(count, readerType.getMethod("getNumImages", boolean.class).invoke(reader, true));
            Bitmap[] frames = new Bitmap[count];
            for (int i = 0; i < count; ++i) {
                Object frame = readerType.getMethod("read", int.class).invoke(reader, i);
                int width = (int) imageType.getMethod("getWidth").invoke(frame);
                int height = (int) imageType.getMethod("getHeight").invoke(frame);
                int[] pixels = (int[]) imageType.getMethod("getRGB", int.class, int.class, int.class,
                        int.class, int[].class, int.class, int.class)
                        .invoke(frame, 0, 0, width, height, null, 0, width);
                frames[i] = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888);
            }
            return frames;
        } finally {
            readerType.getMethod("dispose").invoke(reader);
        }
    }

    private static void assertPixels(byte[] data) throws Exception {
        Bitmap decoded = decode(new ByteArrayInputStream(data), 1)[0];
        assertEquals(32, decoded.getWidth());
        assertEquals(16, decoded.getHeight());
        assertEquals(0, decoded.getPixel(24, 2) >>> 24);
        assertEquals(255, decoded.getPixel(4, 2) >>> 24);
        assertTrue((decoded.getPixel(4, 2) & 255) >= 240);
    }

    @Test public void cancelSamplingKeepsAlreadyCapturedFramesForStop() throws Exception {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(androidx.appcompat.R.style.Theme_AppCompat);
        AtomicInteger calls = new AtomicInteger();
        StandardGSYVideoPlayer player = new StandardGSYVideoPlayer(activity) {
            @Override public void taskShotPic(GSYVideoShotListener receiver) {
                int n = calls.incrementAndGet();
                receiver.getBitmap(frame(n % 2 == 0 ? Color.BLUE : Color.RED));
            }
        };
        File target = new File(folder.getRoot(), "sample.gif");
        List<String> progress = Collections.synchronizedList(new ArrayList<>());
        List<Boolean> completed = new ArrayList<>();
        GifCreateHelper recorder = new GifCreateHelper(player, new GSYVideoGifSaveListener() {
            @Override public void process(int count, int total) { progress.add(count + "/" + total); }
            @Override public void result(boolean success, File file) {
                assertSame(Looper.getMainLooper(), Looper.myLooper());
                assertEquals(target, file);
                completed.add(success);
            }
        }, 40, 1, 1, 50);
        try {
            recorder.startGif(folder.getRoot());
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
            while (calls.get() < 3 && System.nanoTime() < deadline) {
                shadowOf(Looper.getMainLooper()).idleFor(25, TimeUnit.MILLISECONDS);
                Thread.sleep(5);
            }
            assertEquals(3, calls.get());
            recorder.cancelTask();
            shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS);
            assertEquals(3, calls.get());
            recorder.stopGif(target);
            while (completed.isEmpty() && System.nanoTime() < deadline) {
                shadowOf(Looper.getMainLooper()).idle();
                Thread.sleep(5);
            }
            assertEquals(Arrays.asList("3/3"), progress);
            assertEquals(Arrays.asList(true), completed);
            try (FileInputStream stream = new FileInputStream(target)) {
                Bitmap[] frames = decode(stream, 3);
                assertTrue(((frames[0].getPixel(8, 8) >> 16) & 255) > 235);
                assertTrue((frames[1].getPixel(8, 8) & 255) > 235);
                assertTrue(((frames[2].getPixel(8, 8) >> 16) & 255) > 235);
            }
        } finally {
            recorder.release();
            player.release();
            activity.finish();
        }
    }
}
