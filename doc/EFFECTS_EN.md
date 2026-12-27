# Ads, comments and video filters

[中文](EFFECTS.md) · [Project](../README.md) · [API and examples](GSYVIDEO_PLAYER_PROJECT_INFO_EN.md)

## Insert and resume after ads

`AdSchedule` runs pre-roll and mid-roll ads on the content session. Provide seekable VOD and strictly increasing break times. The first example ad runs for up to six seconds and becomes skippable after two seconds. The second interrupts content at eight seconds and runs for up to five.

```java
AdSchedule schedule = new AdSchedule(session, content, java.util.Arrays.asList(
    new AdSchedule.Ad(intro, 0, 6_000, 2_000),
    new AdSchedule.Ad(intermission, 8_000, 5_000, 1_000)
), listener);
schedule.start();
```

In `onChange` update the countdown and call `player.setSeekEnabled(!schedule.isPlayingAd())`. Offer `skip()` only when `canSkip()` permits it. Ad time follows media progress, including pauses and background transitions. The schedule captures the interruption point and resumes content on skip, completion or ad failure. Report the latter with `onAdFailure`.

Before recreation save `getContentPositionMs()`, `getNextAdIndex()` and `getAdPositionMs()`. Restore with the three-argument `start`. Close the schedule before replacing content. The scheduler plays media supplied by the app. Ad auctions and reporting remain application concerns.

## Timed comments

Bind `DanmakuView` with `setController(session)` and attach it to `player.getOverlayContainer()`. Populate its `Timeline` with `DanmakuView.Cue(timeMs, text, color)`. Parse and sort large files on a worker and call `setTimeline` on main. Seek while paused and check that comments match the new media time.

## GL output

```java
GlVideoOutput output = new GlVideoOutput(error -> showRenderError());
player.setVideoOutput(output);
output.setFilter(GlVideoOutput.Filter.MONO);
```

`GlVideoOutput` samples the decoder's external texture on a GLES thread. Choose original, monochrome, warm, negative, mosaic or high contrast. Changing a filter during pause redraws the current frame. Use an appropriate secure target for protected media. This filter example is for clear video.

[Device assertions](DEVELOPMENT_EN.md) · [Custom output contract](EXTENSIONS_EN.md)
