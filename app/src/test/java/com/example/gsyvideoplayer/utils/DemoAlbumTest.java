package com.example.gsyvideoplayer.utils;

import android.app.Application;
import android.content.ContentProvider;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.provider.MediaStore;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowContentResolver;

import java.io.ByteArrayOutputStream;
import java.io.IOException;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** 16.0.0：模拟相册无空间、拒绝创建和拒绝发布，防止误报成功或留下空图片。 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = Application.class, manifest = Config.NONE)
public class DemoAlbumTest {
    private static final Uri ITEM = Uri.parse("content://media/external/images/media/42");
    private ContentResolver resolver;
    private boolean insertRejected;
    private boolean publishRejected;
    private boolean closeFails;
    private boolean closed;
    private int updates;
    private int deleted;
    private ContentValues inserted;

    @Before public void album() {
        resolver = RuntimeEnvironment.getApplication().getContentResolver();
        ShadowContentResolver.registerProviderInternal("media", new ContentProvider() {
            @Override public boolean onCreate() { return true; }
            @Override public Cursor query(Uri u, String[] p, String s, String[] a, String order) { return null; }
            @Override public String getType(Uri uri) { return null; }
            @Override public Uri insert(Uri uri, ContentValues values) {
                assertEquals(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, uri);
                inserted = new ContentValues(values);
                return insertRejected ? null : ITEM;
            }
            @Override public int update(Uri uri, ContentValues values, String where, String[] args) {
                assertEquals(ITEM, uri);
                assertTrue("publish must follow close", closed);
                assertEquals(Integer.valueOf(0), values.getAsInteger(MediaStore.Images.Media.IS_PENDING));
                updates++;
                return publishRejected ? 0 : 1;
            }
            @Override public int delete(Uri uri, String where, String[] args) {
                assertEquals(ITEM, uri);
                deleted++;
                return 1;
            }
        });
        shadowOf(resolver).registerOutputStream(ITEM, new ByteArrayOutputStream() {
            @Override public void close() throws IOException {
                closed = true;
                if (closeFails) throw new IOException("out of space");
                super.close();
            }
        });
    }

    private boolean save() {
        return CommonUtil.saveImage(resolver, "shot.gif", "image/gif", out -> {
            out.write(1);
            return true;
        });
    }

    @Test public void publishesOnlyAfterClose() {
        assertTrue(save());
        assertEquals("image/gif", inserted.getAsString(MediaStore.Images.Media.MIME_TYPE));
        assertEquals(Integer.valueOf(1), inserted.getAsInteger(MediaStore.Images.Media.IS_PENDING));
        assertEquals(1, updates);
        assertEquals(0, deleted);
    }

    @Test public void nullInsertNeverDeletesCollection() {
        insertRejected = true;
        assertFalse(save());
        assertFalse(closed);
        assertEquals(0, deleted);
    }

    @Test public void failedEncodingRollsBackOwnedItem() {
        assertFalse(CommonUtil.saveImage(resolver, "shot.jpg", "image/jpeg", out -> false));
        assertTrue(closed);
        assertEquals(0, updates);
        assertEquals(1, deleted);
    }

    @Test public void closeFailureDoesNotPublish() {
        closeFails = true;
        assertFalse(save());
        assertEquals(0, updates);
        assertEquals(1, deleted);
    }

    @Test public void failedPublishDoesNotClaimSuccess() {
        publishRejected = true;
        assertFalse(save());
        assertEquals(1, updates);
        assertEquals(1, deleted);
    }
}
