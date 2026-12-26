package com.shuyu.gsyvideoplayer.utils;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

import static org.junit.Assert.*;

public class AtomicFrameWriterTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @Test public void partialWriteAndEmptyFrameLeaveCallerFileIntact() throws IOException {
        File target = folder.newFile("existing.jpeg");
        byte[] sentinel = { 5, 7, 1 };
        Files.write(target.toPath(), sentinel);
        assertFalse(FileUtils.writeAtomically(target, stream -> {
            stream.write(42);
            throw new IOException("simulated full disk");
        }));
        assertArrayEquals(sentinel, Files.readAllBytes(target.toPath()));
        assertFalse(FileUtils.writeAtomically(target, stream -> {
            stream.write(42);
            return false;
        }));
        assertFalse(FileUtils.writeAtomically(target, stream -> true));
        assertArrayEquals(sentinel, Files.readAllBytes(target.toPath()));
        assertArrayEquals(new String[] { target.getName() }, folder.getRoot().list());
    }

    @Test public void commitsOnlyAfterSuccessfulWriteAndClose() throws IOException {
        File target = folder.newFile("existing.gif");
        Files.write(target.toPath(), new byte[] { 7 });
        assertTrue(FileUtils.writeAtomically(target, stream -> {
            stream.write(42);
            assertArrayEquals(new byte[] { 7 }, Files.readAllBytes(target.toPath()));
            return true;
        }));
        assertArrayEquals(new byte[] { 42 }, Files.readAllBytes(target.toPath()));
        assertArrayEquals(new String[] { target.getName() }, folder.getRoot().list());
    }
}
