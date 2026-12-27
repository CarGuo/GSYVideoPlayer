package com.danikula.videocache.file;

import com.danikula.videocache.Cache;
import com.danikula.videocache.ProxyCacheException;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.Collections;
import java.util.HashMap;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;

/**
 * {@link Cache} that uses file for storing data.
 *
 * @author Alexey Danilov (danikula@gmail.com).
 */
public class FileCache implements Cache {

    private static final String TEMP_POSTFIX = ".download";

    // A directory may be shared by several player sessions. Never unlink an active
    // writer, its validator, or a file handed to a player for direct reads.
    private static final Map<File, Integer> ACTIVE = new HashMap<>();
    // 16.0.0: publish from the writer/lease, never from delayed UI callbacks.
    // All disk observations, deletion and publication are serialized by ACTIVE.
    // UI queries read the bounded set without waiting for the disk lock.
    private static final Set<File> KNOWN_COMPLETE = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private static final int MAX_KNOWN_COMPLETE = 4096;
    private final DiskUsage diskUsage;
    private final Lease lease;
    private boolean closed;
    public File file;
    private RandomAccessFile dataFile;

    public FileCache(File file) throws ProxyCacheException {
        this(file, new UnlimitedDiskUsage());
    }

    public FileCache(File file, DiskUsage diskUsage) throws ProxyCacheException {
        try {
            if (diskUsage == null) {
                throw new NullPointerException();
            }
            this.diskUsage = diskUsage;
            File directory = file.getParentFile();
            Files.makeDir(directory);
            synchronized (ACTIVE) {
                boolean completed = refreshCompletion(file);
                if (!completed && ACTIVE.containsKey(file.getAbsoluteFile())) {
                    throw new ProxyCacheException("Cache already has an active writer");
                }
                this.file = completed ? file : new File(directory, file.getName() + TEMP_POSTFIX);
                this.dataFile = new RandomAccessFile(this.file, completed ? "r" : "rw");
                lease = new Lease(file);
            }
        } catch (IOException e) {
            throw new ProxyCacheException("Error using file " + file + " as disc cache", e);
        }
    }

    public static final class Lease implements AutoCloseable {
        private final File target;
        private boolean released;

        private Lease(File file) {
            target = file.getAbsoluteFile();
            Integer count = ACTIVE.get(target);
            ACTIVE.put(target, count == null ? 1 : count + 1);
        }

        @Override public void close() {
            synchronized (ACTIVE) {
                if (released) return;
                released = true;
                int count = ACTIVE.get(target);
                if (count == 1) {
                    ACTIVE.remove(target);
                    ACTIVE.notifyAll();
                }
                else ACTIVE.put(target, count - 1);
            }
        }
    }

    public static boolean isKnownComplete(File file) {
        return KNOWN_COMPLETE.contains(file.getAbsoluteFile());
    }

    private static void markComplete(File file) {
        if (KNOWN_COMPLETE.size() >= MAX_KNOWN_COMPLETE) KNOWN_COMPLETE.clear();
        KNOWN_COMPLETE.add(file.getAbsoluteFile());
    }

    public static boolean refreshCompletion(File file) {
        synchronized (ACTIVE) {
            boolean complete = file.isFile() && file.length() > 0;
            if (complete) markComplete(file);
            else KNOWN_COMPLETE.remove(file.getAbsoluteFile());
            return complete;
        }
    }

    public static Lease retainIfComplete(File file) {
        synchronized (ACTIVE) {
            return refreshCompletion(file) ? new Lease(file) : null;
        }
    }

    /** 17.0.0. Remove one complete or partial request under the same lock that grants new leases. */
    public static boolean removeRequestIfIdle(File file, long timeoutMs) throws InterruptedException {
        synchronized (ACTIVE) {
            // A controller stop returns before its decoder worker releases the source.
            // Wait only for this request, bounded by the caller's deadline.
            final long until = System.nanoTime() + java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(timeoutMs);
            while (ACTIVE.containsKey(file.getAbsoluteFile())) {
                long left = until - System.nanoTime();
                if (left <= 0) return false;
                java.util.concurrent.TimeUnit.NANOSECONDS.timedWait(ACTIVE, left);
            }
            File partial = new File(file.getAbsolutePath() + TEMP_POSTFIX);
            File validator = new File(partial.getAbsolutePath() + ".etag");
            for (File target : new File[]{file, partial, validator}) {
                if (!deleteIfIdle(target) && target.exists()) return false;
            }
            return true;
        }
    }

    static boolean isValidator(File file) { return file.getName().endsWith(TEMP_POSTFIX + ".etag"); }

    public static boolean deleteIfIdle(File file) {
        synchronized (ACTIVE) {
            String name = file.getName();
            if (isValidator(file)) name = name.substring(0, name.length() - 5);
            if (name.endsWith(TEMP_POSTFIX)) name = name.substring(0, name.length() - TEMP_POSTFIX.length());
            File target = new File(file.getParentFile(), name).getAbsoluteFile();
            if (ACTIVE.containsKey(target)) return false;
            boolean deleted = file.isFile() && file.delete();
            // Delete both under the lease lock so a new writer cannot lose its validator.
            if (deleted && file.getName().endsWith(TEMP_POSTFIX)) {
                File validator = new File(file.getPath() + ".etag");
                if (validator.isFile()) validator.delete();
            }
            if (deleted || !file.exists()) KNOWN_COMPLETE.remove(file.getAbsoluteFile());
            return deleted;
        }
    }

    @Override
    public synchronized long available() throws ProxyCacheException {
        try {
            // Post-15.0.0 #3568: preserve offsets across the 2 GiB boundary.
            return dataFile.length();
        } catch (IOException e) {
            throw new ProxyCacheException("Error reading length of file " + file, e);
        }
    }

    @Override
    public synchronized int read(byte[] buffer, long offset, int length) throws ProxyCacheException {
        try {
            dataFile.seek(offset);
            return dataFile.read(buffer, 0, length);
        } catch (IOException e) {
            String format = "Error reading %d bytes with offset %d from file[%d bytes] to buffer[%d bytes]";
            throw new ProxyCacheException(String.format(format, length, offset, available(), buffer.length), e);
        }
    }

    /** Only the proxy writer may reset an unverified partial response. */
    public synchronized void resetPartial() throws ProxyCacheException {
        if (isCompleted()) throw new ProxyCacheException("Cannot reset a complete file");
        try {
            dataFile.setLength(0L);
        } catch (IOException e) {
            throw new ProxyCacheException("Cannot restart partial cache", e);
        }
    }

    @Override
    public synchronized void append(byte[] data, int length) throws ProxyCacheException {
        try {
            if (isCompleted()) {
                throw new ProxyCacheException("Error append cache: cache file " + file + " is completed!");
            }
            dataFile.seek(available());
            dataFile.write(data, 0, length);
        } catch (IOException e) {
            String format = "Error writing %d bytes to %s from buffer with size %d";
            throw new ProxyCacheException(String.format(format, length, dataFile, data.length), e);
        }
    }

    @Override
    public synchronized void close() throws ProxyCacheException {
        if (closed) return;
        closed = true;
        try {
            try {
                dataFile.close();
            } finally {
                lease.close();
            }
            diskUsage.touch(file);
        } catch (IOException e) {
            throw new ProxyCacheException("Error closing cache file", e);
        }
    }

    @Override
    public synchronized void complete() throws ProxyCacheException {
        if (isCompleted()) {
            return;
        }

        // Do not queue eviction of the temporary file while renaming it.
        try {
            dataFile.close();
        } catch (IOException e) {
            throw new ProxyCacheException("Cannot close partial cache", e);
        }
        String fileName = file.getName().substring(0, file.getName().length() - TEMP_POSTFIX.length());
        File completedFile = new File(file.getParentFile(), fileName);
        synchronized (ACTIVE) {
            if (!file.renameTo(completedFile)) {
                throw new ProxyCacheException("Error renaming file " + file + " to " + completedFile + " for completion!");
            }
            markComplete(completedFile);
        }
        File validator = new File(file.getPath() + ".etag");
        if (validator.exists()) validator.delete();
        file = completedFile;
        try {
            dataFile = new RandomAccessFile(file, "r");
        } catch (IOException e) {
            throw new ProxyCacheException("Cannot reopen cache", e);
        }
    }

    @Override
    public synchronized boolean isCompleted() {
        return !isTempFile(file);
    }

    /**
     * Returns file to be used fo caching. It may as original file passed in constructor as some temp file for not completed cache.
     *
     * @return file for caching.
     */
    public File getFile() {
        return file;
    }

    private boolean isTempFile(File file) {
        return file.getName().endsWith(TEMP_POSTFIX);
    }

}
