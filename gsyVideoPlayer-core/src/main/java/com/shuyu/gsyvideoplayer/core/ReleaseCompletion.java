package com.shuyu.gsyvideoplayer.core;

/**
 * 17.0.0. For asynchronous decoders, release is complete once the owner queue has
 * disposed of its drivers. Register before closing the controller, on the main thread.
 */
public interface ReleaseCompletion {
    interface Callback { void onReleased(boolean success); }
    void whenReleased(Callback listener);
}
