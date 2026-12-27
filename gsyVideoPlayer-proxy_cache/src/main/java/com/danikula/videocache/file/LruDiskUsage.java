package com.danikula.videocache.file;

import com.danikula.videocache.HttpProxyCacheDebuger;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.ArrayList;
import java.io.FileFilter;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * {@link DiskUsage} that uses LRU (Least Recently Used) strategy to trim cache.
 *
 * @author Alexey Danilov (danikula@gmail.com).
 */
public abstract class LruDiskUsage implements DiskUsage {


    private static final ExecutorService workerThread = Executors.newSingleThreadExecutor();

    private FileFilter filter = File::isFile;

    public void setFileFilter(FileFilter filter) {
        this.filter = filter;
    }

    @Override
    public void touch(File file) throws IOException {
        workerThread.submit(new TouchCallable(file));
    }

    private void touchInBackground(File file) throws IOException {
        Files.setLastModifiedNow(file);
        List<File> files = new ArrayList<>();
        for (File candidate : Files.getLruListFiles(file.getParentFile())) {
            // 17.0.0. A validator is part of the partial entry, not an independent LRU item.
            if (!FileCache.isValidator(candidate) && filter.accept(candidate)) files.add(candidate);
        }
        trim(files);
    }

    protected abstract boolean accept(File file, long totalSize, int totalCount);

    private void trim(List<File> files) {
        long totalSize = countTotalSize(files);
        int totalCount = files.size();
        for (File file : files) {
            boolean accepted = accept(file, totalSize, totalCount);
            if (!accepted) {
                long fileSize = file.length();
                boolean deleted = FileCache.deleteIfIdle(file);
                if (deleted) {
                    totalCount--;
                    totalSize -= fileSize;
                    HttpProxyCacheDebuger.printfLog("Trimmed cache entry");
                }
            }
        }
    }

    private long countTotalSize(List<File> files) {
        long totalSize = 0;
        for (File file : files) {
            totalSize += file.length();
        }
        return totalSize;
    }

    private class TouchCallable implements Callable<Void> {

        private final File file;

        public TouchCallable(File file) {
            this.file = file;
        }

        @Override
        public Void call() throws Exception {
            touchInBackground(file);
            return null;
        }
    }
}
