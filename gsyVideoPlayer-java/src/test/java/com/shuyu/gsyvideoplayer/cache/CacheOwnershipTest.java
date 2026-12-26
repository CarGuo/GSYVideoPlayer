package com.shuyu.gsyvideoplayer.cache;

import com.danikula.videocache.ProxyCacheUtils;
import com.danikula.videocache.file.FileCache;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;

import static org.junit.Assert.*;

public class CacheOwnershipTest {
    @Rule public TemporaryFolder directory = new TemporaryFolder();

    @Test public void selectiveAndWholeCacheClearsRespectUnownedFiles() throws Exception {
        File sentinel = directory.newFile("keep.txt");
        File other = directory.newFile("gsy-other");
        File regular = directory.newFile("gsy-file");
        File partial = directory.newFile("gsy-file.download");
        File scoped = directory.newFile("0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef-gsy-file.download.etag");
        ProxyCacheManager.clearOwnedFiles(directory.getRoot(), "gsy-file");
        assertTrue(sentinel.exists());
        assertTrue(other.exists());
        assertFalse(regular.exists() || partial.exists() || scoped.exists());
        ProxyCacheManager.clearOwnedFiles(directory.getRoot(), null);
        assertTrue(sentinel.exists());
        assertFalse(other.exists());
    }

    @Test public void lateCallbackCannotResurrectAnEvictedFileOrPerformDiskIo() throws Exception {
        File file = new File(directory.getRoot(), "gsy-finished");
        FileCache writer = new FileCache(file);
        try {
            writer.append(new byte[]{42}, 1);
            writer.complete();
        } finally {
            writer.close();
        }
        assertTrue(FileCache.isKnownComplete(file));
        ProxyCacheManager.clearOwnedFiles(directory.getRoot(), null);
        File delayed = new File(file.getPath()) {
            @Override public boolean isFile() { throw new AssertionError("Callback attempted disk I/O"); }
        };
        new ProxyCacheManager().onCacheAvailable(delayed, "https://example.test", 100);
        assertFalse(FileCache.isKnownComplete(file));
        assertFalse(file.exists());
    }

    @Test public void legacyCleanupMatchesOnlyTheRequestedExtensionAndSkipsLinks() throws Exception {
        String url = "https://example.test/movie.mp4";
        String hash = ProxyCacheUtils.computeMD5(url);
        File complete = directory.newFile(hash + ".mp4");
        File partial = directory.newFile(hash + ".mp4.download");
        File other = directory.newFile(hash + ".m4a");
        File unrelated = directory.newFile(hash + ".longer");
        File linked = new File(directory.getRoot(), hash + ".mp3");
        java.nio.file.Files.createSymbolicLink(linked.toPath(), unrelated.toPath());
        ProxyCacheManager.clearLegacyMd5Files(directory.getRoot(), url);
        assertFalse(complete.exists());
        assertFalse(partial.exists());
        assertTrue(other.exists());
        ProxyCacheManager.clearLegacyMd5Files(directory.getRoot(), null);
        assertFalse(other.exists());
        assertTrue(unrelated.exists());
        assertTrue(linked.exists());
    }

    @Test public void legacyMd5CleanupRemovesOnlyV1Md5Files() throws Exception {
        File legacyRoot = directory.newFolder("legacy");
        File keep = new File(legacyRoot, "user-note.txt");
        assertTrue(keep.createNewFile());
        String md5 = "d41d8cd98f00b204e9800998ecf8427e";
        File v1Done = new File(legacyRoot, md5);
        File v1Part = new File(legacyRoot, md5 + ".download");
        assertTrue(v1Done.createNewFile() && v1Part.createNewFile());
        File sub = new File(legacyRoot, "gsy-proxy-v2");
        assertTrue(sub.mkdirs());
        File v2File = new File(sub, "gsy-" + md5);
        assertTrue(v2File.createNewFile());

        ProxyCacheManager.clearLegacyMd5Files(legacyRoot, null);
        assertFalse(v1Done.exists());
        assertFalse(v1Part.exists());
        assertTrue(keep.exists());
        assertTrue(v2File.exists());
    }
}
