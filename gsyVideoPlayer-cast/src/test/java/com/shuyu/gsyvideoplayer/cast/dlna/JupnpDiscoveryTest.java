package com.shuyu.gsyvideoplayer.cast.dlna;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.IBinder;
import android.os.Looper;

import com.shuyu.gsyvideoplayer.cast.CastDevice;
import com.shuyu.gsyvideoplayer.cast.CastProvider;

import com.shuyu.gsyvideoplayer.cast.CastSession;
import com.shuyu.gsyvideoplayer.cast.CastState;

import org.jupnp.UpnpService;
import org.jupnp.model.meta.DeviceDetails;
import org.jupnp.model.meta.RemoteDevice;
import org.jupnp.model.meta.RemoteDeviceIdentity;
import org.jupnp.model.meta.RemoteService;
import org.jupnp.model.types.UDADeviceType;
import org.jupnp.model.types.UDAServiceId;
import org.jupnp.model.types.UDAServiceType;
import org.jupnp.model.types.UDN;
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
import java.net.InetAddress;
import java.net.URI;
import java.net.URL;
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
                assertEquals(JupnpDiscoveryService.class.getName(), intent.getComponent().getClassName());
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

    // 17.0.0. Feed a real jUPnP descriptor through discovery, then connect and lose the binder.
    @Test public void publishedProviderMapsDeviceIdentityAndRejectsAStaleConnection() throws Exception {
        List<CastSession> successful = new ArrayList<>();
        List<Throwable> failures = new ArrayList<>();
        CastProvider.ConnectCallback callback = new CastProvider.ConnectCallback() {
            @Override public void onConnected(CastSession session) { successful.add(session); }
            @Override public void onError(Throwable error) { failures.add(error); }
        };
        CastProvider unboundProvider = new JupnpDlnaProvider();
        assertEquals("dlna", unboundProvider.getProtocol());
        assertNull(unboundProvider.connect(null, callback));
        assertTrue(failures.isEmpty());
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("Missing DLNA renderer", failures.get(0).getMessage());

        CastProvider provider = new JupnpDlnaProvider(worker::add);
        List<List<CastDevice>> snapshots = new ArrayList<>();
        provider.startDiscovery(context(), new CastProvider.DiscoveryListener() {
            @Override public void onDeviceListChanged(List<CastDevice> devices) { snapshots.add(devices); }
            @Override public void onError(Throwable error) { failures.add(error); }
        });
        ServiceConnection binder = connections.get(0);
        binder.onServiceConnected(null, service());
        runWorker();
        RemoteDevice renderer = new RemoteDevice(new RemoteDeviceIdentity(new UDN("room-1"), 1800,
                new URL("http://127.0.0.1:8079/device.xml"), null, InetAddress.getLoopbackAddress()),
                new UDADeviceType("MediaRenderer"), new DeviceDetails("TV"),
                new RemoteService(new UDAServiceType("AVTransport"), new UDAServiceId("AVTransport"),
                        URI.create("/service.xml"), URI.create("/control"), URI.create("/events")));
        subscriptions.get(0).remoteDeviceAdded(null, renderer);
        runWorker();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(2, snapshots.size());
        assertTrue(snapshots.get(0).isEmpty());
        CastDevice tv = snapshots.get(1).get(0);
        assertSame(renderer, tv.getRaw());
        assertEquals("TV", tv.getName());
        assertEquals("room-1", tv.getId());
        assertEquals("127.0.0.1", tv.getAddress());
        assertEquals(8079, tv.getPort());
        assertEquals(provider.getProtocol(), tv.getProtocol());
        assertEquals("CastDevice{dlna:TV@127.0.0.1:8079}", tv.toString());
        CastDevice moved = new CastDevice("room-1", "Renamed", "127.0.0.2", 80, "dlna", null);
        assertEquals(tv, moved);
        assertEquals(tv.hashCode(), moved.hashCode());
        assertNotEquals(tv, new CastDevice("room-1", "TV", "127.0.0.1", 8079, "other", renderer));
        CastSession session = provider.connect(tv, callback);
        assertNotNull(session);
        try {
            assertTrue(successful.isEmpty());
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals(Collections.singletonList(session), successful);
            assertEquals(CastState.IDLE, session.getState());
            assertEquals(0, session.getPositionMs());
            assertEquals(0, session.getDurationMs());
            assertNotNull(provider.connect(tv, callback));
            binder.onServiceDisconnected(null);
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals(1, successful.size());
            assertEquals("UPnP service disconnected", failures.get(1).getMessage());
            assertNull(provider.connect(tv, callback));
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals("UPnP service not bound", failures.get(2).getMessage());
            assertEquals(3, failures.size());
        } finally {
            session.release();
            provider.stopDiscovery();
            runWorker();
        }
        assertEquals(subscriptions, removed);
        assertEquals(connections, unbound);
    }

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

    // 17.0.0. Concurrent activity ownership is exercised by CastRouteTest on two controllers.
}
