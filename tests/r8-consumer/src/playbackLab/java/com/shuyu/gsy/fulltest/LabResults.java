package com.shuyu.gsy.fulltest;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.util.AtomicFile;
import android.util.Log;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** 16.0.0: shell-only, fixed read-only result file. No intents, media paths or headers recorded. */
public final class LabResults extends ContentProvider {
    static File file(Context context) { return new File(context.getCacheDir(), "measurement.txt"); }
    // 17.0.0. Log buffers can drop terminal results under load. Publish a complete
    // marker on the test worker. The existing DUMP-only provider is read-only.
    static void terminal(Context context, String test, int run, boolean passed) {
        AtomicFile output = new AtomicFile(file(context));
        FileOutputStream stream = null;
        try {
            stream = output.startWrite();
            String result = test + " " + run + (passed ? " PASS" : " FAIL");
            stream.write(result.getBytes(StandardCharsets.US_ASCII));
            output.finishWrite(stream);
        } catch (IOException problem) {
            if (stream != null) output.failWrite(stream);
            Log.e("GSYDeviceTest", "Unable to persist test result", problem);
        }
    }

    @Override public boolean onCreate() { return true; }
    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"r".equals(mode) || !"/last".equals(uri.getPath()) || getContext() == null) {
            throw new FileNotFoundException();
        }
        return ParcelFileDescriptor.open(file(getContext()), ParcelFileDescriptor.MODE_READ_ONLY);
    }
    @Override public String getType(Uri uri) { return "text/plain"; }
    @Override public Cursor query(Uri uri, String[] projection, String where, String[] args, String order) {
        throw new UnsupportedOperationException();
    }
    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues values, String where, String[] args) {
        throw new UnsupportedOperationException();
    }
    @Override public int delete(Uri uri, String where, String[] args) { throw new UnsupportedOperationException(); }
}
