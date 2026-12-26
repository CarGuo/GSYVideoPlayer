package com.example.gsyvideoplayer;

import android.content.Intent;
import android.os.Bundle;
import androidx.appcompat.app.AppCompatActivity;
import android.view.View;
import android.view.animation.BounceInterpolator;
import com.example.gsyvideoplayer.databinding.ActivityWindowBinding;
import com.example.gsyvideoplayer.utils.floatUtil.FloatWindow;
import com.example.gsyvideoplayer.utils.floatUtil.MoveType;
import com.example.gsyvideoplayer.utils.floatUtil.Screen;
import com.example.gsyvideoplayer.view.FloatPlayerView;
import com.shuyu.gsyvideoplayer.GSYVideoManager;

/**
 * 多窗体下的悬浮窗页面
 */
public class WindowActivity extends AppCompatActivity implements  View.OnClickListener {

    ActivityWindowBinding binding;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        binding = ActivityWindowBinding.inflate(getLayoutInflater());

        View rootView = binding.getRoot();
        setContentView(rootView);


        binding.jumpOther.setOnClickListener(this);
        binding.startWindow.setOnClickListener(this);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        GSYVideoManager.instance().releaseMediaPlayer();
        /**
         * 这里在返回主页的时候销毁了，因为不想和DEMO中其他页面冲突
         */
        FloatWindow.destroy();
    }

    @Override
    public void onClick(View view) {
        // Post-15.0.0: AGP optimized resource shrinking uses non-final resource IDs.
        final int clickedId = view.getId();
        if (clickedId == R.id.start_window) {
            if (FloatWindow.get() != null) {
                FloatWindow.get().show();
                return;
            }
            FloatPlayerView floatPlayerView = new FloatPlayerView(getApplicationContext());
            FloatWindow
                    .with(getApplicationContext())
                    .setView(floatPlayerView)
                    .setWidth(Screen.width, 0.4f)
                    .setHeight(Screen.width, 0.4f)
                    .setX(Screen.width, 0.8f)
                    .setY(Screen.height, 0.3f)
                    .setMoveType(MoveType.slide)
                    .setFilter(false)
                    .setMoveStyle(500, new BounceInterpolator())
                    .build();
            FloatWindow.get().show();
        } else if (clickedId == R.id.jump_other) {
            startActivity(new Intent(this, EmptyActivity.class));
        }
    }
}
