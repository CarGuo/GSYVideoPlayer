package com.shuyu.gsy.sessioncheck;

import android.os.Bundle;

/** 17.0.0. The isolated APK provides just one Backend and its own loopback fixtures. */
public final class CheckActivity extends SessionProbeActivity {
    private UdpFixture fixture;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        String scenario = getIntent().getStringExtra("scenario");
        if (scenario == null) scenario = "local";
        String base = "http://127.0.0.1:18747/";
        String url;
        boolean live = false;
        switch (scenario) {
            case "mp4": case "cancel": url = base + "test.mp4"; break;
            case "offline": case "cache":
                url = base + "test.mp4?trial=" + run;
                break;
            case "redirect": url = base + "redirect.mp4"; break;
            case "hls": url = base + "hls/index.m3u8"; break;
            case "live": live = true; url = base + "live/index.m3u8"; break;
            case "rtsp_udp":
                live = true;
                try { fixture = new UdpFixture(this); }
                catch (java.io.IOException failure) { recordFixtureError(Backend.NAME, scenario); finish(); return; }
                url = fixture.url();
                break;
            case "tracks": url = local(R.raw.dual_audio_test); break;
            case "rtsp": live = true; url = "rtsp://127.0.0.1:18745/live"; break;
            case "rtmp": live = true; url = "rtmp://127.0.0.1:18746/live/test"; break;
            case "dash": url = base + "dash/index.mpd"; break;
            case "local": url = local(R.raw.test4); break;
            default: finish(); return;
        }
        startProbe(Backend.NAME, Backend::create, scenario, url, R.raw.test, live, false);
    }

    @Override protected void onProbeClosed() {
        if (fixture != null) { fixture.close(); fixture = null; }
    }
}
