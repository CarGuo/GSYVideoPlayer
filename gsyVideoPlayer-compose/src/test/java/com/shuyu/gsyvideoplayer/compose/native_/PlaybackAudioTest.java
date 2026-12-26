package com.shuyu.gsyvideoplayer.compose.native_;

import android.content.Context;
import android.os.Looper;
import android.os.Message;
import android.view.ContextThemeWrapper;
import com.shuyu.aliplay.AliMediaPlayer;
import com.shuyu.gsyvideoplayer.GSYVideoBaseManager;
import com.shuyu.gsyvideoplayer.GSYVideoManager;
import com.shuyu.gsyvideoplayer.PlaybackSnapshot;
import com.shuyu.gsyvideoplayer.cache.ICacheManager;
import com.shuyu.gsyvideoplayer.model.GSYModel;
import com.shuyu.gsyvideoplayer.model.VideoOptionModel;
import com.shuyu.gsyvideoplayer.player.BasePlayerManager;
import com.shuyu.gsyvideoplayer.player.IPlayerInitSuccessListener;
import com.shuyu.gsyvideoplayer.player.IPlayerManager;
import com.shuyu.gsyvideoplayer.player.IjkPlayerManager;
import com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer;
import com.shuyu.gsyvideoplayer.utils.GSYAudioFocusManager;
import com.shuyu.gsyvideoplayer.video.base.GSYVideoViewBridge;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import tv.danmaku.ijk.media.exo2.Exo2PlayerManager;
import tv.danmaku.ijk.media.exo2.IjkExo2MediaPlayer;
import tv.danmaku.ijk.media.player.IjkMediaPlayer;
import tv.danmaku.ijk.media.player.IMediaPlayer;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
@LooperMode(LooperMode.Mode.PAUSED)
public class PlaybackAudioTest {
    private final Context context = new ContextThemeWrapper(RuntimeEnvironment.getApplication(),
        androidx.appcompat.R.style.Theme_AppCompat);

    private static class Recorder extends IjkPlayerManager {
        final List<float[]> writes = new ArrayList<>();
        IMediaPlayer.OnTimedTextListener textListener;
        boolean logging;
        final IMediaPlayer player = (IMediaPlayer) Proxy.newProxyInstance(
            IMediaPlayer.class.getClassLoader(), new Class<?>[]{IMediaPlayer.class}, (proxy, method, args) -> {
                if (method.getName().equals("setLogEnabled")) logging = (boolean) args[0];
                if (method.getName().equals("isPlayable")) return true;
                if (method.getName().equals("setOnTimedTextListener")) textListener = (IMediaPlayer.OnTimedTextListener) args[0];
                if (method.getName().equals("setVolume")) writes.add(new float[]{(float) args[0], (float) args[1]});
                if (method.getReturnType() == int.class) return 0;
                if (method.getReturnType() == long.class) return 0L;
                if (method.getReturnType() == boolean.class) return false;
                return null;
            });
        @Override public IMediaPlayer getMediaPlayer() { return player; }
        @Override public void initVideoPlayer(Context c, Message m, List<VideoOptionModel> o, ICacheManager cache) {}
        @Override public void release() {}
    }

    private static class Manager extends GSYVideoBaseManager {
        Recorder current;
        Manager() { init(); }
        @Override protected IPlayerManager getPlayManager() { return current = new Recorder(); }
        @Override protected ICacheManager getCacheManager() { return null; }
        void open() {
            prepare("file:///sample.mp4", null, false, 1f, false, null);
            shadowOf(Looper.getMainLooper()).idle();
        }
    }

    public static final class CandidateEngine extends Recorder {
        @Override public void initVideoPlayer(Context context, Message message, List<VideoOptionModel> options, ICacheManager cache) {
            initSuccess((GSYModel) message.obj);
        }
    }

    @Test public void candidateFollowsRegistrationUntilHandoffAndThenOwnsIt() {
        GSYVideoManager source = GSYVideoManager.instance();
        List<String> calls = new ArrayList<>();
        IPlayerInitSuccessListener first = (player, model) -> calls.add("first");
        IPlayerInitSuccessListener second = (player, model) -> calls.add("second");
        source.setPlaybackFactories(CandidateEngine.class, null);
        source.setPlayerInitSuccessListener(first);
        GSYVideoManager candidate = GSYVideoManager.tmpInstance(null);
        try {
            assertSame(first, candidate.getPlayerPreparedSuccessListener());
            candidate.prepare("file:///candidate", null, false, 1f, false, null);
            source.setPlayerInitSuccessListener(second);
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals(Collections.singletonList("second"), calls);

            source.setPlayerInitSuccessListener(first);
            GSYVideoManager.changeManager(candidate);
            source.setPlayerInitSuccessListener(null);
            assertSame(first, GSYVideoManager.instance().getPlayerPreparedSuccessListener());
            candidate.prepare("file:///next", null, false, 1f, false, null);
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals(Arrays.asList("second", "first"), calls);

            GSYVideoManager cancelled = GSYVideoManager.tmpInstance(null);
            candidate.setPlayerInitSuccessListener(null);
            GSYVideoManager.changeManager(cancelled);
            assertNull(cancelled.getPlayerPreparedSuccessListener());
        } finally {
            candidate.releaseMediaPlayer();
            shadowOf(Looper.getMainLooper()).idle();
            GSYVideoManager.changeManager(null);
        }
    }

    @Test public void candidateExplicitRegistrationAndOptOutSurviveSourceChanges() {
        IPlayerInitSuccessListener parent = (player, model) -> fail("source callback");
        IPlayerInitSuccessListener own = (player, model) -> fail("unexpected preparation");
        try {
            GSYVideoManager source = GSYVideoManager.instance();
            GSYVideoManager candidate = GSYVideoManager.tmpInstance(null);
            source.setPlayerInitSuccessListener(parent);
            assertSame(parent, candidate.getPlayerPreparedSuccessListener());
            candidate.setPlayerInitSuccessListener(own);
            source.setPlayerInitSuccessListener(null);
            GSYVideoManager.changeManager(candidate);
            assertSame(own, candidate.getPlayerPreparedSuccessListener());

            GSYVideoManager optedOut = GSYVideoManager.tmpInstance(null);
            optedOut.setPlayerInitSuccessListener(null);
            candidate.setPlayerInitSuccessListener(parent);
            GSYVideoManager.changeManager(optedOut);
            assertNull(optedOut.getPlayerPreparedSuccessListener());
            GSYVideoManager.changeManager(source);
            assertNull(source.getPlayerPreparedSuccessListener());
        } finally {
            GSYVideoManager.changeManager(null);
        }
    }

    @Test public void focusChangesWriteOneRelativeGainAndRespectChangesWhileMuted() {
        Manager manager = new Manager();
        StandardGSYVideoPlayer host = new StandardGSYVideoPlayer(context) {
            @Override public GSYVideoViewBridge getGSYVideoManager() { return manager; }
        };
        manager.setListener(host);
        manager.open();
        Recorder recorder = manager.current;
        recorder.setVolume(.05f, .45f);
        host.onAudioFocusLossTransientCanDuck();
        manager.setSessionMuted(true);
        recorder.setVolume(.12f, .24f);
        host.onAudioFocusGain();
        manager.setSessionMuted(false);
        float[][] expected = {{.05f,.45f}, {.01f,.09f}, {0,0}, {0,0}, {0,0}, {.12f,.24f}};
        assertEquals(expected.length, recorder.writes.size());
        for (int i = 0; i < expected.length; i++) assertArrayEquals(expected[i], recorder.writes.get(i), .00001f);
        manager.releaseMediaPlayer();
    }

    @Test public void qualitySwitchKeepsActualGainAndDoesNotPromoteCandidateMute() {
        Manager source = new Manager();
        Manager candidate = new Manager();
        source.open();
        source.current.setVolume(.05f, .15f);
        source.setAudioDucked(true);
        candidate.open();
        candidate.setSessionMuted(true);
        candidate.inheritAudioPolicy(source);
        assertFalse(candidate.isNeedMute());
        assertArrayEquals(new float[]{.01f, .03f}, candidate.current.writes.get(1), .00001f);
        Recorder old = source.current;
        source.releaseMediaPlayer();
        shadowOf(Looper.getMainLooper()).idle();
        old.setVolume(.75f, .8f);
        candidate.setAudioDucked(false);
        assertArrayEquals(new float[]{.05f, .15f}, candidate.current.writes.get(2), .00001f);
        candidate.releaseMediaPlayer();
    }

    @Test public void inlineMuteExpiresButExplicitPreferencePersists() {
        Manager manager = new Manager();
        manager.open();
        manager.setSessionMuted(true);
        assertTrue(manager.isNeedMute());
        manager.releaseMediaPlayer();
        manager.open();
        assertFalse(manager.isNeedMute());
        assertTrue(manager.current.writes.isEmpty());
        manager.setNeedMute(true);
        manager.setSessionMuted(false);
        manager.releaseMediaPlayer();
        manager.open();
        assertTrue(manager.isNeedMute());
        assertArrayEquals(new float[]{0, 0}, manager.current.writes.get(0), 0);
        manager.releaseMediaPlayer();
    }

    @Test(expected = IllegalStateException.class)
    public void aliRejectsSeekWithoutBackend() {
        new AliMediaPlayer(context).seekTo(1000);
    }

    @Test(expected = IllegalStateException.class)
    public void exoRejectsSeekWithoutBackend() {
        new IjkExo2MediaPlayer(context).seekTo(1000);
    }

    @Test public void initTimeSetVolumeSurvivesBindDuckAndRegain() {
        final Recorder[] created = new Recorder[1];
        Manager manager = new Manager() {
            @Override protected IPlayerManager getPlayManager() {
                return created[0] = new Recorder() {
                    @Override public void initVideoPlayer(Context c, Message m, List<VideoOptionModel> o, ICacheManager cache) {
                        initSuccess((com.shuyu.gsyvideoplayer.model.GSYModel) m.obj);
                    }
                };
            }
        };
        manager.setPlayerInitSuccessListener((player, model) -> created[0].setVolume(.4f, .6f));
        StandardGSYVideoPlayer host = new StandardGSYVideoPlayer(context) {
            @Override public GSYVideoViewBridge getGSYVideoManager() { return manager; }
        };
        manager.setListener(host);
        manager.open();
        Recorder recorder = created[0];
        host.onAudioFocusLossTransientCanDuck();
        host.onAudioFocusGain();
        // Initial setVolume(.4,.6), duck (.08,.12), regain (.4,.6), no unmuted transient.
        assertEquals(3, recorder.writes.size());
        assertArrayEquals(new float[]{.4f, .6f}, recorder.writes.get(0), .00001f);
        assertArrayEquals(new float[]{.08f, .12f}, recorder.writes.get(recorder.writes.size() - 2), .00001f);
        assertArrayEquals(new float[]{.4f, .6f}, recorder.writes.get(recorder.writes.size() - 1), .00001f);
        manager.releaseMediaPlayer();
    }

    @Test public void inlineMuteClearsAudioFocusSuppression() {
        Manager manager = new Manager();
        class InlineHost extends StandardGSYVideoPlayer {
            InlineHost(Context c) { super(c); }
            @Override public GSYVideoViewBridge getGSYVideoManager() { return manager; }
            void applyWindowAudio() { updateWindowAudio(); }
        }
        InlineHost host = new InlineHost(context);
        host.setMuteWhenInline(true);
        manager.setListener(host);
        manager.open();
        manager.setPlaybackSuppressed(PlaybackSnapshot.Suppression.AUDIO_FOCUS, true);
        assertTrue(manager.getPlaybackSnapshot().suppressions.contains(PlaybackSnapshot.Suppression.AUDIO_FOCUS));
        host.applyWindowAudio();
        assertTrue(manager.isNeedMute());
        assertFalse(manager.getPlaybackSnapshot().suppressions.contains(PlaybackSnapshot.Suppression.AUDIO_FOCUS));
        manager.releaseMediaPlayer();
    }

    // 16.0.0: exercise the callback parameter itself as well as the public manager path.
    @Test public void callbackVolumeSurvivesInlineMuteAndCanBeUpdatedWhileMuted() {
        Manager manager = new Manager() {
            @Override protected IPlayerManager getPlayManager() {
                return current = new Recorder() {
                    @Override public void initVideoPlayer(Context c, Message m, List<VideoOptionModel> o, ICacheManager cache) {
                        initSuccess((GSYModel) m.obj);
                    }
                };
            }
        };
        IMediaPlayer[] handle = new IMediaPlayer[1];
        manager.setPlayerInitSuccessListener((player, model) -> {
            handle[0] = player;
            player.setVolume(.05f, .2f);
        });
        manager.open();
        List<float[]> writes = manager.current.writes;
        assertSame(manager.current.player, IPlayerInitSuccessListener.unwrap(handle[0]));
        assertFalse(manager.canDuckAudio());
        manager.setSessionMuted(true);
        manager.setSessionMuted(false);
        manager.setSessionMuted(true);
        handle[0].setVolume(.09f, .17f);
        manager.setSessionMuted(false);
        float[][] expected = {{.05f,.2f}, {0,0}, {.05f,.2f}, {0,0}, {0,0}, {.09f,.17f}};
        assertEquals(expected.length, writes.size());
        for (int i = 0; i < expected.length; i++) assertArrayEquals(expected[i], writes.get(i), .00001f);
        manager.releaseMediaPlayer();
    }

    @Test public void ijkInitForwardsOriginalEventSourceAndRawAdapterRunsOnce() {
        class Backend extends Recorder {
            void initialize() { initSuccess(new GSYModel("file:///sample", null, false, 1f, false, null, null)); }
        }
        Backend backend = new Backend();
        List<IMediaPlayer> deliveries = new ArrayList<>();
        backend.setPlayerInitSuccessListener((player, model) -> {
            assertTrue(player.isPlayable());
            player.setLogEnabled(true);
            player.setOnTimedTextListener((source, text) -> deliveries.add(source));
        });
        backend.initialize();
        assertTrue(backend.logging);
        backend.textListener.onTimedText(backend.player, null);
        assertEquals(1, deliveries.size());
        assertSame(backend.player, deliveries.get(0));
        backend.setPlayerInitSuccessListener(IPlayerInitSuccessListener.withRawPlayer((player, model) ->
            deliveries.add(player)));
        backend.initialize();
        assertEquals(2, deliveries.size());
        assertSame(backend.player, deliveries.get(1));
    }

    @Test public void exoCallbackKeepsConcretePlayerAndRestoresActualGain() {
        List<float[]> writes = new ArrayList<>();
        IjkExo2MediaPlayer exo = new IjkExo2MediaPlayer(context) {
            @Override public void setOutputVolume(float l, float r) { writes.add(new float[]{l, r}); }
        };
        class Backend extends Exo2PlayerManager {
            @Override public IMediaPlayer getMediaPlayer() { return exo; }
            void open() { initSuccess(new GSYModel("file:///sample", null, false, 1f, false, null, null)); }
        }
        Backend backend = new Backend();
        backend.setPlayerInitSuccessListener((player, model) -> {
            assertSame(exo, player);
            assertSame(player, IPlayerInitSuccessListener.unwrap(player));
            player.setVolume(.08f, .23f);
        });
        backend.open();
        backend.bindVolume(new BasePlayerManager.WithVolume.Target(), true, false);
        backend.setNeedMute(false);
        assertEquals(3, writes.size());
        assertArrayEquals(new float[]{0, 0}, writes.get(1), 0);
        assertArrayEquals(new float[]{.08f, .23f}, writes.get(2), .00001f);
        backend.detachVolume();
    }

    @Test public void retiredFallbackCannotWriteIntoReusedSession() {
        Recorder old = new Recorder();
        Recorder replacement = new Recorder();
        BasePlayerManager.WithVolume.Target target = new BasePlayerManager.WithVolume.Target();
        old.bindVolume(target, false, false);
        old.setVolume(.1f, .2f);
        old.detachVolume();
        old.setVolume(.9f, .9f);
        replacement.bindVolume(target, false, false);
        assertArrayEquals(new float[]{.1f,.2f}, replacement.writes.get(0), .00001f);
    }

    private enum Interruption { TRANSIENT, USER_PAUSED, HOST_PAUSED, REQUEST_DENIED }

    @Test public void returningToMutedListRestoresOnlyFocusPausedPlayback() {
        Manager manager = new Manager();
        class Host extends StandardGSYVideoPlayer {
            Host(Context c) { super(c); }
            @Override public GSYVideoViewBridge getGSYVideoManager() { return manager; }
            void open() {
                setMuteWhenInline(true);
                mIfCurrentIsFullscreen = true;
                mCurrentState = CURRENT_STATE_PLAYING;
                manager.setListener(this);
                manager.open();
                manager.setPlaybackRequested(true);
                updateWindowAudio();
            }
            void denyAudioFocus() {
                mAudioFocusManager = new GSYAudioFocusManager() {
                    @Override public boolean requestAudioFocus() { return false; }
                };
            }
            void moveTo(Host inline) {
                inline.mCurrentState = mCurrentState;
                transferPlaybackTo(inline);
                manager.setListener(inline);
                inline.updateWindowAudio();
            }
        }
        for (Interruption scenario : Interruption.values()) {
            Host full = new Host(context);
            Host inline = new Host(context);
            if (scenario == Interruption.REQUEST_DENIED) full.denyAudioFocus();
            full.open();
            if (scenario != Interruption.REQUEST_DENIED) full.onAudioFocusLossTransient();
            assertFalse(manager.getPlaybackSnapshot().playRequested);
            if (scenario == Interruption.USER_PAUSED) full.onVideoPause();
            if (scenario == Interruption.HOST_PAUSED) full.onHostPause();
            full.moveTo(inline);
            assertTrue(manager.isNeedMute());
            assertFalse(manager.getPlaybackSnapshot().suppressions.contains(PlaybackSnapshot.Suppression.AUDIO_FOCUS));
            boolean resumesNow = scenario == Interruption.TRANSIENT || scenario == Interruption.REQUEST_DENIED;
            assertEquals(scenario.name(), resumesNow, manager.getPlaybackSnapshot().playRequested);
            inline.onAudioFocusGain();
            inline.onHostResume();
            assertEquals(scenario != Interruption.USER_PAUSED, manager.getPlaybackSnapshot().playRequested);
            manager.releaseMediaPlayer();
            shadowOf(Looper.getMainLooper()).idle();
        }
    }

    @Test public void invalidSpeedNeverReachesEngineOrOverwritesValidCommand() {
        List<Float> dispatched = new ArrayList<>();
        Manager manager = new Manager() {
            @Override protected IPlayerManager getPlayManager() {
                return current = new Recorder() {
                    @Override public void setSpeed(float speed, boolean st) { dispatched.add(speed); }
                    @Override public void setSpeedPlaying(float speed, boolean st) { dispatched.add(speed); }
                };
            }
        };
        GSYModel model = new GSYModel("file:///sample", null, false, Float.NaN, false, null, null);
        assertEquals(1f, model.getSpeed(), 0);
        model.setSpeed(1.5f);
        manager.open();
        manager.setSpeed(1.5f, true);
        manager.setSpeedPlaying(2f, false);
        for (float value : new float[]{Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, -1f, 0f}) {
            model.setSpeed(value);
            manager.setSpeed(value, false);
            manager.setSpeedPlaying(value, false);
        }
        assertEquals(1.5f, model.getSpeed(), 0);
        assertEquals(Arrays.asList(1.5f, 2f), dispatched);
        manager.releaseMediaPlayer();
    }

    @Test public void soundTouchIsOneSettingAndPreservesHostOptions() {
        IjkPlayerManager backend = new IjkPlayerManager();
        VideoOptionModel unrelated = new VideoOptionModel(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "soundtouch", 7);
        List<VideoOptionModel> host = Collections.unmodifiableList(Arrays.asList(unrelated,
            new VideoOptionModel(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "soundtouch", 1),
            new VideoOptionModel(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "soundtouch", 1)));
        backend.setOptionModelList(host);
        for (int i = 0; i < 100; i++) backend.setSpeed(1.5f, true);
        assertEquals(2, backend.getOptionModelList().size());
        backend.setSpeedPlaying(1f, false);
        assertEquals(2, backend.getOptionModelList().size());
        assertSame(unrelated, backend.getOptionModelList().get(0));
        assertEquals(0, backend.getOptionModelList().get(1).getValueInt());
        assertEquals(3, host.size());
        assertEquals(1, host.get(1).getValueInt());
    }

    @Test public void aliNetSpeedDefaultsToZeroAndConvertsBpsToBytesPerSecond() throws Exception {
        AliMediaPlayer ali = new AliMediaPlayer(context);
        assertEquals(0L, ali.getNetSpeed());
        com.aliyun.player.bean.InfoBean bean = new com.aliyun.player.bean.InfoBean();
        bean.setCode(com.aliyun.player.bean.InfoCode.CurrentDownloadSpeed);
        bean.setExtraValue(8_000_000L);
        java.lang.reflect.Method onInfo = AliMediaPlayer.class.getDeclaredMethod("sourceVideoPlayerInfo",
            com.aliyun.player.bean.InfoBean.class);
        onInfo.setAccessible(true);
        onInfo.invoke(ali, bean);
        assertEquals(1_000_000L, ali.getNetSpeed());
        ali.reset();
        assertEquals(0L, ali.getNetSpeed());
    }
}
