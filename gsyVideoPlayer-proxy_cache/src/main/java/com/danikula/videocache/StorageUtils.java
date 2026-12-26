package com.danikula.videocache;

import android.content.Context;
import android.os.Build;
import android.os.Environment;

import java.io.File;

/**
 * Provides application storage paths
 * <p/>
 * See https://github.com/nostra13/Android-Universal-Image-Loader
 *
 * @author Sergey Tarasevich (nostra13[at]gmail[dot]com)
 * @since 1.0.0
 */
public class StorageUtils {

    private static final String INDIVIDUAL_DIR_NAME = "video-cache";

    /**
     * 16.0.0: let Android resolve the package, user, and storage volume. Preserve the
     * legacy external directory on API 23–28 when available. Never guess /data paths.
     */
    public static File getIndividualCacheDirectory(Context context) {
        File parent = null;
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
            try {
                if (Environment.MEDIA_MOUNTED.equals(Environment.getExternalStorageState())) {
                    parent = context.getExternalCacheDir();
                }
            } catch (SecurityException | IllegalArgumentException unavailable) {
                // External storage can be unavailable for the current profile.
            }
        }
        if (parent == null) parent = context.getCacheDir();
        if (parent == null) {
            // Never let File(null, child) silently choose the process working directory.
            String path = context.getApplicationInfo().dataDir;
            File data = Build.VERSION.SDK_INT >= 24
                    ? context.getDataDir() : (path == null ? null : new File(path));
            if (data == null || !data.isAbsolute()) throw new IllegalStateException("No app cache directory");
            parent = new File(data, "cache");
        }
        return new File(parent, INDIVIDUAL_DIR_NAME);
    }
}
