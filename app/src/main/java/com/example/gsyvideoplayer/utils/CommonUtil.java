package com.example.gsyvideoplayer.utils;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.view.View;
import android.view.ViewGroup;

import java.io.IOException;
import java.io.OutputStream;

/**
 * Created by shuyu on 2016/11/11.
 */

public class CommonUtil {

    public static void setViewHeight(View view, int width, int height) {
        ViewGroup.LayoutParams layoutParams = view.getLayoutParams();
        if (null == layoutParams)
            return;
        layoutParams.width = width;
        layoutParams.height = height;
        view.setLayoutParams(layoutParams);
    }

    @FunctionalInterface
    interface ImageWriter {
        boolean write(OutputStream stream) throws IOException;
    }

    // 16.0.0：关闭输出流后再公开相册记录。insert、编码、close 或发布失败都不能报告保存成功。
    static boolean saveImage(ContentResolver resolver, String name, String mimeType, ImageWriter writer) {
        ContentValues values = new ContentValues();
        values.put(MediaStore.Images.Media.DISPLAY_NAME, name);
        values.put(MediaStore.Images.Media.MIME_TYPE, mimeType);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.put(MediaStore.Images.Media.IS_PENDING, 1);
        }
        Uri item = null;
        boolean saved = false;
        try {
            item = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
            if (item == null) return false;
            try (OutputStream out = resolver.openOutputStream(item)) {
                if (out == null || !writer.write(out)) return false;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentValues publish = new ContentValues();
                publish.put(MediaStore.Images.Media.IS_PENDING, 0);
                if (resolver.update(item, publish, null, null) != 1) return false;
            }
            saved = true;
            return true;
        } catch (IOException | RuntimeException failure) {
            return false;
        } finally {
            if (item != null && !saved) {
                try {
                    resolver.delete(item, null, null);
                } catch (RuntimeException ignored) {
                    // Provider unavailable. A pending row will expire without being published.
                }
            }
        }
    }
}
