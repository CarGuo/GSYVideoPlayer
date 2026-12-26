package com.shuyu.gsyvideoplayer.cast.dlna;

import org.junit.Test;
import static org.junit.Assert.*;

public class PollRoundTest {
    @Test public void duplicateOrTimedOutLegCannotFinishTheOtherLeg() {
        for (boolean first : new boolean[]{true, false}) {
            PollRound round = new PollRound();
            assertTrue(round.accept(first));
            assertFalse(round.accept(first));
            assertFalse(round.finished());
            assertTrue(round.accept(!first));
            assertTrue(round.finished());
            assertFalse(round.accept(!first));
            assertFalse(round.accept(first));
        }
    }
}
