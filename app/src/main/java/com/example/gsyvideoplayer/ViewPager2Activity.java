package com.example.gsyvideoplayer;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

import android.os.Bundle;
import android.view.View;

import com.example.gsyvideoplayer.adapter.ViewPagerAdapter;
import com.example.gsyvideoplayer.databinding.ActivityViewPager2Binding;
import com.example.gsyvideoplayer.holder.RecyclerItemNormalHolder;
import com.example.gsyvideoplayer.model.VideoModel;
import com.example.gsyvideoplayer.video.SampleCoverVideo;
import com.shuyu.gsyvideoplayer.GSYVideoManager;
import com.shuyu.gsyvideoplayer.listener.GSYMediaPlayerListener;
import com.shuyu.gsyvideoplayer.utils.CommonUtil;

import java.util.ArrayList;
import java.util.List;

public class ViewPager2Activity extends AppCompatActivity {
    ActivityViewPager2Binding binding;

    List<VideoModel> dataList = new ArrayList<>();

    ViewPagerAdapter viewPagerAdapter;

    private RecyclerView pages;
    private boolean resumed;
    private final Runnable playCurrent = this::playSettledPage;
    private final ViewPager2.OnPageChangeCallback pageChanges = new ViewPager2.OnPageChangeCallback() {
        @Override public void onPageSelected(int position) {
            schedulePlayback();
        }

        @Override public void onPageScrollStateChanged(int state) {
            if (state == ViewPager2.SCROLL_STATE_IDLE) schedulePlayback();
        }
    };
    private final RecyclerView.OnChildAttachStateChangeListener pageViews =
        new RecyclerView.OnChildAttachStateChangeListener() {
            @Override public void onChildViewAttachedToWindow(View view) {
                if (pages.getChildAdapterPosition(view) == binding.viewPager2.getCurrentItem()) {
                    schedulePlayback();
                }
            }

            @Override public void onChildViewDetachedFromWindow(View view) {
                SampleCoverVideo player = ownedPlayer();
                if (player != null && view.findViewById(R.id.video_item_player) == player) {
                    GSYVideoManager.releaseAllVideos();
                }
            }
        };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);


        binding = ActivityViewPager2Binding.inflate(getLayoutInflater());

        View rootView = binding.getRoot();
        setContentView(rootView);


        resolveData();
        viewPagerAdapter = new ViewPagerAdapter(this, dataList);
        binding.viewPager2.setOrientation(ViewPager2.ORIENTATION_VERTICAL);
        binding.viewPager2.setAdapter(viewPagerAdapter);
        pages = (RecyclerView) binding.viewPager2.getChildAt(0);
        pages.addOnChildAttachStateChangeListener(pageViews);
        binding.viewPager2.registerOnPageChangeCallback(pageChanges);

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (ownedPlayer() != null && GSYVideoManager.backFromWindowFull(ViewPager2Activity.this)) {
                    return;
                }
                finish();
            }
        });
    }

    @Override
    protected void onPause() {
        resumed = false;
        pages.removeCallbacks(playCurrent);
        SampleCoverVideo player = ownedPlayer();
        if (player != null) player.onHostPause();
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        schedulePlayback();
    }

    @Override
    protected void onDestroy() {
        pages.removeCallbacks(playCurrent);
        pages.removeOnChildAttachStateChangeListener(pageViews);
        binding.viewPager2.unregisterOnPageChangeCallback(pageChanges);
        if (ownedPlayer() != null) GSYVideoManager.releaseAllVideos();
        super.onDestroy();
    }

    private void resolveData() {
        for (int i = 0; i < 19; i++) {
            VideoModel videoModel = new VideoModel();
            dataList.add(videoModel);
        }
    }


    private SampleCoverVideo ownedPlayer() {
        GSYMediaPlayerListener listener = GSYVideoManager.instance().listener();
        if (!(listener instanceof SampleCoverVideo)) return null;
        SampleCoverVideo player = (SampleCoverVideo) listener;
        return CommonUtil.scanForActivity(player.getContext()) == this ? player : null;
    }

    // 16.0.0 之后，选页、绑定和停止滚动的顺序不固定。合并本轮事件，释放旧页后仍能启动最终页。
    private void schedulePlayback() {
        if (!resumed) return;
        pages.removeCallbacks(playCurrent);
        pages.post(playCurrent);
    }

    private void playSettledPage() {
        ViewPager2 pager = binding.viewPager2;
        if (!resumed || isFinishing() || isDestroyed()
            || pager.getScrollState() != ViewPager2.SCROLL_STATE_IDLE) return;
        int position = pager.getCurrentItem();
        RecyclerView.ViewHolder holder = pages.findViewHolderForAdapterPosition(position);
        if (!(holder instanceof RecyclerItemNormalHolder) || !holder.itemView.isAttachedToWindow()
            || holder.getBindingAdapterPosition() != position) return;
        SampleCoverVideo player = ((RecyclerItemNormalHolder) holder).getPlayer();
        if (player.getPlayPosition() != position) return;
        SampleCoverVideo current = ownedPlayer();
        if (current != null && player.getCurrentPlayer() == current) {
            current.onHostResume();
            return;
        }
        player.onHostResume();
        player.startPlayLogic();
    }
}
