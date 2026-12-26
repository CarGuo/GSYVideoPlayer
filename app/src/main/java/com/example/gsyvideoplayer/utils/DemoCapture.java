package com.example.gsyvideoplayer.utils;

import android.Manifest;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.os.Build;
import android.view.View;
import android.widget.Toast;

import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.ContextCompat;

import com.example.gsyvideoplayer.R;
import com.shuyu.gsyvideoplayer.listener.GSYVideoGifSaveListener;
import com.shuyu.gsyvideoplayer.utils.GifCreateHelper;
import com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/** 16.0.0：三种渲染示例共用保存流程。Android 10 起相册写入无须外部存储权限。 */
public final class DemoCapture implements GSYVideoGifSaveListener {
    private static final Executor IO = Executors.newSingleThreadExecutor();
    private final ComponentActivity activity;
    private final StandardGSYVideoPlayer player;
    private final View loading;
    private final GifCreateHelper recorder;
    private final ActivityResultLauncher<String> permission;
    private Runnable pendingAction;
    private boolean saving;
    private boolean recording;

    public DemoCapture(ComponentActivity activity, StandardGSYVideoPlayer player, View loading) {
        this.activity = activity;
        this.player = player;
        this.loading = loading;
        recorder = new GifCreateHelper(player, this);
        permission = activity.registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
            Runnable action = pendingAction;
            pendingAction = null;
            if (action == null) return;
            if (granted) action.run();
            else Toast.makeText(activity, R.string.demo_capture_permission, Toast.LENGTH_SHORT).show();
        });
    }

    private void withAlbumAccess(Runnable action) {
        if (saving || pendingAction != null || recording) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                || ContextCompat.checkSelfPermission(activity, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                == PackageManager.PERMISSION_GRANTED) {
            action.run();
        } else {
            pendingAction = action;
            permission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE);
        }
    }

    public void shotImage() {
        withAlbumAccess(() -> {
            saving = true;
            player.taskShotPic(bitmap -> {
                if (bitmap == null) {
                    complete(false);
                    return;
                }
                IO.execute(() -> {
                    boolean saved;
                    try {
                        saved = CommonUtil.saveImage(activity.getContentResolver(),
                                "GSY-" + UUID.randomUUID() + ".jpg", "image/jpeg",
                                out -> bitmap.compress(Bitmap.CompressFormat.JPEG, 100, out));
                    } finally {
                        bitmap.recycle();
                    }
                    complete(saved);
                });
            });
        });
    }

    public void startGif() {
        withAlbumAccess(() -> {
            recording = true;
            recorder.startGif(activity.getCacheDir());
        });
    }

    public void stopGif() {
        if (!recording || saving) return;
        saving = true;
        recording = false;
        loading.setVisibility(View.VISIBLE);
        recorder.stopGif(new File(activity.getCacheDir(), "GSY-" + UUID.randomUUID() + ".gif"));
    }

    @Override public void result(boolean success, File file) {
        if (!success || file == null) {
            complete(false);
            return;
        }
        IO.execute(() -> {
            boolean saved = CommonUtil.saveImage(activity.getContentResolver(), file.getName(),
                    "image/gif", out -> Files.copy(file.toPath(), out) > 0);
            try {
                Files.deleteIfExists(file.toPath());
            } catch (IOException ignored) {
                // A private cache file can also be reclaimed by Android.
            }
            complete(saved);
        });
    }

    @Override public void process(int current, int total) {}

    private void complete(boolean success) {
        activity.runOnUiThread(() -> {
            if (activity.isDestroyed() || activity.isFinishing()) return;
            saving = false;
            loading.setVisibility(View.GONE);
            Toast.makeText(activity, success ? R.string.demo_capture_success : R.string.demo_capture_failed,
                    Toast.LENGTH_SHORT).show();
        });
    }

    public void release() {
        pendingAction = null;
        recorder.release();
    }
}
