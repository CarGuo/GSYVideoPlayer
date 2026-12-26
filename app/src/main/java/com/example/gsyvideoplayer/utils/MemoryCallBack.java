package com.example.gsyvideoplayer.utils;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.danikula.videocache.ProxyRequest;
import com.shuyu.gsyvideoplayer.cache.ProxyCacheManager;

import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

import okhttp3.Call;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * 16.0.0：预下载和播放使用同一组请求头及同一缓存服务，各自持有独立订阅。
 * 后台串行清理，停止后可重新启动，避免每个数据块都往主线程发送进度消息。
 */
public final class MemoryCallBack {
    private static final Executor IO = Executors.newSingleThreadExecutor();
    private static final OkHttpClient CLIENT = new OkHttpClient();
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean cancelled;
    private volatile Call call;

    public void start(Context app, String url, Map<String, String> headers, Consumer<Boolean> result) {
        ProxyRequest request = new ProxyRequest(url, headers);
        IO.execute(() -> {
            if (cancelled) return;
            boolean success;
            try {
                success = prefetch(app, request);
            } catch (IOException | RuntimeException failure) {
                success = false;
            } finally {
                call = null;
            }
            boolean completed = success;
            main.post(() -> {
                if (!cancelled) result.accept(completed);
            });
        });
    }

    private boolean prefetch(Context app, ProxyRequest request) throws IOException {
        try (ProxyCacheManager.SharedSubscription subscription =
                     ProxyCacheManager.subscribe(app, null, request, null)) {
            String route = subscription.getPlaybackUrl();
            if (cancelled) return false;
            if (route.startsWith("file:")) return true;
            call = CLIENT.newCall(new Request.Builder().url(route).build());
            if (cancelled) return false;
            try (Response response = call.execute()) {
                ResponseBody body = response.body();
                if (!response.isSuccessful() || body == null) return false;
                try (InputStream input = body.byteStream()) {
                    byte[] buffer = new byte[32 * 1024];
                    while (!cancelled && input.read(buffer) != -1) {
                        // The local proxy persists the bytes.
                    }
                }
            }
            return !cancelled && subscription.isCached();
        }
    }

    public void cancel() {
        cancelled = true;
        Call active = call;
        if (active != null) active.cancel();
    }
}
