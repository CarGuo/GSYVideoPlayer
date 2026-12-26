package com.shuyu.gsyvideoplayer.utils;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import static org.junit.Assert.*;

public class GifStagingStreamTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @Test public void oversizedFrameRollsBackAllPartialWritesAndRetainsTrailerSpace() throws Exception {
        File file = folder.newFile();
        try (GifStagingStream out = new GifStagingStream(file, 6)) {
            out.write(new byte[]{1, 2, 3});
            assertTrue(out.endFrame(true));
            out.write(4);
            out.write(5);
            out.flush();
            assertEquals(5, file.length());
            try {
                out.write(new byte[]{6, 7});
                fail("oversized write accepted");
            } catch (IOException expected) {
                assertFalse(out.endFrame(false));
            }
            out.beginTrailer();
            out.write(0x3b);
        }
        assertArrayEquals(new byte[]{1, 2, 3, 0x3b}, Files.readAllBytes(file.toPath()));
    }

    @Test(expected = IOException.class)
    public void normalEncoderFailureIsNotTreatedAsSizeLimit() throws Exception {
        try (GifStagingStream out = new GifStagingStream(folder.newFile(), 6)) {
            out.endFrame(false);
        }
    }
}
