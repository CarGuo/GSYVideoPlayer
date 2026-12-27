package gsy.test.coverage;

import android.util.Log;
import java.util.HashSet;
import java.util.Set;

/** 17.0.0. Debug playback lab only. Avoid Android burst throttling on GL and RTMP loops. */
public final class DeviceRecorder {
    private static final Set<String> hits = new HashSet<>();
    private DeviceRecorder() {}
    public static synchronized void hit(String descriptor) {
        if (hits.add(descriptor)) Log.i("GSYMethod", descriptor);
    }
}
