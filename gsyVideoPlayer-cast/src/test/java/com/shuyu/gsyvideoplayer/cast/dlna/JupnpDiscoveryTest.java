package com.shuyu.gsyvideoplayer.cast.dlna;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.IBinder;
import android.os.Looper;

import com.shuyu.gsyvideoplayer.cast.CastCapability;
import com.shuyu.gsyvideoplayer.cast.CastDevice;
import com.shuyu.gsyvideoplayer.cast.CastProvider;
import com.shuyu.gsyvideoplayer.cast.CastSession;

import org.jupnp.UpnpService;
import org.jupnp.android.AndroidUpnpService;
import org.jupnp.controlpoint.ControlPoint;
import org.jupnp.registry.Registry;
import org.jupnp.registry.RegistryListener;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.lang.reflect.Proxy;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** 16.0.0: service, registry, worker and main can each outlive the discovery that produced them. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, manifest = Config.NONE)
@LooperMode(LooperMode.Mode.PAUSED)
public class JupnpDiscoveryTest {
    private final List<String> received = new ArrayList<>();
    private final ArrayDeque<Runnable> worker = new ArrayDeque<>();
    private final List<ServiceConnection> connections = new ArrayList<>();
    private final List<ServiceConnection> unbound = new ArrayList<>();
    private final List<RegistryListener> subscriptions = new ArrayList<>();
    private final List<RegistryListener> removed = new ArrayList<>();
    private boolean canBind = true;

    private Context context() {
        return new ContextWrapper(RuntimeEnvironment.getApplication()) {
            @Override public Context getApplicationContext() { return this; }
            @Override public boolean bindService(Intent intent, ServiceConnection conn, int flags) {
                connections.add(conn);
                return canBind;
            }
            @Override public void unbindService(ServiceConnection conn) { unbound.add(conn); }
        };
    }

    private IBinder service() {
        ClassLoader cl = getClass().getClassLoader();
        Registry registry = (Registry) Proxy.newProxyInstance(cl, new Class[]{Registry.class}, (p, m, args) -> {
            switch (m.getName()) {
                case "addListener": subscriptions.add((RegistryListener) args[0]); break;
                case "removeListener": removed.add((RegistryListener) args[0]); break;
                case "getDevices": return Collections.emptyList();
            }
            return null;
        });
        UpnpService stack = (UpnpService) Proxy.newProxyInstance(cl, new Class[]{UpnpService.class}, (p, m, args) -> null);
        ControlPoint control = (ControlPoint) Proxy.newProxyInstance(cl, new Class[]{ControlPoint.class}, (p, m, args) -> null);
        return (IBinder) Proxy.newProxyInstance(cl, new Class[]{IBinder.class, AndroidUpnpService.class},
                (p, m, args) -> {
                    switch (m.getName()) {
                        case "get": return stack;
                        case "getRegistry": return registry;
                        case "getControlPoint": return control;
                        default: return null;
                    }
                });
    }

    private CastProvider.DiscoveryListener observer(String id) {
        return new CastProvider.DiscoveryListener() {
            @Override public void onDeviceListChanged(List<CastDevice> devices) { received.add(id + " list"); }
            @Override public void onError(Throwable error) { received.add(id + " " + error.getMessage()); }
        };
    }

    private void runWorker() { while (!worker.isEmpty()) worker.remove().run(); }

    @Test public void queuedBindFailureDoesNotReachReplacement() {
        JupnpDlnaProvider provider = new JupnpDlnaProvider(worker::add);
        canBind = false;
        provider.startDiscovery(context(), observer("A"));
        provider.stopDiscovery();
        canBind = true;
        provider.startDiscovery(context(), observer("B"));
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(received.isEmpty());
        provider.stopDiscovery();
        runWorker();
    }

    @Test public void lateBinderAndOldRegistryNeverPublishIntoNewGeneration() {
        JupnpDlnaProvider provider = new JupnpDlnaProvider(worker::add);
        provider.startDiscovery(context(), observer("A"));
        ServiceConnection a = connections.get(0);
        a.onServiceConnected(null, service());
        runWorker();
        RegistryListener stale = subscriptions.get(0);
        stale.remoteDeviceDiscoveryFailed(null, null, new Exception("queued"));
        provider.stopDiscovery();
        provider.startDiscovery(context(), observer("B"));
        ServiceConnection b = connections.get(1);
        a.onServiceConnected(null, service());
        b.onServiceConnected(null, service());
        runWorker();
        stale.remoteDeviceDiscoveryFailed(null, null, new Exception("late"));
        assertEquals(Arrays.asList(a), unbound);
        assertEquals(Arrays.asList(stale), removed);
        assertEquals(2, subscriptions.size());
        subscriptions.get(1).remoteDeviceDiscoveryFailed(null, null, new Exception("live"));
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(Arrays.asList("B list", "B live"), received);
        b.onServiceDisconnected(null);
        b.onServiceConnected(null, service());
        runWorker();
        subscriptions.get(1).remoteDeviceDiscoveryFailed(null, null, new Exception("old connection"));
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(Arrays.asList("B list", "B live", "B list"), received);
        provider.stopDiscovery();
        runWorker();
        assertEquals(subscriptions, removed);
        assertEquals(connections, unbound);
    }

    @Test public void revokedWorkerCannotStartAndSubscribeAfterStop() {
        JupnpDlnaProvider provider = new JupnpDlnaProvider(worker::add);
        provider.startDiscovery(context(), observer("A"));
        connections.get(0).onServiceConnected(null, service());
        provider.stopDiscovery();
        runWorker();
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(received.isEmpty());
        assertTrue(subscriptions.isEmpty());
        assertEquals(connections, unbound);
    }

    @Test public void staleActivityCannotUnregisterOrDisconnectNewController() {
        CastCapability cap = CastCapability.getInstance();
        class Provider implements CastProvider {
            DiscoveryListener observer;
            int releases;
            @Override public String getProtocol() { return "test"; }
            @Override public void startDiscovery(Context context, DiscoveryListener listener) { observer = listener; }
            @Override public void stopDiscovery() {}
            @Override public CastSession connect(CastDevice device, ConnectCallback callback) {
                CastSession session = (CastSession) Proxy.newProxyInstance(getClass().getClassLoader(),
                        new Class[]{CastSession.class}, (p, m, args) -> {
                            if (m.getName().equals("release")) releases++;
                            return null;
                        });
                callback.onConnected(session);
                return session;
            }
        }
        Provider a = new Provider();
        Provider b = new Provider();
        CastDevice device = new CastDevice("1", "tv", "localhost", 0, "test", null);
        try {
            cap.registerProvider(a);
            cap.startDiscovery(context());
            a.observer.onDeviceListChanged(Collections.singletonList(device));
            assertTrue(cap.getAvailableDevices().contains(device));
            cap.stopDiscovery();
            assertTrue(cap.getAvailableDevices().isEmpty());
            cap.connect(device, null);
            CastSession old = cap.getActiveSession();
            cap.registerProvider(b);
            cap.startDiscovery(context());
            cap.connect(device, null);
            CastSession current = cap.getActiveSession();
            assertNotNull(current);
            cap.unregisterProviderIfCurrent(a);
            assertFalse(cap.disconnectIfActive(old));
            assertSame(current, cap.getActiveSession());
            assertEquals(1, a.releases);
            assertEquals(0, b.releases);
            assertTrue(cap.disconnectIfActive(current));
            assertEquals(1, b.releases);
        } finally {
            cap.unregisterProvider("test");
        }
    }
}
