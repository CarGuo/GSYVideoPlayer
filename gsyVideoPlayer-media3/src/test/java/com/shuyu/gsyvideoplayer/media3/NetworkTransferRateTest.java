package com.shuyu.gsyvideoplayer.media3;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class NetworkTransferRateTest {
    @Test public void cacheAndOtherPlayersDoNotContribute() {
        NetworkTransferRate first = new NetworkTransferRate();
        NetworkTransferRate second = new NetworkTransferRate();
        first.begin(1000);
        second.begin(1000);
        first.onBytesTransferred(null, null, false, 7000);
        first.onBytesTransferred(null, null, true, 1024);
        second.onBytesTransferred(null, null, true, 123);
        assertEquals(0, first.sample(1010));
        assertEquals(2048, first.sample(1500));
        assertEquals(2048, first.sample(1500));
        assertEquals(0, first.sample(2000));
        assertEquals(123, second.sample(2000));
    }
}
