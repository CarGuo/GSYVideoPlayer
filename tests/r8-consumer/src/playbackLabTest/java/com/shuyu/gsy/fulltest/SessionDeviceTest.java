package com.shuyu.gsy.fulltest;

import android.app.Activity;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.content.Context;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.util.Log;

import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;

import java.io.BufferedReader;
import java.io.FileDescriptor;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.Assert.*;

/**
 * 17.0.0. Verify a minified app without referring to optimized SDK types from instrumentation.
 * Each engine gets a separate JUnit result, including on devices where another engine fails.
 */
public final class SessionDeviceTest {
    private static final String ACTIVITY = "com.shuyu.gsy.fulltest.SessionLabActivity";

    @Test(timeout = 40000L) public void ijkSession() throws Exception { exercise(0, "ijk"); }
    @Test(timeout = 40000L) public void media3Session() throws Exception { exercise(1, "media3"); }
    @Test(timeout = 40000L) public void systemSession() throws Exception { exercise(2, "system"); }

    private static void exercise(int engine, String name) throws Exception {
        Instrumentation runner = InstrumentationRegistry.getInstrumentation();
        Context app = runner.getTargetContext();
        int id = new SecureRandom().nextInt(Integer.MAX_VALUE - 1) + 1;
        String launch = "am start -W -n " + app.getPackageName() + "/" + ACTIVITY
            + " --ei engine " + engine + " --ei run " + id;
        Instrumentation.ActivityMonitor monitor = runner.addMonitor(ACTIVITY, null, false);
        Activity activity = null;
        long start = SystemClock.elapsedRealtime();
        try {
            UiAutomation automation = runner.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
            try (BufferedReader response = new BufferedReader(new InputStreamReader(
                    new ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(launch)),
                    StandardCharsets.UTF_8))) {
                boolean launched = false;
                for (String line; (line = response.readLine()) != null;) {
                    if ("Status: ok".equals(line.trim())) launched = true;
                }
                assertTrue("Launch rejected: " + name, launched);
            }
            activity = monitor.waitForActivityWithTimeout(10000L);
            assertNotNull("Session lab not started", activity);
            assertEquals(id, activity.getIntent().getIntExtra("run", 0));
            assertEquals(engine, activity.getIntent().getIntExtra("engine", -1));
            String prefix = "GSY17Check " + id + " " + name + " tracks ";
            String previous = "";
            while (SystemClock.elapsedRealtime() - start < 35000L) {
                Thread.sleep(150);
                String text = read(runner, activity);
                assertTrue("Session receipt was replaced", text.startsWith(previous));
                if (text.equals(previous)) continue;
                String added = text.substring(previous.length());
                previous = text;
                for (String line : added.split("\n")) {
                    assertTrue("Unexpected run or backend: " + line, line.startsWith(prefix));
                    Log.i("GSYDeviceTest", line);
                    System.out.println(line);
                    if (line.startsWith(prefix + "FAIL ")) fail(line);
                }
                if (text.contains(prefix + "PASS ")) {
                    verify(text.replace(prefix, ""));
                    return;
                }
            }
            fail("Session timeout: " + name + "\n" + previous);
        } finally {
            runner.removeMonitor(monitor);
            if (activity != null) runner.runOnMainSync(activity::finish);
        }
    }

    private static String read(Instrumentation runner, Activity activity) {
        StringWriter out = new StringWriter();
        runner.runOnMainSync(() -> activity.dump("", FileDescriptor.out, new PrintWriter(out),
            new String[] {"--gsy-results"}));
        return out.toString();
    }

    private static void verify(String receipt) {
        String[] rows = receipt.split("\n");
        int i = 0;
        assertEquals("BEGIN", rows[i++]);
        long first = image(rows[i++]);
        assertEquals("AUDIO available=2 selected=1", rows[i++]);
        Matcher frame = match(rows[i++], "FRAME ms=[0-9]+ tracks=([0-9]+) size=([0-9]+)x([0-9]+)");
        assertTrue(number(frame, 1) >= 2 && number(frame, 2) > number(frame, 3) && number(frame, 3) > 0);
        assertEquals("CHANGED audio", rows[i++]);
        assertTrue(number(match(rows[i++], "PROGRESS delta=([0-9]+)"), 1) >= 400);
        assertTrue(number(match(rows[i++], "PAUSED drift=([0-9]+)"), 1) <= 300);
        assertTrue(Math.abs(number(match(rows[i++], "SEEK target=6000 position=([0-9]+)"), 1) - 6000) < 750);
        Matcher rate = match(rows[i++], "RATE elapsed=([0-9]+) delta=([0-9]+)");
        long elapsed = number(rate, 1), delta = number(rate, 2);
        assertTrue("Expected measured 1.5x playback", elapsed >= 1500 && delta * 10 >= elapsed * 12
            && delta * 10 <= elapsed * 18);
        assertEquals("PRELOADED index=1", rows[i++]);
        long second = image(rows[i++]);
        assertTrue("Stale output after playlist change", second > first);
        match(rows[i++], "SWITCH ms=[0-9]+ warm=true");
        assertTrue(number(match(rows[i++], "STOPPED elapsed=([0-9]+)"), 1) >= 600);
        assertTrue("Stale output after replay", image(rows[i++]) > second);
        assertTrue(number(match(rows[i++], "REPLAY index=1 position=([0-9]+)"), 1) > 350);
        assertEquals("CLOSED", rows[i++]);
        match(rows[i++], "PASS transitions=9 first=[0-9]+");
        assertEquals("Unexpected trailing rows", rows.length, i);
    }

    private static long image(String row) {
        Matcher image = match(row, "PIXELS selection=([0-9]+) nonBlack=([0-9]+)");
        assertTrue(number(image, 2) > 0);
        return number(image, 1);
    }

    private static Matcher match(String row, String expected) {
        Matcher found = Pattern.compile(expected).matcher(row);
        assertTrue("Expected " + expected + " but saw " + row, found.matches());
        return found;
    }

    private static long number(Matcher fields, int index) { return Long.parseLong(fields.group(index)); }
}
