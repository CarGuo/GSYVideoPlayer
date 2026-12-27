## GSYVideoPlayer FAQ

**[Click to see the Chinese version](QUESTION.md)**

### v16.0.0 native playback integration

- Default IJK ABIs are `arm64-v8a` / `armeabi-v7a` / `x86_64`, using FFmpeg n6.1.7 / OpenSSL 3.5.10. The `ex_so` module excludes legacy `armeabi` and `x86` IJK libraries. The aggregate still includes `x86` RTMP through Media3. [Filter the host to the three IJK ABIs](UPDATE_VERSION_EN.md#v1600-2026-12-27).
- ARMv7 HTTPS certificate loading is fixed; removing ARMv7 or disabling verification is unnecessary. Explicit `tls_verify` / `ca_file` settings follow nested HLS resources; see the [native manifest and verification scope](IJK_FFMPEG6_NATIVE.md).
- `soundtouch=1` selects 0.25x–4x software tempo; `soundtouch=0` uses device-dependent platform rates. Handoff drains old audio; invalid/rejected requests must not be reported as applied.
- RTSP FORMAT `timeout` is in microseconds. PLAYER `rtsp-live-max-buffer-ms` defaults to `0` and accepts only `0` or `500..60000` ms. Recovery at 1x discards old media; it is not an automatic reconnect option.
- Redirects cover initial OPTIONS/DESCRIBE/SETUP/PLAY, not playback-time REDIRECT or arbitrary cross-port multi-control sessions. Reset/reopen after a terminal error before seek/start/pause.
- Additional Codec2 selection considers regular platform-reported hardware decoders on API 29+, excluding software codecs such as `c2.android.*`.
- For extensionless HLS playlists, serve `application/vnd.apple.mpegurl`. Keep `find_stream_info=1` for MP4/MOV rotation metadata. See the [16.0.0 migration notes](UPDATE_VERSION_EN.md#v1600-2026-12-27) and [native fixes for looping, HTTP reads and SoundTouch integer overflow](IJK_FFMPEG6_NATIVE.md).


See [question 28 for the IJK option tables](#28-how-ijk-options-reach-the-player) and the [codec configuration for this build](DECODERS_EN.md).

> Online analysis: https://gpac.github.io/mp4box.js/test/filereader.html

**Third-party summary of ijkplayer issues https://juejin.im/entry/5bc7e7d6e51d450e4f392088**



#### Setup and R8

See [dependencies](DEPENDENCIES_EN.md) and [full mode](R8_ANALYZER_REPORT.md). Use Maven Central and the project Wrapper.

#### 3. The corresponding so cannot be found or the so is linked incorrectly.

You can configure ndk abiFilters to ensure that there are corresponding so files in the so folder used. Use Analyze Apk to check whether so should be packaged into each folder.

Refer to [#issue23](https://github.com/CarGuo/GSYVideoPlayer/issues/23)

Refer to [#issue24](https://github.com/CarGuo/GSYVideoPlayer/issues/24)

Refer to [ndk filter selection introduction](https://www.diycode.cc/topics/691)

Have you added the following code to gradle
```
android {


        ···

    defaultConfig {
        ···
        ndk {

            //APP's build.gradle sets the supported SO library architecture

            abiFilters 'arm64-v8a', 'armeabi-v7a', 'x86_64'
        }

    }
}
```

```
sourceSets {
    main {
        jniLibs.srcDirs = ['libs']
    }
}
```

#### 3. It stopped automatically in full screen

Did you monitor the list sliding and update the list in the monitoring.

#### 4. Media formats and native module selection

v16.0.0 arm64/armv7a/x64 and ex_so share the same FFmpeg 6 profile. Check container, codec and device capabilities rather than the former standard/extended MPEG distinction; see [DECODERS_EN.md](DECODERS_EN.md).

If the recorded video cannot be played, you can try to use the system recording project: [VideoRecord](https://github.com/CarGuo/VideoRecord)
Or use the JAVACV recording project: [FFmpegRecorder](https://github.com/CrazyOrr/FFmpegRecorder), to test whether the video can be played.

Black screen related issues:
https://github.com/Bilibili/ijkplayer/issues/2541
https://github.com/Bilibili/ijkplayer/pull/1875


#### 5. HLS cache

The progressive HTTP proxy does not handle HLS. To cache VOD segments with the existing controls, pair `Exo2PlayerManager` with `ExoPlayerCacheManager`.

- **Released 16.0.0** may reuse a stale playlist. Set `setCacheWithPlay(false)` for live HLS.
- **Development source after 16.0.0** fetches playlists and AES keys from the network for online playback through the built-in Media3 source. Only media and initialization segments enter the playback cache. Complete downloads can play separately. Partial downloads never supply bytes to the online stream. See the [cache diagram](GSYVIDEO_PLAYER_PROJECT_INFO_EN.md#where-media3-reads-the-bytes).

A cached playlist alone cannot establish offline readiness. Call `CacheHelper.inspect(context, dir, headers, contentId, url)` on a worker thread with the original download directory, headers, content ID and URL to check the downloaded bytes. Verify DRM licenses separately.

#### 6. Why does the video pop back when dragging, because of the key frame problem of ijk's FFMPEG.
You can try the following settings
```
VideoOptionModel videoOptionModel = new VideoOptionModel(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "enable-accurate-seek", 1);
List<VideoOptionModel> list = new ArrayList<>();
list.add(videoOptionModel);
GSYVideoManager.instance().setOptionModelList(list);
```

#### 7. The video starts again after rotation, configure AndroidManifest.xml.
```
<activity
    android:name=".PlayActivity"
    android:configChanges="keyboard|keyboardHidden|orientation|screenSize|screenLayout|smallestScreenSize|uiMode"
    android:screenOrientation="portrait" />
```

#### 8. The loading speed of a weak network is too slow.
If the network environment is not good, you can try to turn off the cache to play, because the proxy method of playing while caching has high requirements on the network.

#### 9. How to set cookies.
When setUp, set the method with the Map<String, String> mapHeadData parameter, which is actually converted to the setOption method inside Ijk.
You can refer to ijkPlayer's [issues-1150](https://github.com/Bilibili/ijkplayer/issues/1150)

#### 10. For the function of playing multiple fragments, please refer to:
[issue64](https://github.com/CarGuo/GSYVideoPlayer/issues/64)
[issue490](https://github.com/Bilibili/ijkplayer/issues/490)
[Fragmented playback data](http://www.jianshu.com/p/ea794a357b48)

#### 11. There is picture but no sound, there is sound but no picture.
1. This situation is generally because the supported format is not packaged in so. If you need to support the format you want, you can recompile so yourself and add the additional supported format to the module configuration file. There is a compilation tutorial on the github homepage.

[2. Sometimes, TextureView needs to enable hardware acceleration](https://github.com/CarGuo/GSYVideoPlayer/issues/266) such as `android:hardwareAccelerated="true"` in the application tag

#### 12. The video sound and picture are not synchronized.

The simulator does not accept it!

1. Is the hard decoding turned off!

2. Is the config of the Activity configured!

3. What is the resolution and frame rate of the video, and does the machine support it?

If decoding falls behind, test dropping late video frames. The `framedrop` option below leaves playback speed unchanged.

```
VideoOptionModel videoOptionModel =
        new VideoOptionModel(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "framedrop", 50);
List<VideoOptionModel> list = new ArrayList<>();
list.add(videoOptionModel);
GSYVideoManager.instance().setOptionModelList(list);
```

#### 13. The url video file has a Chinese name.

For urls such as http://xxxxxxx.Chinese.mp4, if a http 400 error occurs, please convert the Chinese url to url encoding yourself;
For example, http://tool.oschina.net/encode?type=4 is converted here.


#### 14. Why does IJK play an RTSP stream while Media3 shows no first frame?

If the log contains `missing sprop parameter`, inspect the SDP returned by the RTSP server for `DESCRIBE`. For H.264, include SPS and PPS from the stream in the video track's `a=fmtp` line using `sprop-parameter-sets`. If the parameters appear only in video packets, Media3 can fail before requesting playback. Configure the origin or relay to include them in SDP. Switching to TCP or extending the timeout cannot supply missing parameters. See [Media3 RTSP format requirements](https://developer.android.com/media/media3/exoplayer/rtsp).

https://github.com/CarGuo/GSYVideoPlayer/issues/232

https://github.com/CarGuo/GSYVideoPlayer/issues/207


#### 15. m3u8 takes a long time to load after dragging seek

https://github.com/Bilibili/ijkplayer/issues/2874

https://github.com/CarGuo/GSYVideoPlayer/issues/252

#### 16. There is a problem playing local m3u8

```
VideoOptionModel videoOptionModel =
        new VideoOptionModel(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "protocol_whitelist", "crypto,file,http,https,tcp,tls,udp");
VideoOptionModel videoOptionModel2 =
        new VideoOptionModel(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "allowed_extensions", "ALL");
List<VideoOptionModel> list = new ArrayList<>();
list.add(videoOptionModel);
list.add(videoOptionModel2);
GSYVideoManager.instance().setOptionModelList(list);
```

#### 17. How do I set TCP and a timeout for RTSP?

If the server supports TCP, set `rtsp_transport=tcp` before requesting playback. This example uses the default manager, preserves unrelated options and sets the [RTSP socket timeout](https://github.com/CarGuo/FFmpeg/blob/7b4aad19e204f16200e23756e6a3fa9d1b3097d4/libavformat/rtsp.c#L101) to 20 seconds.

```java
GSYVideoManager manager = GSYVideoManager.instance();
int format = IjkMediaPlayer.OPT_CATEGORY_FORMAT;
List<VideoOptionModel> options = new ArrayList<>();
List<VideoOptionModel> current = manager.getOptionModelList();
if (current != null) {
    for (VideoOptionModel item : current) {
        if (item == null) continue;
        if (item.getCategory() == format && ("rtsp_transport".equals(item.getName())
                || "timeout".equals(item.getName()))) continue;
        options.add(item);
    }
}
options.add(new VideoOptionModel(format, "rtsp_transport", "tcp"));
options.add(new VideoOptionModel(format, "timeout", 20_000_000));
manager.setOptionModelList(options);
```

| Goal | Option | Notes for 16.0.0 |
| --- | --- | --- |
| Set the socket I/O timeout | FORMAT `timeout` | Use microseconds. Check old settings when upgrading. `20_000` means only 20 milliseconds. |
| Limit the live queue | PLAYER `rtsp-live-max-buffer-ms` | Default `0` disables the limit. Use `500..60000` milliseconds to enable it. Recovery at 1× discards old media. You can leave `packet-buffering` enabled. |
| Adjust probing | FORMAT `probesize` and `analyzeduration` | Use bytes and microseconds respectively. Very low limits can leave track information incomplete. |
| Adjust read-ahead | PLAYER `min-frames` and `max-buffer-size` | [Native defaults](https://github.com/CarGuo/ijkplayer/blob/4af4d9f9712efac867eef7de28372c7676335388/ijkmedia/ijkplayer/ff_ffplay_def.h#L92-L100) are `50000` and 15 MiB respectively. The minimum for `min-frames` is `2`. |
| Adjust decoding | CODEC `skip_loop_filter` | [FFmpeg defaults](https://github.com/CarGuo/FFmpeg/blob/7b4aad19e204f16200e23756e6a3fa9d1b3097d4/libavcodec/options_table.h#L257-L266) to `0`. `48` requests skipping loop filtering for all frames and may reduce image quality. |

#### 18. url switching 400/404 (http and https domain names are shared, etc.)

```
        VideoOptionModel videoOptionModel =
                new VideoOptionModel(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "dns_cache_clear", 1);
        List<VideoOptionModel> list = new ArrayList<>();
        list.add(videoOptionModel);
        VideoOptionModel videoOptionModel2 = new VideoOptionModel(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "dns_cache_timeout", -1);
        list.add(videoOptionModel2);
        GSYVideoManager.instance().setOptionModelList(list);

```

#### 19. Synchronization problem between full screen and non-full screen

There are some custom operations that need to be synchronized between full screen and non-full screen switching. The specific operation is to overload the following two methods to implement your own custom operations. For details, please refer to the demo.
To get the current player externally, it is recommended to use `play.getCurPlay().xxxxxx`
```
/**
 * When in full screen, assign the corresponding processing parameter logic to the full screen player
 *
 * @param context
 * @param actionBar
 * @param statusBar
 * @return
 */
@Override
public GSYBaseVideoPlayer startWindowFullscreen(Context context, boolean actionBar, boolean statusBar) {
    SmartPickVideo sampleVideo = (SmartPickVideo) super.startWindowFullscreen(context, actionBar, statusBar);
    sampleVideo.mSourcePosition = mSourcePosition;
    sampleVideo.mType = mType;
    sampleVideo.mUrlList = mUrlList;
    sampleVideo.mTypeText = mTypeText;
    sampleVideo.mSwitchSize.setText(mTypeText);
    return sampleVideo;
}

/**
 * When exiting full screen, return the corresponding processing parameter logic to the non-player
 *
 * @param oldF
 * @param vp
 * @param gsyVideoPlayer
 */
@Override
protected void resolveNormalVideoShow(View oldF, ViewGroup vp, GSYVideoPlayer gsyVideoPlayer) {
    super.resolveNormalVideoShow(oldF, vp, gsyVideoPlayer);
    if (gsyVideoPlayer != null) {
        SmartPickVideo sampleVideo = (SmartPickVideo) gsyVideoPlayer;
        mSourcePosition = sampleVideo.mSourcePosition;
        mType = sampleVideo.mType;
        mTypeText = sampleVideo.mTypeText;
        mSwitchSize.setText(mTypeText);
        setUp(mUrlList, mCache, mCachePath, mTitle);
    }
}
```

#### 20. How do I choose a start position?

Set `startPosition` in milliseconds. Seek precision depends on the media and the data source. Remove this option from the default manager before playing another item that should start from the beginning.

```java
int startPosition = 6_000;
VideoOptionModel start = new VideoOptionModel(
        IjkMediaPlayer.OPT_CATEGORY_PLAYER, "seek-at-start", startPosition);
```

Add `start` to a copy of the current options, replacing any existing PLAYER `seek-at-start` entry. Then call `manager.setOptionModelList(options)`. This also works with seekable local files.

#### 21. AudioManager leak

https://stackoverflow.com/questions/6445052/android-context-memory-leak-listview-due-to-audiomanager

#### 22. IJK HTTP interruptions and retries

Direct HTTP does not reconnect by default. A truncated response may end with a read error. FFmpeg defines [`reconnect`](https://github.com/CarGuo/FFmpeg/blob/7b4aad19e204f16200e23756e6a3fa9d1b3097d4/libavformat/http.c#L174) as a FORMAT boolean. A numeric PLAYER option cannot set a retry count.

For stable progressive MP4 resources with range support and a strong ETag, the 16.0.0 IJK manager accepts an explicit `ijkhttphook:` prefix. An [eligible request](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/player/IjkPlayerManager.java) gets at most one callback retry per player instance. Recovery checks the final URL, strong ETag, total size and range offset. Initial connection retries are separate from read retries. Direct HTTP with `reconnect=1` cannot guarantee identity when the original response has no strong ETag. The host must set a timeout and manage dynamic resources, custom ranges and existing retry policies separately. See the [network tests](../tests/r8-consumer/DEVICE.md).

#### 22. Can IJK display embedded MKV subtitles?

The `matroska` demuxer can identify subtitle tracks. The [FFmpeg configuration](DECODERS_EN.md) for the three default ABIs in 16.0.0 includes no subtitle decoders. Selecting the track or setting PLAYER `subtitle=1` alone cannot decode it. For a custom build, check the subtitle format and its decoder first.

#### 23. Black screen problem from cover to playback

https://github.com/CarGuo/GSYVideoPlayer/issues/3941#issuecomment-1972409662

### 24. Other issues

https://github.com/CarGuo/GSYVideoPlayer/issues/2997#issuecomment-711480841


### 25. Garbled screen after seek, infinite loop buffer problem

```
invalid dts/pts combination 740157300
```

- When dts has no value, after returning, the decoding state is all reset, then the first frame of information sent should be a key frame, otherwise this frame needs to refer to other frames, resulting in a garbled screen.
- The dts timestamp is wrong, which will cause the dts to be converted to microseconds and always be less than the time passed in by seek, so the packet can never be returned, causing the seek to freeze.
- When judging whether the packet is a key frame, it ignores whether the packet is video. If the packet is audio and the result of flag & AV_PKT_FLAG_KEY is true, the packet will be returned and the seek standard will be cleared. The subsequent video read may also have non-key frames, thus causing a garbled screen.

### 26. Add ijk proxy support
```java
VideoOptionModel videoOptionModel2 = new VideoOptionModel(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "http_proxy", "http://192.168.0.116:8888 ");
List<VideoOptionModel> list = new ArrayList<>();
list.add(videoOptionModel2);
GSYVideoManager.instance().setOptionModelList(list);
```

### 27. ijk has a problem of switching audio tracks [#3790](https://github.com/CarGuo/GSYVideoPlayer/issues/3790)

```java
        VideoOptionModel videoOptionModel2 = new VideoOptionModel(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "min-frames", 25);
        List<VideoOptionModel> list = new ArrayList<>();
        list.add(videoOptionModel2);
        GSYVideoManager.instance().setOptionModelList(list);
```

```java
       binding.change.setOnClickListener(new View.OnClickListener() {
            int index = 0;

            @Override
            public void onClick(View view) {
                IjkMediaPlayer player =  ((IjkMediaPlayer)((IjkPlayerManager)binding.detailPlayer.getGSYVideoManager().getPlayer() ).getMediaPlayer());
                player.selectTrack(1);
            }
        });
```

### 28. How IJK options reach the player

Before requesting playback, pass a list of [VideoOptionModel](../gsyVideoPlayer-base/src/main/java/com/shuyu/gsyvideoplayer/model/VideoOptionModel.java) entries to the manager for that player. Each entry takes a category, a name and an `int` or `String` value. `setOptionModelList` replaces the entire list. See question 17 for an example that preserves other settings.

```mermaid
flowchart TD
    option["VideoOptionModel"] --> manager["setOptionModelList"]
    manager -->|Prepare request| session["PlaybackSession copies the options"]
    session -->|IjkPlayerManager applies each entry| apply["IjkMediaPlayer.setOption"]
    apply --> ready["prepareAsync"]
```

The [playback session](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/PlaybackSession.java) copies the list when preparation is requested. Later edits apply to the next preparation. [IjkPlayerManager](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/player/IjkPlayerManager.java) forwards each option by category. Use `FORMAT` for protocols and demuxers, `CODEC` for decoders, and `PLAYER` for player behavior. `SWS` covers scaling and pixel conversion, but this build disables the video filter path that reads those options. See the [category constants](DECODERS_EN.md#configure-ijk-options).

**Quick reference images** [IJK option categories](../img/code/option1.jpg) · [From settings to playback preparation](../img/code/option2.jpg)

#### Input, display and seeking

The first column lists historical desktop `ffplay` flags. Use the Android APIs or option names in the last column. Explicit GSY or app settings can override the defaults in the [native IJK option table](https://github.com/CarGuo/ijkplayer/blob/4af4d9f9712efac867eef7de28372c7676335388/ijkmedia/ijkplayer/ff_ffplay_options.h).

| Historical flags | Purpose | Android IJK in GSY 16.0.0 |
| --- | --- | --- |
| `-x` `-y` `-s` `-fs` `-window_title` | Window size, fullscreen and title | Configure the Android layout and player view. Use `startWindowFullscreen(...)` to enter fullscreen. |
| `-an` `-vn` `-nodisp` | Disable audio, video or display | PLAYER `an`, `vn` and `nodisp` each default to `0`. Set the relevant option to `1`. To keep the audio track and mute it, use the manager’s `setNeedMute(true)`. |
| `-sn` | Disable subtitles | PLAYER `subtitle` defaults to `0`. Set it to `1` to request decoding. The three default ABIs include no subtitle decoders. |
| `-ss` `-t` `-bytes` | Start position, duration and byte seeking | PLAYER `seek-at-start` defaults to `0` milliseconds. Use `seekTo(ms)` during playback. The app controls when to stop. IJK exposes no equivalent byte-seek switch. |
| `-f` `-codec` | Select an input format or decoder | PLAYER `iformat` selects an enabled demuxer such as `mov`. The default is automatic detection. Use CODEC for decoder parameters. PLAYER has no `codec` key. |
| `-af` `-autorotate` | Audio filtering and rotation | This [IJK build](https://github.com/CarGuo/ijkplayer/blob/4af4d9f9712efac867eef7de28372c7676335388/ijkmedia/ijkplayer/config.h#L32-L37) disables the filter path. GSY sets PLAYER `mediacodec-auto-rotate=1` when enabling hardware decoding. Keep `find_stream_info=1` for rotation metadata. |

#### Tracks, synchronization and buffering

| Historical flags | Purpose | Android IJK in GSY 16.0.0 |
| --- | --- | --- |
| `-ast` `-vst` `-sst` | Select audio, video or subtitle tracks | After preparation, inspect `getTrackInfo()` and call `selectTrack(index)` for a supported track. Indices depend on the media. |
| `-stats` `-sync` | Monitor frame rate and control synchronization | Call `getVideoOutputFramesPerSecond()` on the `IjkMediaPlayer` instance for output FPS. PLAYER `sync-av-start` defaults to `1`. It synchronizes startup only and cannot select a master clock. |
| `-fast` `-framedrop` | Optimize decoding or drop late frames | PLAYER `fast` and `framedrop` both default to `0`. `fast=1` allows optimizations that may deviate from the specification. `framedrop` accepts `-1..120` and does not set playback speed. |
| `-infbuf` | Bypass the input buffer limit | PLAYER `infbuf` defaults to `0`. Setting it to `1` bypasses normal read-ahead limits and can increase memory use. See question 17 to limit live RTSP buffering. |
| `-loop` | Repeat playback | Prefer `setLooping(true)`. IJK maps PLAYER `loop=1` to a single play and `loop=0` to continuous looping. |
| `-autoexit` `-exitonkeydown` `-exitonmousedown` | Exit on completion, key press or click | Handle completion, keys and touch in the app. Release the player according to the screen lifecycle. |
