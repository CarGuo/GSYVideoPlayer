package com.shuyu.gsyvideoplayer.cast.dlna;

import android.os.Build;
import android.util.Log;

import org.jupnp.UpnpServiceConfiguration;
import org.jupnp.android.AndroidUpnpServiceConfiguration;
import org.jupnp.android.AndroidUpnpServiceImpl;
import org.jupnp.model.ServerClientTokens;
import org.jupnp.transport.impl.jetty.JettyStreamClientImpl;
import org.jupnp.transport.impl.jetty.StreamClientConfigurationImpl;

import java.util.concurrent.ExecutorService;

/** 17.0.0. Keep descriptor retrieval failures local to the affected DLNA device. */
public final class JupnpDiscoveryService extends AndroidUpnpServiceImpl {
    @Override protected UpnpServiceConfiguration createConfiguration() {
        return new AndroidUpnpServiceConfiguration() {
            @Override public Client createStreamClient() {
                return new Client(getSyncProtocolExecutorService());
            }
        };
    }

    static class Client extends JettyStreamClientImpl {
        Client(ExecutorService executor) {
            super(new StreamClientConfigurationImpl(executor) {
                @Override public String getUserAgentValue(int major, int minor) {
                    ServerClientTokens tokens = new ServerClientTokens(major, minor);
                    tokens.setOsName("Android");
                    tokens.setOsVersion(Build.VERSION.RELEASE);
                    return tokens.toString();
                }
            });
        }

        @Override protected boolean logExecutionException(Throwable failure) {
            // jUPnP 3.0.3 unconditionally calls getMessage().contains(...) in its
            // Jetty logger. A cancelled/closed connection can have no message.
            // Return "logged", not a successful response. AbstractStreamClient
            // still reports a failed descriptor request to the discovery worker.
            if (failure != null && failure.getMessage() != null) return super.logExecutionException(failure);
            String reason = failure == null ? "unknown" : failure.getClass().getSimpleName();
            Log.w("GSY-DLNA", "UPnP HTTP request failed (" + reason + ")");
            return true;
        }
    }
}
