package com.shuyu.gsy.fulltest;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.content.Context;
import android.os.ParcelFileDescriptor;
import android.os.Build;
import android.os.Process;
import android.os.SystemClock;
import android.system.Os;
import android.system.OsConstants;
import android.util.Log;

import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.Assert.*;

/** 16.0.0: exercise the installed R8 application using only its two local fixture modes. */
public final class PlaybackDeviceTest {
    private static final String ACTIVITY = "com.shuyu.gsy.fulltest.LabActivity";
    private static final int SWITCH_SECONDS = 24;
    private static final int SAMPLES = 2;
    private static final Pattern SAMPLE = Pattern.compile("SAMPLE engine=(\\d+) index=(\\d+) prepare=(\\d+)"
            + " render=(-?\\d+) first=(\\d+) seekEvent=(-?\\d+) seekFrame=(\\d+) position=(\\d+) frames=(\\d+)");
    private static final Pattern SWITCH = Pattern.compile("SWITCH sample=(\\d+) engine=(\\d+) position=(\\d+)"
            + " video=(\\d+)x(\\d+) fullUpdates=(\\d+) backUpdates=(\\d+) maxGap=\\d+");
    private static final Pattern PASS = Pattern.compile("PASS all elapsed=(\\d+) samples=(\\d+)");
    private static final String MEMORY = " pssKB=\\d+ nativeKB=\\d+ fd=-?\\d+ threads=-?\\d+";
    private final SecureRandom random = new SecureRandom();

    @Test(timeout = 240_000L)
    public void localPlaybackAndFullscreenHandoff() throws Exception {
        Instrumentation runner = InstrumentationRegistry.getInstrumentation();
        Context app = runner.getTargetContext();
        ActivityManager manager = app.getSystemService(ActivityManager.class);
        ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
        manager.getMemoryInfo(memory);
        long pageBytes = Os.sysconf(OsConstants._SC_PAGESIZE);
        assertTrue("Cannot determine page size", pageBytes > 0);
        report("DEVICE api=" + Build.VERSION.SDK_INT + " abis=" + Arrays.toString(Build.SUPPORTED_ABIS)
                + " process64=" + Process.is64Bit() + " pageBytes=" + pageBytes
                + " lowRam=" + manager.isLowRamDevice() + " lowMemory=" + memory.lowMemory);
        for (int engine = 0; engine < 3; engine++) runLocal(runner, app, engine, false);
        int switches = runLocal(runner, app, 0, true);
        report("PASS engines=3 benchSamples=" + (3 * SAMPLES) + " switches=" + switches
                + " switchSeconds=" + SWITCH_SECONDS + " drainSeconds=30");
    }

    private int runLocal(Instrumentation runner, Context app, int engine, boolean switching) throws Exception {
        // Never forward runner arguments, file paths or URLs into the network-capable lab.
        String mode = switching ? "switch" : "bench";
        int count = switching ? 1 : SAMPLES;
        int id = random.nextInt(Integer.MAX_VALUE - 1) + 1;
        // 16.0.0: launch as a test operator, as the local adb runner does. App
        // launches from a background instrumentation process can be rejected by OEMs.
        String launch = "am start -W -n " + app.getPackageName() + "/" + ACTIVITY
                + " --es mode " + mode + " --ei engine " + engine + " --ei run " + id
                + " --ei seconds " + SWITCH_SECONDS + " --ei count " + count;
        File measurement = new File(app.getCacheDir(), "measurement.txt");
        Instrumentation.ActivityMonitor monitor = runner.addMonitor(ACTIVITY, null, false);
        Activity activity = null;
        long start = SystemClock.elapsedRealtime();
        long deadline = start + (switching ? 95_000L : 40_000L);
        try {
            UiAutomation automation = runner.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
            try (BufferedReader response = new BufferedReader(new InputStreamReader(
                    new ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(launch)),
                    StandardCharsets.UTF_8))) {
                boolean started = false;
                for (String line; (line = response.readLine()) != null;) {
                    if ("Status: ok".equals(line.trim())) started = true;
                }
                assertTrue("Activity manager did not confirm launch", started);
            }
            activity = monitor.waitForActivityWithTimeout(15_000L);
            assertNotNull("Lab activity did not start", activity);
            assertEquals(id, activity.getIntent().getIntExtra("run", 0));
            String previous = "";
            while (SystemClock.elapsedRealtime() < deadline) {
                Thread.sleep(200);
                String text = read(measurement);
                // The previous run's file survives until the first asynchronous BEGIN write.
                if (previous.isEmpty() && !text.startsWith(id + " ")) continue;
                assertTrue("Measurement replaced or truncated", text.startsWith(previous));
                if (!text.endsWith("\n")) continue;
                if (text.equals(previous)) continue;
                previous = text;
                if (!text.contains(" FAIL ") && !text.contains(" PASS all ")) continue;
                return verify(text, id, start, mode, engine, count, switching);
            }
            throw new AssertionError("Timeout " + mode + " engine=" + engine + " run=" + id);
        } finally {
            runner.removeMonitor(monitor);
            if (activity != null) activity.runOnUiThread(activity::finish);
        }
    }

    private static String read(File file) throws Exception {
        if (!file.exists()) return "";
        StringBuilder text = new StringBuilder();
        try (InputStreamReader reader = new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8)) {
            char[] buffer = new char[2048];
            int n;
            while ((n = reader.read(buffer)) != -1) text.append(buffer, 0, n);
        }
        return text.toString();
    }

    private static int verify(String text, int id, long start, String mode, int engine, int count,
                              boolean switching) {
        String[] lines = text.split("\n", -1);
        long last = start, begin = 0, lastSwitch = 0;
        int samples = 0;
        int drains = 0;
        boolean playing = false;
        for (int i = 0; i < lines.length - 1; i++) {
            String[] fields = lines[i].split(" ", 4);
            assertEquals("Malformed row", 4, fields.length);
            assertEquals("Run changed", String.valueOf(id), fields[0]);
            assertEquals("Process changed", String.valueOf(Process.myPid()), fields[1]);
            long timestamp = Long.parseLong(fields[2]);
            assertTrue("Stale or reordered measurement", timestamp >= last && timestamp <= SystemClock.elapsedRealtime());
            last = timestamp;
            String event = fields[3];
            if (event.startsWith("FAIL ")) fail(event);
            if (i == 0) {
                begin = timestamp;
                assertEquals("BEGIN mode=" + mode + " engine=" + engine + " seconds=" + SWITCH_SECONDS
                        + " count=" + count + " videoOnly=false", event);
            } else if (event.startsWith("PASS all ")) {
                assertEquals("Unexpected trailing rows", lines.length - 2, i);
                Matcher pass = match(PASS, event);
                assertEquals(samples, number(pass, 2));
                assertFalse("Missing fullscreen return", playing);
                if (switching) {
                    assertTrue("Not all engines switched", samples >= 3);
                    assertTrue("Short switch run", lastSwitch - begin >= SWITCH_SECONDS * 1000L);
                    assertTrue("Short release check", timestamp - lastSwitch >= 30_000L);
                    assertTrue("Missing active time", number(pass, 1) >= SWITCH_SECONDS * 1000L + 30_000L);
                    assertEquals("Missing release checks", 2, drains);
                } else {
                    assertEquals(count, samples);
                }
                report("OK " + mode + " engine=" + engine + " " + event);
                return samples;
            } else if (!switching) {
                Matcher sample = match(SAMPLE, event);
                assertEquals(engine, number(sample, 1));
                assertEquals(samples++, number(sample, 2));
                // Media3 may omit the rendering event. The lab requires a non-black
                // TextureView update before and after a jump beyond natural progression.
                assertTrue(number(sample, 4) >= (engine == 1 ? -1 : 0));
                assertTrue(number(sample, 6) >= -1);
                long position = number(sample, 8);
                assertTrue(position >= 6050 && position - 180 > number(sample, 7) + 1000);
                assertTrue(number(sample, 9) > 4);
                report(event);
            } else if (event.startsWith("DRAIN ")) {
                assertFalse(playing);
                assertTrue(drains < 2 && samples > 0);
                assertTrue(event, event.matches("DRAIN seconds=" + (drains == 0 ? 1 : 30) + MEMORY));
                assertTrue("Early release check", timestamp - lastSwitch >= (drains == 0 ? 1000L : 30_000L));
                drains++;
            } else {
                assertEquals("Playback after release", 0, drains);
                int expected = (engine + samples) % 3;
                if (event.startsWith("HEALTH ")) {
                    assertTrue(samples > 0 && !playing);
                    assertTrue(event, event.matches("HEALTH elapsed=\\d+ position=\\d+ loops=0 frames=\\d+"
                            + " maxGap=\\d+ sample=" + samples + " engine=" + ((expected + 2) % 3) + MEMORY));
                } else if (!playing) {
                    assertTrue(event, event.matches("PLAY engine=" + expected + " first=\\d+"));
                    playing = true;
                } else {
                    Matcher move = match(SWITCH, event);
                    assertEquals(samples + 1, number(move, 1));
                    assertEquals(expected, number(move, 2));
                    assertTrue(number(move, 3) > 800);
                    long width = number(move, 4), height = number(move, 5);
                    assertTrue(width > 0 && height > 0 && (samples % 2 == 0 ? width > height : height > width));
                    assertTrue(number(move, 6) >= 2 && number(move, 7) >= 2);
                    lastSwitch = timestamp;
                    playing = false;
                    samples++;
                }
            }
        }
        throw new AssertionError("Missing terminal result");
    }

    private static Matcher match(Pattern expected, String row) {
        Matcher matcher = expected.matcher(row);
        assertTrue("Unexpected event: " + row, matcher.matches());
        return matcher;
    }

    private static long number(Matcher row, int field) { return Long.parseLong(row.group(field)); }

    private static void report(String message) {
        Log.i("GSYDeviceTest", message);
        System.out.println(message);
    }
}
