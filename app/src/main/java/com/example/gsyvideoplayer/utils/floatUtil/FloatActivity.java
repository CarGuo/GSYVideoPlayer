package com.example.gsyvideoplayer.utils.floatUtil;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.content.ActivityNotFoundException;
import android.provider.Settings;
import android.os.Bundle;

import java.util.ArrayList;
import java.util.List;

/**
 * 用于在内部自动申请权限
 * https://github.com/yhaolpz
 */

public class FloatActivity extends Activity {

    // 16.0.0：一次申请只持有未销毁的窗口。结果返回或无法打开系统设置时均清理。
    private static final List<PermissionListener> listeners = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (listeners.isEmpty()) {
            finish();
        } else if (savedInstanceState == null) {
            Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
            try {
                startActivityForResult(intent, 1);
            } catch (ActivityNotFoundException | SecurityException unavailable) {
                deliver(false);
                finish();
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == 1) {
            deliver(Util.hasPermission(this));
            finish();
        }
    }

    static void request(Context context, PermissionListener listener) {
        if (listeners.contains(listener)) return;
        listeners.add(listener);
        if (listeners.size() == 1) {
            Intent intent = new Intent(context, FloatActivity.class);
            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                context.startActivity(intent);
            } catch (ActivityNotFoundException | SecurityException unavailable) {
                deliver(false);
            }
        }
    }

    static void cancel(PermissionListener listener) {
        listeners.remove(listener);
    }

    private static void deliver(boolean granted) {
        List<PermissionListener> waiting = new ArrayList<>(listeners);
        listeners.clear();
        for (PermissionListener listener : waiting) {
            if (granted) listener.onSuccess();
            else listener.onFail();
        }
    }
}
