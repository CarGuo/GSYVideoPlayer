package tv.danmaku.ijk.media.exo2;

import android.net.Uri;

import androidx.media3.common.C;
import androidx.media3.exoplayer.dash.DashMediaSource;
import androidx.media3.exoplayer.hls.HlsMediaSource;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.source.ProgressiveMediaSource;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

/** 16.0.0: check the actual Media3 source selected before any network or asset I/O. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, manifest = Config.NONE)
public class MediaSourceRoutingTest {
    private final ExoSourceManager manager =
        ExoSourceManager.newInstance(RuntimeEnvironment.getApplication(), null);

    @After public void release() {
        ExoSourceManager.resetExoMediaSourceInterceptListener();
        manager.release();
    }

    private MediaSource source(String url, String extension) {
        return manager.getMediaSource(url, false, false, false, null, extension);
    }

    private Uri asset(String url) {
        return source(url, null).getMediaItem().localConfiguration.uri;
    }

    @Test public void assetAuthorityIsPartOfTheFileNameAfterInterception() {
        List<String> inputs = new ArrayList<>();
        ExoSourceManager.setExoMediaSourceInterceptListener((ExoMediaSourceInterceptListener)
            Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{ExoMediaSourceInterceptListener.class},
                (proxy, method, args) -> {
                    if ("getMediaSource".equals(method.getName())) inputs.add((String) args[0]);
                    return null;
                }));
        String url = "assets://a%20b/clip%23%252F.mp4?v=2#t";
        Uri item = asset(url);
        assertEquals(url, inputs.get(0));
        assertEquals("/a b/clip#%2F.mp4", item.getPath());
        assertEquals("v=2", item.getEncodedQuery());
        assertEquals("t", item.getFragment());
        assertEquals("/clip.mp4", asset("assets://clip.mp4").getPath());
        assertEquals("/dir/clip.mp4", asset("assets://dir/clip.mp4").getPath());
        assertEquals("/dir/clip.mp4", asset("assets:///dir/clip.mp4").getPath());
        assertEquals("asset:///dir/clip.mp4", asset("asset:///dir/clip.mp4").toString());
    }

    @Test public void assetPathCannotEscapeThroughEncodedSegments() {
        for (String url : new String[]{"assets://../clip.mp4", "assets:///dir/%2e%2e/clip.mp4",
                "assets://dir%2F..%2Fclip.mp4", "assets:///dir%5C..%5Cclip.mp4", "assets:///"}) {
            assertThrows(url, IllegalArgumentException.class, () -> asset(url));
        }
    }

    @Test public void dottedAndBareExtensionsChooseTheSameAdaptiveSource() {
        String url = "https://media.invalid/play?id=1";
        for (String override : new String[]{"m3u8", ".M3U8"}) {
            assertEquals(C.CONTENT_TYPE_HLS, ExoSourceManager.inferContentType(Uri.parse(url), override));
            assertTrue(source(url, override) instanceof HlsMediaSource);
        }
        for (String override : new String[]{"mpd", ".MPD"}) {
            assertEquals(C.CONTENT_TYPE_DASH, ExoSourceManager.inferContentType(url, override));
            assertTrue(source(url, override) instanceof DashMediaSource);
        }
        assertTrue(source(url, null) instanceof ProgressiveMediaSource);
        assertTrue(source("https://media.invalid/list.m3u8?token=1", "") instanceof HlsMediaSource);
    }
}
