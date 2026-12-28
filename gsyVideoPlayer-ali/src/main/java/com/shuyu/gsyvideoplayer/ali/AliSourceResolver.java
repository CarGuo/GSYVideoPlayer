package com.shuyu.gsyvideoplayer.ali;

import android.content.Context;
import android.content.res.Resources;
import android.net.Uri;
import android.util.TypedValue;

import com.shuyu.gsyvideoplayer.core.PlaybackItem;
import com.shuyu.gsyvideoplayer.core.engine.PlaybackSourceResolver;
import com.shuyu.gsyvideoplayer.proxy.ProxyPlaybackSourceResolver;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.util.List;

/**
 * 17.0.0. AliyunPlayer's URL API cannot address a slice of an APK. Unpack only
 * packaged resources, on the resolver worker, with one private file per attempt.
 */
final class AliSourceResolver implements PlaybackSourceResolver {
    private final PlaybackSourceResolver delegate;

    private final boolean stageContent;

    AliSourceResolver(PlaybackSourceResolver delegate) { this(delegate, false); }

    AliSourceResolver(PlaybackSourceResolver delegate, boolean stageContent) {
        this.stageContent = stageContent;
        if (delegate == null) throw new IllegalArgumentException("Missing source resolver");
        this.delegate = delegate;
    }

    static PlaybackSourceResolver defaults() {
        ProxyPlaybackSourceResolver proxy = new ProxyPlaybackSourceResolver();
        // A numeric resource ID has no extension for the progressive cache classifier.
        return (app, item) -> packaged(Uri.parse(item.url))
            ? new Source(item.url, null, null) : proxy.resolve(app, item);
    }

    @Override public Source resolve(Context app, PlaybackItem item) throws IOException {
        Source source = delegate.resolve(app, item);
        if (source == null) throw new IOException("Missing Ali playback source");
        try {
            Uri uri = Uri.parse(source.url);
            // 17.0.0. A picker grants content access to the host, not to the native URL loader.
            // Only the approved Uri is staged. Keep the private file leased to this attempt.
            if (stageContent && "content".equals(uri.getScheme())) {
                checkCancelled();
                String mime = app.getContentResolver().getType(uri);
                String suffix = mime == null ? null : android.webkit.MimeTypeMap.getSingleton()
                    .getExtensionFromMimeType(mime);
                if (suffix == null && item.overrideExtension != null) {
                    String candidate = item.overrideExtension.trim();
                    while (candidate.startsWith(".")) candidate = candidate.substring(1);
                    if (!candidate.isEmpty() && candidate.indexOf('/') < 0 && candidate.indexOf('\\') < 0) {
                        suffix = candidate;
                    }
                }
                return unpack(app, source, suffix == null ? "selection.media" : "selection." + suffix,
                    app.getContentResolver().openInputStream(uri));
            }
            if (!packaged(uri)) return source;
            checkCancelled();
            if ("android.resource".equals(uri.getScheme())) {
                if (!app.getPackageName().equals(uri.getAuthority())) {
                    throw new IOException("Expected a resource from the host application");
                }
                String name = resourceName(app.getResources(), uri);
                return unpack(app, source, name, app.getContentResolver().openInputStream(uri));
            }
            String name = assetName(uri);
            return unpack(app, source, name, app.getAssets().open(name));
        } catch (IOException | RuntimeException | Error failure) {
            source.close();
            throw failure;
        }
    }

    private static boolean packaged(Uri uri) {
        String scheme = uri.getScheme();
        return "android.resource".equals(scheme) || "assets".equals(scheme) || "asset".equals(scheme)
            || ("file".equals(scheme) && uri.getPath() != null && uri.getPath().startsWith("/android_asset/"));
    }

    private static String resourceName(Resources resources, Uri uri) throws IOException {
        List<String> parts = uri.getPathSegments();
        if (parts.size() == 2 && "raw".equals(parts.get(0))) return parts.get(1);
        if (parts.size() != 1) throw new IOException("Invalid resource path");
        try {
            int id = Integer.parseInt(parts.get(0));
            if (!"raw".equals(resources.getResourceTypeName(id))) throw new IOException("Expected a raw resource");
            TypedValue value = new TypedValue();
            resources.getValue(id, value, true);
            return String.valueOf(value.string);
        } catch (NumberFormatException | Resources.NotFoundException e) {
            throw new IOException("Invalid resource ID", e);
        }
    }

    private static String assetName(Uri uri) throws IOException {
        String path = uri.getPath();
        if ("file".equals(uri.getScheme())) path = path.substring("/android_asset/".length());
        else path = (uri.getAuthority() == null ? "" : uri.getAuthority()) + (path == null ? "" : path);
        if (path.startsWith("/")) path = path.substring(1);
        for (String part : path.split("/", -1)) {
            if (part.isEmpty() || ".".equals(part) || "..".equals(part)) throw new IOException("Invalid asset path");
        }
        return path;
    }

    private static void checkCancelled() throws InterruptedIOException {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Media unpack cancelled");
    }

    static Source unpack(Context app, Source lease, String name, InputStream in) throws IOException {
        if (in == null) throw new IOException("Cannot open packaged media");
        File tmp = null;
        boolean complete = false;
        try {
            try (InputStream stream = in) {
                int dot = name.lastIndexOf('.');
                String extension = dot < 0 ? "" : name.substring(dot + 1);
                String suffix = extension.matches("[A-Za-z0-9]{1,8}") ? "." + extension : ".media";
                tmp = File.createTempFile("gsy-ali-", suffix, app.getCacheDir());
                try (FileOutputStream out = new FileOutputStream(tmp)) {
                    byte[] chunk = new byte[64 * 1024];
                    int read;
                    while ((read = stream.read(chunk)) != -1) {
                        checkCancelled();
                        out.write(chunk, 0, read);
                    }
                }
            }
            File file = tmp;
            checkCancelled();
            if (file.length() == 0) throw new IOException("Empty packaged media");
            Source local = new Source(file.getAbsolutePath(), null, () -> {
                try { remove(file); } finally { lease.close(); }
            });
            complete = true;
            return local;
        } finally {
            if (!complete && tmp != null) remove(tmp);
        }
    }

    private static void remove(File file) {
        if (!file.delete() && file.exists()) throw new IllegalStateException("Ali media cleanup failed");
    }
}
