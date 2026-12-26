package com.shuyu.gsyvideoplayer.view;

import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;

import com.shuyu.gsyvideoplayer.video.base.GSYBaseVideoPlayer;

/**
 * 小窗口触摸移动
 */
public class SmallVideoTouch implements View.OnTouchListener {

    private final GSYBaseVideoPlayer player;
    private final int maxLeft, maxTop, touchSlop;
    private int downX, downY, initialLeft, initialTop;
    private boolean tracking, dragging;

    public SmallVideoTouch(GSYBaseVideoPlayer gsyBaseVideoPlayer, int marginLeft, int marginTop) {
        player = gsyBaseVideoPlayer;
        maxLeft = Math.max(0, marginLeft);
        maxTop = Math.max(0, marginTop);
        touchSlop = ViewConfiguration.get(player.getContext()).getScaledTouchSlop();
    }

    @Override
    public boolean onTouch(View view, MotionEvent event) {
        if (!(player.getLayoutParams() instanceof FrameLayout.LayoutParams)) {
            tracking = false;
            return false;
        }
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) player.getLayoutParams();
        int x = (int) event.getRawX();
        int y = (int) event.getRawY();
        // 16.0.0: own the full gesture. A drag ending near its origin is still a drag.
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                tracking = true;
                dragging = false;
                downX = x;
                downY = y;
                initialLeft = params.leftMargin;
                initialTop = params.topMargin;
                break;
            case MotionEvent.ACTION_MOVE:
                if (!tracking) break;
                dragging |= moved(x, y);
                if (dragging) {
                    params.leftMargin = Math.max(0, Math.min(maxLeft, initialLeft + x - downX));
                    params.topMargin = Math.max(0, Math.min(maxTop, initialTop + y - downY));
                    player.setLayoutParams(params);
                }
                break;
            case MotionEvent.ACTION_UP:
                if (tracking && !dragging && !moved(x, y) && view.hasOnClickListeners()) {
                    view.performClick();
                }
                tracking = false;
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_CANCEL:
                tracking = false;
                break;
        }
        return true;
    }

    private boolean moved(int x, int y) {
        return Math.abs(x - downX) > touchSlop || Math.abs(y - downY) > touchSlop;
    }
}
