package com.example.gsyvideoplayer.utils.floatUtil;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.os.Bundle;

/**
 * Created by yhao on 17-12-1.
 * 16.0.0：悬浮窗允许跨应用显示，无需监听 HOME 广播。窗口销毁时对称注销宿主回调。
 */
final class FloatLifecycle implements Application.ActivityLifecycleCallbacks {
    private final Application application;
    private final Class<?>[] activities;
    private final boolean showFlag;
    private final LifecycleListener listener;

    FloatLifecycle(Context app, boolean showFlag, Class<?>[] activities, LifecycleListener listener) {
        this.application = (Application) app;
        this.showFlag = showFlag;
        this.activities = activities;
        this.listener = listener;
        application.registerActivityLifecycleCallbacks(this);
    }

    void close() {
        application.unregisterActivityLifecycleCallbacks(this);
    }

    private boolean needShow(Activity activity) {
        if (activities == null) {
            return true;
        }
        for (Class<?> a : activities) {
            if (a.isInstance(activity)) {
                return showFlag;
            }
        }
        return !showFlag;
    }


    @Override public void onActivityResumed(Activity activity) {
        if (needShow(activity) && Util.hasPermission(activity)) listener.onShow();
    }

    @Override public void onActivityPaused(Activity activity) {}
    @Override public void onActivityStarted(Activity activity) {}
    @Override public void onActivityStopped(Activity activity) {}
    @Override public void onActivityCreated(Activity activity, Bundle state) {}
    @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) {}
    @Override public void onActivityDestroyed(Activity activity) {}
}
