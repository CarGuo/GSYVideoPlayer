package com.shuyu.gsyvideoplayer.media3;

import androidx.media3.datasource.cache.Cache;
import androidx.media3.datasource.cache.ContentMetadata;
import androidx.media3.datasource.cache.CacheSpan;
import androidx.media3.datasource.cache.NoOpCacheEvictor;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.io.DataOutputStream;
import java.io.FileOutputStream;
import java.lang.reflect.Proxy;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.Assert.*;

public class CacheIntegrityTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @Test public void completeRequiresKnownLengthAndContinuousCoverage() {
        assertFalse(ExoSourceManager.complete(cache(-1, true), "video"));
        assertFalse(ExoSourceManager.complete(cache(0, true), "video"));
        assertFalse(ExoSourceManager.complete(cache(100, false), "video"));
        assertTrue(ExoSourceManager.complete(cache(100, true), "video"));
    }

    @Test public void preloadKeepsOriginalHeadersAndScopeAcrossAccountChange() {
        Map<String, String> supplied = new LinkedHashMap<>();
        supplied.put("Authorization", "account-a");
        supplied.put("X-Empty", null);
        Map<String, String> started = CacheHelper.snapshotHeaders(supplied);
        String key = ExoSourceManager.cacheScope(started);
        supplied.put("Authorization", "account-b");
        assertNotEquals(key, ExoSourceManager.cacheScope(supplied));
        supplied.clear();
        assertEquals("account-a", started.get("Authorization"));
        assertFalse(started.containsKey("X-Empty"));
        assertEquals(key, ExoSourceManager.cacheScope(started));
        assertTrue(CacheHelper.snapshotHeaders(supplied).isEmpty());
        assertThrows(UnsupportedOperationException.class, () -> started.put("Authorization", "changed"));
    }

    @Test public void headerScopeIsDeterministicAndSeparatesContent() {
        Map<String, String> first = new LinkedHashMap<>();
        first.put("X-Sample", "first");
        first.put("X-Second", "example");
        Map<String, String> second = new LinkedHashMap<>();
        second.put("X-Second", "example");
        second.put("X-Sample", "first");
        String scope = ExoSourceManager.cacheScope(first);
        assertEquals(scope, ExoSourceManager.cacheScope(second));
        second.put("X-Sample", "second");
        assertNotEquals(scope, ExoSourceManager.cacheScope(second));
        assertNotEquals(scope, ExoSourceManager.cacheScope(null));
        assertFalse(scope.contains("first"));
        // 16.0.0: null keys and null values must be ignored instead of throwing NPE.
        Map<String, String> withNulls = new java.util.HashMap<>();
        withNulls.put("Authorization", null);
        withNulls.put(null, "ignored");
        assertEquals("", ExoSourceManager.cacheScope(withNulls));
    }

    @Test public void leadingFreeOrMoovBoxIsAcceptedAsIsoBmff() throws Exception {
        File file = folder.newFile();
        byte[] freeAndFtyp = {
            0, 0, 0, 8, 'f', 'r', 'e', 'e',
            0, 0, 0, 16, 'f', 't', 'y', 'p', 'i', 's', 'o', 'm', 0, 0, 0, 0
        };
        try (FileOutputStream output = new FileOutputStream(file)) {
            output.write(freeAndFtyp);
        }
        assertTrue(Media3CacheExportHelper.verifyMp4Header(file));
    }

    @Test public void mp4HeaderCannotBeAnArbitrarySubstringOrAnOversizedBox() throws Exception {
        File file = folder.newFile();
        byte[] bytes = {0, 0, 0, 16, 'f', 't', 'y', 'p', 'i', 's', 'o', 'm', 0, 0, 0, 0};
        try (FileOutputStream output = new FileOutputStream(file)) {
            output.write(bytes);
        }
        assertTrue(Media3CacheExportHelper.verifyMp4Header(file));
        bytes[3] = 32;
        try (FileOutputStream output = new FileOutputStream(file)) {
            output.write(bytes);
        }
        assertFalse(Media3CacheExportHelper.verifyMp4Header(file));
        try (FileOutputStream output = new FileOutputStream(file)) {
            output.write("ftyp........".getBytes("US-ASCII"));
        }
        assertFalse(Media3CacheExportHelper.verifyMp4Header(file));
    }

    @Test public void extendedMp4BoxMustFitInTheExportedFile() throws Exception {
        File file = folder.newFile();
        for (long size : new long[]{24, 20, 28, Long.MAX_VALUE}) {
            try (DataOutputStream output = new DataOutputStream(new FileOutputStream(file))) {
                output.writeInt(1);
                output.writeBytes("ftyp");
                output.writeLong(size);
                output.writeBytes("isom");
                output.writeInt(0);
            }
            assertEquals(size == 24, Media3CacheExportHelper.verifyMp4Header(file));
        }
    }

    @Test public void legacyExoCleanupRequiresUniqueUidAndNeverTraversesHostDirectories() throws Exception {
        File root = folder.newFolder("exo");
        File media = new File(root, "1.2.3.v3.exo");
        File numeric = new File(root, "2");
        File nested = new File(numeric, "5.6.7.v3.exo");
        File user = new File(numeric, "host.txt");
        File host = folder.newFolder("host");
        File other = new File(host, "8.9.0.v3.exo");
        assertTrue(media.createNewFile() && numeric.mkdir() && nested.createNewFile());
        assertTrue(user.createNewFile() && other.createNewFile());
        Files.createSymbolicLink(new File(root, "1").toPath(), host.toPath());
        ExoSourceManager.clearLegacyExoDir(root);
        assertTrue(media.exists() && nested.exists());
        assertTrue(new File(root, "42.uid").createNewFile());
        ExoSourceManager.clearLegacyExoDir(root);
        assertFalse(media.exists() || nested.exists());
        assertTrue(user.exists() && other.exists());
    }

    @Test public void evictionAndRefreshInvalidateOnlyTheMatchingCopy() {
        String stream = folder.getRoot() + "/exo-v2";
        String retained = folder.getRoot() + "/gsy-download-v2/public";
        Cache cache = cache(6, true);
        CacheSpan span = new CacheSpan("video", 0, 6);
        ExoSourceManager.IndexedEvictor evictor =
            new ExoSourceManager.IndexedEvictor(stream, new NoOpCacheEvictor());
        evictor.onCacheInitialized();
        evictor.onSpanAdded(cache, span);
        assertTrue(ExoSourceManager.refreshCompletion(cache, retained, "video"));
        assertTrue(ExoSourceManager.knownComplete(stream, "video"));
        evictor.onSpanRemoved(cache, span);
        assertFalse(ExoSourceManager.knownComplete(stream, "video"));
        assertTrue(ExoSourceManager.knownComplete(retained, "video"));
        assertFalse(ExoSourceManager.refreshCompletion(cache(6, false), retained, "video"));
        assertFalse(ExoSourceManager.knownComplete(retained, "video"));
    }

    @Test public void paddingOrAMediaFragmentCannotBePublishedAsAMovie() throws Exception {
        File file = folder.newFile();
        for (String type : new String[]{"free", "skip", "wide", "mdat", "moov", "styp"}) {
            Files.write(file.toPath(), box(type));
            assertFalse(Media3CacheExportHelper.verifyMp4Header(file));
            assertFalse(Media3CacheExportHelper.verifyStandaloneMp4(file));
        }
        byte[] type = box("styp", new byte[]{'i','s','o','m',0,0,0,0});
        Files.write(file.toPath(), join(type, box("moof"), box("mdat", new byte[]{42})));
        assertTrue(Media3CacheExportHelper.verifyMp4Header(file));
        assertFalse(Media3CacheExportHelper.verifyStandaloneMp4(file));
        Files.write(file.toPath(), join(type, new byte[]{0,0,0,16,'m','d','a','t'}));
        assertFalse(Media3CacheExportHelper.verifyMp4Header(file));
    }

    @Test public void standaloneMovieRequiresTrackDescriptionAndNonemptyMedia() throws Exception {
        File file = folder.newFile();
        byte[] descriptor = box("stsd", new byte[]{0,0,0,0,0,0,0,1}, box("avc1", new byte[78]));
        byte[] sizes = box("stsz", new byte[]{0,0,0,0,0,0,0,1,0,0,0,1});
        byte[] media = box("mdia", box("mdhd", new byte[24]),
            box("hdlr", new byte[8], new byte[]{'v','i','d','e'}),
            box("minf", box("stbl", descriptor, sizes)));
        byte[] track = box("trak", box("tkhd", new byte[84]), media);
        byte[] movie = box("moov", box("mvhd", new byte[100]), track);
        byte[] data = box("mdat", new byte[]{42});
        Files.write(file.toPath(), join(box("free"), data, movie));
        assertTrue(Media3CacheExportHelper.verifyStandaloneMp4(file));
        Files.write(file.toPath(), join(movie, box("mdat")));
        assertFalse(Media3CacheExportHelper.verifyStandaloneMp4(file));
        Files.write(file.toPath(), join(data, box("moov", track)));
        assertFalse(Media3CacheExportHelper.verifyStandaloneMp4(file));
        byte[] init = box("moov", box("mvhd", new byte[100]), box("mvex"), track);
        Files.write(file.toPath(), join(init, data));
        assertFalse(Media3CacheExportHelper.verifyStandaloneMp4(file));
        byte[] run = box("trun", new byte[]{0,0,0,0,0,0,0,1});
        Files.write(file.toPath(), join(init, box("moof", box("traf", run)), data));
        assertTrue(Media3CacheExportHelper.verifyStandaloneMp4(file));
        track[3] = 8; // Changed track size leaves a malformed moov child sequence.
        Files.write(file.toPath(), join(data, box("moov", box("mvhd", new byte[100]), track)));
        assertFalse(Media3CacheExportHelper.verifyStandaloneMp4(file));
    }

    private static byte[] box(String type, byte[]... contents) throws IOException {
        byte[] payload = join(contents);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream output = new DataOutputStream(bytes)) {
            output.writeInt(payload.length + 8);
            output.writeBytes(type);
            output.write(payload);
        }
        return bytes.toByteArray();
    }

    private static byte[] join(byte[]... contents) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        for (byte[] content : contents) bytes.write(content);
        return bytes.toByteArray();
    }

    private Cache cache(long length, boolean continuous) {
        ContentMetadata metadata = (ContentMetadata) Proxy.newProxyInstance(ContentMetadata.class.getClassLoader(),
            new Class<?>[]{ContentMetadata.class}, (p, m, args) -> length);
        return (Cache) Proxy.newProxyInstance(Cache.class.getClassLoader(), new Class<?>[]{Cache.class}, (p, m, args) -> {
            if (m.getName().equals("getContentMetadata")) return metadata;
            if (m.getName().equals("isCached")) {
                assertEquals("video", args[0]);
                assertEquals(0L, args[1]);
                assertEquals(length, args[2]);
                return continuous;
            }
            if (m.getName().equals("getCachedBytes")) return 98L;
            throw new AssertionError("Unexpected cache query " + m.getName());
        });
    }
}
