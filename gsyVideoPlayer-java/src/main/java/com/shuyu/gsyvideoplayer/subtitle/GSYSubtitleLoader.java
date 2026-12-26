package com.shuyu.gsyvideoplayer.subtitle;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;

import com.shuyu.gsyvideoplayer.utils.Debuger;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.Charset;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public class GSYSubtitleLoader {
    public interface Callback {
        void onLoaded(GSYSubtitleSource source, GSYSubtitleProvider provider);
        void onFailed(GSYSubtitleSource source, Exception error);
    }

    // Post-15.0.0 / U05: cap decoded input even if Content-Length is absent or compressed.
    static final int MAX_BYTES = 4 * 1024 * 1024;
    static final int MAX_CUES = 100_000;
    private static final ExecutorService CLOSER = Executors.newSingleThreadExecutor(
            task -> new Thread(task, "GSY-SubtitleClose"));
    private final ExecutorService executorService = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private volatile Request active;

    public synchronized void load(Context context, GSYSubtitleSource source, Callback callback) {
        cancelCurrent();
        Request request = new Request();
        active = request;
        request.future = executorService.submit(() -> {
            try {
                String data = request.read(context, source);
                request.checkActive();
                GSYSubtitleParser parser = GSYSubtitleParserFactory.create(source.getMimeType());
                List<GSYSubtitleCue> cues = parser.parse(data);
                request.checkActive();
                GSYSubtitleProvider provider = new GSYSubtitleProvider(cues);
                mainHandler.post(() -> {
                    if (active == request) callback.onLoaded(source, provider);
                });
            } catch (Exception error) {
                if (active != request) return;
                Debuger.printfWarning("GSY subtitle load failed: " + error.getClass().getSimpleName());
                mainHandler.post(() -> {
                    if (active == request) callback.onFailed(source, error);
                });
            } finally {
                request.close();
            }
        });
    }

    public synchronized void cancelCurrent() {
        Request request = active;
        active = null;
        if (request != null) {
            request.future.cancel(true);
            // Interrupt alone cannot unblock every HTTP or ContentResolver stream.
            if (request.connection != null || request.stream != null) CLOSER.execute(request::close);
        }
    }

    public synchronized void release() {
        cancelCurrent();
        executorService.shutdownNow();
    }

    private final class Request {
        Future<?> future;
        volatile InputStream stream;
        volatile HttpURLConnection connection;

        void checkActive() throws InterruptedIOException {
            if (active != this || Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
        }

        String read(Context context, GSYSubtitleSource source) throws Exception {
            String url = source.getUrl();
            if (TextUtils.isEmpty(url)) throw new IllegalArgumentException("Subtitle url is empty");
            Uri uri = Uri.parse(url);
            String scheme = uri.getScheme();
            checkActive();
            InputStream input;
            if ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme)) {
                HttpURLConnection http = openHttpWithSafeRedirects(url, source.getHeaders());
                input = http.getInputStream();
            } else if ("assets".equalsIgnoreCase(scheme)) {
                String authority = uri.getAuthority();
                String path = uri.getPath();
                String assetPath = (authority != null && !authority.isEmpty())
                        ? authority + (path == null ? "" : path)
                        : path;
                if (assetPath == null) throw new IOException("Empty asset subtitle path");
                while (assetPath.startsWith("/")) assetPath = assetPath.substring(1);
                input = context.getAssets().open(assetPath);
            } else if ("file".equalsIgnoreCase(scheme) && uri.getPath() != null
                    && uri.getPath().startsWith("/android_asset/")) {
                input = context.getAssets().open(uri.getPath().substring("/android_asset/".length()));
            } else if ("file".equalsIgnoreCase(scheme) || TextUtils.isEmpty(scheme)) {
                input = new FileInputStream(new File(TextUtils.isEmpty(scheme) ? url : uri.getPath()));
            } else {
                input = context.getContentResolver().openInputStream(uri);
            }
            if (input == null) throw new IOException("Missing subtitle stream");
            stream = input;
            checkActive();
            byte[] bytes = readAll(new BufferedInputStream(input));
            String charset = TextUtils.isEmpty(source.getCharsetName()) ? "UTF-8" : source.getCharsetName();
            return new String(bytes, Charset.forName(charset));
        }

        private HttpURLConnection openHttpWithSafeRedirects(String url, Map<String, String> headers) throws IOException {
            URL original = new URL(url);
            URL target = original;
            for (int hop = 0; hop <= 5; hop++) {
                checkActive();
                if (!"http".equalsIgnoreCase(target.getProtocol()) && !"https".equalsIgnoreCase(target.getProtocol())) {
                    throw new IOException("Unsupported subtitle scheme");
                }
                HttpURLConnection http = (HttpURLConnection) target.openConnection();
                connection = http;
                http.setInstanceFollowRedirects(false);
                http.setConnectTimeout(15000);
                http.setReadTimeout(15000);
                if (sameOrigin(original, target) && headers != null) {
                    for (Map.Entry<String, String> entry : headers.entrySet()) {
                        if (entry.getKey() != null && entry.getValue() != null) {
                            http.setRequestProperty(entry.getKey(), entry.getValue());
                        }
                    }
                }
                int status = http.getResponseCode();
                if (status != 301 && status != 302 && status != 303 && status != 307 && status != 308) {
                    return http;
                }
                String location = http.getHeaderField("Location");
                http.disconnect();
                if (location == null) throw new IOException("Missing subtitle redirect location");
                URL next = new URL(target, location);
                if ("https".equalsIgnoreCase(target.getProtocol()) && !"https".equalsIgnoreCase(next.getProtocol())) {
                    throw new IOException("Refused insecure subtitle redirect");
                }
                target = next;
            }
            throw new IOException("Too many subtitle redirects");
        }

        private boolean sameOrigin(URL first, URL second) {
            int p1 = first.getPort() == -1 ? first.getDefaultPort() : first.getPort();
            int p2 = second.getPort() == -1 ? second.getDefaultPort() : second.getPort();
            return first.getProtocol().equalsIgnoreCase(second.getProtocol())
                    && first.getHost().equalsIgnoreCase(second.getHost())
                    && p1 == p2;
        }

        void close() {
            HttpURLConnection http;
            InputStream input;
            synchronized (this) {
                http = connection;
                connection = null;
                input = stream;
                stream = null;
            }
            try {
                if (input != null) input.close();
            } catch (IOException ignored) {
                // The read result has already been dispatched or cancelled.
            } finally {
                if (http != null) http.disconnect();
            }
        }
    }

    static byte[] readAll(InputStream input) throws IOException {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int length;
        while ((length = input.read(buffer)) != -1) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
            if (data.size() > MAX_BYTES - length) throw new IOException("Subtitle byte limit exceeded");
            data.write(buffer, 0, length);
        }
        return data.toByteArray();
    }
}
