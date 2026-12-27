[English Document](./USE_EN.md)

## 三种简单的使用方法


*注意：下面几种方式所在的Activity不要忘记配置manifest的config。*
```
<activity
    android:name=".xxxxx"
    android:configChanges="keyboard|keyboardHidden|orientation|screenSize|screenLayout|smallestScreenSize|uiMode"
    android:screenOrientation="portrait" />

```

### 一、直接播放

#### [SimplePlayer](https://github.com/CarGuo/GSYVideoPlayer/blob/master/app/src/main/java/com/example/gsyvideoplayer/simple/SimplePlayer.java)

### 二、列表中使用

#### 模式一 [SimpleListVideoActivityMode1](https://github.com/CarGuo/GSYVideoPlayer/blob/master/app/src/main/java/com/example/gsyvideoplayer/simple/SimpleListVideoActivityMode1.java)

1、adapter布局中添加播放控件
```
<com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer
    android:id="@+id/detail_player"
    android:layout_width="match_parent"
    android:layout_height="@dimen/post_media_height" />

```

2、adapter中配置播放控件（也可以使用builder模式，详见下方detail模式中）
```
holder.gsyVideoPlayer.setUpLazy(url, true, null, null, "这是title");
//增加title
holder.gsyVideoPlayer.getTitleTextView().setVisibility(View.GONE);
//设置返回键
holder.gsyVideoPlayer.getBackButton().setVisibility(View.GONE);
//设置全屏按键功能
holder.gsyVideoPlayer.getFullscreenButton().setOnClickListener(new View.OnClickListener() {
    @Override
    public void onClick(View v) {
        holder.gsyVideoPlayer.startWindowFullscreen(context, false, true);
    }
});
//防止错位设置
holder.gsyVideoPlayer.setPlayTag(TAG);
holder.gsyVideoPlayer.setPlayPosition(position);
//是否根据视频尺寸，自动选择竖屏全屏或者横屏全屏
holder.gsyVideoPlayer.setAutoFullWithSize(true);
//音频焦点冲突时是否释放
holder.gsyVideoPlayer.setReleaseWhenLossAudio(false);
//全屏动画
holder.gsyVideoPlayer.setShowFullAnimation(true);
//小屏时不触摸滑动
holder.gsyVideoPlayer.setIsTouchWiget(false);
```

3、Activity中配置生命周期
```
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ···
        videoList.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(AbsListView view, int scrollState) {}
            @Override
            public void onScroll(AbsListView view, int firstVisibleItem, int visibleItemCount, int totalItemCount) {
                int lastVisibleItem = firstVisibleItem + visibleItemCount;
                //大于0说明有播放
                if (GSYVideoManager.instance().getPlayPosition() >= 0) {
                    //当前播放的位置
                    int position = GSYVideoManager.instance().getPlayPosition();
                    //对应的播放列表TAG
                    if (GSYVideoManager.instance().getPlayTag().equals(ListNormalAdapter.TAG)
                            && (position < firstVisibleItem || position > lastVisibleItem)) {
                        if(GSYVideoManager.isFullState(ListVideoActivity.this)) {
                            return;
                        }
                        //如果滑出去了上面和下面就是否，和今日头条一样
                        GSYVideoManager.releaseAllVideos();
                        adapter.notifyDataSetChanged();
                    }
                }
            }
        });
        ···
    }

    @Override
    public void onBackPressed() {
        if (GSYVideoManager.backFromWindowFull(this)) {
            return;
        }
        super.onBackPressed();
    }

    private GSYVideoView currentListPlayer() {
        GSYVideoManager manager = GSYVideoManager.instance();
        GSYMediaPlayerListener listener = manager.listener();
        return ListNormalAdapter.TAG.equals(manager.getPlayTag()) && listener instanceof GSYVideoView
                ? (GSYVideoView) listener : null;
    }

    @Override
    protected void onPause() {
        super.onPause();
        GSYVideoView player = currentListPlayer();
        if (player != null) player.onHostPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        GSYVideoView player = currentListPlayer();
        if (player != null) player.onHostResume();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (currentListPlayer() != null) GSYVideoManager.releaseAllVideos();
    }
```


#### 模式二  [SimpleListVideoActivityMode2](https://github.com/CarGuo/GSYVideoPlayer/blob/master/app/src/main/java/com/example/gsyvideoplayer/simple/SimpleListVideoActivityMode2.java)

一、item布局中添加
```
<RelativeLayout xmlns:android="http://schemas.android.com/apk/res/android"
    android:layout_width="match_parent"
    android:layout_height="wrap_content">

    <FrameLayout
        android:id="@+id/list_item_container"
        android:layout_width="match_parent"
        android:layout_height="@dimen/post_media_height"
        android:scaleType="centerCrop"
        android:src="@mipmap/xxx1" />


    <ImageView
        android:id="@+id/list_item_btn"
        android:layout_width="60dp"
        android:layout_height="60dp"
        android:layout_centerHorizontal="true"
        android:layout_centerVertical="true"
        android:layout_gravity="center_vertical"
        android:src="@drawable/video_click_play_selector" />

</RelativeLayout>
```

2、Activity中创建helper和配置生命周期
```
    GSYVideoHelper smallVideoHelper;

    ListVideoAdapter listVideoAdapter;

    GSYVideoHelper.GSYVideoHelperBuilder gsySmallVideoHelperBuilder;

    int lastVisibleItem;

    int firstVisibleItem;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_list_video2);

        //创建小窗口帮助类
        smallVideoHelper = new GSYVideoHelper(this);
        //配置
        gsySmallVideoHelperBuilder = new GSYVideoHelper.GSYVideoHelperBuilder();
        gsySmallVideoHelperBuilder
                .setHideStatusBar(true)
                .setNeedLockFull(true)
                .setCacheWithPlay(true)
                .setShowFullAnimation(false)
                .setRotateViewAuto(false)
                .setLockLand(true)
                .setVideoAllCallBack(new GSYSampleCallBack(){
            @Override
            public void onQuitSmallWidget(String url, Object... objects) {
                super.onQuitSmallWidget(url, objects);
                //大于0说明有播放,//对应的播放列表TAG
                if (smallVideoHelper.getPlayPosition() >= 0 && smallVideoHelper.getPlayTAG().equals(ListVideoAdapter.TAG)) {
                    //当前播放的位置
                    int position = smallVideoHelper.getPlayPosition();
                    //不可视的是时候
                    if ((position < firstVisibleItem || position > lastVisibleItem)) {
                        //释放掉视频
                        smallVideoHelper.releaseVideoPlayer();
                        listVideoAdapter.notifyDataSetChanged();
                    }
                }

            }
        });

        smallVideoHelper.setGsyVideoOptionBuilder(gsySmallVideoHelperBuilder);

        videoList.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(AbsListView view, int scrollState) {
            }

            @Override
            public void onScroll(AbsListView view, int firstVisibleItem, int visibleItemCount, int totalItemCount) {
                ListVideo2Activity.this.firstVisibleItem = firstVisibleItem;
                lastVisibleItem = firstVisibleItem + visibleItemCount;
                //大于0说明有播放,//对应的播放列表TAG
                if (smallVideoHelper.getPlayPosition() >= 0 && smallVideoHelper.getPlayTAG().equals(ListVideoAdapter.TAG)) {
                    //当前播放的位置
                    int position = smallVideoHelper.getPlayPosition();
                    //不可视的是时候
                    if ((position < firstVisibleItem || position > lastVisibleItem)) {
                        //如果是小窗口就不需要处理
                        if (!smallVideoHelper.isSmall()) {
                            //小窗口
                            int size = CommonUtil.dip2px(ListVideo2Activity.this, 150);
                            smallVideoHelper.showSmallVideo(new Point(size, size), false, true);
                        }
                    } else {
                        if (smallVideoHelper.isSmall()) {
                            smallVideoHelper.smallVideoToNormal();
                        }
                    }
                }
            }

        });
    }


    @Override
    public void onBackPressed() {
        if (smallVideoHelper.backFromFull()) {
            return;
        }
        super.onBackPressed();
    }


    @Override
    protected void onDestroy() {
        super.onDestroy();
        smallVideoHelper.releaseVideoPlayer();
        GSYVideoManager.releaseAllVideos();
    }
```

3、adapter中使用helper
```
···
smallVideoHelper.addVideoPlayer(position, holder.imageView, TAG, holder.videoContainer, holder.playerBtn);

holder.playerBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                notifyDataSetChanged();
                smallVideoHelper.setPlayPositionAndTag(position, TAG);
                final String url = "http://clips.vorwaerts-gmbh.de/big_buck_bunny.mp4";
                gsySmallVideoHelperBuilder.setVideoTitle("title " + position)
                        .setUrl(url);
                smallVideoHelper.startPlay();
            }
});

···
```


### 三、详情页播放

#### 模式一  [SimpleDetailActivityMode1](https://github.com/CarGuo/GSYVideoPlayer/blob/master/app/src/main/java/com/example/gsyvideoplayer/simple/SimpleDetailActivityMode1.java)

1、布局中添加播放控件
```
<com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer
    android:id="@+id/detail_player"
    android:layout_width="match_parent"
    android:layout_height="@dimen/post_media_height" />

```

2、Activity继承**GSYBaseActivityDetail**
```
public class DetailControlActivity extends GSYBaseActivityDetail<StandardGSYVideoPlayer>
```

3、重载配置
```

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_detail_player);

        detailPlayer = (StandardGSYVideoPlayer) findViewById(R.id.detail_player);
        //增加title
        detailPlayer.getTitleTextView().setVisibility(View.GONE);
        detailPlayer.getBackButton().setVisibility(View.GONE);

        initVideoBuilderMode();

    }

    @Override
    public StandardGSYVideoPlayer getGSYVideoPlayer() {
        return detailPlayer;
    }

    @Override
    public GSYVideoOptionBuilder getGSYVideoOptionBuilder() {
        //内置封面可参考SampleCoverVideo
        ImageView imageView = new ImageView(this);
        loadCover(imageView, url);
        return new GSYVideoOptionBuilder()
                .setThumbImageView(imageView)
                .setUrl(url)
                .setCacheWithPlay(true)
                .setVideoTitle(" ")
                .setIsTouchWiget(true)
                .setRotateViewAuto(false)
                .setLockLand(false)
                .setShowFullAnimation(false)
                .setNeedLockFull(true)
                .setSeekRatio(1);
    }

    @Override
    public void clickForFullScreen() {

    }


    /**
     * 是否启动旋转横屏，true表示启动
     */
    @Override
    public boolean getDetailOrientationRotateAuto() {
        return true;
    }
```

#### 模式二  [SimpleDetailActivityMode2](https://github.com/CarGuo/GSYVideoPlayer/blob/master/app/src/main/java/com/example/gsyvideoplayer/simple/SimpleDetailActivityMode2.java)

1、布局中添加播放控件
```
<com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer
    android:id="@+id/detail_player"
    android:layout_width="match_parent"
    android:layout_height="@dimen/post_media_height" />

```

2、onCreate中配置播放器、添加旋转外部旋转支持、增加监听。（也可以会直接通过player设置，不用builder）
```
//外部辅助的旋转，帮助全屏
orientationUtils = new OrientationUtils(this, detailPlayer);
//初始化不打开外部的旋转
orientationUtils.setEnable(false);

GSYVideoOptionBuilder gsyVideoOption = new GSYVideoOptionBuilder();
gsyVideoOption.setThumbImageView(imageView)
        .setIsTouchWiget(true)
        .setRotateViewAuto(false)
        .setLockLand(false)
        .setAutoFullWithSize(true)
        .setShowFullAnimation(false)
        .setNeedLockFull(true)
        .setUrl(url)
        .setCacheWithPlay(false)
        .setVideoTitle("测试视频")
        .setVideoAllCallBack(new GSYSampleCallBack() {
            @Override
            public void onPrepared(String url, Object... objects) {
                super.onPrepared(url, objects);
                //开始播放了才能旋转和全屏
                orientationUtils.setEnable(true);
                isPlay = true;
            }

            @Override
            public void onQuitFullscreen(String url, Object... objects) {
                super.onQuitFullscreen(url, objects);
                Debuger.printfError("***** onQuitFullscreen **** " + objects[0]);//title
                Debuger.printfError("***** onQuitFullscreen **** " + objects[1]);//当前非全屏player
                if (orientationUtils != null) {
                    orientationUtils.backToProtVideo();
                }
            }
        }).setLockClickListener(new LockClickListener() {
            @Override
            public void onClick(View view, boolean lock) {
                if (orientationUtils != null) {
                    //配合下方的onConfigurationChanged
                    orientationUtils.setEnable(!lock);
                }
            }
        }).build(detailPlayer);

detailPlayer.getFullscreenButton().setOnClickListener(new View.OnClickListener() {
    @Override
    public void onClick(View v) {
        //直接横屏
        orientationUtils.resolveByClick();

        //第一个true是否需要隐藏actionbar，第二个true是否需要隐藏statusbar
        detailPlayer.startWindowFullscreen(SimpleDetailActivityMode2.this, true, true);
    }
});
```

3、配置生命周期

```
@Override
public void onBackPressed() {
    if (orientationUtils != null) {
        orientationUtils.backToProtVideo();
    }
    if (GSYVideoManager.backFromWindowFull(this)) {
        return;
    }
    super.onBackPressed();
}


@Override
protected void onPause() {
    detailPlayer.getCurrentPlayer().onHostPause();
    super.onPause();
    isPause = true;
}

@Override
protected void onResume() {
    detailPlayer.getCurrentPlayer().onHostResume();
    super.onResume();
    isPause = false;
}

@Override
protected void onDestroy() {
    super.onDestroy();
    detailPlayer.getCurrentPlayer().release();
    if (orientationUtils != null)
        orientationUtils.releaseListener();
}



@Override
public void onConfigurationChanged(Configuration newConfig) {
    super.onConfigurationChanged(newConfig);
    //如果旋转了就全屏
    if (isPlay && !isPause) {
        detailPlayer.onConfigurationChanged(this, newConfig, orientationUtils, true, true);
    }
}
```


### 更多使用

#### 切换内核与缓存

传统 View 和 Compose Host 在准备播放时使用默认工厂。按下面示例配置 Media3 后，可在 `GSYVideoOptionBuilder` 上用 `setCacheWithPlay(true)` 为当前媒体开启缓存。默认代理缓存不处理 HLS 和 DASH。**使用 16.0.0 播放 HLS 直播时请关闭该源的缓存**，详见 [HLS 缓存说明](QUESTION.md#5hls-缓存)。

```java
// Media3 点播。若要调整播放缓存上限，在首次打开缓存前设置，默认 512 MiB。
// ExoSourceManager.setCacheMaxSize(1024L * 1024L * 1024L);
PlayerFactory.setPlayManager(Exo2PlayerManager.class);
CacheFactory.setCacheManager(ExoPlayerCacheManager.class);

// 改用下列任一内核时，替换上面两行。默认代理缓存适用于 HTTP(S) 渐进式文件。
// PlayerFactory.setPlayManager(IjkPlayerManager.class); // 默认
// PlayerFactory.setPlayManager(SystemPlayerManager.class);
// PlayerFactory.setPlayManager(AliPlayerManager.class); // 可选模块
// CacheFactory.setCacheManager(ProxyCacheManager.class);
```

只想影响一个管理器时，改用 `GSYVideoManager.instance().setPlaybackFactories(Exo2PlayerManager.class, ExoPlayerCacheManager.class)`。配置从该管理器下一次准备播放时生效，传入 `null, null` 恢复全局默认。开发中源码的[短视频队列](SHORT_VIDEO.md)在创建时显式选择引擎。

#### 增加 ExoMediaSourceInterceptListener，方便 Exo 模式下使用自定义的 MediaSource。

```
ExoSourceManager.setExoMediaSourceInterceptListener(new ExoMediaSourceInterceptListener() {
    @Override
    public MediaSource getMediaSource(String dataSource, boolean preview, boolean cacheEnable,
                                      boolean isLooping, File cacheDir) {
        // 返回自定义 MediaSource 时需自行处理缓存。返回 null 使用内置路由。
        return null;
    }

    @Override
    public DataSource.Factory getHttpDataSourceFactory(String userAgent, TransferListener listener,
            int connectTimeoutMillis, int readTimeoutMillis, Map<String, String> headers,
            boolean allowCrossProtocolRedirects) {
        return null;
    }

    @Override
    public DataSink.Factory cacheWriteDataSinkFactory(String cachePath, String url) {
        return null;
    }
});
```



#### 切换比例

```

//默认显示比例
GSYVideoType.setShowType(GSYVideoType.SCREEN_TYPE_DEFAULT);

//16:9
GSYVideoType.setShowType(GSYVideoType.SCREEN_TYPE_16_9);

//全屏裁减显示，为了显示正常 CoverImageView 建议使用FrameLayout作为父布局
GSYVideoType.setShowType(GSYVideoType.SCREEN_TYPE_FULL);

//全屏拉伸显示，使用这个属性时，surface_container建议使用FrameLayout
GSYVideoType.setShowType(GSYVideoType.SCREEN_MATCH_FULL);

 //4:3
GSYVideoType.setShowType(GSYVideoType.SCREEN_TYPE_4_3);

```

#### 切换渲染
```
//默认TextureView
GSYVideoType.setRenderType(GSYVideoType.TEXTURE);

//SurfaceView，动画切换等时候效果比较差
GSYVideoType.setRenderType(GSYVideoType.SURFACE);

//GLSurfaceView、支持滤镜
GSYVideoType.setRenderType(GSYVideoType.GLSURFACE);

```

### v16.0.0 IJK 接入

所有 GSY 模块统一版本，每种 ABI 的三份原生库成套更新。16.0.0 变更见[迁移说明](UPDATE_VERSION.md#v1600-2026-12-27)，无后缀 HLS 播放列表和 MP4 旋转信息的处理见 [v15.0.0 说明](UPDATE_VERSION.md#v1500-2026-12-16)。

### v14.0.0 接入更新

- `滤镜` Demo 增加多 pass 高斯、金字塔模糊、Bloom、LUT、美颜、Glitch/CRT/老电视干扰。多 pass 使用 `GSYVideoGLViewMultiPassRender` + `setCustomGLRenderer`，LUT/单 pass 使用 `setEffectFilter`；[完整示例](RECENT_FEATURES.md)。
- 新增 [XML 折叠屏 Demo](../app/src/main/java/com/example/gsyvideoplayer/FoldDetailActivity.java) 和 [Compose 折叠屏 Demo](../app/src/main/java/com/example/gsyvideoplayer/compose/host/FoldComposeActivity.kt)，支持 BOOK/TABLETOP 铰链布局、旋转和全屏。
- 动态比例：主线程调用 `GSYVideoType.setShowType(...)` 后，View 调用 `player.getCurrentPlayer().changeTextureViewShowType()`；Compose 调用 `controller.changeTextureViewShowType()`，见 [COMPOSE_USE.md](COMPOSE_USE.md)。
- IJK 默认三 ABI、FFmpeg 5、音频/RTSP/TLS 行为与旧配置迁移见 [DEPENDENCIES.md](DEPENDENCIES.md)、[QUESTION.md](QUESTION.md) 和 [v14 更新说明](UPDATE_VERSION.md#v1400-2026-10-10)。

### 近期新增能力

近期新增和调整的播放能力可以先看 [RECENT_FEATURES.md](RECENT_FEATURES.md)，里面按 Demo 入口、主要类和回归方式做了集中说明。

常用入口：

- `打开VIDEO`：WebVTT 进度条预览，使用 `PreViewGSYVideoPlayer#setPreviewVttUrl(String)`。
- `自定义EXO支持字幕`、`通用字幕非EXO`：通用外挂字幕，支持 SRT/WebVTT 和多内核复用。
- `完成保留最后一帧`：完成后保留最后一帧 Demo，通过 `KeepLastFrameVideo#setKeepLastFrameWhenComplete(boolean)` 控制，详见 [KEEP_LAST_FRAME.md](KEEP_LAST_FRAME.md)。
- `滤镜`：GLSurfaceView 滤镜和多种 GL 效果场景。
- `无缝切换`：多 URL 清晰度切换 Demo，适合多个独立 URL 的切换。
- `EXO自适应清晰度`：HLS master / DASH MPD 自适应清晰度 Demo，适合服务端提供标准多码率流的场景。
- `投屏 Demo`：`CastDemoActivity` 打开 DLNA 设备选择列表，`SampleCastControlVideo` 演示投屏后本地塌陷成远端遥控 overlay，断开后本地按最近远端进度继续；可开启 `Loopback Receiver` 无真电视自测。

Exo 自适应清晰度相关 API：

```java
GSYExoVideoManager.instance().getVideoTrackInfoList();
GSYExoVideoManager.instance().clearVideoTrackOverride();
GSYExoVideoManager.instance().setVideoTrackOverride(groupIndex, trackIndex);
```

播放器 UI 组合截图 API：

```java
player.taskShotPicWithView(listener);
player.saveFrameWithView(file, listener);
```

DLNA/UPnP 投屏 API：

```java
// build.gradle：只有需要投屏时才添加，真实 minSdk 为 26
// implementation 'io.github.carguo:gsyvideoplayer-cast:16.0.0'

// 1. 核心只提供协议无关 SPI；DLNA Provider 来自可选 cast module
CastCapability cast = GSYVideoManager.instance().getCastCapability();
cast.registerProvider(new JupnpDlnaProvider());
cast.addListener(new CastListener() {
    @Override public void onDeviceListChanged(List<CastDevice> devices) {
        // 更新设备列表，并保存用户选择的 selectedDevice
    }

    @Override public void onSessionStateChanged(CastSession session, CastState state) {
        // 更新投屏状态
    }

    @Override public void onError(Throwable error) {
        // 展示发现、连接或会话错误
    }
});

// 2. 设备发现
cast.startDiscovery(context);

// 3. 用户选中设备后异步连接，并携带当前本地播放进度投屏
cast.connect(selectedDevice, new CastProvider.ConnectCallback() {
    @Override public void onConnected(CastSession session) {
        long localPositionMs = videoPlayer.getCurrentPositionWhenPlaying();
        CastMediaInfo media = new CastMediaInfo(
                url, title, "video/mp4", /*durationMs*/ 0L, localPositionMs);
        session.setMediaItem(media); // SetAVTransportURI → Play → Seek(localPositionMs)

        // 遥控操作直接提交给 Provider 的后台线程
        session.pause();
        session.seekTo(60_000L);
    }

    @Override public void onError(Throwable error) {
        // 处理连接失败
    }
});

// 4. 结束时先停止远端播放，再断开并停止发现
CastSession session = cast.getActiveSession();
if (session != null) session.stop();
cast.disconnect();
cast.stopDiscovery();
```

Demo 参考 [SampleCastControlVideo](../app/src/main/java/com/example/gsyvideoplayer/video/SampleCastControlVideo.java) 与 [CastDemoActivity](../app/src/main/java/com/example/gsyvideoplayer/CastDemoActivity.java)。投屏协议细节和整体架构见 [CAST_FEATURE_PLAN.md](CAST_FEATURE_PLAN.md) 与 [CAST_RECEIVER_DESIGN.md](CAST_RECEIVER_DESIGN.md)。

### 高级自定义

[--- 项目解析说明、包含项目架构和解析](https://github.com/CarGuo/GSYVideoPlayer/blob/master/doc/GSYVIDEO_PLAYER_PROJECT_INFO.md)
