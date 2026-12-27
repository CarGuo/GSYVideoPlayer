package com.danikula.videocache;

import android.app.Activity;
import android.content.Context;
import android.net.Uri;
import android.util.Log;
import com.danikula.videocache.file.*;
import com.danikula.videocache.headers.HeaderInjector;
import com.danikula.videocache.sourcestorage.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLog;
import org.robolectric.shadows.ShadowToast;
import java.io.*;
import java.nio.file.Files;
import java.util.*;
import static org.junit.Assert.*;

/** 17.0.0. Old URL and listener APIs must use the exact same request identity as subscriptions. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, manifest = Config.NONE)
public class PublishedProxyApiTest {
    @Rule public TemporaryFolder files = new TemporaryFolder();
    private final Context context = RuntimeEnvironment.getApplication();
    private static final String URL = "https://example.test/movie.mp4?ticket=redacted";

    @Test public void publicConstructorsLinkWithoutChangingGlobalProxySettings() {
        boolean logging = HttpProxyCacheDebuger.getDebugMode();
        // Old clients can instantiate these classes. These are linkage checks only.
        assertNotNull(new HttpProxyCacheDebuger());
        assertNotNull(new Preconditions());
        assertNotNull(new ProxyCacheUtils());
        assertNotNull(new StorageUtils());
        assertNotNull(new SourceInfoStorageFactory());
        assertNotNull(new shuyu.com.androidvideocache.BuildConfig());
        assertEquals(logging, HttpProxyCacheDebuger.getDebugMode());
    }

    @Test public void sourceAndCacheSurviveResumeAndCompleteAsAUnit() throws Exception {
        Source input = new ByteArraySource(new byte[]{7, 8, 9, 10});
        File destination = new File(files.getRoot(), "movie");
        List<File> touched = new ArrayList<>();
        DiskUsage policy = touched::add;
        Cache target = new FileCache(destination, policy);
        try {
            assertEquals(4, input.length());
            assertFalse(target.isCompleted());
            input.open(2);
            byte[] suffix = new byte[2];
            assertEquals(2, input.read(suffix));
            assertEquals(-1, input.read(suffix));
            target.append(new byte[]{7,8}, 2);
            target.append(suffix, 2);
            assertEquals(input.length(), target.available());
            target.complete();
            assertTrue(target.isCompleted());
            assertEquals(destination, ((FileCache)target).getFile());
            byte[] partial = new byte[2];
            assertEquals(2, target.read(partial, 1, 2));
            assertArrayEquals(new byte[]{8,9}, partial);
        } finally {
            input.close();
            target.close();
        }
        assertTrue(touched.contains(destination));
        assertArrayEquals(new byte[]{7,8,9,10}, Files.readAllBytes(destination.toPath()));
    }

    @Test public void scopedRouteUsesCallerHeadersAndDistinguishesLocalFromProxy() throws Exception {
        HeaderInjector headers = u -> Collections.singletonMap("X-Viewer", "account-a");
        FileNameGenerator names = url -> "movie.mp4";
        HttpProxyCacheServer proxy = new HttpProxyCacheServer.Builder(context)
                .cacheDirectory(files.getRoot()).fileNameGenerator(names)
                .headerInjector(headers).hostnameVerifier((host, session) -> false)
                .trustAllCerts(null).maxCacheSize(4096).maxCacheFilesCount(2)
                .diskUsage(new UnlimitedDiskUsage()).build();
        try {
            assertFalse(proxy.isShutdown());
            assertFalse(proxy.isCached(URL));
            String loopback = proxy.getProxyUrl(URL);
            assertEquals("127.0.0.1", Uri.parse(loopback).getHost());
            File target = proxy.getCacheFile(new ProxyRequest(URL, headers.addHeaders(URL)));
            assertNotEquals(target, proxy.getCacheFile(new ProxyRequest(URL, null)));
            final List<Integer> events = new ArrayList<>();
            CacheListener listener = (file, url, percent) -> events.add(percent);
            proxy.registerCacheListener(listener, URL);
            proxy.unregisterCacheListener(listener, URL);
            proxy.registerCacheListener(listener, URL);
            proxy.unregisterCacheListener(listener);
            Files.write(target.toPath(), new byte[]{5,6});
            assertTrue(proxy.isCached(URL));
            assertEquals(Uri.fromFile(target).toString(), proxy.getProxyUrl(URL));
            assertEquals(loopback, proxy.getProxyUrl(URL, false));
            assertTrue(events.isEmpty());
        } finally {
            proxy.shutdown();
        }
        assertTrue(proxy.isShutdown());
        assertEquals(URL, proxy.getProxyUrl(URL, false));
        HttpProxyCacheServer defaults = new HttpProxyCacheServer(context);
        try { assertFalse(defaults.isShutdown()); } finally { defaults.shutdown(); }
    }

    @Test public void sourceMetadataPersistsButStringFormsDoNotDiscloseRequest() throws Exception {
        SourceInfoStorage store = SourceInfoStorageFactory.newSourceInfoStorage(context);
        SourceInfo info = new SourceInfo(URL, 91, "video/mp4");
        try {
            store.put(URL, info);
            assertEquals(91, store.get(URL).length);
            store.put(URL, new SourceInfo(URL, 97, "video/mp4"));
        } finally { store.release(); }
        store = SourceInfoStorageFactory.newSourceInfoStorage(context);
        try {
            assertEquals(97, store.get(URL).length);
            assertNull(store.get(URL + "2"));
            HttpUrlSource source = new HttpUrlSource(URL, store, null, null);
            assertEquals(97, source.length());
            assertEquals("video/mp4", source.getMime());
            assertFalse(info.toString().contains("ticket"));
            assertFalse(source.toString().contains("ticket"));
            assertFalse(new HttpUrlSource(URL, null, null).toString().contains("ticket"));
        } finally { store.release(); }
    }

    @Test public void countPolicyUsesFileCountWithoutChargingUnrelatedFiles() throws Exception {
        class Count extends TotalCountLruDiskUsage {
            Count() { super(2); }
            boolean fits(int count) { return accept(files.getRoot(), Long.MAX_VALUE, count); }
        }
        Count policy = new Count();
        assertTrue(policy.fits(2));
        assertFalse(policy.fits(3));
        assertThrows(IllegalArgumentException.class, () -> new TotalCountLruDiskUsage(0));
        File user = files.newFile("user");
        File old = files.newFile("owned-1");
        File keep = files.newFile("owned-2");
        File fresh = files.newFile("owned-3");
        assertTrue(old.setLastModified(10000));
        assertTrue(keep.setLastModified(20000));
        policy.setFileFilter(f -> f.getName().startsWith("owned-"));
        policy.touch(fresh);
        long end = System.nanoTime() + 3_000_000_000L;
        while (old.exists() && System.nanoTime() < end) Thread.sleep(10);
        assertFalse(old.exists());
        assertTrue(user.exists() && keep.exists() && fresh.exists());
    }

    @Test public void errorsKeepCausesAndNullValidationRejectsAnyMissingEntry() {
        InterruptedIOException original = new InterruptedIOException("upstream timeout");
        assertSame(original, new InterruptedProxyCacheException(original).getCause());
        assertSame(original, new InterruptedProxyCacheException("cancel", original).getCause());
        assertTrue(new InterruptedProxyCacheException("cancel").getMessage().contains("cancel"));
        assertSame(original, new ProxyCacheException(original).getCause());
        assertThrows(NullPointerException.class, () -> Preconditions.checkAllNotNull(URL, null, "valid"));
    }

    @Test public void debugOutputIsOptInAndKeepsSeverityAndThrowableClass() {
        boolean original = HttpProxyCacheDebuger.getDebugMode();
        try (org.robolectric.android.controller.ActivityController<Activity> activity =
                Robolectric.buildActivity(Activity.class).setup()) {
            HttpProxyCacheDebuger.disable();
            HttpProxyCacheDebuger.printfError("probe", "hidden");
            assertTrue(ShadowLog.getLogsForTag("probe").isEmpty());
            HttpProxyCacheDebuger.enable();
            assertTrue(HttpProxyCacheDebuger.getDebugMode());
            HttpProxyCacheDebuger.printfLog("probe", "opening");
            HttpProxyCacheDebuger.printfWarning("probe", "retry");
            HttpProxyCacheDebuger.printfError("probe", "failure");
            List<ShadowLog.LogItem> output = ShadowLog.getLogsForTag("probe");
            assertEquals(3, output.size());
            assertEquals(Log.INFO, output.get(0).type);
            assertEquals(Log.WARN, output.get(1).type);
            assertEquals(Log.ERROR, output.get(2).type);
            HttpProxyCacheDebuger.printfLog("cache-start");
            HttpProxyCacheDebuger.printfWarning("cache-wait");
            HttpProxyCacheDebuger.printfError("cache-error");
            HttpProxyCacheDebuger.printfError("cache-closed", new IOException("private"));
            output = ShadowLog.getLogsForTag(HttpProxyCacheDebuger.LOG_TAG);
            assertEquals("IOException", output.get(output.size() - 1).msg);
            assertEquals("cache-start", output.get(output.size() - 5).msg);
            HttpProxyCacheDebuger.Toast(activity.get(), "cache-closed");
            assertEquals("cache-closed", ShadowToast.getTextOfLatestToast());
        } finally {
            if (original) HttpProxyCacheDebuger.enable(); else HttpProxyCacheDebuger.disable();
        }
    }
}
