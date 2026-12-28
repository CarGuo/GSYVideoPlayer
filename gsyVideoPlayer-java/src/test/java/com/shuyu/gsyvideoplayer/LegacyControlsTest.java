package com.shuyu.gsyvideoplayer;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.SurfaceTexture;
import android.graphics.drawable.ColorDrawable;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.TextView;

import com.shuyu.gsyvideoplayer.listener.GSYVideoShotListener;
import com.shuyu.gsyvideoplayer.listener.GSYVideoShotSaveListener;
import com.shuyu.gsyvideoplayer.subtitle.GSYSubtitleSource;
import com.shuyu.gsyvideoplayer.subtitle.GSYSubtitleStyle;
import com.shuyu.gsyvideoplayer.video.NormalGSYVideoPlayer;
import com.shuyu.gsyvideoplayer.video.base.GSYVideoView;
import com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowNetworkInfo;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import static com.shuyu.gsyvideoplayer.video.base.GSYVideoView.*;

/** 17.0.0. Exercise the legacy controls as an app subclass with Android views attached. */
@SuppressWarnings("deprecation")
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
@LooperMode(LooperMode.Mode.PAUSED)
public class LegacyControlsTest extends LegacyUiFixture {
    private static final class Controls extends StandardGSYVideoPlayer {
        Controls(Context context) { super(context,(AttributeSet)null); }
        boolean volumeShowing() { return mVolumeDialog != null && mVolumeDialog.isShowing(); }
        void publishProgress() { setProgressAndTime(25,95,7500,30000,true); }
        void verifyWindowDialogs(View root) {
            showProgressDialog(1f, "00:05", 5000, "00:20", 20000);
            showVolumeDialog(10f, 23);
            showBrightnessDialog(.4f);
            int[] location = new int[2];
            root.getLocationOnScreen(location);
            for (Dialog dialog : new Dialog[]{mProgressDialog, mVolumeDialog, mBrightnessDialog}) {
                WindowManager.LayoutParams p = dialog.getWindow().getAttributes();
                assertEquals(root.getWidth(), p.width);
                assertEquals(root.getHeight(), p.height);
                assertEquals(location[0], p.x);
                assertEquals(location[1], p.y);
            }
        }
        void hideControls() { hideAllWidget(); }
        void verifyDialogs() {
            showProgressDialog(1f,"00:05",5000,"00:20",20000);
            assertTrue(mProgressDialog.isShowing());
            assertEquals(25,mDialogProgressBar.getProgress());
            assertEquals("00:05",mDialogSeekTime.getText().toString());
            assertEquals(getContext().getString(R.string.gsy_player_total_time,"00:20"),
                mDialogTotalTime.getText().toString());
            assertEquals(getContext().getText(R.string.gsy_player_forward),mDialogIcon.getContentDescription());
            showProgressDialog(-1f,"00:03",3000,"00:20",20000);
            assertEquals(15,mDialogProgressBar.getProgress());
            assertEquals(getContext().getText(R.string.gsy_player_backward),mDialogIcon.getContentDescription());
            dismissProgressDialog();
            assertNull(mProgressDialog);
            showVolumeDialog(10f,23);
            assertTrue(mVolumeDialog.isShowing());
            assertEquals(23,mDialogVolumeProgressBar.getProgress());
            dismissVolumeDialog();
            assertNull(mVolumeDialog);
            onBrightnessSlide(2f);
            assertTrue(mBrightnessDialog.isShowing());
            assertEquals(getContext().getString(R.string.gsy_player_brightness_percent,100),
                mBrightnessDialogTv.getText().toString());
            onBrightnessSlide(-2f);
            assertEquals(getContext().getString(R.string.gsy_player_brightness_percent,1),
                mBrightnessDialogTv.getText().toString());
            dismissBrightnessDialog();
            assertNull(mBrightnessDialog);
        }

        void verifyToggle(int state, MotionEvent tap) {
            setStateAndUi(state);
            assertEquals(VISIBLE,mBottomContainer.getVisibility());
            onClickUiToggle(tap);
            assertNotEquals(VISIBLE,mBottomContainer.getVisibility());
            assertEquals(state,getCurrentState());
            onClickUiToggle(tap);
            assertEquals(VISIBLE,mBottomContainer.getVisibility());
            assertEquals(state,getCurrentState());
        }

        void loopAtEnd() {
            setProgressAndTime(99,100,29700,30000,true);
            assertTrue(mProgressBar.getProgress() > 0);
            loopSetProgressAndTime();
            assertEquals(0,mProgressBar.getProgress());
            assertEquals(0,mProgressBar.getSecondaryProgress());
            assertEquals("00:00",mCurrentTimeTextView.getText().toString());
        }

        TextView captions() { return mSubtitleView; }
        void longPress(MotionEvent e) { touchLongPress(e); }
        void doubleTap(MotionEvent e) { touchDoubleUp(e); }
        void attach(Surface surface) { pauseLogic(surface,true); }
        int canvasSize() { return getTextureParams(); }
        boolean hasAudioService() { return getAudioManager() != null; }
    }

    private Controls attachControls() {
        Controls host = new Controls(activity);
        row.addView(host);
        return host;
    }

    @Test public void seekingDirectionBrightnessAndVolumeUpdateExistingDialogsThenDismiss() {
        Controls host = attachControls();
        host.verifyDialogs();
        assertEquals(.01f,activity.getWindow().getAttributes().screenBrightness,0f);
        host.release();
    }

    @Test public void fullscreenGesturesAndStyledProgressBelongToTheActiveWindow() {
        Controls host = attachControls();
        try {
            host.setEngineFactory(context -> newDecoder());
            host.layout(100, 220, 360, 430);
            View inlineBar = host.findViewById(R.id.bottom_progressbar);
            host.setBottomProgressBarDrawable(new ColorDrawable(Color.RED));
            View styledBar = host.getPlayerView().findViewById(R.id.bottom_progressbar);
            host.hideControls();
            assertEquals(View.VISIBLE, styledBar.getVisibility());
            assertEquals(View.GONE, inlineBar.getVisibility());
            host.startWindowFullscreen(activity, false, false);
            ViewGroup window = activity.findViewById(GSYVideoManager.FULLSCREEN_ID);
            window.layout(10, 30, 810, 630);
            host.verifyWindowDialogs(window);
            host.hideControls();
            assertEquals(View.VISIBLE, styledBar.getVisibility());
            assertEquals(1, visibleBottomBars(window));
            assertTrue(host.backFromWindowFull());
            assertFalse(host.volumeShowing());
            host.setBottomProgressBarDrawable(null);
            host.hideControls();
            assertEquals(View.VISIBLE, inlineBar.getVisibility());
            assertEquals(1, visibleBottomBars(host));
        } finally { host.release(); }
    }

    private int visibleBottomBars(View root) {
        int count = root.getId() == R.id.bottom_progressbar && root.getVisibility() == View.VISIBLE ? 1 : 0;
        if (root instanceof ViewGroup) {
            ViewGroup parent = (ViewGroup) root;
            for (int i = 0; i < parent.getChildCount(); i++) count += visibleBottomBars(parent.getChildAt(i));
        }
        return count;
    }

    @Test public void fullCaptureDrawsControlsBesideTheVideoLayer() {
        StandardGSYVideoPlayer host = new StandardGSYVideoPlayer(activity) {
            @Override public void taskShotPic(GSYVideoShotListener listener, boolean high) {
                listener.getBitmap(Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888));
            }
        };
        row.addView(host);
        try {
            host.setEngineFactory(context -> newDecoder());
            host.setUp(FIRST, false, "clip");
            host.startPlayLogic();
            decoders.get(0).prepared();
            host.startWindowFullscreen(activity, false, false);
            View window = activity.findViewById(GSYVideoManager.FULLSCREEN_ID);
            window.measure(View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY));
            window.layout(0, 0, 800, 600);
            List<Integer> drawn = new ArrayList<>();
            for (int id : new int[]{R.id.layout_top, R.id.layout_bottom}) {
                window.findViewById(id).setBackground(new ColorDrawable(Color.GREEN) {
                    @Override public void draw(Canvas canvas) { drawn.add(id); }
                });
            }
            List<Bitmap> frames = new ArrayList<>();
            host.taskShotPicWithView(frames::add);
            assertEquals(1, frames.size());
            assertNotNull(frames.get(0));
            assertEquals(800, frames.get(0).getWidth());
            assertTrue(drawn.contains(R.id.layout_top));
            assertTrue(drawn.contains(R.id.layout_bottom));
            frames.get(0).recycle();
        } finally { host.release(); }
    }

    @Test public void toggleOnlyChangesChromeAndLoopClearsPosition() {
        Controls host = attachControls();
        host.initUIState();
        assertEquals(CURRENT_STATE_NORMAL,host.getCurrentState());
        assertSame(host.findViewById(R.id.start),host.getStartButton());
        assertTrue(host.hasAudioService());
        MotionEvent tap = MotionEvent.obtain(0,1,MotionEvent.ACTION_UP,50,10,0);
        try {
            for (int state : new int[]{CURRENT_STATE_PREPAREING,CURRENT_STATE_PLAYING,
                    CURRENT_STATE_PLAYING_BUFFERING_START,CURRENT_STATE_PAUSE,CURRENT_STATE_AUTO_COMPLETE}) {
                host.verifyToggle(state,tap);
            }
            host.loopAtEnd();
            host.restartTimerTask();
            assertTrue(decoders.isEmpty());
        } finally {
            tap.recycle();
            host.release();
        }
    }

    @Test public void progressAndLockCallbacksFollowPlaybackAndActualButtonState() {
        Controls host = attachControls();
        GSYVideoView playback = host;
        host.setIfCurrentIsFullscreen(true);
        host.setNeedLockFull(true);
        assertTrue(playback.setUp(FIRST,false,"film"));
        playback.startPlayLogic();
        decoders.get(0).prepared();
        List<Long> progress = new ArrayList<>();
        host.setGSYVideoProgressListener((played,buffered,current,duration) ->
            progress.addAll(Arrays.asList(played,buffered,current,duration)));
        host.publishProgress();
        assertEquals(Arrays.asList(25L,100L,7500L,30000L),progress);
        View lock = host.findViewById(R.id.lock_screen);
        List<Boolean> states = new ArrayList<>();
        host.setLockClickListener((button,locked) -> {
            assertSame(lock,button);
            states.add(locked);
        });
        assertTrue(lock.performClick());
        assertEquals(activity.getText(R.string.gsy_player_unlock),lock.getContentDescription());
        View surface = host.findViewById(R.id.surface_container);
        MotionEvent down = MotionEvent.obtain(0,0,MotionEvent.ACTION_DOWN,50,50,0);
        try {
            assertTrue(host.onTouch(surface,down));
            assertEquals(View.VISIBLE,lock.getVisibility());
            assertNotEquals(View.VISIBLE,host.findViewById(R.id.layout_bottom).getVisibility());
        } finally { down.recycle(); }
        assertTrue(lock.performClick());
        assertEquals(activity.getText(R.string.gsy_player_lock),lock.getContentDescription());
        assertEquals(Arrays.asList(true,false),states);
        playback.onVideoPause();
        host.publishProgress();
        assertEquals(4,progress.size());
        playback.release();
    }

    @Test public void rightEdgeDragChangesVolumeAndCancelClosesItsDialog() {
        Controls host = attachControls();
        host.setIsTouchWiget(true);
        AudioManager audio = (AudioManager)activity.getSystemService(Context.AUDIO_SERVICE);
        int before = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
        View surface = host.findViewById(R.id.surface_container);
        float x = activity.getResources().getDisplayMetrics().widthPixels * .8f;
        MotionEvent down = MotionEvent.obtain(10,10,MotionEvent.ACTION_DOWN,x,200,0);
        MotionEvent move = MotionEvent.obtain(10,80,MotionEvent.ACTION_MOVE,x,100,0);
        MotionEvent cancel = MotionEvent.obtain(10,90,MotionEvent.ACTION_CANCEL,x,100,0);
        try {
            audio.setStreamVolume(AudioManager.STREAM_MUSIC,1,0);
            host.onTouch(surface,down);
            host.onTouch(surface,move);
            assertTrue(host.volumeShowing());
            assertTrue(audio.getStreamVolume(AudioManager.STREAM_MUSIC)>1);
            host.onTouch(surface,cancel);
            assertFalse(host.volumeShowing());
            assertTrue(decoders.isEmpty());
        } finally {
            audio.setStreamVolume(AudioManager.STREAM_MUSIC,before,0);
            down.recycle();
            move.recycle();
            cancel.recycle();
            host.release();
        }
    }

    @Test public void thumbnailClearsOnExplicitNullAndReparentsOnRowReuse() {
        Controls first = attachControls();
        Controls next = attachControls();
        ImageView image = new ImageView(activity);
        first.setThumbImageView(image);
        assertSame(first.getThumbImageViewLayout(),image.getParent());
        assertEquals(ViewGroup.LayoutParams.MATCH_PARENT,image.getLayoutParams().width);
        first.setThumbImageView(null);
        assertNull(first.getThumbImageView());
        assertNull(image.getParent());
        next.setThumbImageView(image);
        assertSame(next.getThumbImageViewLayout(),image.getParent());
        next.clearThumbImageView();
        assertNull(next.getThumbImageView());
        assertEquals(0,next.getThumbImageViewLayout().getChildCount());
    }

    @Test public void staleCellularConsentCannotStartAReboundSource() {
        ConnectivityManager connectivity = (ConnectivityManager)activity.getSystemService(Context.CONNECTIVITY_SERVICE);
        shadowOf(connectivity).setActiveNetworkInfo(ShadowNetworkInfo.newInstance(
            NetworkInfo.DetailedState.CONNECTED, ConnectivityManager.TYPE_MOBILE,0,true,true));
        Controls host = attachControls();
        assertTrue(host.setUp(FIRST,false,"first"));
        assertTrue(host.getStartButton().performClick());
        AlertDialog old = ShadowAlertDialog.getLatestAlertDialog();
        assertTrue(old.isShowing());
        assertTrue(host.setUp(NEXT,false,"second"));
        old.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        idle();
        assertFalse(old.isShowing());
        assertTrue(decoders.isEmpty());
        assertTrue(host.getStartButton().performClick());
        ShadowAlertDialog.getLatestAlertDialog().getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        idle();
        assertEquals(NEXT,decoders.get(0).item.url);
        host.release();
    }

    @Test public void externalAndEmbeddedCaptionsRespectOffsetStyleSelectionAndClear() throws Exception {
        Controls host = attachControls();
        host.setSubtitleEnabled(true);
        assertTrue(host.isSubtitleEnabled());
        host.setSubtitleOffsetMs(-350);
        assertEquals(-350L,host.getSubtitleOffsetMs());
        host.setSubtitleStyle(new GSYSubtitleStyle.Builder()
            .setTextColor(Color.CYAN).setBackgroundColor(Color.BLACK).setTextSizeSp(18)
            .setShadow(Color.BLACK,1f,2f,3f).setPosition(Gravity.BOTTOM,12,8).build());
        host.setSubtitleTextFromPlayer("line");
        assertEquals("line",host.captions().getText().toString());
        assertEquals(Color.CYAN,host.captions().getCurrentTextColor());
        host.clearSubtitleTextFromPlayer();
        assertEquals(View.GONE,host.captions().getVisibility());
        File captions = new File(activity.getCacheDir(),"pair.srt");
        Files.write(captions.toPath(),"1\n00:00:00,000 --> 00:00:01,000\nhello\n".getBytes(StandardCharsets.UTF_8));
        GSYSubtitleSource first = new GSYSubtitleSource.Builder(captions.getAbsolutePath())
            .setId("A").setLanguage("en").setLabel("English").setDefault(true).build();
        GSYSubtitleSource second = new GSYSubtitleSource.Builder(captions.getAbsolutePath())
            .setId("B").setLanguage("fr").setCharsetName("UTF-8").setOffsetMs(250).build();
        host.setSubtitleSource(first);
        assertEquals(Collections.singletonList(first),host.getSubtitleSources());
        host.setSubtitleSources(Arrays.asList(first,second));
        assertTrue(host.hasExternalSubtitle());
        assertTrue(host.selectSubtitle("fr"));
        assertFalse(host.selectSubtitle("missing"));
        assertEquals(2,host.getSubtitleSources().size());
        host.setSubtitleSources(Collections.emptyList());
        assertFalse(host.hasExternalSubtitle());
        host.setSubtitleEnabled(false);
        assertFalse(host.isSubtitleEnabled());
        host.setSubtitleTextFromPlayer("hidden");
        assertEquals(View.GONE,host.captions().getVisibility());
        host.release();
    }

    @Test public void captureBeforeTheFirstOutputDeliversExactlyOneFailureAndPreservesFile() throws Exception {
        Controls host = attachControls();
        List<Bitmap> images = new ArrayList<>();
        host.taskShotPic(images::add);
        host.taskShotPic(images::add,true);
        host.taskShotPicWithView(images::add);
        host.taskShotPicWithView(images::add,true);
        List<File> reported = new ArrayList<>();
        File file = new File(activity.getCacheDir(),"existing.jpg");
        byte[] initial = {7, 10};
        Files.write(file.toPath(),initial);
        GSYVideoShotSaveListener callback = (success, destination) -> {
            assertFalse(success);
            reported.add(destination);
        };
        host.saveFrame(file,callback);
        host.saveFrame(file,true,callback);
        host.saveFrameWithView(file,callback);
        host.saveFrameWithView(file,true,callback);
        idle();
        assertEquals(Collections.nCopies(4,null),images);
        assertEquals(Collections.nCopies(4,file),reported);
        assertArrayEquals(initial,Files.readAllBytes(file.toPath()));
        host.release();
    }

    @Test public void managedSurfaceReplacementAndFocusTransitionsDoNotRestartTheDecoder() {
        Controls host = attachControls();
        SurfaceTexture a = new SurfaceTexture(0);
        SurfaceTexture b = new SurfaceTexture(0);
        Surface first = new Surface(a);
        Surface next = new Surface(b);
        MotionEvent tap = MotionEvent.obtain(0,1,MotionEvent.ACTION_UP,10,10,0);
        try {
            host.setReleaseWhenLossAudio(false);
            host.setPauseWhenAudioDucked(false);
            assertFalse(host.isPauseWhenAudioDucked());
            assertTrue(host.setUp(FIRST,false,activity.getCacheDir(),"film"));
            host.startPlayLogic();
            ManagerSessionTest.Decoder engine = decoders.get(0);
            engine.prepared();
            // The default texture is created by onPrepared. Supply its first surface afterwards.
            host.attach(first);
            assertTrue(host.isInPlayingState());
            assertTrue(engine.play);
            assertNotNull(host.getRenderProxy());
            host.changeTextureViewShowType();
            assertEquals(host.canvasSize(),host.getRenderProxy().getLayoutParams().width);
            host.onSurfaceUpdated(first);
            host.attach(next);
            host.onSurfaceDestroyed(first);
            assertSame(next,engine.output);
            host.setSpeed(1.5f);
            assertEquals(1.5f,engine.rate,0f);
            host.longPress(tap);
            assertTrue(engine.play);
            host.doubleTap(tap);
            assertFalse(engine.play);
            host.onVideoResume();
            assertTrue(engine.play);
            host.onAudioFocusLossTransientCanDuck();
            assertEquals(.2f,engine.gain,.00001f);
            assertTrue(engine.play);
            host.onAudioFocusGain();
            assertEquals(1f,engine.gain,0f);
            host.onAudioFocusLoss();
            idle();
            assertFalse(engine.play);
            assertEquals(1,engine.selections);
            host.onSurfaceDestroyed(next);
            assertNull(engine.output);
        } finally {
            host.release();
            first.release();
            next.release();
            a.release();
            b.release();
            tap.recycle();
        }
    }

    @Test public void normalLayoutVariantsExposeTheActualButtonAndPlaybackState() {
        for (NormalGSYVideoPlayer player : new NormalGSYVideoPlayer[]{
            new NormalGSYVideoPlayer(activity), new NormalGSYVideoPlayer(activity,Boolean.FALSE),
            new NormalGSYVideoPlayer(activity,(AttributeSet)null)}) {
            row.addView(player);
            assertEquals(R.layout.video_layout_normal,player.getLayoutId());
            assertTrue(player.getStartButton() instanceof ImageView);
            assertTrue(player.setUp(FIRST,false,"play"));
            player.startPlayLogic();
            decoders.get(decoders.size()-1).prepared();
            assertEquals(CURRENT_STATE_PLAYING,player.getCurrentState());
            player.release();
            row.removeView(player);
        }
    }
}
