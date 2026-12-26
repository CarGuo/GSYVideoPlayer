package com.shuyu.gsyvideoplayer.compose.native_;
import android.content.Context;
import com.shuyu.gsyvideoplayer.cache.*;
import com.shuyu.gsyvideoplayer.utils.CommonUtil;
import java.io.File;
import android.view.ContextThemeWrapper;
import com.shuyu.gsyvideoplayer.GSYVideoManager;
import com.shuyu.gsyvideoplayer.listener.GSYMediaPlayerListener;
import com.shuyu.gsyvideoplayer.listener.GSYSampleCallBack;
import com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer;
import com.shuyu.gsyvideoplayer.video.base.GSYVideoViewBridge;
import java.util.*;
import java.lang.reflect.Proxy;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk=33)
@LooperMode(LooperMode.Mode.PAUSED)
public class PlaybackCommandTest {
  final Context context=new ContextThemeWrapper(RuntimeEnvironment.getApplication(),androidx.appcompat.R.style.Theme_AppCompat);
  @After public void done(){GSYVideoManager.changeManager(null);}
  public static class Preview extends ProxyCacheManager {
    static boolean hit;
    @Override public boolean cachePreview(Context c,File f,String u,Map<String,String> h){return hit;}
  }
  @Test public void uncachedPlaybackNeedsWarning(){
    class V extends StandardGSYVideoPlayer {
        V(Context c){super(c);}
        boolean tip(){return isShowNetConfirm();}
    }
    Class<? extends ICacheManager> original=CacheFactory.getManagerClass();
    try {
        CacheFactory.setCacheManager(Preview.class);
        V host=new V(context);
        host.setUp("https://a.invalid/test.mp4",false,"sample");
        Assert.assertFalse(CommonUtil.isWifiConnected(context));
        Preview.hit=false;
        Assert.assertTrue(host.tip());
        Preview.hit=true;
        boolean tip=host.tip();
        Assert.assertTrue("cache disabled but warning skipped",tip);
        host.setUp("https://a.invalid/test.mp4",true,"cached");
        Assert.assertFalse(host.tip());
        host.setUp("https://a.invalid/master.m3u8?x=a",true,"partial");
        Assert.assertTrue(host.tip());
        host.setUp("https://a.invalid/file",true,"dash");
        host.setOverrideExtension("mpd");
        Assert.assertTrue(host.tip());
    } finally {CacheFactory.setCacheManager(original);}
  }
  @Test public void releaseInsideClick(){
    List<String> actions=new ArrayList<>();
    StandardGSYVideoPlayer host=new StandardGSYVideoPlayer(context){
        @Override protected void prepareSource(GSYVideoViewBridge m, Map<String,String> h){actions.add("prepareSource");}
    };
    host.setUp("file:///dummy.mp4",false,"demo");
    host.setStartAfterPrepared(false);
    host.setVideoAllCallBack(new GSYSampleCallBack(){
        @Override public void onClickStartThumb(String url,Object...objects){host.release();actions.add("released");}
    });
    host.startPlayLogic();
    host.release();
    Assert.assertEquals(Collections.singletonList("released"),actions);
  }
  @Test public void retryAndIconCannotResumeAfterBusinessRelease(){
    List<String> calls = new ArrayList<>();
    class Host extends StandardGSYVideoPlayer {
        Host(Context context){super(context);}
        @Override protected void prepareSource(GSYVideoViewBridge m, Map<String,String> h){calls.add("prepared");}
        void icon(){clickStartIcon();}
        void retry(){
            mCurrentState = CURRENT_STATE_ERROR;
            onClick(findViewById(com.shuyu.gsyvideoplayer.R.id.surface_container));
        }
    }
    Host host = new Host(context);
    host.setUp("file:///demo.mp4",false,"demo");
    host.setVideoAllCallBack(new GSYSampleCallBack(){
        @Override public void onClickStartIcon(String url,Object...args){calls.add("icon");host.release();}
        @Override public void onClickStartError(String url,Object...args){calls.add("retry");host.release();}
        @Override public void onComplete(String url,Object...args){calls.add("complete");host.release();}
    });
    host.icon();
    host.retry();
    host.getGSYVideoManager().setListener(host);
    host.startPlayLogic();
    Assert.assertEquals(Arrays.asList("icon","retry","complete"), calls);
  }

  @Test public void speedOnce(){
    List<String> sent=new ArrayList<>();
    class V extends StandardGSYVideoPlayer {
        GSYVideoViewBridge bridge;
        V(Context c){super(c);}
        @Override public GSYVideoViewBridge getGSYVideoManager(){return bridge==null?super.getGSYVideoManager():bridge;}
    }
    V host=new V(context);
    host.bridge=(GSYVideoViewBridge)Proxy.newProxyInstance(GSYVideoViewBridge.class.getClassLoader(),new Class[]{GSYVideoViewBridge.class},
      (object,method,args)->{
        if(method.getName().equals("listener")) return host;
        if(method.getName().startsWith("setSpeed")) sent.add(method.getName());
        return null;
      });
    host.setSpeedPlaying(1.5f,true);
    Assert.assertEquals(sent.toString(),1,sent.size());
  }

  @Test public void canContinueStartAllowsPriorOtherPlayerReleaseButBlocksPreemption(){
    class V extends StandardGSYVideoPlayer {
        V(Context c){super(c);}
        Object binding(){return mPlaybackBinding;}
        boolean check(Object b, GSYMediaPlayerListener owner){return canContinueStart(b, owner);}
    }
    V playerA = new V(context);
    V playerB = new V(context);
    V playerC = new V(context);
    GSYVideoManager.instance().setListener(playerA);
    Object bBinding = playerB.binding();
    // Same prior owner still active -> allowed
    Assert.assertTrue(playerB.check(bBinding, playerA));
    // Different prior owner released (listener becomes null) -> still allowed for B's dialog confirmation
    GSYVideoManager.instance().setListener(null);
    Assert.assertTrue(playerB.check(bBinding, playerA));
    // Third player C took over -> blocked
    GSYVideoManager.instance().setListener(playerC);
    Assert.assertFalse(playerB.check(bBinding, playerA));
    // Target player B was its own owner and got released -> blocked
    GSYVideoManager.instance().setListener(null);
    Assert.assertFalse(playerB.check(bBinding, playerB));
    // Target player B's binding changed -> blocked
    GSYVideoManager.instance().setListener(playerA);
    playerB.release();
    Assert.assertFalse(playerB.check(bBinding, playerA));
  }
}
