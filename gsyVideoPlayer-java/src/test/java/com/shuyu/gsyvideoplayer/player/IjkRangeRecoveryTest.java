package com.shuyu.gsyvideoplayer.player;

import com.shuyu.gsyvideoplayer.model.VideoOptionModel;

import org.junit.Test;

import java.util.Collections;

import tv.danmaku.ijk.media.player.IjkMediaPlayer;

import static org.junit.Assert.*;

public class IjkRangeRecoveryTest {
    @Test public void nativeReadsAndSeeksCannotResetPlayerRetryLimit() {
        IjkPlayerManager.HttpRecovery recovery = new IjkPlayerManager.HttpRecovery(null, null);
        assertTrue(recovery.allow(0));
        assertFalse(recovery.allow(-1));
        assertTrue(recovery.allow(1));
        assertFalse(recovery.allow(2));
        assertTrue(recovery.allow(0));
        assertFalse(recovery.allow(1));
        assertTrue(new IjkPlayerManager.HttpRecovery(Collections.singletonMap("User-Agent", "case"),
            Collections.singletonList(new VideoOptionModel(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "tls_verify", 1))).allow(1));
    }

    @Test public void customTransportAndHostPoliciesRemainInControl() {
        for (String name : new String[] {"method", "post_data", "reconnect", "reconnect_at_eof",
            "reconnect_delay_max", "seekable", "offset", "end_offset", "headers"}) {
            VideoOptionModel custom = new VideoOptionModel(IjkMediaPlayer.OPT_CATEGORY_FORMAT, name, 0);
            assertFalse(name, new IjkPlayerManager.HttpRecovery(null, Collections.singletonList(custom)).allow(1));
        }
        for (String name : new String[] {"range", "IF-RANGE"}) {
            assertFalse(new IjkPlayerManager.HttpRecovery(Collections.singletonMap(name, "value"), null).allow(1));
        }
    }
}
