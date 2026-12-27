package com.shuyu.gsyvideoplayer.cast;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 内核层投屏能力入口（final 单例）。
 * <p>该类只做「聚合与分发」，不包含任何具体协议（DLNA/Chromecast/…）的实现代码；
 * 协议实现由外部注册的 {@link CastProvider} 提供。</p>
 * <p>典型使用流程（app 层）：
 * <pre>
 *     CastCapability cap = GSYVideoManager.instance().getCastCapability();
 *     // JupnpDlnaProvider is supplied by the optional gsyvideoplayer-cast artifact.
 *     cap.registerProvider(new JupnpDlnaProvider());
 *     cap.addListener(myListener);
 *     // 拿到 devices，选一个后：
 *     cap.connect(device, connectCallback);
 * </pre>
 * <p>线程规约：本类所有 public 方法都可以在主线程调用；provider 负责在自己维护的后台线程执行
 * 网络 IO，然后 postMain 回调到 CastCapability 聚合再向外分发。CastCapability 保证发现、
 * 连接和会话事件都在主线程回调，包括建立连接前的参数检查错误。</p>
 * <p>与 androidx.media3.common.Player 语义的对齐：CastCapability ≈ 「Player 池」，
 * ActiveSession ≈ 「当前 Player」，Provider ≈ 「渲染后端」，CastListener/SessionListener ≈ Player.Listener。</p>
 */
public final class CastCapability {

    private static volatile CastCapability sInstance;

    /** DCL 单例，首次调用不会自动注册任何 provider。 */
    public static CastCapability getInstance() {
        if (sInstance == null) {
            synchronized (CastCapability.class) {
                if (sInstance == null) {
                    sInstance = new CastCapability();
                }
            }
        }
        return sInstance;
    }

    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    /** protocol -> provider（LinkedHashMap 保证遍历顺序稳定）。 */
    private final Map<String, CastProvider> providers = new LinkedHashMap<>();

    /** provider protocol -> 最近一次上报的设备列表，用于聚合。 */
    private final Map<String, List<CastDevice>> providerDevices = new LinkedHashMap<>();

    private final CopyOnWriteArrayList<CastListener> listeners = new CopyOnWriteArrayList<>();

    private volatile CastSession activeSession;

    // Post-15.0.0: distinguish pending connections, live sessions and discovery rounds.
    private volatile long discoveryGeneration;
    private volatile long connectionGeneration;
    private String connectedProtocol;
    private SessionListener sessionRelayListener;

    private SessionListener relayFor(final CastSession session) {
        return new SessionListener() {
            @Override public void onStateChanged(CastState state) {
                dispatchSessionState(session, state);
            }
            @Override public void onPositionChanged(long positionMs, long durationMs) {}
            @Override public void onError(Throwable error) {
                runOnMain(() -> {
                    if (activeSession == session) dispatchError(error);
                });
            }
        };
    }

    private CastCapability() {
    }

    /**
     * 注册一个 provider（例如 DLNA）。同一 protocol 重复注册会覆盖旧值。
     * <p>该方法本身不启动发现；调用方需要再调用 {@link #startDiscovery(Context)}。</p>
     */
    public synchronized void registerProvider(CastProvider provider) {
        if (provider == null || provider.getProtocol() == null) {
            throw new IllegalArgumentException("provider or protocol null");
        }
        CastProvider old = providers.get(provider.getProtocol());
        if (old == provider) return;
        if (old != null) unregisterProvider(provider.getProtocol());
        providers.put(provider.getProtocol(), provider);
    }

    /** 16.0.0: a retiring Activity must not unregister a replacement using the same protocol. */
    public synchronized void unregisterProviderIfCurrent(CastProvider expected) {
        if (expected != null && providers.get(expected.getProtocol()) == expected) {
            unregisterProvider(expected.getProtocol());
        }
    }

    /** 反注册 provider，同时停止其发现。 */
    public synchronized void unregisterProvider(String protocol) {
        CastProvider p = providers.remove(protocol);
        if (protocol != null && protocol.equals(connectedProtocol)) disconnect();
        if (p != null) {
            try {
                p.stopDiscovery();
            } catch (Throwable ignored) {
            }
        }
        providerDevices.remove(protocol);
        notifyDeviceListChanged(discoveryGeneration);
    }

    /** 触发所有已注册 provider 开始发现。 */
    public synchronized void startDiscovery(final Context context) {
        final long generation = ++discoveryGeneration;
        clearDiscoveredDevices();
        for (final CastProvider provider : new ArrayList<>(providers.values())) {
            if (generation != discoveryGeneration) return;
            final String protocol = provider.getProtocol();
            if (providers.get(protocol) != provider) continue;
            provider.startDiscovery(context, new CastProvider.DiscoveryListener() {
                @Override
                public void onDeviceListChanged(List<CastDevice> devices) {
                    synchronized (CastCapability.this) {
                        if (generation != discoveryGeneration || providers.get(protocol) != provider) return;
                        providerDevices.put(protocol,
                                devices == null ? Collections.<CastDevice>emptyList() : new ArrayList<>(devices));
                    }
                    notifyDeviceListChanged(generation);
                }

                @Override
                public void onError(Throwable error) {
                    runOnMain(() -> {
                        synchronized (CastCapability.this) {
                            if (generation != discoveryGeneration || providers.get(protocol) != provider) return;
                        }
                        dispatchError(error);
                    });
                }
            });
        }
    }

    /** 停止所有 provider 的发现。 */
    public synchronized void stopDiscovery() {
        final long generation = ++discoveryGeneration;
        clearDiscoveredDevices();
        for (CastProvider provider : new ArrayList<>(providers.values())) {
            if (generation != discoveryGeneration) return;
            try {
                provider.stopDiscovery();
            } catch (Throwable ignored) {
            }
        }
    }

    /** 获取当前所有 provider 聚合后的设备列表（不可修改快照）。 */
    public synchronized List<CastDevice> getAvailableDevices() {
        List<CastDevice> out = new ArrayList<>();
        for (List<CastDevice> list : providerDevices.values()) {
            if (list != null) {
                out.addAll(list);
            }
        }
        return Collections.unmodifiableList(out);
    }

    /**
     * 连接指定设备。会自动 disconnect 掉当前活跃会话。
     *
     * @param device   目标设备
     * @param callback 用户业务回调，主线程
     */
    public void connect(final CastDevice device, final CastProvider.ConnectCallback callback) {
        // 17.0.0. Validation failures have the same main-thread contract as provider replies.
        if (device == null) {
            if (callback != null) runOnMain(() -> callback.onError(new IllegalArgumentException("device null")));
            return;
        }
        final CastProvider provider;
        synchronized (this) {
            provider = providers.get(device.getProtocol());
        }
        if (provider == null) {
            Throwable e = new IllegalStateException("no provider for protocol " + device.getProtocol());
            runOnMain(() -> {
                if (callback != null) callback.onError(e);
                dispatchError(e);
            });
            return;
        }
        final long generation;
        synchronized (this) {
            generation = connectionGeneration + 1;
            disconnect();
            // A synchronous IDLE listener can start a new connection while disconnect unwinds.
            if (generation != connectionGeneration || providers.get(device.getProtocol()) != provider) return;
            connectedProtocol = device.getProtocol();
        }
        CastProvider.ConnectCallback pending = new CastProvider.ConnectCallback() {
            private boolean completed;

            @Override public void onConnected(CastSession session) {
                if (session == null) {
                    onError(new IllegalStateException("Missing cast session"));
                    return;
                }
                runOnMain(() -> {
                    synchronized (CastCapability.this) {
                        if (completed || generation != connectionGeneration) {
                            if (session != activeSession) session.release();
                            return;
                        }
                        completed = true;
                        activeSession = session;
                        sessionRelayListener = relayFor(session);
                        session.addListener(sessionRelayListener);
                    }
                    if (callback != null && activeSession == session) callback.onConnected(session);
                });
            }

            @Override public void onError(Throwable error) {
                runOnMain(() -> {
                    synchronized (CastCapability.this) {
                        if (completed || generation != connectionGeneration) return;
                        completed = true;
                        connectedProtocol = null;
                    }
                    if (callback != null) callback.onError(error);
                    dispatchError(error);
                });
            }
        };
        try {
            provider.connect(device, pending);
        } catch (RuntimeException failure) {
            pending.onError(failure);
        }
    }

    /** 16.0.0: end only the session this controller owns, even if a new connection is pending. */
    public synchronized boolean disconnectIfActive(CastSession expected) {
        if (expected == null || activeSession != expected) return false;
        disconnect();
        return true;
    }

    public synchronized void disconnect() {
        ++connectionGeneration;
        connectedProtocol = null;
        CastSession previous = activeSession;
        SessionListener relay = sessionRelayListener;
        activeSession = null;
        sessionRelayListener = null;
        if (previous != null) {
            try {
                previous.removeListener(relay);
            } finally {
                previous.release();
            }
            dispatchSessionState(null, CastState.IDLE);
        }
    }

    public CastSession getActiveSession() {
        return activeSession;
    }

    public void addListener(CastListener listener) {
        if (listener != null) listeners.addIfAbsent(listener);
    }

    public void removeListener(CastListener listener) {
        listeners.remove(listener);
    }

    private void clearDiscoveredDevices() {
        if (providerDevices.isEmpty()) return;
        providerDevices.clear();
        notifyDeviceListChanged(discoveryGeneration);
    }

    private void notifyDeviceListChanged(final long generation) {

        runOnMain(new Runnable() {
            @Override
            public void run() {
                final List<CastDevice> snapshot = getAvailableDevices();
                for (CastListener l : listeners) {
                    try {
                        if (generation != discoveryGeneration) return;
                        l.onDeviceListChanged(snapshot);
                    } catch (Throwable ignored) {
                    }
                }
            }
        });
    }

    private void dispatchSessionState(final CastSession session, final CastState state) {
        final long generation = connectionGeneration;
        runOnMain(new Runnable() {
            @Override
            public void run() {
                for (CastListener l : listeners) {
                    try {
                        if (generation != connectionGeneration || activeSession != session) return;
                        l.onSessionStateChanged(session, state);
                    } catch (Throwable ignored) {
                    }
                }
            }
        });
    }

    private void dispatchError(final Throwable error) {
        runOnMain(new Runnable() {
            @Override
            public void run() {
                for (CastListener l : listeners) {
                    try {
                        l.onError(error);
                    } catch (Throwable ignored) {
                    }
                }
            }
        });
    }

    private void runOnMain(Runnable r) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            r.run();
        } else {
            mainHandler.post(r);
        }
    }
}
