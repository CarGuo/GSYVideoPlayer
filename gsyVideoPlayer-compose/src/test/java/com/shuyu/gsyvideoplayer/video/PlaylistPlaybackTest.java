package com.shuyu.gsyvideoplayer.video;

import android.content.Context;
import android.view.ContextThemeWrapper;

import com.shuyu.gsyvideoplayer.GSYVideoManager;
import com.shuyu.gsyvideoplayer.model.GSYVideoModel;
import com.shuyu.gsyvideoplayer.video.base.GSYVideoViewBridge;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
@LooperMode(LooperMode.Mode.PAUSED)
public class PlaylistPlaybackTest {
    private static final String FIRST = "file:///first.mp4";
    private static final String SECOND = "file:///second.mp4";
    private static final String SINGLE = "file:///single.mp4";
    private final List<GSYVideoModel> episodes = new ArrayList<>(Arrays.asList(
        new GSYVideoModel(FIRST, "First"), new GSYVideoModel(SECOND, "Second")));

    private static class Player extends ListGSYVideoPlayer {
        final List<String> prepared = new ArrayList<>();
        final List<Map<String, String>> requests = new ArrayList<>();

        Player(Context context) {
            super(context);
            setStartAfterPrepared(false);
        }

        @Override
        protected void prepareSource(GSYVideoViewBridge manager, Map<String, String> headers) {
            prepared.add(mUrl);
            requests.add(headers);
        }
    }

    private final Player player = new Player(new ContextThemeWrapper(
        RuntimeEnvironment.getApplication(), androidx.appcompat.R.style.Theme_AppCompat));

    @After
    public void tearDown() {
        GSYVideoManager.changeManager(null);
    }

    @Test
    public void selectedEpisodeAndNextUseTheAcceptedPlaylistAndHeaders() {
        episodes.add(0, new GSYVideoModel("file:///intro.mp4", "Intro"));
        Map<String, String> headers = new HashMap<>();
        headers.put("X-Series", "original");
        assertTrue(player.setUp(episodes, false, 1, null, headers));
        episodes.get(2).setUrl(SINGLE);
        episodes.get(2).setTitle("Changed");
        episodes.clear();
        headers.clear();

        player.startPlayLogic();
        assertEquals("First", player.getTitleTextView().getText().toString());
        assertTrue(player.playNext());
        assertFalse(player.playNext());
        assertEquals("Second", player.getTitleTextView().getText().toString());
        assertEquals(Arrays.asList(FIRST, SECOND), player.prepared);
        assertEquals(Collections.nCopies(2, Collections.singletonMap("X-Series", "original")),
            player.requests);
    }

    @Test
    public void rejectedSelectionPreservesAutoAdvanceUntilTheLastEpisode() {
        assertTrue(player.setUp(episodes, false, 0));
        assertFalse(player.setUp(episodes, false, -1));
        assertFalse(player.setUp(episodes, false, episodes.size()));
        assertFalse(player.setUp(Arrays.asList(new GSYVideoModel(SINGLE, "Other"),
            new GSYVideoModel("", "Missing")), false, 0));

        player.startPlayLogic();
        player.onAutoCompletion();
        assertEquals(Arrays.asList(FIRST, SECOND), player.prepared);
        player.onAutoCompletion();
        assertEquals(ListGSYVideoPlayer.CURRENT_STATE_AUTO_COMPLETE, player.getCurrentState());
        assertEquals(Arrays.asList(FIRST, SECOND), player.prepared);
    }

    @Test
    public void replacingPlaylistWithSingleSourceStopsAutoAdvance() {
        assertTrue(player.setUp(episodes, false, 0));
        assertTrue(player.setUp(SINGLE, false, null, Collections.singletonMap("X-Series", "single"), "Single"));
        player.startPlayLogic();
        player.onAutoCompletion();
        assertEquals(Collections.singletonList(SINGLE), player.prepared);
        assertEquals(ListGSYVideoPlayer.CURRENT_STATE_AUTO_COMPLETE, player.getCurrentState());
    }

    @Test
    public void lazySingleSourceDiscardsPreviousNextEpisode() {
        assertTrue(player.setUp(episodes, false, 0));
        assertTrue(player.setUpLazy(SINGLE, false, null, null, "Single"));
        assertFalse(player.playNext());
        assertTrue(player.prepared.isEmpty());
    }
}
