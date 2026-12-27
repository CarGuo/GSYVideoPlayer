package com.shuyu.gsyvideoplayer.cast;

import android.content.Context;
import android.os.Looper;

import com.shuyu.gsyvideoplayer.GSYVideoManager;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** 17.0.0. Provider, discovery, connection and session lifetimes are independent. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class CastCapabilityContractTest {
    private static final class Provider implements CastProvider {
        final String protocol;
        DiscoveryListener discovery;
        ConnectCallback connection;
        int stops;
        Provider(String protocol) { this.protocol = protocol; }
        @Override public String getProtocol() { return protocol; }
        @Override public void startDiscovery(Context context, DiscoveryListener listener) { discovery = listener; }
        @Override public void stopDiscovery() { stops++; }
        @Override public CastSession connect(CastDevice device, ConnectCallback callback) {
            assertEquals(protocol, device.getProtocol());
            connection = callback;
            return null; // No session until the handshake completes.
        }
    }

    private static final class Session implements CastSession {
        SessionListener relay;
        int releases;
        @Override public void addListener(SessionListener value) { relay = value; }
        @Override public void removeListener(SessionListener value) { assertSame(relay, value); relay = null; }
        @Override public void release() { assertNull(relay); releases++; }
        @Override public void setMediaItem(CastMediaInfo media) { throw new AssertionError(); }
        @Override public void play() { throw new AssertionError(); }
        @Override public void pause() { throw new AssertionError(); }
        @Override public void seekTo(long ms) { throw new AssertionError(); }
        @Override public void stop() { throw new AssertionError(); }
        @Override public void setVolume(float volume) { throw new AssertionError(); }
        @Override public CastState getState() { return CastState.IDLE; }
        @Override public long getPositionMs() { return 0; }
        @Override public long getDurationMs() { return 0; }
    }

    private final CastCapability capability = GSYVideoManager.instance().getCastCapability();
    private final List<List<CastDevice>> snapshots = new ArrayList<>();
    private final List<Throwable> errors = new ArrayList<>();
    private final List<CastSession> sources = new ArrayList<>();
    private final List<CastState> states = new ArrayList<>();
    private final List<Looper> threads = new ArrayList<>();
    private final List<CastSession> connected = new ArrayList<>();
    private final List<Throwable> rejected = new ArrayList<>();
    private final Context app = RuntimeEnvironment.getApplication();
    private final Provider primary = new Provider("dlna");
    private final Provider other = new Provider("other");
    private final CastDevice tv = new CastDevice("1", "TV", "127.0.0.1", 80, "dlna", null);
    private final CastDevice wall = new CastDevice("1", "Wall", "127.0.0.2", 80, "other", null);
    private final CastListener events = new CastListener() {
        @Override public void onDeviceListChanged(List<CastDevice> devices) { snapshots.add(devices); }
        @Override public void onSessionStateChanged(CastSession sender, CastState state) {
            sources.add(sender);
            states.add(state);
        }
        @Override public void onError(Throwable error) { errors.add(error); }
    };
    private final CastProvider.ConnectCallback callback = new CastProvider.ConnectCallback() {
        @Override public void onConnected(CastSession session) {
            connected.add(session);
            threads.add(Looper.myLooper());
        }
        @Override public void onError(Throwable error) {
            rejected.add(error);
            threads.add(Looper.myLooper());
        }
    };

    @Before public void register() {
        assertSame(CastCapability.getInstance(), capability);
        capability.registerProvider(primary);
        capability.addListener(events);
        capability.addListener(events);
    }

    @After public void clean() {
        capability.removeListener(events);
        capability.disconnect();
        capability.unregisterProvider("dlna");
        capability.unregisterProvider("other");
    }

    @Test public void discoverySnapshotsSurviveProviderMutationAndRejectLateRounds() {
        capability.registerProvider(other);
        capability.startDiscovery(app);
        CastProvider.DiscoveryListener stale = primary.discovery;
        List<CastDevice> input = new ArrayList<>(Collections.singletonList(tv));
        stale.onDeviceListChanged(input);
        input.clear();
        other.discovery.onDeviceListChanged(Collections.singletonList(wall));
        assertEquals(2, snapshots.size());
        assertEquals(Collections.singletonList(tv), snapshots.get(0));
        assertEquals(Arrays.asList(tv, wall), capability.getAvailableDevices());
        assertThrows(UnsupportedOperationException.class, () -> snapshots.get(1).clear());
        capability.startDiscovery(app);
        stale.onDeviceListChanged(Collections.singletonList(wall));
        stale.onError(new IllegalStateException("late"));
        assertTrue(capability.getAvailableDevices().isEmpty());
        assertTrue(errors.isEmpty());
        Throwable failure = new IllegalStateException("current");
        primary.discovery.onError(failure);
        assertEquals(Collections.singletonList(failure), errors);
        primary.discovery.onDeviceListChanged(Collections.singletonList(tv));
        capability.stopDiscovery();
        assertTrue(capability.getAvailableDevices().isEmpty());
        assertTrue(snapshots.get(snapshots.size() - 1).isEmpty());
        assertEquals(1, primary.stops);
        assertEquals(1, other.stops);
        capability.removeListener(events);
        capability.startDiscovery(app);
        primary.discovery.onError(new IllegalStateException("unobserved"));
        assertEquals(1, errors.size());
    }

    @Test public void replacingProviderRetiresPendingConnectionsAndPreservesNewOwners() {
        capability.connect(tv, callback);
        Provider replacement = new Provider("dlna");
        capability.registerProvider(replacement);
        capability.unregisterProviderIfCurrent(primary);
        assertEquals(1, primary.stops);
        assertEquals(0, replacement.stops);
        capability.connect(tv, callback);
        Session stale = new Session();
        primary.connection.onConnected(stale);
        assertEquals(1, stale.releases);
        assertTrue(connected.isEmpty());
        Session current = new Session();
        replacement.connection.onConnected(current);
        replacement.connection.onConnected(current);
        replacement.connection.onError(new IllegalStateException("duplicate"));
        assertEquals(Collections.singletonList(current), connected);
        assertSame(current, capability.getActiveSession());
        assertTrue(rejected.isEmpty());
        assertFalse(capability.disconnectIfActive(stale));
        SessionListener relay = current.relay;
        relay.onStateChanged(CastState.PLAYING);
        Throwable live = new IllegalStateException("current");
        relay.onError(live);
        assertTrue(capability.disconnectIfActive(current));
        assertEquals(1, current.releases);
        assertNull(capability.getActiveSession());
        relay.onStateChanged(CastState.PAUSED);
        relay.onError(new IllegalStateException("retired"));
        assertEquals(Arrays.asList(CastState.PLAYING, CastState.IDLE), states);
        assertEquals(Arrays.asList(current, null), sources);
        assertEquals(Collections.singletonList(live), errors);
        capability.unregisterProviderIfCurrent(replacement);
        assertEquals(1, replacement.stops);
    }

    @Test public void invalidConnectRequestsStillDeliverErrorsOnTheMainThread() throws Exception {
        Thread worker = new Thread(() -> {
            capability.connect(null, callback);
            capability.connect(wall, callback);
        });
        worker.start();
        worker.join(3000);
        assertFalse(worker.isAlive());
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(2, rejected.size());
        assertTrue(rejected.get(0) instanceof IllegalArgumentException);
        assertTrue(rejected.get(1) instanceof IllegalStateException);
        assertEquals(Collections.singletonList(rejected.get(1)), errors);
        assertEquals(Arrays.asList(Looper.getMainLooper(), Looper.getMainLooper()), threads);
    }

    @Test public void callbacksFromAReplacedSessionCannotOverrideANewerConnection() throws Exception {
        capability.registerProvider(other);
        capability.connect(tv, callback);
        Session former = new Session();
        primary.connection.onConnected(former);
        SessionListener old = former.relay;
        Thread network = new Thread(() -> {
            old.onStateChanged(CastState.STOPPED);
            old.onError(new IllegalStateException("stale"));
        });
        network.start();
        network.join(3000);
        assertFalse(network.isAlive());
        capability.connect(wall, callback);
        Session current = new Session();
        other.connection.onConnected(current);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(1, former.releases);
        assertEquals(Arrays.asList(former, current), connected);
        assertTrue(errors.isEmpty());
        assertEquals(Collections.singletonList(CastState.IDLE), states);
        assertSame(current, capability.getActiveSession());
        capability.unregisterProvider("other");
        assertEquals(1, current.releases);
        assertNull(capability.getActiveSession());
    }

    @Test public void publishedRendererStateNamesRoundTrip() {
        String[] names = {"IDLE", "CONNECTING", "LOADING", "PLAYING", "PAUSED", "BUFFERING", "STOPPED", "ERROR"};
        CastState[] values = CastState.values();
        assertEquals(names.length, values.length);
        for (int i = 0; i < names.length; ++i) assertSame(values[i], CastState.valueOf(names[i]));
    }
}
