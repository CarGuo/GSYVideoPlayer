package com.example.gsyvideoplayer.utils.floatUtil;

import android.content.Context;
import android.graphics.PixelFormat;
import android.view.View;
import android.view.WindowManager;

/**
 * Created by yhao on 17-11-14.
 * 7.1及以上需申请权限
 */

class FloatPhone extends FloatView implements PermissionListener {

    private final Context mContext;

    private final WindowManager mWindowManager;
    private final WindowManager.LayoutParams mLayoutParams;
    private View mView;
    private boolean attached;
    private boolean dismissed;
    private int mX, mY;

    FloatPhone(Context applicationContext) {
        mContext = applicationContext;
        mWindowManager = (WindowManager) applicationContext.getSystemService(Context.WINDOW_SERVICE);
        mLayoutParams = new WindowManager.LayoutParams();
    }

    @Override
    public void setSize(int width, int height) {
        mLayoutParams.width = width;
        mLayoutParams.height = height;
    }

    @Override
    public void setView(View view) {
        mLayoutParams.flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        mLayoutParams.type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
        mLayoutParams.format = PixelFormat.RGBA_8888;
        mLayoutParams.windowAnimations = 0;
        mView = view;
    }

    @Override
    public void setGravity(int gravity, int xOffset, int yOffset) {
        mLayoutParams.gravity = gravity;
        mLayoutParams.x = mX = xOffset;
        mLayoutParams.y = mY = yOffset;
    }


    @Override
    public void init() {
        if (dismissed || attached) return;
        if (Util.hasPermission(mContext)) onSuccess();
        else FloatActivity.request(mContext, this);
    }

    @Override public void onSuccess() {
        if (dismissed || attached || !Util.hasPermission(mContext)) return;
        try {
            mWindowManager.addView(mView, mLayoutParams);
            attached = true;
        } catch (SecurityException | WindowManager.BadTokenException denied) {
            // Permission can change between the Settings check and WindowManager.addView.
            onFail();
        }
    }

    @Override public void onFail() {
        attached = false;
    }

    @Override
    public void dismiss() {
        dismissed = true;
        FloatActivity.cancel(this);
        if (!attached) return;
        attached = false;
        mWindowManager.removeView(mView);
    }

    @Override
    public void updateXY(int x, int y) {
        mLayoutParams.x = mX = x;
        mLayoutParams.y = mY = y;
        if (attached) mWindowManager.updateViewLayout(mView, mLayoutParams);
    }

    @Override
    void updateX(int x) {
        mLayoutParams.x = mX = x;
        if (attached) mWindowManager.updateViewLayout(mView, mLayoutParams);

    }

    @Override
    void updateY(int y) {
        mLayoutParams.y = mY = y;
        if (attached) mWindowManager.updateViewLayout(mView, mLayoutParams);
    }

    @Override
    int getX() {
        return mX;
    }

    @Override
    int getY() {
        return mY;
    }
}
