package com.shuyu.gsy.fulltest;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.os.SystemClock;

import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;

import java.io.FileDescriptor;
import java.io.PrintWriter;
import java.io.StringWriter;

import static org.junit.Assert.assertEquals;

/** 17.0.0. Only Android framework types cross the R8 and test APK boundary. */
public final class RenderDeviceTest {
    @Test(timeout = 65000L) public void realShadersFramesAndEglLifecycle() throws Exception {
        Instrumentation runner = InstrumentationRegistry.getInstrumentation();
        Intent intent = new Intent().setClassName(runner.getTargetContext(),
                "com.shuyu.gsy.fulltest.RenderLabActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        Activity host = runner.startActivitySync(intent);
        try {
            long deadline = SystemClock.elapsedRealtime() + 55000;
            String result;
            do {
                StringWriter out = new StringWriter();
                runner.runOnMainSync(() -> host.dump("", FileDescriptor.out,
                        new PrintWriter(out), new String[]{"--gsy-render"}));
                result = out.toString();
                if (!result.startsWith("RUNNING")) break;
                Thread.sleep(100);
            } while (SystemClock.elapsedRealtime() < deadline);
            assertEquals("PASS EGL framebuffer shaders readback filters multipass", result);
        } finally {
            runner.runOnMainSync(host::finish);
        }
    }
}
