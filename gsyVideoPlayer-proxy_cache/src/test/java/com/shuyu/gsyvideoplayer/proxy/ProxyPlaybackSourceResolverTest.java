package com.shuyu.gsyvideoplayer.proxy;

import android.content.Context;
import android.net.Uri;

import com.danikula.videocache.ProxyRequest;
import com.danikula.videocache.file.FileCache;
import com.danikula.videocache.file.Md5FileNameGenerator;
import com.shuyu.gsyvideoplayer.core.PlaybackItem;
import com.shuyu.gsyvideoplayer.core.engine.PlaybackSourceResolver.Source;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.FileNotFoundException;
import java.nio.file.Files;
import java.util.Collections;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class ProxyPlaybackSourceResolverTest {
    private static final String URL = "https://example.invalid/clip.mp4";
    private final Context app = RuntimeEnvironment.getApplication();
    private final ProxyPlaybackSourceResolver resolver = new ProxyPlaybackSourceResolver();
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    private PlaybackItem.Builder item(String url) {
        return new PlaybackItem.Builder("clip", url).cache(true).cacheDir(folder.getRoot())
            .headers(Collections.singletonMap("X-Profile", "one"));
    }

    @Test public void sourceSupportAndCacheOptInAreIndependent() {
        assertTrue(ProxyPlaybackSourceResolver.supportsCaching(item(URL).cache(false).build()));
        assertTrue(ProxyPlaybackSourceResolver.supportsCaching(item(URL + "?source=2").build()));
        for (PlaybackItem item : new PlaybackItem[]{
            item(URL).live(true).build(), item(URL).overrideExtension("m3u8").build(),
            item("https://example.invalid/v.mpd").overrideExtension("mp4").build(),
            item("rtsp://example.invalid/live.mp4").build(), item("file:///clip.mp4").build(),
            item("android.resource://pkg/23").build()}) {
            assertFalse(ProxyPlaybackSourceResolver.supportsCaching(item));
        }
    }

    @Test public void neverProxyLiveAdaptiveOrUnclassifiedSources() throws Exception {
        for (PlaybackItem item : new PlaybackItem[]{
            item(URL).live(true).build(), item(URL).overrideExtension(".m3u8").build(),
            item("https://example.invalid/v.M3U8").overrideExtension("mp4").build(),
            item("https://example.invalid/v.ism/Manifest").mimeType("video/mp4").build(),
            item(URL).mimeType("application/dash+xml").build(), item("https://example.invalid/nohint").build(),
            item("rtmp://example.invalid/live.mp4").build(), item(URL).cache(false).build()}) {
            try (Source s = resolver.resolve(app, item)) {
                assertEquals(item.url, s.url);
                assertEquals(item.headers, s.headers);
            }
        }
    }

    @Test public void offlineAcceptsPackagedResourcesWithoutRoutingRemoteManifestReferences() throws Exception {
        for (String url : new String[]{"assets:///sample.mp4", "assets:///intro", "android.resource://pkg/123"}) {
            try (Source result = resolver.resolve(app, item(url).offlineOnly(true).build())) {
                assertEquals(url, result.url);
                assertFalse(result.cacheHit);
            }
        }
        for (PlaybackItem media : new PlaybackItem[]{
                item("assets:///master.m3u8").offlineOnly(true).build(),
                item("android.resource://pkg/123").offlineOnly(true).overrideExtension("mpd").build(),
                item("assets:///intro").mimeType("application/dash+xml").offlineOnly(true).build(),
                item("content://remote/intro.mp4").offlineOnly(true).build(),
                item("https://example.invalid/123").offlineOnly(true).build()}) {
            assertThrows(FileNotFoundException.class, () -> resolver.resolve(app, media));
        }
    }

    @Test public void offlineRequiresCommittedFileWithSameHeadersAndRetainsLease() throws Exception {
        PlaybackItem item = item(URL).offlineOnly(true).build();
        File root = folder.newFolder("gsy-proxy-v3").getCanonicalFile();
        String name = new ProxyRequest(URL, item.headers).fileName(new Md5FileNameGenerator());
        Files.write(new File(root, name + ".download").toPath(), new byte[]{1, 2});
        assertThrows(FileNotFoundException.class, () -> resolver.resolve(app, item));
        File complete = new File(root, name);
        Files.write(complete.toPath(), new byte[]{1, 2, 3});
        PlaybackItem other = item(URL).offlineOnly(true)
            .headers(Collections.singletonMap("X-Profile", "two")).build();
        assertThrows(FileNotFoundException.class, () -> resolver.resolve(app, other));
        assertThrows(FileNotFoundException.class, () ->
            resolver.resolve(app, item(URL).offlineOnly(true).overrideExtension("mpd").build()));
        try (Source s = resolver.resolve(app, item)) {
            assertEquals(Uri.fromFile(complete).toString(), s.url);
            assertTrue(s.headers.isEmpty());
            assertFalse(FileCache.deleteIfIdle(complete));
        }
        assertTrue(FileCache.deleteIfIdle(complete));
    }

    @Test public void unregisteringFirstReaderPreservesSecondRoute() throws Exception {
        PlaybackItem item = item(URL).build();
        Source first = resolver.resolve(app, item);
        try (Source second = resolver.resolve(app, item)) {
            assertTrue(first.headers.isEmpty());
            assertTrue(second.headers.isEmpty());
            assertNotEquals(first.url, second.url);
            first.close();
            first.close();
            try (Source third = resolver.resolve(app, item)) {
                assertTrue(second.url.startsWith("http://127.0.0.1:"));
                assertEquals(Uri.parse(second.url).getPort(), Uri.parse(third.url).getPort());
            }
        } finally { first.close(); }
    }
}
