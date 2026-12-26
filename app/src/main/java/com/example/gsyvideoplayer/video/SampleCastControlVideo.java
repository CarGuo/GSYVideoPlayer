package com.example.gsyvideoplayer.video;

import android.app.Activity;
import android.content.Context;
import android.content.DialogInterface;
import android.text.InputType;
import android.util.AttributeSet;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleOwner;

import com.example.gsyvideoplayer.R;
import com.shuyu.gsyvideoplayer.GSYVideoManager;
import com.shuyu.gsyvideoplayer.cast.CastCapability;
import com.shuyu.gsyvideoplayer.cast.CastDevice;
import com.shuyu.gsyvideoplayer.cast.CastListener;
import com.shuyu.gsyvideoplayer.cast.CastMediaInfo;
import com.shuyu.gsyvideoplayer.cast.CastProvider;
import com.shuyu.gsyvideoplayer.cast.CastSession;
import com.shuyu.gsyvideoplayer.cast.CastState;
import com.shuyu.gsyvideoplayer.cast.SessionListener;
import com.shuyu.gsyvideoplayer.utils.CommonUtil;
import com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer;
import com.shuyu.gsyvideoplayer.video.base.GSYBaseVideoPlayer;
import com.shuyu.gsyvideoplayer.video.base.GSYVideoPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** The DLNA demo keeps one remote controller across embedded and fullscreen views. */
public class SampleCastControlVideo extends StandardGSYVideoPlayer {

    private static final String TAG = "SampleCastControlVideo";

    public static final String VERSION = "M7-a-5";

    private TextView mCastEntry;
    private TextView mCastStatusChip;

    /** Devices reported by CastCapability, refreshed via {@link CastListener}. */
    // 注意：GSY 父类的 super() 会先调 init(Context)，那时子类的 instance field 初始化还没跑。
    // 因此这里不能给 final 初始值，而是在 init() 里再 new。全项目 SampleXxxVideo 都遵循此约定。
    private List<CastDevice> mDevices;

    /** Reflects the active DLNA session lifecycle. Only true between successful setMediaItem and disconnect. */
    private volatile boolean mCastSession;
    private volatile CastDevice mActiveDevice;
    private volatile CastState mLastState = CastState.IDLE;

    private static final ExecutorService CAST_EXECUTOR =
            Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "gsy-cast-sender");
                t.setDaemon(true);
                return t;
            });

    private enum Exit { DISCONNECT, RESUME, SWITCH }
    private Exit mPendingExit;
    private long mConnectAttempt;
    private String mCastUrl;

    private CastListener mCapListener;

    private SessionListener mSessionListener;

    // The view owns the listener only while attached. Fullscreen transfers the same session.
    private CastSession mBoundSession;

    // ------------------------------------------------------------------
    // Remote-control overlay: sender collapses into a pure remote UI once cast starts.
    // 本地 IJK 全部 release()，surface_container 隐藏，overlay VISIBLE。
    // ------------------------------------------------------------------
    private View mCastRemoteOverlay;
    private TextView mCastRemoteHeader;
    private TextView mCastRemoteDevice;
    private ImageView mCastRemotePlayPause;
    private SeekBar mCastRemoteProgress;
    private TextView mCastRemoteCurrent;
    private TextView mCastRemoteTotal;
    private SeekBar mCastRemoteVolume;

    /** Latest remote progress polled from the receiver via jUPnP (1Hz). Used as seek target on resume. */
    private volatile long mRemoteLastPositionMs = 0L;
    private volatile long mRemoteLastDurationMs = 0L;
    /** Guard flag: while user is dragging the remote seekbar we suppress the 1Hz auto write-back. */
    private volatile boolean mRemoteSeekbarUserDragging = false;
    /** Set to true after we release local IJK, so onDisconnected knows it needs to rebuild + seek. */
    private volatile boolean mLocalReleasedForCast = false;

    private void ensureCastFields() {
        // 首次调用（父类 init 期间）把 non-final 字段全部实例化，避免 super() → init(Context) NPE。
        if (mDevices == null) {
            mDevices = new ArrayList<>();
        }
        if (mCapListener == null) {
            mCapListener = new CastListener() {
                @Override
                public void onDeviceListChanged(List<CastDevice> devices) {
                    mDevices.clear();
                    if (devices != null) {
                        mDevices.addAll(devices);
                    }
                }

                @Override
                public void onSessionStateChanged(CastSession session, CastState state) {
                    // A replacement or external disconnect revokes ownership. It says nothing
                    // about whether the previous renderer is still playing.
                    if (mBoundSession != null && !owns(mBoundSession)) clearRemoteUi();
                }

                @Override public void onError(Throwable error) {
                    // The owning session and connect callback report their own failures.
                    if (!mCastSession && mLastState != CastState.ERROR && getCurrentPlayer() == SampleCastControlVideo.this) {
                        showCastError(error);
                    }
                }
            };
        }
    }

    private void showCastError(Throwable error) {
        Toast.makeText(getContext().getApplicationContext(), getContext().getString(
                R.string.cast_toast_error, error == null ? "?" : error.getMessage()), Toast.LENGTH_LONG).show();
    }

    private boolean owns(CastSession session) {
        return session != null && session == mBoundSession && mCastSession
                && GSYVideoManager.instance().getCastCapability().getActiveSession() == session;
    }

    private void detachSessionListener() {
        if (mSessionListener != null && mBoundSession != null) mBoundSession.removeListener(mSessionListener);
        mSessionListener = null;
    }

    // 16.0.0: bind callbacks to the exact view/session pair. A late result, including a
    // STOPPED from a previous fullscreen view, cannot restore or control another player.
    private void bindSession(final CastSession owner) {
        detachSessionListener();
        mBoundSession = owner;
        mCastSession = true;
        mSessionListener = new SessionListener() {
            private boolean current() {
                return mSessionListener == this && owns(owner) && isAttachedToWindow();
            }

            @Override public void onStateChanged(CastState state) {
                if (!current()) return;
                mLastState = state;
                if (state == CastState.STOPPED && owner.getState() == CastState.STOPPED) {
                    finishRemote(owner);
                    return;
                }
                applyCastEntryUi();
                refreshRemoteButton();
            }

            @Override public void onPositionChanged(long positionMs, long durationMs) {
                if (!current()) return;
                mRemoteLastPositionMs = positionMs;
                mRemoteLastDurationMs = durationMs;
                if (!mRemoteSeekbarUserDragging) updateRemoteOverlayProgress(positionMs, durationMs);
            }

            @Override public void onError(Throwable error) {
                if (!current()) return;
                mPendingExit = null;
                refreshRemoteButton();
                showCastError(error);
            }
        };
        owner.addListener(mSessionListener);
    }

    public SampleCastControlVideo(Context context, Boolean fullFlag) {
        super(context, fullFlag);
    }

    public SampleCastControlVideo(Context context) {
        super(context);
    }

    public SampleCastControlVideo(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected void init(Context context) {
        ensureCastFields();
        super.init(context);
        initCastEntry();
        initCastRemoteOverlay();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        CastCapability cap = GSYVideoManager.instance().getCastCapability();
        cap.addListener(mCapListener);
        mCapListener.onDeviceListChanged(cap.getAvailableDevices());
        if (mBoundSession != null) {
            if (!owns(mBoundSession)) {
                clearRemoteUi();
            } else {
                bindSession(mBoundSession);
                mSessionListener.onStateChanged(mBoundSession.getState());
            }
        }
    }

    private void initCastEntry() {
        mCastEntry = (TextView) findViewById(R.id.cast_entry);
        mCastStatusChip = (TextView) findViewById(R.id.cast_status_chip);
        if (mCastEntry == null) {
            return;
        }
        mCastEntry.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (mCastSession) {
                    showCastSessionMenu();
                } else {
                    showCastEntryDialog();
                }
            }
        });
        applyCastEntryUi();
    }

    /**
     * 遥控 UI 初始化。所有控件默认 gone，直到 {@link #showRemoteOverlay()} 触发才 visible。
     * 交互约定（对齐 Google Cast SDK 的 ExpandedController）：
     *   - 中央大按钮：play/pause，走 {@link #forwardPlay()}/{@link #forwardPause()} → session.play()/pause()
     *   - 进度条 max=1000：用户拖动 → forwardSeek(progress * durationMs / 1000)
     *   - 音量条 max=100：走 session.setVolume(progress / 100f) → RenderingControl.SetVolume SOAP
     *   - 断开按钮：走 disconnectFromReceiver(true)
     */
    private void initCastRemoteOverlay() {
        mCastRemoteOverlay = findViewById(R.id.cast_remote_overlay);
        if (mCastRemoteOverlay == null) {
            return;
        }
        mCastRemoteHeader = (TextView) findViewById(R.id.cast_remote_header);
        mCastRemoteDevice = (TextView) findViewById(R.id.cast_remote_device);
        mCastRemotePlayPause = (ImageView) findViewById(R.id.cast_remote_play_pause);
        mCastRemoteProgress = (SeekBar) findViewById(R.id.cast_remote_progress);
        mCastRemoteCurrent = (TextView) findViewById(R.id.cast_remote_current);
        mCastRemoteTotal = (TextView) findViewById(R.id.cast_remote_total);
        mCastRemoteVolume = (SeekBar) findViewById(R.id.cast_remote_volume);
        View disconnect = findViewById(R.id.cast_remote_disconnect);

        if (mCastRemotePlayPause != null) {
            mCastRemotePlayPause.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (mLastState == CastState.PLAYING || mLastState == CastState.LOADING
                            || mLastState == CastState.BUFFERING || mLastState == CastState.CONNECTING) {
                        forwardPause();
                    } else {
                        forwardPlay();
                    }
                }
            });
        }

        if (mCastRemoteProgress != null) {
            mCastRemoteProgress.setMax(1000);
            mCastRemoteProgress.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    if (fromUser && mRemoteLastDurationMs > 0 && mCastRemoteCurrent != null) {
                        long previewMs = (long) progress * mRemoteLastDurationMs / 1000L;
                        mCastRemoteCurrent.setText(formatDurationMs(previewMs));
                    }
                }

                @Override
                public void onStartTrackingTouch(SeekBar seekBar) {
                    mRemoteSeekbarUserDragging = true;
                }

                @Override
                public void onStopTrackingTouch(SeekBar seekBar) {
                    mRemoteSeekbarUserDragging = false;
                    if (mRemoteLastDurationMs > 0) {
                        long targetMs = (long) seekBar.getProgress() * mRemoteLastDurationMs / 1000L;
                        forwardSeek(targetMs);
                    }
                }
            });
        }

        if (mCastRemoteVolume != null) {
            mCastRemoteVolume.setMax(100);
            // 初始值：50%（RenderingControl.GetVolume 目前未接，稍后可补）
            mCastRemoteVolume.setProgress(50);
            mCastRemoteVolume.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    if (!fromUser) return;
                    forwardVolume(progress / 100f);
                }

                @Override
                public void onStartTrackingTouch(SeekBar seekBar) { }

                @Override
                public void onStopTrackingTouch(SeekBar seekBar) { }
            });
        }

        if (disconnect != null) {
            disconnect.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    disconnectFromReceiver(true);
                }
            });
        }

    }

    @Override
    public int getLayoutId() {
        return R.layout.sample_cast_video;
    }

    @Override
    public GSYBaseVideoPlayer startWindowFullscreen(Context context, boolean actionBar, boolean statusBar) {
        SampleCastControlVideo fullscreen = (SampleCastControlVideo) super.startWindowFullscreen(context, actionBar, statusBar);
        migrateCastStateTo(fullscreen);
        return fullscreen;
    }

    @Override
    protected void resolveNormalVideoShow(View oldF, ViewGroup vp, GSYVideoPlayer gsyVideoPlayer) {
        super.resolveNormalVideoShow(oldF, vp, gsyVideoPlayer);
        if (gsyVideoPlayer instanceof SampleCastControlVideo) {
            ((SampleCastControlVideo) gsyVideoPlayer).migrateCastStateTo(this);
        }
    }

    private void migrateCastStateTo(SampleCastControlVideo target) {
        if (target == null || target == this) return;
        ++mConnectAttempt;
        if (!owns(mBoundSession)) return;
        target.mActiveDevice = mActiveDevice;
        target.mCastUrl = mCastUrl;
        target.mLastState = mBoundSession.getState();
        target.mRemoteLastPositionMs = mRemoteLastPositionMs;
        target.mRemoteLastDurationMs = mRemoteLastDurationMs;
        target.mLocalReleasedForCast = mLocalReleasedForCast;
        target.mPendingExit = mPendingExit;
        CastSession session = mBoundSession;
        clearRemoteUi();
        target.bindSession(session);
        target.showRemoteOverlay();
        target.mSessionListener.onStateChanged(session.getState());
    }

    /** Select a current renderer by name or IP address. */
    private void showCastEntryDialog() {
        // Snapshot 最新一次设备列表——CastCapability 已经保证在主线程回调，我们本地缓存即可。
        final List<CastDevice> devices = new ArrayList<>(mDevices);
        final String manualLabel = getContext().getString(R.string.cast_dialog_manual_entry);

        final int itemCount = devices.size() + 1;
        final CharSequence[] items = new CharSequence[itemCount];
        for (int i = 0; i < devices.size(); i++) {
            CastDevice d = devices.get(i);
            String name = d.getName() == null ? d.getId() : d.getName();
            String addr = d.getAddress() == null ? "" : d.getAddress();
            items[i] = name + "\n" + addr;
        }
        items[itemCount - 1] = manualLabel;

        AlertDialog.Builder b = new AlertDialog.Builder(getContext())
                .setTitle(R.string.cast_dialog_title);
        if (devices.isEmpty()) {
            b.setMessage(R.string.cast_dialog_no_devices)
                    .setNeutralButton(manualLabel, (dialog, which) -> showManualIpDialog());
        } else {
            b.setItems(items, (dialog, which) -> {
                if (which == itemCount - 1) showManualIpDialog();
                else connectTo(CastSelection.current(mDevices, devices.get(which)));
            });
        }
        b.setNegativeButton(android.R.string.cancel, null).show();
    }

    private void showManualIpDialog() {
        final EditText input = new EditText(getContext());
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setHint(R.string.cast_manual_dialog_hint);

        AlertDialog dialog = new AlertDialog.Builder(getContext())
                .setTitle(R.string.cast_manual_dialog_title)
                .setView(input)
                .setPositiveButton(android.R.string.ok, null)
                .setNegativeButton(android.R.string.cancel, null)
                .show();
        // Keep the input open for correction or retry while SSDP discovery continues.
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(button -> {
            String ip = input.getText().toString().trim();
            if (!isPlausibleIpv4(ip)) {
                input.setError(getContext().getString(R.string.cast_manual_invalid_ipv4, ip));
                return;
            }
            CastDevice device = CastSelection.byAddress(mDevices, ip);
            if (device == null) {
                input.setError(getContext().getString(R.string.cast_device_unavailable));
                return;
            }
            dialog.dismiss();
            connectTo(device);
        });
    }

    private void connectTo(final CastDevice device) {
        if (!isAttachedToWindow() || getCurrentPlayer() != this) return;
        if (device == null) {
            Toast.makeText(getContext(), R.string.cast_device_unavailable, Toast.LENGTH_SHORT).show();
            return;
        }
        final String url = getUrl();
        if (url == null || url.isEmpty()) {
            Toast.makeText(getContext(), R.string.cast_toast_no_url, Toast.LENGTH_SHORT).show();
            return;
        }
        final String title = resolveTitle();
        final Context ctx = getContext().getApplicationContext();
        final CastCapability cap = GSYVideoManager.instance().getCastCapability();
        // 主线程先把本地当前播放位置抓一份：投屏时把它作为起播位置带给远端（对齐 Chromecast
        // LOAD.currentTime 与 Media3 MediaItem.ClippingConfiguration.startPositionMs），
        // 断开塌陷时也用它来 seek 回本地。必须在 releaseAllVideos 之前读，否则 IJK 已释放
        // 会拿到 0，等同于"从头播 + 回本地也从头"的双重回退。
        long localPositionMs = 0L;
        try {
            localPositionMs = Math.max(0L, getCurrentPositionWhenPlaying());
        } catch (Throwable t) {
            Log.e(TAG, "connectTo: read local position failed", t);
        }
        final long startPositionMs = localPositionMs;
        mActiveDevice = device;
        mLastState = CastState.CONNECTING;
        applyCastEntryUi();
        final long attempt = ++mConnectAttempt;
        final Object binding = mPlaybackBinding;
        cap.connect(device, new CastProvider.ConnectCallback() {
            @Override public void onConnected(final CastSession session) {
                if (attempt != mConnectAttempt || !isAttachedToWindow() || binding != mPlaybackBinding
                        || !url.equals(getUrl()) || getCurrentPlayer() != SampleCastControlVideo.this
                        || (getGSYVideoManager().listener() != null && !isCurrentMediaListener())) {
                    cap.disconnectIfActive(session);
                    return;
                }
                // 16.0.0: local release synchronously calls onCompletion. Finish the handover
                // before attaching the remote controller so it cannot stop its own new session.
                if (isCurrentMediaListener()) GSYVideoManager.releaseAllVideos();
                if (attempt != mConnectAttempt || !isAttachedToWindow() || !url.equals(getUrl())
                        || cap.getActiveSession() != session
                        || (getGSYVideoManager().listener() != null && !isCurrentMediaListener())) {
                    cap.disconnectIfActive(session);
                    return;
                }
                mLocalReleasedForCast = true;
                mCastUrl = url;
                mRemoteLastPositionMs = startPositionMs;
                mRemoteLastDurationMs = 0;
                bindSession(session);
                showRemoteOverlay();
                applyCastEntryUi();
                Toast.makeText(ctx, ctx.getString(R.string.cast_toast_casting_to,
                        device.getName() == null ? device.getAddress() : device.getName()),
                        Toast.LENGTH_SHORT).show();
                send(owner -> owner.setMediaItem(new CastMediaInfo(url, title == null ? "" : title,
                        "video/mp4", 0L, startPositionMs)));
            }

            @Override public void onError(Throwable error) {
                if (attempt != mConnectAttempt || !isAttachedToWindow() || binding != mPlaybackBinding) return;
                mLastState = CastState.ERROR;
                Toast.makeText(ctx, ctx.getString(R.string.cast_toast_connect_failed,
                        error == null ? "?" : error.getMessage()), Toast.LENGTH_LONG).show();
                applyCastEntryUi();
            }
        });
    }

    @Override public void onVideoPause() {
        if (mCastSession) forwardPause();
        else super.onVideoPause();
    }

    @Override public void onVideoResume(boolean seek) {
        if (mCastSession) forwardPlay();
        else super.onVideoResume(seek);
    }

    @Override public void seekTo(long position) {
        if (!mCastSession) super.seekTo(position);
        else if (position >= 0) forwardSeek(position);
    }

    private interface RemoteAction {
        void submit(CastSession session);
    }

    private void send(RemoteAction action) {
        CastSession owner = mBoundSession;
        if (!owns(owner) || mPendingExit != null) return;
        CastCapability cap = GSYVideoManager.instance().getCastCapability();
        CAST_EXECUTOR.execute(() -> {
            if (cap.getActiveSession() == owner) action.submit(owner);
        });
    }

    private void forwardPause() { send(CastSession::pause); }
    private void forwardPlay() { send(CastSession::play); }
    private void forwardSeek(long positionMs) { send(session -> session.seekTo(positionMs)); }
    private void forwardVolume(float volume) { send(session -> session.setVolume(volume)); }

    private void showRemoteOverlay() {
        if (mCastRemoteOverlay == null) return;
        View surface = findViewById(R.id.surface_container);
        if (surface != null) surface.setVisibility(View.GONE);
        mCastRemoteOverlay.setVisibility(View.VISIBLE);
        if (mCastRemoteDevice != null) {
            mCastRemoteDevice.setText(mActiveDevice == null ? "" : mActiveDevice.getName());
        }
        updateRemoteOverlayProgress(mRemoteLastPositionMs, mRemoteLastDurationMs);
        refreshRemoteButton();
    }

    /**
     * 退出遥控模式：overlay 隐藏，surface_container 显回。真正的"重建 IJK"由
     * {@link #resumeLocalPlaybackAt(long)} 负责。
     */
    private void exitRemoteMode() {
        if (mCastRemoteOverlay != null) {
            mCastRemoteOverlay.setVisibility(View.GONE);
        }
        View surfaceContainer = findViewById(R.id.surface_container);
        if (surfaceContainer != null) {
            surfaceContainer.setVisibility(View.VISIBLE);
        }
        mRemoteSeekbarUserDragging = false;
    }

    /**
     * 断开投屏后，本地 IJK 已经被 release 掉了。这里 rebuild：走 startPlayLogic()
     * 让 GSY 走完 setup → prepare → start，然后 seek 到远端最后进度。
     */
    private void resumeLocalPlaybackAt(final long positionMs) {
        try {
            // GSY 提供的 helper：设置 seek 起点，然后触发 startPlayLogic
            setSeekOnStart(positionMs);
            startPlayLogic();
        } catch (Throwable t) {
            Log.e(TAG, "resumeLocalPlaybackAt failed", t);
        }
    }

    private void updateRemoteOverlayProgress(long positionMs, long durationMs) {
        if (mCastRemoteCurrent != null) {
            mCastRemoteCurrent.setText(formatDurationMs(positionMs));
        }
        if (mCastRemoteTotal != null && durationMs > 0) {
            mCastRemoteTotal.setText(formatDurationMs(durationMs));
        }
        if (mCastRemoteProgress != null && durationMs > 0) {
            int progress = (int) (positionMs * 1000L / durationMs);
            if (progress < 0) progress = 0;
            if (progress > 1000) progress = 1000;
            mCastRemoteProgress.setProgress(progress);
        }
    }

    private void refreshRemoteButton() {
        if (mCastRemotePlayPause == null) return;
        boolean showPlay = mLastState == CastState.PAUSED || mLastState == CastState.STOPPED
                || mLastState == CastState.ERROR || mLastState == CastState.IDLE;
        mCastRemotePlayPause.setImageResource(showPlay
                ? com.shuyu.gsyvideoplayer.R.drawable.video_click_play_selector
                : com.shuyu.gsyvideoplayer.R.drawable.video_click_pause_selector);
    }

    private static String formatDurationMs(long ms) {
        if (ms < 0) ms = 0;
        long totalSec = ms / 1000L;
        long h = totalSec / 3600L;
        long m = (totalSec % 3600L) / 60L;
        long s = totalSec % 60L;
        if (h > 0) {
            return String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, s);
        }
        return String.format(java.util.Locale.US, "%02d:%02d", m, s);
    }

    private String getUrl() {
        try {
            GSYBaseVideoPlayer current = getCurrentPlayer();
            if (current instanceof SampleCastControlVideo) {
                return ((SampleCastControlVideo) current).mOriginUrl;
            }
            return mOriginUrl;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private String resolveTitle() {
        try {
            GSYBaseVideoPlayer current = getCurrentPlayer();
            if (current instanceof SampleCastControlVideo) {
                return ((SampleCastControlVideo) current).mTitle;
            }
            return mTitle;
        } catch (Throwable ignored) {
            return mTitle;
        }
    }

    // ------------------------------------------------------------------
    // Session menu + UI helpers
    // ------------------------------------------------------------------

    private void showCastSessionMenu() {
        final String name = mActiveDevice == null || mActiveDevice.getName() == null
                ? getContext().getString(R.string.cast_entry_active_unknown_host)
                : mActiveDevice.getName();
        String[] items = new String[] {
                getContext().getString(R.string.cast_session_menu_switch),
                getContext().getString(R.string.cast_session_menu_disconnect),
                getContext().getString(R.string.cast_session_menu_resume_local),
        };
        new AlertDialog.Builder(getContext())
                .setTitle(getContext().getString(R.string.cast_session_menu_title, name))
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        switch (which) {
                            case 0:
                                requestExit(Exit.SWITCH);
                                break;
                            case 1:
                                disconnectFromReceiver(false);
                                break;
                            case 2:
                                disconnectFromReceiver(true);
                                break;
                            default:
                                break;
                        }
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    protected void disconnectFromReceiver(boolean resumeLocal) {
        requestExit(resumeLocal ? Exit.RESUME : Exit.DISCONNECT);
    }

    private void requestExit(Exit exit) {
        if (!owns(mBoundSession) || mPendingExit != null) return;
        if (mBoundSession.getState() == CastState.STOPPED) {
            mPendingExit = exit;
            finishRemote(mBoundSession);
            return;
        }
        send(CastSession::stop);
        mPendingExit = exit;
    }

    // 16.0.0: submission is not acknowledgement. Keep the controller on rejected Stop,
    // timeout or telemetry loss. Only an acknowledged end can transfer playback back.
    private void finishRemote(CastSession owner) {
        if (!owns(owner) || owner.getState() != CastState.STOPPED) return;
        Exit exit = mPendingExit;
        boolean resume = mLocalReleasedForCast && (exit == Exit.RESUME || exit == null);
        long position = mRemoteLastPositionMs;
        String source = mCastUrl;
        CastCapability cap = GSYVideoManager.instance().getCastCapability();
        clearRemoteUi();
        if (!cap.disconnectIfActive(owner) || cap.getActiveSession() != null || !isShown()
                || source == null || !source.equals(getUrl()) || getCurrentPlayer() != this
                || (getGSYVideoManager().listener() != null && !isCurrentMediaListener())) return;
        Activity host = CommonUtil.scanForActivity(getContext());
        if (host == null || host.isFinishing() || host.isDestroyed()) return;
        if (host instanceof LifecycleOwner && !((LifecycleOwner) host).getLifecycle().getCurrentState()
                .isAtLeast(Lifecycle.State.RESUMED)) return;
        if (exit != null) Toast.makeText(getContext(), R.string.cast_toast_disconnected, Toast.LENGTH_SHORT).show();
        if (exit == Exit.SWITCH) showCastEntryDialog();
        else if (resume) resumeLocalPlaybackAt(position);
    }

    private void clearRemoteUi() {
        detachSessionListener();
        mBoundSession = null;
        mCastSession = false;
        mLocalReleasedForCast = false;
        mActiveDevice = null;
        mCastUrl = null;
        mPendingExit = null;
        mLastState = CastState.IDLE;
        exitRemoteMode();
        applyCastEntryUi();
    }

    private void applyCastEntryUi() {
        if (mCastEntry == null) {
            return;
        }
        if (!mCastSession) {
            mCastEntry.setText(R.string.cast_entry_label);
            if (mCastStatusChip != null) {
                mCastStatusChip.setVisibility(View.GONE);
                mCastStatusChip.setText("");
            }
            return;
        }
        String tag = (mActiveDevice == null || mActiveDevice.getName() == null)
                ? getContext().getString(R.string.cast_entry_active_unknown_host)
                : mActiveDevice.getName();
        mCastEntry.setText(getContext().getString(R.string.cast_entry_active_prefix, tag));
        if (mCastStatusChip != null) {
            mCastStatusChip.setVisibility(View.VISIBLE);
            mCastStatusChip.setText(stateLabel(mLastState));
        }
    }

    private String stateLabel(CastState state) {
        int resId;
        if (state == null) state = CastState.IDLE;
        switch (state) {
            case CONNECTING: resId = R.string.cast_state_connecting; break;
            case LOADING:    resId = R.string.cast_state_loading; break;
            case PLAYING:    resId = R.string.cast_state_playing; break;
            case PAUSED:     resId = R.string.cast_state_paused; break;
            case BUFFERING:  resId = R.string.cast_state_buffering; break;
            case STOPPED:    resId = R.string.cast_state_stopped; break;
            case ERROR:      resId = R.string.cast_state_error; break;
            case IDLE:
            default:         resId = R.string.cast_state_idle; break;
        }
        return getContext().getString(resId);
    }

    public boolean isCastSessionActive() {
        GSYBaseVideoPlayer current = getCurrentPlayer();
        return current instanceof SampleCastControlVideo && ((SampleCastControlVideo) current).mCastSession;
    }

    @Override protected void onDetachedFromWindow() {
        ++mConnectAttempt;
        GSYVideoManager.instance().getCastCapability().removeListener(mCapListener);
        detachSessionListener();
        super.onDetachedFromWindow();
    }

    /**
     * Lightweight IPv4 sanity check for the manual-entry dialog.
     */
    public static boolean isPlausibleIpv4(String s) {
        if (s == null || s.isEmpty()) {
            return false;
        }
        String[] parts = s.split("\\.", -1);
        if (parts.length != 4) {
            return false;
        }
        for (String part : parts) {
            if (part.isEmpty() || part.length() > 3) {
                return false;
            }
            for (int i = 0; i < part.length(); i++) {
                char c = part.charAt(i);
                if (c < '0' || c > '9') {
                    return false;
                }
            }
            int v;
            try {
                v = Integer.parseInt(part);
            } catch (NumberFormatException e) {
                return false;
            }
            if (v < 0 || v > 255) {
                return false;
            }
        }
        return true;
    }
}
