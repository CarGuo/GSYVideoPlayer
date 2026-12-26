package com.example.gsyvideoplayer.video;

import com.shuyu.gsyvideoplayer.cast.CastDevice;
import com.shuyu.gsyvideoplayer.cast.dlna.JupnpDlnaProvider;

import java.util.List;

/** 16.0.0: a dialog snapshot may outlive a discovery. Only connect using the current descriptor. */
final class CastSelection {
    private CastSelection() {}

    static CastDevice current(List<CastDevice> devices, CastDevice selected) {
        for (CastDevice device : devices) {
            if (device.equals(selected)) return device;
        }
        return null;
    }

    static CastDevice byAddress(List<CastDevice> devices, String ip) {
        CastDevice found = null;
        for (CastDevice device : devices) {
            if (!JupnpDlnaProvider.PROTOCOL.equals(device.getProtocol()) || !ip.equals(device.getAddress())) continue;
            if (found != null) return null; // several renderers can share an IP
            found = device;
        }
        return found;
    }
}
