package com.shuyu.gsyvideoplayer.cast.dlna;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;

import com.shuyu.gsyvideoplayer.cast.CastDevice;
import com.shuyu.gsyvideoplayer.cast.CastProvider;
import com.shuyu.gsyvideoplayer.cast.CastSession;

import org.jupnp.android.AndroidUpnpService;
import org.jupnp.android.AndroidUpnpServiceImpl;
import org.jupnp.model.message.header.STAllHeader;
import org.jupnp.model.meta.Device;
import org.jupnp.model.meta.RemoteDevice;
import org.jupnp.model.types.UDAServiceType;
import org.jupnp.registry.DefaultRegistryListener;
import org.jupnp.registry.Registry;

import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** DLNA renderer discovery through AndroidUpnpServiceImpl. */
public class JupnpDlnaProvider implements CastProvider {
    private static final String TAG = "JupnpDlnaProvider";
    public static final String PROTOCOL = "dlna";
    private static final UDAServiceType AV_TRANSPORT = new UDAServiceType("AVTransport");

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Executor worker;
    private volatile Discovery active;

    public JupnpDlnaProvider() {
        ThreadPoolExecutor serial = new ThreadPoolExecutor(1, 1, 30, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>());
        serial.allowCoreThreadTimeOut(true);
        worker = serial;
    }

    JupnpDlnaProvider(Executor worker) {
        this.worker = worker;
    }

    @Override
    public String getProtocol() {
        return PROTOCOL;
    }

    // 16.0.0: a bind owns its listener, and each reconnect owns a separate registry
    // subscription. Neither queued binder work nor a main-thread result may adopt a new owner.
    @Override
    public synchronized void startDiscovery(Context context, DiscoveryListener listener) {
        stopDiscovery();
        Context app = context.getApplicationContext();
        Discovery discovery = new Discovery(app, listener);
        active = discovery;
        try {
            discovery.bound = app.bindService(new Intent(app, AndroidUpnpServiceImpl.class),
                    discovery, Context.BIND_AUTO_CREATE);
            if (!discovery.bound) notifyError(new IllegalStateException("Cannot bind UPnP service"));
        } catch (RuntimeException failure) {
            notifyError(failure);
        }
    }

    // Only for synchronous bind failures. Asynchronous producers hold their original Subscription.
    private void notifyError(Exception failure) {
        Discovery owner = active;
        if (owner != null) owner.post(null, observer -> observer.onError(failure));
    }

    @Override
    public synchronized void stopDiscovery() {
        Discovery owner = active;
        if (owner == null) return;
        active = null;
        owner.replace(null);
        if (owner.bound) {
            worker.execute(() -> {
                try {
                    owner.app.unbindService(owner);
                } catch (IllegalArgumentException alreadyUnbound) {
                    Log.w(TAG, "UPnP service already unbound");
                }
            });
        }
    }

    private interface Event {
        void deliver(DiscoveryListener observer);
    }

    private final class Discovery implements ServiceConnection {
        final Context app;
        final DiscoveryListener observer;
        boolean bound;
        volatile Subscription subscription;

        Discovery(Context app, DiscoveryListener observer) {
            this.app = app;
            this.observer = observer;
        }

        void post(Subscription source, Event event) {
            mainHandler.post(() -> {
                if (active == this && subscription == source && observer != null) {
                    event.deliver(observer);
                }
            });
        }

        // Called under the provider lock. Registry changes use the same serial worker as startup.
        void replace(Subscription next) {
            Subscription previous = subscription;
            subscription = next;
            if (previous != null) worker.execute(previous::close);
            if (next != null) worker.execute(next::start);
        }

        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            synchronized (JupnpDlnaProvider.this) {
                if (active != this) return;
                replace(new Subscription(this, (AndroidUpnpService) binder));
            }
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            synchronized (JupnpDlnaProvider.this) {
                if (active != this) return;
                replace(null);
                post(null, listener -> listener.onDeviceListChanged(Collections.emptyList()));
            }
        }
    }

    private final class Subscription extends DefaultRegistryListener {
        final Discovery owner;
        final AndroidUpnpService service;
        final Map<String, CastDevice> known = new LinkedHashMap<>();
        volatile boolean ready;
        Registry registry;

        Subscription(Discovery owner, AndroidUpnpService service) {
            this.owner = owner;
            this.service = service;
        }

        boolean current() {
            return active == owner && owner.subscription == this;
        }

        void start() {
            if (!current()) return;
            try {
                service.get().startup();
                if (!current()) return;
                registry = service.getRegistry();
                registry.addListener(this);
                for (Device<?, ?, ?> device : registry.getDevices()) {
                    if (device instanceof RemoteDevice) add((RemoteDevice) device);
                }
                if (!current()) return;
                ready = true;
                publish();
                service.getControlPoint().search(new STAllHeader());
            } catch (RuntimeException failure) {
                owner.post(this, listener -> listener.onError(failure));
            }
        }

        void close() {
            ready = false;
            if (registry == null) return;
            try {
                registry.removeListener(this);
            } catch (RuntimeException alreadyClosed) {
                Log.w(TAG, "UPnP registry already closed");
            }
            known.clear();
        }

        @Override public void remoteDeviceDiscoveryFailed(Registry registry, RemoteDevice device, Exception error) {
            owner.post(this, listener -> listener.onError(error));
        }

        @Override public void remoteDeviceAdded(Registry registry, RemoteDevice device) {
            worker.execute(() -> {
                if (current() && add(device)) publish();
            });
        }

        @Override public void remoteDeviceUpdated(Registry registry, RemoteDevice device) {
            remoteDeviceAdded(registry, device);
        }

        @Override public void remoteDeviceRemoved(Registry registry, RemoteDevice device) {
            worker.execute(() -> {
                if (current() && known.remove(device.getIdentity().getUdn().getIdentifierString()) != null) {
                    publish();
                }
            });
        }

        boolean add(RemoteDevice device) {
            if (device.findService(AV_TRANSPORT) == null) return false;
            String udn = device.getIdentity().getUdn().getIdentifierString();
            String name = device.getDetails() != null && device.getDetails().getFriendlyName() != null
                    ? device.getDetails().getFriendlyName() : device.getDisplayString();
            URL descriptor = device.getIdentity().getDescriptorURL();
            known.put(udn, new CastDevice(udn, name, descriptor == null ? "" : descriptor.getHost(),
                    descriptor == null ? 0 : descriptor.getPort(), PROTOCOL, device));
            return true;
        }

        void publish() {
            List<CastDevice> snapshot = Collections.unmodifiableList(new ArrayList<>(known.values()));
            owner.post(this, listener -> listener.onDeviceListChanged(snapshot));
        }
    }

    @Override
    public CastSession connect(CastDevice device, ConnectCallback callback) {
        Discovery owner = active;
        Subscription source = owner == null ? null : owner.subscription;
        Object raw = device == null ? null : device.getRaw();
        if (source == null || !source.ready || !source.current() || !(raw instanceof RemoteDevice)) {
            if (callback != null) mainHandler.post(() -> callback.onError(new IllegalStateException(
                    raw instanceof RemoteDevice ? "UPnP service not bound" : "Missing DLNA renderer")));
            return null;
        }
        JupnpDlnaSession session = new JupnpDlnaSession(source.service, (RemoteDevice) raw);
        if (callback != null) mainHandler.post(() -> {
            if (source.current()) {
                callback.onConnected(session);
            } else {
                session.release();
                callback.onError(new IllegalStateException("UPnP service disconnected"));
            }
        });
        return session;
    }
}
