
package com.shuyu.gsyvideoplayer.utils;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import androidx.core.net.ConnectivityManagerCompat;

import java.util.Locale;

/**
 * Module that monitors and provides information about the connectivity state of the device.
 */

public class NetInfoModule {

    public interface NetChangeListener {
        void changed(String state);
    }

    private static final String CONNECTION_TYPE_NONE = "NONE";
    private static final String CONNECTION_TYPE_UNKNOWN = "UNKNOWN";
    private static final String MISSING_PERMISSION_MESSAGE =
            "To use NetInfo on Android, add the following to your AndroidManifest.xml:\n" +
                    "<uses-permission android:name=\"android.permission.ACCESS_NETWORK_STATE\" />";

    private static final String ERROR_MISSING_PERMISSION = "E_MISSING_PERMISSION";

    private final ConnectivityManager mConnectivityManager;
    private final ConnectivityBroadcastReceiver mConnectivityBroadcastReceiver;
    private NetChangeListener mNetChangeListener;

    private String mConnectivity = "";
    private final Context mContext;
    private boolean mDestroyed;

    private boolean mNoNetworkPermission = false;


    public NetInfoModule(Context context, NetChangeListener netChangeListener) {
        mContext = context;
        mConnectivityManager =
                (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        mConnectivityBroadcastReceiver = new ConnectivityBroadcastReceiver();
        mNetChangeListener = netChangeListener;
    }

    public void onHostResume() {
        // 17.0.0: a host can resume repeatedly, including after an in-place fullscreen switch.
        if (mDestroyed || mConnectivityBroadcastReceiver.isRegistered()) return;
        registerReceiver();
        updateAndSendConnectionType();
    }

    public void onHostPause() {
        unregisterReceiver();
    }

    public void onHostDestroy() {
        mDestroyed = true;
        mNetChangeListener = null;
        unregisterReceiver();
    }

    public String getCurrentConnectivity() {
        if (mNoNetworkPermission) {
            return ERROR_MISSING_PERMISSION;
        }

        return mConnectivity;
    }

    public boolean isConnectionMetered() {
        if (mConnectivityManager == null) return false;
        try {
            return ConnectivityManagerCompat.isActiveNetworkMetered(mConnectivityManager);
        } catch (SecurityException denied) {
            mNoNetworkPermission = true;
            return false;
        }
    }

    private void registerReceiver() {
        IntentFilter filter = new IntentFilter();
        filter.addAction(ConnectivityManager.CONNECTIVITY_ACTION);
        mContext.registerReceiver(mConnectivityBroadcastReceiver, filter);
        mConnectivityBroadcastReceiver.setRegistered(true);
    }

    private void unregisterReceiver() {
        if (mConnectivityBroadcastReceiver.isRegistered()) {
            mContext.unregisterReceiver(mConnectivityBroadcastReceiver);
            mConnectivityBroadcastReceiver.setRegistered(false);
        }
    }

    private void updateAndSendConnectionType() {
        String currentConnectivity = getCurrentConnectionType();
        // It is possible to get multiple broadcasts for the same connectivity change, so we only
        // update and send an event when the connectivity has indeed changed.
        if (!currentConnectivity.equalsIgnoreCase(mConnectivity)) {
            mConnectivity = currentConnectivity;
            sendConnectivityChangedEvent();
        }
    }

    public String getCurrentConnectionType() {
        try {
            if (mConnectivityManager == null) return CONNECTION_TYPE_NONE;
            NetworkInfo networkInfo = mConnectivityManager.getActiveNetworkInfo();
            mNoNetworkPermission = false;
            if (networkInfo == null || !networkInfo.isConnected()) {
                return CONNECTION_TYPE_NONE;
            } else if (ConnectivityManager.isNetworkTypeValid(networkInfo.getType())) {
                // 16.0.0: protocol identifiers must not vary with the user's language.
                String type = networkInfo.getTypeName();
                return type == null ? CONNECTION_TYPE_UNKNOWN : type.toUpperCase(Locale.ROOT);
            } else {
                return CONNECTION_TYPE_UNKNOWN;
            }
        } catch (SecurityException e) {
            mNoNetworkPermission = true;
            return CONNECTION_TYPE_UNKNOWN;
        }
    }


    private void sendConnectivityChangedEvent() {
        if (mNetChangeListener != null) {
            mNetChangeListener.changed(mConnectivity);
        }
    }

    /**
     * Class that receives intents whenever the connection type changes.
     * NB: It is possible on some devices to receive certain connection type changes multiple times.
     */
    private class ConnectivityBroadcastReceiver extends BroadcastReceiver {

        // A broadcast queued before onHostPause can arrive after unregistration.
        private boolean isRegistered = false;

        public void setRegistered(boolean registered) {
            isRegistered = registered;
        }

        public boolean isRegistered() {
            return isRegistered;
        }

        @Override
        public void onReceive(Context context, Intent intent) {
            if (isRegistered && ConnectivityManager.CONNECTIVITY_ACTION.equals(intent.getAction())) {
                updateAndSendConnectionType();
            }
        }
    }
}
