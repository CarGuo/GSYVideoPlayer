package com.shuyu.gsy.fulltest;

import android.app.Activity;
import android.os.Bundle;
import android.widget.FrameLayout;

import java.io.FileDescriptor;
import java.io.PrintWriter;

/** 17.0.0. Feed a real OES queue with a known color, then read pixels back through the SDK. */
public final class RenderLabActivity extends Activity {
    private RenderProbe probe;
    private Thread worker;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        FrameLayout container = new FrameLayout(this);
        setContentView(container);
        probe = new RenderProbe(container, getIntent().getIntExtra("run", 0));
        worker = new Thread(probe, "GSYRenderLab");
        worker.start();
    }

    @Override protected void onDestroy() {
        worker.interrupt();
        super.onDestroy();
    }

    @Override public void dump(String prefix, FileDescriptor fd, PrintWriter out, String[] args) {
        if (args != null && args.length == 1 && "--gsy-render".equals(args[0])) out.print(probe.status);
        else super.dump(prefix, fd, out, args);
    }
}
