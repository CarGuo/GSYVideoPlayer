package com.example.gsyvideoplayer.utils.floatUtil;

import android.content.Context;
import android.graphics.Point;
import android.provider.Settings;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;

/**
 * Created by yhao on 2017/12/22.
 * https://github.com/yhaolpz
 */

public class Util {


    static View inflate(Context applicationContext, int layoutId) {
        LayoutInflater inflate = (LayoutInflater) applicationContext.getSystemService(Context.LAYOUT_INFLATER_SERVICE);
        return inflate.inflate(layoutId, null);
    }

    public static boolean hasPermission(Context context) {
        return Settings.canDrawOverlays(context);
    }


    private static Point screenSize(Context context) {
        // 16.0.0：折叠姿态和显示区域会变化，不能永久缓存首次测量结果。
        Point size = new Point();
        WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        wm.getDefaultDisplay().getSize(size);
        return size;
    }

    static int getScreenWidth(Context context) {
        return screenSize(context).x;
    }

    static int getScreenHeight(Context context) {
        return screenSize(context).y;
    }
}
