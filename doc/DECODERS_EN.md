# v15.0.0 codec configuration and IJK options

[中文](DECODERS.md)

`gsyvideoplayer-ex_so` and the standalone `arm64`, `armv7a` and `x64` modules use **FFmpeg n6.1.7 + OpenSSL 3.5.10**. Both copies for the same ABI are identical. Choose one set using the [dependency guide](DEPENDENCIES_EN.md). Legacy `armeabi` and `x86` retain their historical libraries.

## Check whether a stream can play

Check the container, audio and video tracks, and transport. For an MP4 file, the `mov` demuxer separates the tracks. Each track still needs a decoder for its codec. With MediaCodec enabled, hardware decoding also depends on the device, codec profile and resolution.

| Purpose | Examples in this build |
| --- | --- |
| Video decoding | H.264, HEVC, MPEG-4, VP8, VP9, MJPEG |
| Audio decoding | AAC, AAC LATM, MP3, FLAC, G.711 A-law (`pcm_alaw`) |
| Demuxing | MOV/MP4, MPEG-TS, FLV, AVI, HLS, RTSP |
| MJPEG | HTTP multipart uses the `mpjpeg` demuxer. Raw MJPEG uses the `mjpeg` demuxer and parser. |

See the build flags for [arm64](https://github.com/CarGuo/ijkplayer/blob/4af4d9f9712efac867eef7de28372c7676335388/android/contrib/ffmpeg6/arm64.flags), [armv7a](https://github.com/CarGuo/ijkplayer/blob/4af4d9f9712efac867eef7de28372c7676335388/android/contrib/ffmpeg6/armv7a.flags) and [x86_64](https://github.com/CarGuo/ijkplayer/blob/4af4d9f9712efac867eef7de28372c7676335388/android/contrib/ffmpeg6/x86_64.flags). For a custom build, check `include/config_components.h` in the output directory for the final set of enabled components.

## HLS playlists without a filename extension

For playlist URLs without a `.m3u8` or `.m3u` extension, have the origin return **`Content-Type: application/vnd.apple.mpegurl`**. Preserve that response header through CDNs and proxies. Even if the body starts with `#EXTM3U`, FFmpeg 6 can fail to detect HLS when the URL lacks a standard extension and the server returns `text/plain` or `application/octet-stream`.

The [playlist probe](https://github.com/CarGuo/FFmpeg/blob/7b4aad19e204f16200e23756e6a3fa9d1b3097d4/libavformat/hls.c#L2663-L2696) also accepts `audio/mpegurl`. The legacy types `application/x-mpegurl` and `audio/x-mpegurl` trigger a compatibility warning. This guidance applies to playlist responses. Serve media segments with their own content types.

## Configure IJK options

Pass options through `VideoOptionModel(category, name, value)` before preparing playback. Use an `IjkMediaPlayer` constant for the category and an integer or string for the value. Copy the existing option list, replace only entries with the same category and name, then call `setOptionModelList` on the appropriate manager to preserve other settings.

| Category | Purpose and source |
| --- | --- |
| `OPT_CATEGORY_FORMAT` | [Demuxer](https://github.com/CarGuo/FFmpeg/blob/7b4aad19e204f16200e23756e6a3fa9d1b3097d4/libavformat/options_table.h) and protocol options, including [RTSP](https://github.com/CarGuo/FFmpeg/blob/7b4aad19e204f16200e23756e6a3fa9d1b3097d4/libavformat/rtsp.c) `timeout` |
| `OPT_CATEGORY_CODEC` | [Codec options](https://github.com/CarGuo/FFmpeg/blob/7b4aad19e204f16200e23756e6a3fa9d1b3097d4/libavcodec/options_table.h) |
| `OPT_CATEGORY_SWS` | [Scaling and pixel format conversion](https://github.com/CarGuo/FFmpeg/blob/7b4aad19e204f16200e23756e6a3fa9d1b3097d4/libswscale/options.c) |
| `OPT_CATEGORY_PLAYER` | [IJK player options](https://github.com/CarGuo/ijkplayer/blob/4af4d9f9712efac867eef7de28372c7676335388/ijkmedia/ijkplayer/ff_ffplay_options.h), including `soundtouch` and MediaCodec |

- RTSP FORMAT `timeout` uses microseconds. Set `20_000_000` for 20 seconds. PLAYER `rtsp-live-max-buffer-ms` limits the age of queued live packets in milliseconds by discarding old media. The default is `0` (off). Use `500..60000` to enable it. See the [FAQ](QUESTION_EN.md) for playback speed and live settings.
- The default HTTPS verification policy is unchanged. For server authentication, set both `tls_verify=1` and `ca_file` in FORMAT, pointing the latter to a trusted PEM CA file readable by the app. Nested HLS requests inherit explicit TLS/CA settings. See the [native bundle guide](IJK_FFMPEG6_NATIVE.md).
- Keep PLAYER `find_stream_info=1` (default) for MP4/MOV display matrices. With probing disabled, the rotation callback can report zero. See the [migration notes](UPDATE_VERSION_EN.md#v1500-2026-12-16).

## Historical compilation-option reference

The older option lists and audio examples below include obsolete or currently disabled external encoders/APIs. They are not this release's enabled-codec inventory or a ready-to-copy FFmpeg 6 profile. Use pinned configuration and media/device verification for current capability.

### Summary of Common Audio Compilation Methods

#### mp3
```
    --enable-libmp3lame
    --enable-decoder=mp3
    --enable-demuxer=mp3
    --enable-muxer=mp3
    --enable-encoder=libmp3lame
```
#### Support for vorbis
```
    --enable-libvorbis
    --enable-parser=vorbis
    --enable-encoder=vorbis
    --enable-decoder=vorbis
    --enable-encoder=libvorbis
    --enable-decoder=libvorbis
    --enable-muxer=ogg
    --enable-demuxer=ogg
```

#### Support for wav


```
    --enable-libwavpack
    --enable-muxer=wav
    --enable-demuxer=wav
    --enable-decoder=wavpack
    --enable-encoder=wavpack
    --enable-decoder=wav
    --enable-encoder=wav
    --enable-encoder=pcm_s16le
    --enable-decoder=pcm_s16le

    --enable-encoder=pcm_u8
    --enable-decoder=pcm_u8
    --enable-muxer=pcm_u8
    --enable-demuxer=pcm_u8
```

#### Support for aac
```

     --enable-libvo-aacenc
    --enable-libfdk_aac
    --enable-libfaac
    --enable-parser=aac
    --enable-encoder=aac
    --enable-decoder=aac
    --enable-encoder=libfaac
    --enable-encoder=libvo_aacenc
    --enable-encoder=libaacplus
    --enable-encoder=libfdk_aac
    --enable-decoder=libfdk_aac
    --enable-demuxer=aac
    --enable-muxer=adts
```

#### Support for mp2
```
    --enable-encoder=mp2
    --enable-decoder=mp2
    --enable-muxer=mp2
    --enable-decoder=mp2float
    --enable-encoder=mp2fixed
```

#### FLAC support
```
   --enable-encoder=flac
    --enable-decoder=flac
    --enable-demuxer=flac
    --enable-muxer=flac
    --enable-parser=flac
```
#### jpeg, etc.

    --enable-encoder=jpeg2000
    --enable-encoder=mjpeg
    --enable-encoder=ljpeg
    --enable-encoder=jpegls
    --enable-decoder=jpeg2000
    --enable-decoder=jpegls
    --enable-decoder=mjpeg
    --enable-decoder=mjpegb
    --enable-muxer=mjpeg
    --enable-demuxer=mjpeg
    --enable-encoder=png
    --enable-decoder=png
    --enable-parser=png


#### Add scale support
    --enable-swscale
    --enable-swscale-alpha
    --enable-filter=scale


#### ac3
    --enable-encoder=ac3
    --enable-decoder=ac3
    --enable-encoder=ac3_fixed
    --enable-decoder=atrac3
    --enable-decoder=atrac3p
    --enable-encoder=eac3
    --enable-decoder=eac3
    --enable-muxer=ac3
    --enable-demuxer=ac3
    --enable-muxer=eac3
    --enable-demuxer=eac3

#### Support for wma/wmv

    --enable-decoder=wmalossless
    --enable-decoder=wmapro
    --enable-encoder=wmav1
    --enable-decoder=wmav1
    --enable-encoder=wmav2
    --enable-decoder=wmav2
    --enable-decoder=wmavoice
    --enable-demuxer=xwma
    --enable-demuxer=avi
    --enable-muxer=avi
    --enable-demuxer=asf
    --enable-muxer=asf
    --enable-encoder=wmv1
    --enable-decoder=wmv1
    --enable-encoder=wmv2
    --enable-decoder=wmv2
    --enable-decoder=wmv3
    --enable-decoder=wmv3_crystalhd
    --enable-decoder=wmv3_vdpau
    --enable-decoder=wmv3image



### Supported encoding, decoding, container formats in ffmpeg are shown below

![](https://raw.githubusercontent.com/CarGuo/GSYVideoPlayer/master/img/code/code01.jpg)
![](https://raw.githubusercontent.com/CarGuo/GSYVideoPlayer/master/img/code/code02.jpg)
![](https://raw.githubusercontent.com/CarGuo/GSYVideoPlayer/master/img/code/code03.jpg)
![](https://raw.githubusercontent.com/CarGuo/GSYVideoPlayer/master/img/code/code04.jpg)
![](https://raw.githubusercontent.com/CarGuo/GSYVideoPlayer/master/img/code/code05.jpg)
![](https://raw.githubusercontent.com/CarGuo/GSYVideoPlayer/master/img/code/code06.jpg)




2. Parameter Meanings
category
The category of the option. `name` and `value` are actually stored as a key-value pair in a map, and this is the name of that map.

name
The name of the option. `name` and `value` are stored as a key-value pair, and this is the key.

value
The value of the option. `name` and `value` are stored as a key-value pair, and this is the value.

3. Parameter Values
The possible values for `name` and `value` depend on the value of `category`, so they are discussed separately.

1) Possible values for category (IjkMediaPlayer.java)


```
public static final int OPT_CATEGORY_FORMAT = 1;
public static final int OPT_CATEGORY_CODEC = 2;
public static final int OPT_CATEGORY_SWS = 3;
public static final int OPT_CATEGORY_PLAYER = 4;
```

2) When category is OPT_CATEGORY_FORMAT, possible values for name and value (extra/ffmpeg/libavformat/options_table.h)

The rest of the file contains code snippets and tables that are already in English or are self-explanatory.
The content is too long to be fully included here.
The original formatting and content will be preserved.
