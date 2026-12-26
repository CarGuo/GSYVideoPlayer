package com.shuyu.gsyvideoplayer.utils;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.Random;

import static org.junit.Assert.*;

public class StreamDataSourceProviderTest {
    @Rule public TemporaryFolder directory = new TemporaryFolder();

    @Test public void randomReadsAndEofAreIndependentOfAvailable() throws IOException {
        byte[] media = new byte[196627];
        new Random(15).nextBytes(media);
        BufferedInputStream stream = new BufferedInputStream(new ByteArrayInputStream(media)) {
            @Override public int available() { return 0; }
        };
        StreamDataSourceProvider source = new StreamDataSourceProvider(stream, directory.getRoot());
        byte[] output = new byte[3];
        try {
            assertEquals(-1, source.getSize());
            assertEquals(0, source.readAt(400, output, 0, 0));
            for (int position : new int[]{65536, 1, 0, 123456, media.length - 1, 100}) {
                assertEquals(1, source.readAt(position, output, 1, 1));
                assertEquals(media[position], output[1]);
            }
            assertEquals(-1, source.readAt(media.length, output, 0, 1));
            assertEquals(media.length, source.getSize());
        } finally {
            source.close();
            source.close();
        }
        assertEquals(0, directory.getRoot().list().length);
        assertThrows(IOException.class, () -> source.readAt(0, output, 0, 1));
    }

    @Test public void boundedSpoolNeverReturnsOverwrittenBytes() throws IOException {
        byte[] media = new byte[65539];
        media[65538] = 42;
        StreamDataSourceProvider source = new StreamDataSourceProvider(
            new BufferedInputStream(new ByteArrayInputStream(media)), directory.getRoot(), 65536);
        try {
            byte[] output = new byte[1];
            assertEquals(1, source.readAt(65538, output, 0, 1));
            assertEquals(42, output[0]);
            assertThrows(IOException.class, () -> source.readAt(2, output, 0, 1));
            assertEquals(1, source.readAt(3, output, 0, 1));
            assertEquals(0, output[0]);
        } finally {
            source.close();
        }
    }

    @Test(timeout = 5000) public void closeInterruptsPendingReadAndDisposesScratchFile() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch cancelled = new CountDownLatch(1);
        InputStream blocking = new InputStream() {
            @Override public int read() throws IOException {
                started.countDown();
                try {
                    cancelled.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                throw new IOException("Cancelled");
            }
            @Override public void close() { cancelled.countDown(); }
        };
        StreamDataSourceProvider source = new StreamDataSourceProvider(
            new BufferedInputStream(blocking), directory.getRoot());
        FutureTask<Boolean> result = new FutureTask<>(() -> {
            try {
                source.readAt(0, new byte[1], 0, 1);
                return false;
            } catch (IOException cancelledRead) {
                return true;
            }
        });
        Thread reader = new Thread(result);
        reader.start();
        try {
            assertTrue(started.await(2, TimeUnit.SECONDS));
            source.close();
            assertTrue(result.get(2, TimeUnit.SECONDS));
            assertEquals(0, directory.getRoot().list().length);
        } finally {
            cancelled.countDown();
            result.cancel(true);
            source.close();
        }
    }
}
