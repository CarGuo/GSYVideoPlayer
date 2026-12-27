package gsy.test.coverage;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Bootstrap-only sink shared by the test runner and all Robolectric sandbox loaders. */
public final class Recorder {
    private static final Set<String> calls = shared();

    // Robolectric can define another copy from the parent's class resources,
    // bypassing normal bootstrap delegation. Resolve the sink once per sandbox.
    @SuppressWarnings("unchecked")
    public static Set<String> shared() {
        if (Recorder.class.getClassLoader() == null) {
            return calls == null ? ConcurrentHashMap.newKeySet() : calls;
        }
        try {
            Class<?> root = Class.forName(Recorder.class.getName(), true, null);
            return (Set<String>) root.getMethod("shared").invoke(null);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Cannot bind the shared method recorder", failure);
        }
    }

    private Recorder() {}

    public static void hit(String signature) {
        calls.add(signature);
    }

    public static Set<String> snapshot() {
        return new java.util.TreeSet<>(calls);
    }
}
