package com.shuyu.gsyvideoplayer;

import android.content.Context;
import android.content.res.Configuration;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import com.shuyu.gsyvideoplayer.listener.GSYSampleCallBack;
import com.shuyu.gsyvideoplayer.utils.CommonUtil;
import com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer;
import com.shuyu.gsyvideoplayer.video.base.GSYVideoPlayer;
import com.shuyu.gsyvideoplayer.video.base.GSYVideoView;
import com.shuyu.gsyvideoplayer.video.base.GSYVideoViewBridge;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import static com.shuyu.gsyvideoplayer.video.base.GSYVideoView.*;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** 17.0.0. Custom layouts and window transfers must retain state without leaking old callbacks. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
@LooperMode(LooperMode.Mode.PAUSED)
public class LegacyWindowHandoffTest extends LegacyUiFixture {
    /** A typical application extending the styled constructor and rendering its own controls. */
    private static final class Styled extends GSYVideoPlayer {
        Styled(Context c) { super(c,null,0); }
        @Override public int getLayoutId() { return R.layout.video_layout_normal; }
        @Override public void startPlayLogic() { prepareVideo(); }
        @Override protected void showWifiDialog() { fail("Unexpected network consent request"); }
        @Override protected void showProgressDialog(float delta, String seek, long ms, String length, long duration) {
            mCurrentTimeTextView.setText(seek);
        }
        @Override protected void dismissProgressDialog() { mCurrentTimeTextView.setText(""); }
        @Override protected void showVolumeDialog(float dy, int percent) { mStartButton.setTag(percent); }
        @Override protected void dismissVolumeDialog() { mStartButton.setTag(null); }
        @Override protected void showBrightnessDialog(float value) { mStartButton.setAlpha(value); }
        @Override protected void dismissBrightnessDialog() { mStartButton.setAlpha(1); }
        @Override protected void onClickUiToggle(MotionEvent e) {
            mStartButton.setVisibility(mStartButton.isShown() ? INVISIBLE : VISIBLE);
        }
        @Override protected void hideAllWidget() { mStartButton.setVisibility(INVISIBLE); }
        @Override protected void changeUiToNormal() { mStartButton.setVisibility(VISIBLE); }
        @Override protected void changeUiToPreparingShow() { mStartButton.setEnabled(false); }
        @Override protected void changeUiToPlayingShow() {
            mStartButton.setEnabled(true);
            mStartButton.setSelected(true);
        }
        @Override protected void changeUiToPauseShow() { mStartButton.setSelected(false); }
        @Override protected void changeUiToPlayingBufferingShow() { mStartButton.setEnabled(false); }
        @Override protected void changeUiToCompleteShow() { changeUiToNormal(); }
        @Override protected void changeUiToError() { changeUiToNormal(); }
        void swap(Styled next) {
            moveInlinePlaybackTo(next);
            getGSYVideoManager().setListener(next);
        }
        void adapt() { autoAdaptation(); }
    }

    private static final class NetworkPlayer extends StandardGSYVideoPlayer {
        NetworkPlayer(Context c) { super(c); }
        int buffered() { return mBufferPoint; }
        void networkChanged() { mNetChanged = true; }
        void suspendObserving() { unListenerNetWorkState(); }
        void dragBy(float dx) {
            touchSurfaceDown(1,5);
            touchSurfaceMoveFullLogic(Math.abs(dx),0);
            touchSurfaceMove(dx,0,5);
            touchSurfaceUp();
        }
        String currentUrl() { return mUrl; }
        boolean leave() { return backFromFull(getContext()); }
    }

    /** A controls-free app view exercises the base three-argument setup directly. */
    private static final class Embedded extends GSYVideoView {
        final List<String> clearedUrls = new ArrayList<>();
        final GSYVideoBaseManager owner = new GSYVideoBaseManager() {
            @Override public boolean isCacheFile() { return true; }
            @Override public void clearCache(Context app, java.io.File dir, String url) { clearedUrls.add(url); }
        };
        Embedded(Context context) {
            super(context);
            owner.init();
            owner.initContext(context);
        }
        @Override public int getLayoutId() { return R.layout.video_layout_normal; }
        @Override public GSYVideoViewBridge getGSYVideoManager() { return owner; }
        @Override public void startPlayLogic() { prepareVideo(); }
        @Override protected boolean backFromFull(Context context) { return false; }
        @Override protected void releaseVideos() { owner.releaseMediaPlayer(); }
        @Override protected void setStateAndUi(int state) { mCurrentState = state; }
        @Override protected void setSmallVideoTextureView() { setClickable(false); }
        @Override public void onBackFullscreen() { backFromFull(getContext()); }
        @Override public void onBufferingUpdate(int percent) { mBufferPoint = percent; }
    }

    @Test public void onlyAnExplicitCacheClearMayRemoveTheCurrentCachedSource() {
        Embedded host = new Embedded(activity);
        row.addView(host);
        assertTrue(host.setUp("file:///cache/film.mp4",true,"cached"));
        host.onError(100,403);
        assertTrue(host.clearedUrls.isEmpty());
        host.clearCurrentCache();
        assertEquals(Arrays.asList("file:///cache/film.mp4"),host.clearedUrls);
        assertTrue(host.setUp("file:///local/other.mp4",false,"not cached"));
        host.clearCurrentCache();
        assertEquals(1,host.clearedUrls.size());
        host.release();
    }

    private NetworkPlayer playing() {
        NetworkPlayer host = new NetworkPlayer(activity);
        row.addView(host);
        assertTrue(host.setUp(FIRST,false,"movie"));
        host.startPlayLogic();
        decoders.get(0).prepared();
        return host;
    }

    @Test public void styledOwnerCanHandOffAPausedSessionAndKeepTheSameTransport() {
        Styled first = new Styled(activity);
        Styled next = new Styled(activity);
        row.addView(first);
        row.addView(next);
        first.setPlayPosition(9);
        first.setPlayTag("grid");
        first.setLockLand(true);
        first.setOnlyRotateLand(true);
        first.setShowFullAnimation(false);
        first.setNeedLockFull(true);
        first.setSeekRatio(2.5f);
        assertTrue(first.setUp(FIRST,false,"feature"));
        first.startPlayLogic();
        assertFalse(first.getStartButton().isEnabled());
        ManagerSessionTest.Decoder engine = decoders.get(0);
        engine.prepared();
        assertTrue(first.getStartButton().isSelected());
        first.onVideoPause();
        assertFalse(first.getStartButton().isSelected());
        first.swap(next);
        assertSame(next,GSYVideoManager.instance().listener());
        assertEquals(9,next.getPlayPosition());
        assertEquals("grid",next.getPlayTag());
        assertTrue(next.isLockLand());
        assertTrue(next.isOnlyRotateLand());
        assertFalse(next.isShowFullAnimation());
        assertTrue(next.isNeedLockFull());
        assertEquals(2.5f,next.getSeekRatio(),0f);
        assertEquals(CURRENT_STATE_PAUSE,next.getCurrentState());
        next.onVideoResume(false);
        assertTrue(next.getStartButton().isSelected());
        assertEquals(1,decoders.size());
        assertEquals(1,engine.selections);
        next.release();
    }

    @Test public void turningOffEdgeToEdgeSurvivesTheNextInsetsDispatch() {
        Styled host = new Styled(activity);
        row.addView(host);
        host.setSaveBeforeFullSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN);
        assertEquals(View.SYSTEM_UI_FLAG_FULLSCREEN,host.getSaveBeforeFullSystemUiVisibility());
        assertNull(host.getOrientationOption());
        host.setNeedAutoAdaptation(true);
        assertTrue(host.isNeedAutoAdaptation());
        GSYVideoManager.instance().setCurrentVideoWidth(540);
        GSYVideoManager.instance().setCurrentVideoHeight(960);
        host.adapt();
        assertEquals(CommonUtil.getStatusBarHeight(activity),host.getPaddingTop());
        WindowInsetsCompat bars = new WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.systemBars(),Insets.of(1,34,3,19)).build();
        host.setAdaptToEdgeToEdge(true);
        ViewCompat.dispatchApplyWindowInsets(host,bars);
        assertEquals(34,host.getPaddingTop());
        assertEquals(19,host.getPaddingBottom());
        host.setAdaptToEdgeToEdge(false);
        ViewCompat.dispatchApplyWindowInsets(host,bars);
        assertEquals(0,host.getPaddingTop());
        assertEquals(0,host.getPaddingBottom());
        host.release();
    }

    @Test public void compactConfigurationOverloadMovesAndRestoresTheController() {
        StandardGSYVideoPlayer host = new StandardGSYVideoPlayer(activity);
        row.addView(host);
        host.setShowFullAnimation(false);
        host.setNeedOrientationUtils(false);
        assertTrue(host.setUp(FIRST,false,"clip"));
        host.startPlayLogic();
        decoders.get(0).prepared();
        Configuration config = new Configuration(activity.getResources().getConfiguration());
        config.orientation = Configuration.ORIENTATION_LANDSCAPE;
        host.onConfigurationChanged(activity,config,null);
        StandardGSYVideoPlayer full = (StandardGSYVideoPlayer)host.getFullWindowPlayer();
        assertNotNull(full);
        assertSame(full,GSYVideoManager.instance().listener());
        config.orientation = Configuration.ORIENTATION_PORTRAIT;
        full.onConfigurationChanged(activity,config,null);
        idle();
        assertSame(host,GSYVideoManager.instance().listener());
        assertNull(host.getFullWindowPlayer());
        assertEquals(1,decoders.size());
        host.release();
    }

    @Test public void dragSeekClampsToDurationAndRoutesOnlyOnePositionNoticePerGesture() {
        NetworkPlayer host = playing();
        ManagerSessionTest.Decoder engine = decoders.get(0);
        List<String> notices = new ArrayList<>();
        host.setVideoAllCallBack(new GSYSampleCallBack() {
            @Override public void onTouchScreenSeekPosition(String url,Object... args) { notices.add(url); }
        });
        host.dragBy(100000);
        assertEquals(30000,engine.position);
        engine.callback.onSeekComplete(engine.item);
        host.dragBy(-100000);
        assertEquals(0,engine.position);
        assertEquals(Arrays.asList(FIRST,FIRST),notices);
        host.setSpeed(1.25f,true);
        assertEquals(1.25f,engine.rate,0f);
        host.release();
    }

    @Test public void lateBufferUpdateAndPendingNetworkRetryCannotOverwriteANewRow() {
        NetworkPlayer host = playing();
        ManagerSessionTest.Decoder engine = decoders.get(0);
        engine.callback.onVideoSizeChanged(engine.item,1280,720);
        assertEquals(1280,host.getCurrentVideoWidth());
        assertEquals(720,host.getCurrentVideoHeight());
        host.onBufferingUpdate(52);
        idle();
        assertEquals(52,host.buffered());
        assertEquals("0 B/s",host.getNetSpeedText());
        host.suspendObserving();
        host.networkChanged();
        host.onError(100,-1);
        assertEquals(1,engine.releases);
        host.onBufferingUpdate(90);
        assertTrue(host.setUp(NEXT,false,"next"));
        host.startPlayLogic();
        decoders.get(1).prepared();
        shadowOf(Looper.getMainLooper()).idleFor(600,TimeUnit.MILLISECONDS);
        assertEquals(2,decoders.size());
        assertEquals(NEXT,decoders.get(1).item.url);
        assertNotEquals(90,host.buffered());
        assertEquals(CURRENT_STATE_PLAYING,host.getCurrentState());
        host.release();
    }

    @Test public void terminalErrorNotifiesTheCallerAndDoesNotDropTheOriginalSource() {
        NetworkPlayer host = playing();
        List<String> errors = new ArrayList<>();
        host.setVideoAllCallBack(new GSYSampleCallBack() {
            @Override public void onPlayError(String url,Object... args) {
                assertSame(host,args[1]);
                errors.add(url + "/" + args[2] + "/" + args[3]);
            }
        });
        host.onError(38,0);
        assertEquals(CURRENT_STATE_PLAYING,host.getCurrentState());
        host.onError(100,403);
        assertEquals(CURRENT_STATE_ERROR,host.getCurrentState());
        assertEquals(FIRST,host.currentUrl());
        assertEquals(Arrays.asList(FIRST+"/100/403"),errors);
        assertFalse(host.leave());
        host.release();
    }
}
