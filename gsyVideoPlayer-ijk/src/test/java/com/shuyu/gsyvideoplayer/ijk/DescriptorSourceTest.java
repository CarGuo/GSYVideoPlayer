package com.shuyu.gsyvideoplayer.ijk;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.file.Files;

import static org.junit.Assert.*;

public class DescriptorSourceTest {
    @Rule public final TemporaryFolder dir = new TemporaryFolder();

    @Test public void providerSliceCannotEscapePrefixOrSuffix() throws Exception {
        File sample = dir.newFile();
        Files.write(sample.toPath(), new byte[]{0, 1, 2, 3, 4, 5});
        for (boolean pipe : new boolean[]{false, true}) {
            DescriptorSource input = new DescriptorSource(new FileInputStream(sample), 2, 3, pipe);
            byte[] dst = new byte[6];
            assertEquals(2, input.readAt(1, dst, 2, 4));
            assertArrayEquals(new byte[]{0, 0, 3, 4, 0, 0}, dst);
            assertEquals(3, input.readAt(0, dst, 0, 6));
            assertEquals(2, dst[0]);
            assertEquals(3, input.getSize());
            assertEquals(-1, input.readAt(3, dst, 0, 3));
            input.close();
            input.close();
            assertThrows(IOException.class, () -> input.readAt(0, dst, 0, 1));
        }
    }

    @Test public void unknownLengthPipeReportsLengthAfterEof() throws Exception {
        File sample = dir.newFile();
        Files.write(sample.toPath(), new byte[]{0, 1, 2, 3, 4});
        DescriptorSource input = new DescriptorSource(new FileInputStream(sample), 1, -1, true);
        try {
            assertEquals(-1, input.getSize());
            assertEquals(-1, input.readAt(7, new byte[1], 0, 1));
            assertEquals(4, input.getSize());
            assertEquals(1, input.readAt(3, new byte[1], 0, 1));
        } finally { input.close(); }
    }
}
