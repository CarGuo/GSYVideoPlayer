package com.shuyu.gsyvideoplayer.utils;

import android.app.Activity;
import android.app.Application;
import android.content.ContextWrapper;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Environment;
import android.os.Looper;
import android.util.Log;
import android.view.WindowManager;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowLog;
import org.robolectric.shadows.ShadowToast;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** 17.0.0. Retain the 15/16 utility API used by application integrations. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
@LooperMode(LooperMode.Mode.PAUSED)
public class LegacyUtilityContractTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();
    private final Application app = RuntimeEnvironment.getApplication();

    @Test public void decoderOptionsRemainIndependentAcrossRenderTargets() {
        int render = GSYVideoType.getRenderType();
        int show = GSYVideoType.getShowType();
        float scale = GSYVideoType.getScreenScaleRatio();
        boolean codec = GSYVideoType.isMediaCodec();
        boolean smart = GSYVideoType.isSmartMediaCodec();
        boolean texture = GSYVideoType.isMediaCodecTexture();
        try {
            GSYVideoType.setShowType(GSYVideoType.SCREEN_TYPE_CUSTOM);
            GSYVideoType.setScreenScaleRatio(1.85f);
            GSYVideoType.enableMediaCodec();
            GSYVideoType.disableSmartMediaCodec();
            GSYVideoType.enableMediaCodecTexture();
            for (int target : new int[]{GSYVideoType.SURFACE,GSYVideoType.GLSURFACE,GSYVideoType.TEXTURE}) {
                GSYVideoType.setRenderType(target);
                assertEquals(target,GSYVideoType.getRenderType());
                assertEquals(GSYVideoType.SCREEN_TYPE_CUSTOM,GSYVideoType.getShowType());
                assertEquals(1.85f,GSYVideoType.getScreenScaleRatio(),0f);
                assertTrue(GSYVideoType.isMediaCodec());
                assertFalse(GSYVideoType.isSmartMediaCodec());
                assertTrue(GSYVideoType.isMediaCodecTexture());
            }
            GSYVideoType.disableMediaCodec();
            GSYVideoType.enableSmartMediaCodec();
            GSYVideoType.disableMediaCodecTexture();
            assertFalse(GSYVideoType.isMediaCodec());
            assertTrue(GSYVideoType.isSmartMediaCodec());
            assertFalse(GSYVideoType.isMediaCodecTexture());
        } finally {
            GSYVideoType.setRenderType(render);
            GSYVideoType.setShowType(show);
            GSYVideoType.setScreenScaleRatio(scale);
            if (codec) GSYVideoType.enableMediaCodec(); else GSYVideoType.disableMediaCodec();
            if (smart) GSYVideoType.enableSmartMediaCodec(); else GSYVideoType.disableSmartMediaCodec();
            if (texture) GSYVideoType.enableMediaCodecTexture(); else GSYVideoType.disableMediaCodecTexture();
        }
    }

    @Test @Config(qualifiers = "xhdpi")
    public void densityAndWindowFlagsUseTheHostBehindContextWrappers() {
        try (ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity = controller.get();
            ContextWrapper wrapped = new ContextWrapper(new ContextWrapper(activity));
            assertSame(activity,CommonUtil.getActivityContext(wrapped));
            assertEquals(42,CommonUtil.dip2px(wrapped,21));
            assertEquals(21,CommonUtil.px2dip(wrapped,42));
            assertEquals(22,CommonUtil.px2dip(wrapped,43));
            assertFalse(CommonUtil.isEdgeToEdgeEnabled(app));
            assertFalse(CommonUtil.isEdgeToEdgeEnabled(wrapped));
            for (int flag : new int[]{WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION,
                    WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS}) {
                activity.getWindow().addFlags(flag);
                assertTrue(CommonUtil.isEdgeToEdgeEnabled(wrapped));
                activity.getWindow().clearFlags(flag);
                assertFalse(CommonUtil.isEdgeToEdgeEnabled(wrapped));
            }
        }
    }

    @Test public void downloadDirectoriesAndCleanupHaveDifferentScopes() throws IOException {
        File downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        assertEquals(new File(downloads,"shots"),new File(FileUtils.getAppPath("shots")));
        File appPath = new File(FileUtils.getPath());
        File testPath = new File(FileUtils.getTestPath());
        assertEquals(new File(downloads,"GSYVideo"),appPath);
        assertEquals(new File(downloads,"GSYVideoTest"),testPath);
        assertTrue(appPath.isDirectory());
        assertTrue(testPath.isDirectory());
        File cache = folder.newFolder("cache");
        File kept = folder.newFile("sibling");
        File nested = folder.newFolder("cache","nested");
        File top = folder.newFile("cache/stale");
        File deep = folder.newFile("cache/nested/kept");
        FileUtils.deleteFiles(cache);
        assertFalse(top.exists());
        assertTrue(deep.exists());
        assertTrue(nested.isDirectory());
        CommonUtil.deleteFile(cache.getAbsolutePath());
        assertFalse(cache.exists());
        assertTrue(kept.exists());
    }

    @Test public void frameWritersConsumeBitmapsButKeepExistingFilesOnFailure() throws Exception {
        File destination = folder.newFile("frame.jpg");
        Bitmap first = Bitmap.createBitmap(4,8,Bitmap.Config.ARGB_8888);
        FileUtils.saveBitmap(first,destination);
        assertTrue(first.isRecycled());
        byte[] bytes = Files.readAllBytes(destination.toPath());
        assertTrue(bytes.length > 0);
        assertFalse(FileUtils.saveBitmapToFile(first,destination));
        assertArrayEquals(bytes,Files.readAllBytes(destination.toPath()));
        Bitmap invalidTarget = Bitmap.createBitmap(2,2,Bitmap.Config.ARGB_8888);
        assertFalse(FileUtils.saveBitmapToFile(invalidTarget,folder.getRoot()));
        assertTrue(invalidTarget.isRecycled());
        Bitmap next = Bitmap.createBitmap(8,8,Bitmap.Config.ARGB_8888);
        File target = new File(folder.getRoot(),"frames/next.jpg");
        List<File> results = new ArrayList<>();
        FileUtils.saveFrameAsync(next,target,(success,file) -> {
            assertSame(Looper.getMainLooper(),Looper.myLooper());
            assertTrue(success);
            assertTrue(next.isRecycled());
            assertTrue(file.length() > 0);
            results.add(file);
        });
        long timeout = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (results.isEmpty() && System.nanoTime() < timeout) {
            shadowOf(Looper.getMainLooper()).idle();
            if (results.isEmpty()) Thread.sleep(5);
        }
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(Collections.singletonList(target),results);
    }

    @Test public void rawUriFactoryReadsOnlyAvailableBytesAndReleasesTheDescriptor() throws Exception {
        File movie = folder.newFile("clip.bin");
        Files.write(movie.toPath(),new byte[]{10,20,30,40});
        RawDataSourceProvider source = RawDataSourceProvider.create(app,Uri.fromFile(movie));
        assertNotNull(source);
        byte[] output = {1,2,3,4,5};
        try {
            assertEquals(4,source.getSize());
            assertEquals(2,source.readAt(2,output,1,4));
            assertArrayEquals(new byte[]{1,30,40,4,5},output);
            assertEquals(-1,source.readAt(4,output,0,1));
        } finally {
            source.close();
        }
        assertThrows(IOException.class,() -> source.readAt(0,output,0,1));
        assertNull(RawDataSourceProvider.create(app,Uri.fromFile(new File(folder.getRoot(),"missing"))));
        assertNull(RawDataSourceProvider.create(app,Uri.parse("assets:///")));
        assertNull(RawDataSourceProvider.create(app,null));
    }

    @Test public void logLevelsAndCausesArePreservedAndDisabledLoggingIsSilent() {
        boolean debug = Debuger.getDebugMode();
        try {
            ShadowLog.clear();
            Debuger.disable();
            Debuger.printfError("decoder","suppressed");
            assertTrue(ShadowLog.getLogsForTag("decoder").isEmpty());
            Debuger.enable();
            Debuger.printfLog("decoder","prepare");
            Debuger.printfWarning("decoder","slow");
            Debuger.printfError("decoder","timeout");
            List<ShadowLog.LogItem> items = ShadowLog.getLogsForTag("decoder");
            assertEquals(3,items.size());
            assertEquals(Log.INFO,items.get(0).type);
            assertEquals(Log.WARN,items.get(1).type);
            assertEquals(Log.ERROR,items.get(2).type);
            assertEquals("timeout",items.get(2).msg);
            IOException cause = new IOException("read failed");
            Debuger.printfError("unreadable",cause);
            List<ShadowLog.LogItem> errors = ShadowLog.getLogsForTag(Debuger.LOG_TAG);
            assertEquals(1,errors.size());
            assertEquals(Log.ERROR,errors.get(0).type);
            assertEquals("unreadable",errors.get(0).msg);
            assertSame(cause,errors.get(0).throwable);
        } finally {
            if (debug) Debuger.enable(); else Debuger.disable();
        }
    }

    @Test public void decoderThreadDebugToastUsesTheHostThreadAndSkipsFinishedHosts() throws Exception {
        boolean debug = Debuger.getDebugMode();
        try (ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity = controller.get();
            Debuger.disable();
            Debuger.Toast(activity,"disabled");
            assertEquals(0,ShadowToast.shownToastCount());
            Debuger.enable();
            FutureTask<Void> worker = new FutureTask<>(() -> Debuger.Toast(activity,"buffering"),null);
            new Thread(worker).start();
            worker.get(5,TimeUnit.SECONDS);
            assertEquals(0,ShadowToast.shownToastCount());
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals("buffering",ShadowToast.getTextOfLatestToast());
            activity.finish();
            Debuger.Toast(activity,"too late");
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals(1,ShadowToast.shownToastCount());
        } finally {
            if (debug) Debuger.enable(); else Debuger.disable();
        }
    }
}
