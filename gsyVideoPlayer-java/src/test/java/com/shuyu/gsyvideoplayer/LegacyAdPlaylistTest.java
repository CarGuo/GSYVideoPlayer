package com.shuyu.gsyvideoplayer;

import android.content.Context;
import android.graphics.SurfaceTexture;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.View;
import android.widget.SeekBar;
import android.widget.TextView;
import com.shuyu.gsyvideoplayer.model.GSYVideoModel;
import com.shuyu.gsyvideoplayer.video.GSYADVideoPlayer;
import com.shuyu.gsyvideoplayer.video.GSYSampleADVideoPlayer;
import com.shuyu.gsyvideoplayer.video.GSYSampleADVideoPlayer.GSYADVideoModel;
import com.shuyu.gsyvideoplayer.video.ListGSYVideoPlayer;
import com.shuyu.gsyvideoplayer.video.base.GSYVideoView;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import static com.shuyu.gsyvideoplayer.video.GSYSampleADVideoPlayer.GSYADVideoModel.TYPE_AD;
import static com.shuyu.gsyvideoplayer.video.GSYSampleADVideoPlayer.GSYADVideoModel.TYPE_NORMAL;
import static org.junit.Assert.*;

/** 17.0.0. Queue admission, interruption and control ownership across window changes. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
@LooperMode(LooperMode.Mode.PAUSED)
public class LegacyAdPlaylistTest extends LegacyUiFixture {
    private static final String AD = "https://example.org/ad.mp4";
    private final SurfaceTexture texture = new SurfaceTexture(0);
    private final Surface surface = new Surface(texture);

    @After public void dropAd() {
        GSYVideoADManager.releaseAllVideos();
        GSYVideoADManager.instance().setListener(null);
        GSYVideoADManager.instance().setLastListener(null);
        GSYVideoADManager.instance().setEngineFactory(null);
        GSYVideoManager.instance().releaseSurface(surface);
        surface.release();
        texture.release();
    }

    public static class Playlist extends GSYSampleADVideoPlayer {
        public Playlist(Context context) { super(context); }
        public Playlist(Context context, Boolean full) { super(context,full); }
        void showProgress() { setProgressAndTime(25,60,7600,30000,true); }
        void swipeForward() {
            touchSurfaceDown(2,3);
            touchSurfaceMoveFullLogic(200,0);
            touchSurfaceMove(200,0,3);
            touchSurfaceUp();
        }
        void attemptManualSeek(MotionEvent event) {
            swipeForward();
            touchDoubleUp(event);
            hideAllWidget();
        }
        void releaseQueue() { releaseVideos(); }
    }

    public static class SeparateAd extends GSYADVideoPlayer {
        public SeparateAd(Context c) { super(c); }
        public SeparateAd(Context c, Boolean full) { super(c,full); }
        void attemptManualSeek(MotionEvent event) {
            touchSurfaceDown(2,3);
            touchSurfaceMoveFullLogic(190,0);
            touchSurfaceMove(190,0,3);
            touchSurfaceUp();
            assertFalse("Ad seek must finish the drag",mTouchingProgressBar);
            touchDoubleUp(event);
            hideAllWidget();
        }
        boolean leave() { return backFromFull(getContext()); }
    }

    private static ArrayList<GSYADVideoModel> queue() {
        return new ArrayList<>(Arrays.asList(
            new GSYADVideoModel(AD,"ad",TYPE_AD),
            new GSYADVideoModel(FIRST,"film",TYPE_NORMAL)));
    }

    @Test public void skippedTailNeverStartsAndAnEntirelySkippedQueueDoesNotReplaceContent() {
        GSYSampleADVideoPlayer host = new GSYSampleADVideoPlayer(activity);
        row.addView(host);
        ArrayList<GSYADVideoModel> items = queue();
        items.get(0).setSkip(true);
        items.add(new GSYADVideoModel(AD,"skipped tail",TYPE_AD,true));
        assertTrue(host.setAdUp(items,false,0));
        assertEquals("film",host.getTitleTextView().getText().toString());
        assertFalse(host.playNext());
        assertTrue(decoders.isEmpty());
        items.get(1).setSkip(true);
        assertFalse(host.setAdUp(items,false,0));
        assertEquals("film",host.getTitleTextView().getText().toString());
        assertTrue(decoders.isEmpty());
    }

    @Test public void preparedAdRestrictsSeekAndCarriesItsCountdownAcrossFullscreen() {
        Playlist inline = new Playlist(activity);
        inline.setShowFullAnimation(false);
        inline.setNeedOrientationUtils(false);
        row.addView(inline);
        ArrayList<GSYADVideoModel> items = queue();
        assertTrue(inline.setAdUp(items,false,0,activity.getCacheDir(),Collections.singletonMap("X-Row","5")));
        items.get(0).setType(TYPE_NORMAL);
        items.get(1).setType(TYPE_AD);
        items.get(1).setSkip(true);
        assertEquals(TYPE_NORMAL, items.get(0).getType());
        assertTrue(items.get(1).isSkip());
        assertEquals(View.GONE,inline.findViewById(R.id.jump_ad).getVisibility());
        inline.startPlayLogic();
        GSYVideoManager.instance().setDisplay(surface);
        ManagerSessionTest.Decoder ad = decoders.get(0);
        ad.prepared();
        idle();
        assertEquals(AD, ad.item.url);
        assertTrue(ad.play);
        assertFalse(((SeekBar)inline.findViewById(R.id.progress)).isEnabled());
        MotionEvent event = MotionEvent.obtain(0,1,MotionEvent.ACTION_UP,200,3,0);
        try { inline.attemptManualSeek(event); }
        finally { event.recycle(); }
        assertEquals(0,ad.position);
        assertTrue(ad.play);
        assertEquals(View.VISIBLE,inline.findViewById(R.id.jump_ad).getVisibility());
        inline.showProgress();
        assertEquals(activity.getString(R.string.gsy_player_ad_seconds,23L),
            ((TextView)inline.findViewById(R.id.ad_time)).getText().toString());
        Playlist full = (Playlist)inline.startWindowFullscreen(activity,false,false);
        assertNotSame(inline,full);
        assertEquals("ad",full.getTitleTextView().getText().toString());
        assertEquals(View.VISIBLE,full.findViewById(R.id.jump_ad).getVisibility());
        assertFalse(full.findViewById(R.id.progress).isEnabled());
        assertSame(full,GSYVideoManager.instance().listener());
        assertTrue(GSYVideoManager.backFromWindowFull(activity));
        idle();
        assertSame(inline,GSYVideoManager.instance().listener());
        assertTrue(inline.findViewById(R.id.jump_ad).performClick());
        ManagerSessionTest.Decoder film = decoders.get(1);
        assertEquals(FIRST,film.item.url);
        assertEquals("5",film.item.headers.get("X-Row"));
        film.prepared();
        assertEquals("film",inline.getTitleTextView().getText().toString());
        assertEquals(View.GONE,inline.findViewById(R.id.jump_ad).getVisibility());
        assertTrue(inline.findViewById(R.id.progress).isEnabled());
        assertFalse(inline.playNext());
        inline.releaseQueue();
        assertEquals(1,film.releases);
    }

    @Test public void ignoredAdSwipeDoesNotFreezeTheFollowingFilmsProgressBar() {
        Playlist host = new Playlist(activity);
        row.addView(host);
        assertTrue(host.setAdUp(queue(),false,0));
        host.startPlayLogic();
        decoders.get(0).prepared();
        MotionEvent event = MotionEvent.obtain(0,1,MotionEvent.ACTION_UP,200,3,0);
        try { host.attemptManualSeek(event); }
        finally { event.recycle(); }
        assertEquals(0,decoders.get(0).position);
        assertTrue(host.playNext());
        decoders.get(1).prepared();
        SeekBar progress = host.findViewById(R.id.progress);
        assertTrue(progress.isEnabled());
        host.showProgress();
        assertEquals(25,progress.getProgress());
        host.swipeForward();
        assertTrue(decoders.get(1).position > 0);
        host.release();
    }

    @Test public void freshAdSelectionDoesNotShowSkipUntilItsOwnPreparedCallback() {
        GSYSampleADVideoPlayer host = new GSYSampleADVideoPlayer(activity,(AttributeSet)null);
        row.addView(host);
        ArrayList<GSYADVideoModel> items = queue();
        assertTrue(host.setAdUp(items,false,0,activity.getCacheDir()));
        host.startPlayLogic();
        decoders.get(0).prepared();
        assertEquals(View.VISIBLE,host.findViewById(R.id.jump_ad).getVisibility());
        assertTrue(host.setAdUp(items,false,0,activity.getCacheDir()));
        assertEquals(View.GONE,host.findViewById(R.id.jump_ad).getVisibility());
        assertEquals(View.GONE,host.findViewById(R.id.ad_time).getVisibility());
    }

    @Test public void dedicatedAdRebindInsidePreparedCannotExposeTheNewSkipButton() {
        GSYVideoADManager.instance().setEngineFactory(context -> newDecoder());
        GSYADVideoPlayer ad = new GSYADVideoPlayer(activity, (AttributeSet) null);
        row.addView(ad);
        ad.setVideoAllCallBack(new com.shuyu.gsyvideoplayer.listener.GSYSampleCallBack() {
            @Override public void onPrepared(String url, Object... args) {
                assertTrue(ad.setUp(NEXT, false, "next ad"));
            }
        });
        assertTrue(ad.setUp(AD, false, "first ad"));
        ad.startPlayLogic();
        decoders.get(0).prepared();
        assertEquals(2L, ad.getSourceRevision());
        assertEquals(View.GONE, ad.findViewById(R.id.jump_ad).getVisibility());
        assertEquals(View.GONE, ad.findViewById(R.id.ad_time).getVisibility());
        ad.release();
    }

    @Test public void mixedPlaylistCopiesOrdinaryAndAdvertisingRowsOnAdmission() {
        ListGSYVideoPlayer host = new ListGSYVideoPlayer(activity,(AttributeSet)null);
        GSYVideoModel content = new GSYVideoModel(FIRST,"film");
        GSYADVideoModel trailer = new GSYADVideoModel(AD,"trailer",TYPE_AD);
        assertTrue(host.setUp(Arrays.asList(content,trailer),false,0,activity.getCacheDir()));
        assertEquals("film",host.getTitleTextView().getText().toString());
        GSYSampleADVideoPlayer mixed = new GSYSampleADVideoPlayer(activity);
        assertTrue(mixed.setUp(Arrays.asList(trailer,content),false,0));
        content.setUrl(NEXT);
        assertTrue(mixed.playNext());
        assertEquals(FIRST,decoders.get(0).item.url);
        assertEquals("film",mixed.getTitleTextView().getText().toString());
        mixed.release();
    }

    @Test public void dedicatedAdSuppressesSeekAndDoubleTapWhilePlaying() {
        GSYVideoADManager.instance().setEngineFactory(context -> newDecoder());
        SeparateAd ad = new SeparateAd(activity);
        row.addView(ad);
        assertTrue(ad.setUp(AD,false,"clip"));
        ad.startPlayLogic();
        GSYVideoADManager.instance().setDisplay(surface);
        ManagerSessionTest.Decoder engine = decoders.get(0);
        engine.prepared();
        assertTrue(engine.play);
        MotionEvent event = MotionEvent.obtain(0,1,MotionEvent.ACTION_UP,200,3,0);
        try { ad.attemptManualSeek(event); } finally { event.recycle(); }
        ad.onClick(ad.findViewById(R.id.start));
        assertEquals(0, engine.position);
        assertTrue(engine.play);
        assertEquals(GSYVideoView.CURRENT_STATE_PLAYING,ad.getCurrentState());
        assertFalse(ad.leave());
        ad.release();
        assertEquals(1,engine.releases);
    }
}
