package com.shuyu.gsyvideoplayer.cache;

import android.content.Context;
import android.net.Uri;
import com.danikula.videocache.HttpProxyCacheServer;
import com.danikula.videocache.ProxyRequest;
import com.danikula.videocache.file.FileCache;
import com.shuyu.gsyvideoplayer.GSYVideoBaseManager;
import com.shuyu.gsyvideoplayer.core.PlaybackMetrics;
import com.shuyu.gsyvideoplayer.ManagerPluginTest.ManifestDriver;
import android.os.Looper;
import org.robolectric.Shadows;
import java.io.File;
import java.lang.reflect.Proxy;
import java.util.*;
import java.util.concurrent.*;
import javax.net.ssl.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import tv.danmaku.ijk.media.player.IMediaPlayer;
import static org.junit.Assert.*;

/** 17.0.0. Prepare, play and prefetch share a scoped writer without leaking authentication headers. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, manifest = Config.NONE)
public class SharedProxyApiTest {
    @Rule public TemporaryFolder files = new TemporaryFolder();
    private final Context app = RuntimeEnvironment.getApplication();
    private final String url = "https://media.example.test/a.mp4";
    private final Map<String,String> headers = Collections.singletonMap("X-User", "viewer-A");
    private final ProxyCacheManager proxy = new ProxyCacheManager();

    @After public void restore() {
        proxy.release();
        ProxyCacheManager.clearFileNameGenerator();
        ProxyCacheManager.instance().setProxy(null);
    }

    @Test public void preparedPlaybackAndIndependentReaderShareACompletedScopedFile() throws Exception {
        File parent = files.getRoot();
        ProxyCacheManager.setFileNameGenerator(u -> "my-video");
        File target = new File(ProxyCacheManager.cacheFilePath(app,parent,url,headers));
        assertTrue(target.getName().endsWith("-gsy-my-video"));
        FileCache writer = new FileCache(target);
        try {
            writer.append(new byte[]{9,6,7},3);
            writer.complete();
        } finally { writer.close(); }
        ICacheManager cache = proxy;
        assertTrue(cache.cachePreview(app,parent,url,headers));
        assertFalse(cache.cachePreview(app,parent,url));
        assertFalse(proxy.cachePreview(app,parent,url,Collections.singletonMap("X-User","viewer-B")));
        // Drive both preparation and data-source binding through the public manager.
        class Host extends GSYVideoBaseManager {
            Host() { init(); initContext(app); setPlaybackFactories(ManifestDriver.class, null); }
            @Override protected ICacheManager getCacheManager() { return proxy; }
        }
        Host host = new Host();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        try (ProxyCacheManager.SharedSubscription reader = ProxyCacheManager.subscribe(app,parent,
                new ProxyRequest(url,headers), (file,source,progress) -> {})) {
            assertTrue(reader.isCached());
            host.prepare(url, headers, false, 1f, true, parent);
            try {
                while (!host.isPlaying() && System.nanoTime() < deadline) {
                    Shadows.shadowOf(Looper.getMainLooper()).idle();
                    assertNull(host.getController().state().error);
                    Thread.sleep(2);
                }
                assertTrue(host.isPlaying());
                ManifestDriver sink = (ManifestDriver) host.getPlayer();
                assertEquals(Uri.fromFile(target).toString(), sink.route);
                assertEquals(Collections.emptyMap(), sink.headers);
                assertTrue(host.isCacheFile());
                assertTrue(cache.hadCached());
                assertTrue(host.getController().capability(PlaybackMetrics.class).isCacheFile());
            } finally { host.releaseMediaPlayer(); }
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertFalse(cache.hadCached());
            assertEquals(Uri.fromFile(target).toString(), reader.getPlaybackUrl());
        }
        ExecutorService worker = Executors.newSingleThreadExecutor();
        try {
            worker.submit(() -> cache.clearCache(app,parent,url)).get(5,TimeUnit.SECONDS);
            assertFalse(target.exists());
            assertFalse(proxy.cachePreview(app,parent,url,headers));
        } finally { worker.shutdownNow(); }
    }

    @Test public void manifestAndLiveUrlsKeepOriginalSourceAndCopiedHeaders() throws Exception {
        List<Object[]> calls = new ArrayList<>();
        IMediaPlayer player = (IMediaPlayer) Proxy.newProxyInstance(IMediaPlayer.class.getClassLoader(),
            new Class[]{IMediaPlayer.class}, (o, method, args) -> {calls.add(args);return null;});
        for (String media : Arrays.asList(url+".m3u8", url+".mpd", "rtsp://example.test/video")) {
            Map<String,String> input = new HashMap<>(headers);
            proxy.doCacheLogic(app,player,media,input,files.getRoot());
            input.clear();
            Object[] last = calls.get(calls.size()-1);
            assertEquals(media, last[1].toString());
            assertEquals(headers, last[2]);
            assertFalse(proxy.hadCached());
        }
    }

    @Test public void suppliedProxyIsBorrowedAndShutdownCausesFreshAcquisition() {
        ProxyCacheManager shared = ProxyCacheManager.instance();
        HttpProxyCacheServer own = shared.newProxy(app);
        shared.setProxy(own);
        try {
            assertSame(own,ProxyCacheManager.getProxy(app));
            assertSame(own,ProxyCacheManager.getProxy(app,null));
            shared.release();
            assertFalse(own.isShutdown());
        } finally { own.shutdown(); }
        HttpProxyCacheServer other = ProxyCacheManager.getProxy(app);
        try { assertNotSame(own,other); assertFalse(other.isShutdown()); }
        finally { other.shutdown(); }
    }

    @Test public void proxyConfigurationAndRequestHeadersAreSnapshots() {
        HostnameVerifier verifier = (host,session) -> false;
        proxy.setHostnameVerifier(verifier);
        assertSame(verifier,proxy.getHostnameVerifier());
        TrustManager original = new TrustManager(){};
        TrustManager[] source = {original};
        proxy.setTrustAllCerts(source);
        source[0] = null;
        assertSame(original,proxy.getTrustAllCerts()[0]);
        proxy.getTrustAllCerts()[0] = null;
        assertSame(original,proxy.getTrustAllCerts()[0]);
        proxy.setTrustAllCerts(null);
        assertNull(proxy.getTrustAllCerts());
        Map<String,String> supplied = new HashMap<>(headers);
        ProxyCacheUserAgentHeadersInjector injector = new ProxyCacheUserAgentHeadersInjector(supplied);
        supplied.clear();
        assertEquals(headers,injector.addHeaders(url));
        assertThrows(UnsupportedOperationException.class, () -> injector.addHeaders(url).clear());
        ProxyCacheManager.setFileNameGenerator(u -> "../file");
        assertThrows(IllegalArgumentException.class, () -> proxy.cachePreview(app, files.getRoot(),url));
    }
}
