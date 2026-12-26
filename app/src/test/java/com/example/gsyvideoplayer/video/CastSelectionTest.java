package com.example.gsyvideoplayer.video;

import static org.junit.Assert.*;

import com.shuyu.gsyvideoplayer.cast.CastDevice;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

public class CastSelectionTest {
    private static CastDevice device(String id, String protocol) {
        return new CastDevice(id, id, "192.0.2.4", 1234, protocol, new Object());
    }

    @Test public void dialogUsesCurrentDescriptorOrRejectsRemovedDevice() {
        CastDevice selected = device("one", "dlna");
        CastDevice current = device("one", "dlna");
        assertSame(current, CastSelection.current(Collections.singletonList(current), selected));
        assertNull(CastSelection.current(Collections.singletonList(device("two", "dlna")), selected));
    }

    @Test public void manualIpRequiresExactlyOneDiscoveredDlnaRenderer() {
        CastDevice renderer = device("one", "dlna");
        CastDevice other = device("two", "other");
        assertSame(renderer, CastSelection.byAddress(Arrays.asList(other, renderer), "192.0.2.4"));
        assertNull(CastSelection.byAddress(Arrays.asList(renderer, device("two", "dlna")), "192.0.2.4"));
        assertNull(CastSelection.byAddress(Collections.singletonList(renderer), "192.0.2.5"));
    }
}
