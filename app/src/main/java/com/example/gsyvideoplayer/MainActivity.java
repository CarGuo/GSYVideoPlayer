package com.example.gsyvideoplayer;

import android.content.Intent;
import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;

import android.util.Log;
import android.view.View;
import android.widget.Button;

import com.example.gsyvideoplayer.databinding.ActivityListVideoBinding;
import com.example.gsyvideoplayer.databinding.ActivityMainBinding;
import com.example.gsyvideoplayer.compose.ComposeDemoListActivity;
import com.example.gsyvideoplayer.compose.host.VerticalShortVideoComposeActivity;
import com.example.gsyvideoplayer.simple.SimpleActivity;
import com.example.gsyvideoplayer.utils.JumpUtils;
import com.shuyu.gsyvideoplayer.GSYVideoManager;
import com.shuyu.gsyvideoplayer.cache.CacheFactory;
import com.shuyu.gsyvideoplayer.cache.ProxyCacheManager;
import com.shuyu.gsyvideoplayer.player.IjkPlayerManager;
import com.shuyu.gsyvideoplayer.player.PlayerFactory;
import com.shuyu.gsyvideoplayer.player.SystemPlayerManager;
import com.shuyu.gsyvideoplayer.utils.Debuger;

import tv.danmaku.ijk.media.exo2.Exo2PlayerManager;
import tv.danmaku.ijk.media.exo2.ExoPlayerCacheManager;

public class MainActivity extends AppCompatActivity implements View.OnClickListener {


    ActivityMainBinding binding;


    int i = 0;
    int j = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        binding = ActivityMainBinding.inflate(getLayoutInflater());

        View rootView = binding.getRoot();
        setContentView(rootView);

        Debuger.enable();

        binding.openBtn.setOnClickListener(this);
        binding.listBtn.setOnClickListener(this);
        binding.listBtn2.setOnClickListener(this);
        binding.listDetail.setOnClickListener(this);
        binding.clearCache.setOnClickListener(this);
        binding.recycler.setOnClickListener(this);
        binding.recycler2.setOnClickListener(this);
        binding.recycler2.setOnClickListener(this);
        binding.listDetailList.setOnClickListener(this);
        binding.webDetail.setOnClickListener(this);
        binding.danmakuVideo.setOnClickListener(this);
        binding.fragmentVideo.setOnClickListener(this);
        binding.moreType.setOnClickListener(this);
        binding.inputType.setOnClickListener(this);
        binding.openBtnEmpty.setOnClickListener(this);
        binding.openControl.setOnClickListener(this);
        binding.keepLastFrameDemo.setOnClickListener(this);
        binding.openFilter.setOnClickListener(this);
        binding.openBtnPick.setOnClickListener(this);
        binding.openBtnAuto.setOnClickListener(this);
        binding.openScroll.setOnClickListener(this);
        binding.openWindow.setOnClickListener(this);
        binding.openBtnAd.setOnClickListener(this);
        binding.openBtnMulti.setOnClickListener(this);
        binding.openBtnAd2.setOnClickListener(this);
        binding.openListAd.setOnClickListener(this);
        binding.openCustomExo.setOnClickListener(this);
        binding.openExoAdaptive.setOnClickListener(this);
        binding.openSimple.setOnClickListener(this);
        binding.openSwitch.setOnClickListener(this);
        binding.mediaCodec.setOnClickListener(this);
        binding.smartMediaCodec.setOnClickListener(this);
        binding.detailNormalActivity.setOnClickListener(this);
        binding.detailDownloadActivity.setOnClickListener(this);
        binding.detailAudioActivity.setOnClickListener(this);
        binding.detailSubtitleActivity.setOnClickListener(this);
        binding.detailSubtitleCommonActivity.setOnClickListener(this);
        binding.changeCore.setOnClickListener(this);
        binding.shortFeed.setOnClickListener(v ->
            startActivity(new Intent(this, VerticalShortVideoComposeActivity.class)));
        binding.viewPager2Activity.setOnClickListener(this);
        binding.viewPagerDemoActivity.setOnClickListener(this);
        binding.changeCache.setOnClickListener(this);
        binding.detailDownloadExoActivity.setOnClickListener(this);
        binding.tvPlay.setOnClickListener(this);
        binding.transparent.setOnClickListener(this);

        binding.composeDemo.setOnClickListener(this);

        binding.castDemo.setOnClickListener(this);

        binding.foldXml.setOnClickListener(this);
        binding.foldCompose.setOnClickListener(this);
    }


    @Override
    public void onClick(View view) {

        // Post-15.0.0: AGP optimized resource shrinking uses non-final resource IDs.
        final int clickedId = view.getId();
        if (clickedId == R.id.open_simple) {
            //简单的播放
            startActivity(new Intent(this, SimpleActivity.class));
        } else if (clickedId == R.id.open_btn) {
            //直接一个页面播放的
            JumpUtils.goToVideoPlayer(this, binding.openBtn);
        } else if (clickedId == R.id.list_btn) {
            //普通列表播放，只支持全屏，但是不支持屏幕重力旋转，滑动后不持有
            JumpUtils.goToVideoPlayer(this);
        } else if (clickedId == R.id.list_btn_2) {
            //支持全屏重力旋转的列表播放，滑动后不会被销毁
            JumpUtils.goToVideoPlayer2(this);
        } else if (clickedId == R.id.transparent) {
            //支持全屏重力旋转的列表播放，滑动后不会被销毁
            JumpUtils.gotoDetailTransparentActivity(this);
        } else if (clickedId == R.id.recycler) {
            //recycler的demo
            JumpUtils.goToVideoRecyclerPlayer(this);
        } else if (clickedId == R.id.recycler_2) {
            //recycler的demo
            JumpUtils.goToVideoRecyclerPlayer2(this);
        } else if (clickedId == R.id.list_detail) {
            //支持旋转全屏的详情模式
            JumpUtils.goToDetailPlayer(this);
        } else if (clickedId == R.id.list_detail_list) {
            //播放一个连续列表
            JumpUtils.goToDetailListPlayer(this);
        } else if (clickedId == R.id.web_detail) {
            //正常播放，带preview
            JumpUtils.gotoWebDetail(this);
        } else if (clickedId == R.id.danmaku_video) {
            //播放一个弹幕视频
            JumpUtils.gotoDanmaku(this);
        } else if (clickedId == R.id.fragment_video) {
            //播放一个弹幕视频
            JumpUtils.gotoFragment(this);
        } else if (clickedId == R.id.more_type) {
            //跳到多类型详情播放器，比如切换分辨率，旋转等
            JumpUtils.gotoMoreType(this);
        } else if (clickedId == R.id.input_type) {
            JumpUtils.gotoInput(this);
        } else if (clickedId == R.id.open_btn_empty) {
            JumpUtils.goToPlayEmptyControlActivity(this, binding.openBtnEmpty);
        } else if (clickedId == R.id.open_control) {
            JumpUtils.gotoControl(this);
        } else if (clickedId == R.id.keep_last_frame_demo) {
            JumpUtils.gotoKeepLastFrameDemo(this);
        } else if (clickedId == R.id.open_filter) {
            JumpUtils.gotoFilter(this);
        } else if (clickedId == R.id.open_btn_pick) {
            //无缝切换
            JumpUtils.goToVideoPickPlayer(this, binding.openBtnPick);
        } else if (clickedId == R.id.open_btn_auto) {
            //列表自动播放
            JumpUtils.goToAutoVideoPlayer(this);
        } else if (clickedId == R.id.open_scroll) {
            //列表自动播放
            JumpUtils.goToScrollDetailPlayer(this);
        } else if (clickedId == R.id.open_window) {
            //多窗体下的悬浮窗
            JumpUtils.goToScrollWindow(this);
        } else if (clickedId == R.id.open_btn_ad) {
            //广告
            JumpUtils.goToVideoADPlayer(this);
        } else if (clickedId == R.id.open_btn_multi) {
            //多个同时播放
            JumpUtils.goToMultiVideoPlayer(this);
        } else if (clickedId == R.id.open_btn_ad2) {
            //多个同时播放
            JumpUtils.goToVideoADPlayer2(this);
        } else if (clickedId == R.id.open_list_ad) {
            //多个同时播放
            JumpUtils.goToADListVideoPlayer(this);
        } else if (clickedId == R.id.open_custom_exo) {
            //多个同时播放
            JumpUtils.goToDetailExoListPlayer(this);
        } else if (clickedId == R.id.open_exo_adaptive) {
            JumpUtils.goToExoAdaptiveTrackActivity(this);
        } else if (clickedId == R.id.open_switch) {
            JumpUtils.goToSwitch(this);
        } else if (clickedId == R.id.media_codec) {
            JumpUtils.goMediaCodec(this);
        } else if (clickedId == R.id.smart_media_codec) {
            JumpUtils.goSmartMediaCodecFallback(this);
        } else if (clickedId == R.id.detail_normal_activity) {
            JumpUtils.goToDetailNormalActivity(this);
        } else if (clickedId == R.id.detail_download_activity) {
            JumpUtils.goToDetailDownloadActivity(this);
        } else if (clickedId == R.id.detail_download_exo_activity) {
            JumpUtils.goToDetailDownloadExoActivity(this);
        } else if (clickedId == R.id.detail_subtitle_activity) {
            JumpUtils.goToGSYExoSubTitleDetailPlayer(this);
        } else if (clickedId == R.id.detail_subtitle_common_activity) {
            JumpUtils.goToSubtitleDetailPlayer(this);
        } else if (clickedId == R.id.detail_audio_activity) {
            JumpUtils.goToDetailAudioActivity(this);
        } else if (clickedId == R.id.view_pager2_activity) {
            JumpUtils.goToViewPager2Activity(this);
        } else if (clickedId == R.id.view_pager_demo_activity) {
            JumpUtils.goToViewPagerDemoActivity(this);
        } else if (clickedId == R.id.change_core) {
            i += 1;
            if (i % 3 == 0) {
                PlayerFactory.setPlayManager(IjkPlayerManager.class);
                binding.changeCore.setText(R.string.demo_engine_ijk);
            } else if (i % 3 == 1) {
                PlayerFactory.setPlayManager(Exo2PlayerManager.class);
                binding.changeCore.setText(R.string.demo_engine_exo);
            } else if (i % 3 == 2) {
                PlayerFactory.setPlayManager(SystemPlayerManager.class);
                binding.changeCore.setText(R.string.demo_engine_system);
            }
        } else if (clickedId == R.id.change_cache) {
            j += 1;
            if (j % 2 == 0) {
                CacheFactory.setCacheManager(ProxyCacheManager.class);
                binding.changeCache.setText(R.string.demo_cache_proxy);
            } else {
                CacheFactory.setCacheManager(ExoPlayerCacheManager.class);
                binding.changeCache.setText(R.string.demo_cache_exo);
            }
        } else if (clickedId == R.id.clear_cache) {
            //清理缓存
            GSYVideoManager.instance().clearAllDefaultCache(MainActivity.this);
            //String url = "https://res.exexm.com/cw_145225549855002";
            //GSYVideoManager.clearDefaultCache(MainActivity.this, url);
        } else if (clickedId == R.id.tv_play) {
            JumpUtils.goToTVVideoPlayer(this,binding.tvPlay);
        } else if (clickedId == R.id.compose_demo) {
            startActivity(new Intent(this, ComposeDemoListActivity.class));
        } else if (clickedId == R.id.cast_demo) {
            //M2c 投屏 Demo 入口（发现列表 mock + 手动输入 IP 回退）
            startActivity(new Intent(this, CastDemoActivity.class));
        } else if (clickedId == R.id.fold_xml) {
            startActivity(new Intent(this, FoldDetailActivity.class));
        } else if (clickedId == R.id.fold_compose) {
            startActivity(new Intent(this, com.example.gsyvideoplayer.compose.host.FoldComposeActivity.class));
        }
    }
}
