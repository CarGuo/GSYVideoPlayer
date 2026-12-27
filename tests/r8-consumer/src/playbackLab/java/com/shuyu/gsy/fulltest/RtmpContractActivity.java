package com.shuyu.gsy.fulltest;

import android.app.Activity;
import android.os.Bundle;
import android.util.Log;
import java.io.*;
import java.net.*;
import java.util.Arrays;
import io.antmedia.rtmp_client.RTMPMuxer;
import io.antmedia.rtmp_client.RtmpClient;

/** 17.0.0. A DUMP-only host with loopback endpoints. No external server or app media. */
public final class RtmpContractActivity extends Activity {
    private static final String TAG = "GSYRtmpContract";

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        int port = getIntent().getIntExtra("port", 0);
        int run = getIntent().getIntExtra("run", 0);
        if (port < 1024 || port > 65531) { finish(); return; }
        File folder = getCacheDir();
        new Thread(() -> {
            try {
                Log.i(TAG, "START " + run);
                verify(port, folder);
                LabResults.terminal(this, "RTMP", run, true);
                Log.i(TAG, "PASS " + run);
            } catch (Exception | LinkageError | AssertionError failure) {
                LabResults.terminal(this, "RTMP", run, false);
                Log.e(TAG, "FAIL " + run, failure);
            } finally { runOnUiThread(this::finish); }
        }, "GSY-RTMP-loopback").start();
    }

    private static void require(boolean ok,String reason) {
        if (!ok) throw new AssertionError(reason);
    }

    private static String stream(int port) { return "rtmp://127.0.0.1:" + port + "/live/test"; }

    private static void verify(int port,File folder) throws IOException {
        RtmpClient client = new RtmpClient();
        client.setSendTimeout(3500);
        client.setReceiveTimeout(3500);
        try {
            client.open(stream(port+4), false);
            throw new AssertionError("Unavailable origin accepted");
        } catch (RtmpClient.RtmpIOException expected) {
            require(expected.errorCode < 0 && expected.getMessage().contains(String.valueOf(expected.errorCode)),
                    "lost open error");
        } finally { client.close(); }
        client.open(stream(port), false);
        try {
            require(client.isConnected(), "read connection");
            byte[] bytes = new byte[8196];
            int count = client.read(bytes, 4, 8192);
            require(count >= 3 && bytes[3] == 0 && bytes[4]=='F' && bytes[5]=='L' && bytes[6]=='V', "FLV at offset");
            require(client.pause(true) && client.pause(false), "pause/resume");
        } finally { client.close(); }
        Log.i(TAG, "read + pause + resume");
        HttpURLConnection conn = (HttpURLConnection)new URL("http://127.0.0.1:"+(port+1)+"/fixture").openConnection();
        conn.setConnectTimeout(3000);
        conn.setReadTimeout(5000);
        try (DataInputStream data = new DataInputStream(new BufferedInputStream(conn.getInputStream()))) {
            byte[] flv = block(data);
            client.open(stream(port+2), true);
            try {
                require(client.isConnected(), "publish connection");
                // Keep the FLV header and first tag together. The remainder begins at a tag boundary.
                int tag = (flv[14]&255)*65536 + (flv[15]&255)*256 + (flv[16]&255);
                int boundary = 13 + 11 + tag + 4;
                require(client.write(Arrays.copyOf(flv,boundary)) >= 0, "header write");
                require(client.write(flv,boundary,flv.length-boundary) >= 0, "tag write");
            } finally { client.close(); }
            Log.i(TAG, "publish FLV");
            RTMPMuxer mux = new RTMPMuxer();
            File file = File.createTempFile("rtmp-test-", ".flv",folder);
            try {
                mux.file_open(file.getPath());
                try { mux.write_flv_header(true,true); }
                finally { mux.file_close(); }
                try (DataInputStream input = new DataInputStream(new FileInputStream(file))) {
                    require(input.readInt() == 0x464c5601 && input.readUnsignedByte()==5,"FLV flags");
                }
            } finally {
                if (!file.delete()) throw new IOException("fixture cleanup");
            }
            Log.i(TAG,"muxer header");
            int opened = mux.open(stream(port+3),data.readInt(),data.readInt());
            try {
                require(opened >= 0 && mux.isConnected(), "mux connection " + opened);
                int samples = data.readInt();
                int video=0, audio=0;
                for (int i=0;i<samples;i++) {
                    boolean isVideo = data.readBoolean();
                    int time = data.readInt();
                    byte[] packet = block(data);
                    if (isVideo) {
                        require(mux.writeVideo(packet,0,packet.length,time)>0,"NAL " + i);
                        video++;
                    } else {
                        require(mux.writeAudio(packet,0,packet.length,time)>0,"AAC " + i);
                        audio++;
                    }
                }
                require(video > 5 && audio > 5,"short media");
                Log.i(TAG,"muxer frames video=" + video + " audio=" + audio);
            } finally { require(mux.close()==0,"close"); }
            // RTMPMuxer is a publisher. Verify closed-read semantics and use RtmpClient above for playback.
            byte[] closed = {1,2,3};
            require(!mux.isConnected() && mux.read(closed,1,1)==0 && closed[1]==2,"closed read");
        } finally { conn.disconnect(); }
    }

    private static byte[] block(DataInputStream input) throws IOException {
        int bytes=input.readInt();
        if (bytes < 1 || bytes > 8*1024*1024) throw new IOException("invalid fixture block");
        byte[] output = new byte[bytes];
        input.readFully(output);
        return output;
    }
}
