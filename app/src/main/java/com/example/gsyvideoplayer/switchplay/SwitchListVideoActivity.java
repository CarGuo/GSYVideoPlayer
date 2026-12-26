package com.example.gsyvideoplayer.switchplay;

import android.os.Bundle;
import androidx.appcompat.app.AppCompatActivity;
import android.widget.AbsListView;
import android.widget.ListView;
import androidx.activity.OnBackPressedCallback;

import com.example.gsyvideoplayer.R;
import com.shuyu.gsyvideoplayer.GSYVideoManager;
import com.shuyu.gsyvideoplayer.listener.GSYMediaPlayerListener;
import com.shuyu.gsyvideoplayer.utils.CommonUtil;

/**
 * 可切换列表
 */
public class SwitchListVideoActivity extends AppCompatActivity {

    ListView videoList;

    SwitchListVideoAdapter listNormalAdapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_list_video);

        videoList = (ListView)findViewById(R.id.video_list);

        listNormalAdapter = new SwitchListVideoAdapter(this);
        videoList.setAdapter(listNormalAdapter);

        videoList.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(AbsListView view, int scrollState) {
            }

            @Override
            public void onScroll(AbsListView view, int firstVisibleItem, int visibleItemCount, int totalItemCount) {
                int lastVisibleItem = firstVisibleItem + visibleItemCount - 1;
                //大于0说明有播放
                if (ownsPlayback() && GSYVideoManager.instance().getPlayPosition() >= 0) {
                    //当前播放的位置
                    int position = GSYVideoManager.instance().getPlayPosition();
                    //对应的播放列表TAG
                    if (GSYVideoManager.instance().getPlayTag().equals(SwitchListVideoAdapter.TAG)
                            && (position < firstVisibleItem || position > lastVisibleItem)) {
                        if(GSYVideoManager.isFullState(SwitchListVideoActivity.this)) {
                            return;
                        }
                        //如果滑出去了上面和下面就是否，和今日头条一样
                        GSYVideoManager.releaseAllVideos();
                        listNormalAdapter.notifyDataSetChanged();
                    }
                }
            }
        });

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (GSYVideoManager.backFromWindowFull(SwitchListVideoActivity.this)) {
                    return;
                }
                finish();
            }
        });
    }

    private boolean ownsPlayback() {
        GSYMediaPlayerListener current = GSYVideoManager.instance().listener();
        return current instanceof SwitchVideo
                && CommonUtil.scanForActivity(((SwitchVideo) current).getContext()) == this;
    }

    @Override
    protected void onDestroy() {
        if (ownsPlayback()) GSYVideoManager.releaseAllVideos();
        super.onDestroy();
    }
}
