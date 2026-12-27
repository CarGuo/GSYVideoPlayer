package com.shuyu.gsyvideoplayer.utils;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.Looper;
import android.provider.Settings;
import android.telephony.TelephonyManager;
import android.util.Log;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowAudioManager;
import org.robolectric.shadows.ShadowLog;
import org.robolectric.shadows.ShadowNetworkInfo;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** 17.0.0. Public connectivity and audio APIs must handle loss and host teardown safely. */
@SuppressWarnings("deprecation")
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
@LooperMode(LooperMode.Mode.PAUSED)
public class LegacyNetworkFocusTest {
    private final Application app = RuntimeEnvironment.getApplication();
    private final ConnectivityManager cm =
        (ConnectivityManager) app.getSystemService(Context.CONNECTIVITY_SERVICE);
    private final AudioManager audio = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
    private final GSYAudioFocusManager focus = new GSYAudioFocusManager();
    private final FocusEvents events = new FocusEvents();
    private final boolean wasDebug = Debuger.getDebugMode();

    @After public void close() {
        focus.release();
        if (wasDebug) Debuger.enable(); else Debuger.disable();
    }

    private void network(int type, int subtype, boolean connected) {
        shadowOf(cm).setActiveNetworkInfo(ShadowNetworkInfo.newInstance(
            connected ? NetworkInfo.DetailedState.CONNECTED : NetworkInfo.DetailedState.DISCONNECTED,
            type,subtype,true,connected));
    }

    @Test public void noActiveNetworkOrMissingServiceNeverLooksLikeWifi() {
        Context unavailable = new ContextWrapper(app) {
            @Override public Object getSystemService(String name) {
                return CONNECTIVITY_SERVICE.equals(name) ? null : super.getSystemService(name);
            }
        };
        shadowOf(cm).setActiveNetworkInfo(null);
        for (Context c : new Context[]{app,unavailable}) {
            assertFalse(NetworkUtils.isWifiConnected(c));
            assertFalse(CommonUtil.isWifiConnected(c));
            assertFalse(NetworkUtils.isAvailable(c));
            assertFalse(NetworkUtils.isConnected(c));
            assertFalse(NetworkUtils.is4G(c));
            assertEquals(NetworkUtils.NETWORK_NO,NetworkUtils.getNetWorkType(c));
            assertEquals("NETWORK_NO",NetworkUtils.getNetWorkTypeName(c));
        }
        NetInfoModule net = new NetInfoModule(unavailable,null);
        assertEquals("NONE",net.getCurrentConnectionType());
        assertFalse(net.isConnectionMetered());
        net.onHostDestroy();
        network(ConnectivityManager.TYPE_WIFI,0,false);
        assertFalse(NetworkUtils.isWifiConnected(app));
    }

    @Test public void networkClassificationKeepsRadioAndWifiIndependent() {
        network(ConnectivityManager.TYPE_WIFI,0,true);
        assertTrue(NetworkUtils.isAvailable(app));
        assertTrue(NetworkUtils.isConnected(app));
        assertTrue(NetworkUtils.isWifiConnected(app));
        assertTrue(CommonUtil.isWifiConnected(app));
        assertFalse(NetworkUtils.is4G(app));
        assertEquals("NETWORK_WIFI",NetworkUtils.getNetWorkTypeName(app));
        int[] subtype = {TelephonyManager.NETWORK_TYPE_EDGE,TelephonyManager.NETWORK_TYPE_UMTS,
            TelephonyManager.NETWORK_TYPE_LTE,TelephonyManager.NETWORK_TYPE_UNKNOWN};
        String[] labels = {"NETWORK_2G","NETWORK_3G","NETWORK_4G","NETWORK_UNKNOWN"};
        for (int i=0;i<subtype.length;i++) {
            network(ConnectivityManager.TYPE_MOBILE,subtype[i],true);
            assertFalse(NetworkUtils.isWifiConnected(app));
            assertEquals(i==2,NetworkUtils.is4G(app));
            assertEquals(labels[i],NetworkUtils.getNetWorkTypeName(app));
        }
        TelephonyManager phone = (TelephonyManager)app.getSystemService(Context.TELEPHONY_SERVICE);
        shadowOf(phone).setPhoneType(TelephonyManager.PHONE_TYPE_GSM);
        shadowOf(phone).setNetworkOperatorName("test network");
        assertEquals(TelephonyManager.PHONE_TYPE_GSM,NetworkUtils.getPhoneType(app));
        assertEquals("test network",NetworkUtils.getNetworkOperatorName(app));
    }

    @Test public void settingsLaunchUsesANewTaskOnlyOutsideAnActivity() {
        NetworkUtils.openWirelessSettings(app);
        Intent outside = shadowOf(app).getNextStartedActivity();
        assertEquals(Settings.ACTION_SETTINGS,outside.getAction());
        assertNotEquals(0,outside.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK);
        try (ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity = controller.get();
            NetworkUtils.openWirelessSettings(activity);
            Intent inside = shadowOf(activity).getNextStartedActivity();
            assertEquals(Settings.ACTION_SETTINGS,inside.getAction());
            assertEquals(0,inside.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK);
        }
    }

    private void sendChange() {
        app.sendBroadcast(new Intent(ConnectivityManager.CONNECTIVITY_ACTION));
        shadowOf(Looper.getMainLooper()).idle();
    }

    @Test public void duplicateResumesRegisterOnceAndDestroyStopsPendingAndFutureNotices() {
        List<String> changes = new ArrayList<>();
        Intent action = new Intent(ConnectivityManager.CONNECTIVITY_ACTION);
        int initial = shadowOf(app).getReceiversForIntent(action).size();
        network(ConnectivityManager.TYPE_WIFI,0,true);
        NetInfoModule net = new NetInfoModule(app,changes::add);
        try {
            net.onHostResume();
            assertEquals(Collections.singletonList(net.getCurrentConnectionType()),changes);
            net.onHostResume();
            assertEquals(initial+1,shadowOf(app).getReceiversForIntent(action).size());
            sendChange();
            sendChange();
            assertEquals(Collections.singletonList(net.getCurrentConnectionType()),changes);
            assertEquals(changes.get(0),net.getCurrentConnectivity());
            assertFalse(net.isConnectionMetered());
            shadowOf(cm).setActiveNetworkInfo(null);
            sendChange();
            assertEquals("NONE",net.getCurrentConnectivity());
            assertEquals(2,changes.size());
            net.onHostPause();
            assertEquals(initial,shadowOf(app).getReceiversForIntent(action).size());
            network(ConnectivityManager.TYPE_MOBILE,TelephonyManager.NETWORK_TYPE_LTE,true);
            sendChange();
            assertEquals(2,changes.size());
            net.onHostResume();
            sendChange();
            assertEquals(3,changes.size());
            assertTrue(net.isConnectionMetered());
            shadowOf(cm).setActiveNetworkInfo(null);
            app.sendBroadcast(action);
            net.onHostDestroy();
            net.onHostResume();
            sendChange();
            assertEquals(initial,shadowOf(app).getReceiversForIntent(action).size());
            assertEquals(3,changes.size());
        } finally { net.onHostDestroy(); }
    }

    private static final class FocusEvents implements GSYAudioFocusManager.GSYAudioFocusListener {
        final List<String> notices = new ArrayList<>();
        void note(String name) {
            assertSame(Looper.getMainLooper(),Looper.myLooper());
            notices.add(name);
        }
        @Override public void onAudioFocusGain() { note("gain"); }
        @Override public void onAudioFocusLoss() { note("loss"); }
        @Override public void onAudioFocusLossTransient() { note("pause"); }
        @Override public void onAudioFocusLossTransientCanDuck() { note("duck"); }
    }

    @Test public void deniedFocusCanBeRetriedAndLossRevokesPendingCallbacks() {
        assertNull(focus.getAudioManager());
        assertFalse(focus.requestAudioFocus());
        focus.initialize(app,events);
        assertSame(audio,focus.getAudioManager());
        ShadowAudioManager service = shadowOf(audio);
        service.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED);
        assertFalse(focus.requestAudioFocus());
        assertFalse(focus.hasAudioFocus());
        service.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED);
        assertTrue(focus.requestAudioFocus());
        assertTrue(focus.hasAudioFocus());
        AudioManager.OnAudioFocusChangeListener old = service.getLastAudioFocusRequest().listener;
        old.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK);
        shadowOf(Looper.getMainLooper()).idle();
        assertFalse(focus.hasAudioFocus());
        old.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN);
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(focus.hasAudioFocus());
        old.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT);
        shadowOf(Looper.getMainLooper()).idle();
        assertFalse(focus.hasAudioFocus());
        assertTrue(focus.requestAudioFocus());
        assertSame(old,service.getLastAbandonedAudioFocusListener());
        AudioManager.OnAudioFocusChangeListener active = service.getLastAudioFocusRequest().listener;
        assertNotSame(old,active);
        old.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN);
        active.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS);
        active.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN);
        shadowOf(Looper.getMainLooper()).idle();
        assertFalse(focus.hasAudioFocus());
        assertEquals(Arrays.asList("duck","gain","pause","loss"),events.notices);
        assertTrue(focus.requestAudioFocus());
        service.getLastAudioFocusRequest().listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS);
        focus.release();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(4,events.notices.size());
        assertNull(focus.getAudioManager());
        assertFalse(focus.hasAudioFocus());
        assertFalse(focus.requestAudioFocus());
    }

    @Test public void bundledFocusDiagnosticsDoNotTouchPlaybackOrReportAnError() {
        focus.initialize(app,events);
        assertTrue(focus.requestAudioFocus());
        ShadowAudioManager.AudioFocusRequest request = shadowOf(audio).getLastAudioFocusRequest();
        Debuger.enable();
        ShadowLog.clear();
        GSYAudioFocusManagerTest.runAllTests();
        assertTrue(focus.hasAudioFocus());
        assertSame(request,shadowOf(audio).getLastAudioFocusRequest());
        assertTrue(events.notices.isEmpty());
        assertFalse(ShadowLog.getLogsForTag(Debuger.LOG_TAG).isEmpty());
        for (ShadowLog.LogItem entry : ShadowLog.getLogsForTag(Debuger.LOG_TAG)) {
            assertNotEquals(entry.msg,Log.ERROR,entry.type);
        }
    }
}
