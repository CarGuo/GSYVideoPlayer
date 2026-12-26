package com.shuyu.gsyvideoplayer.cast.dlna;

/** Post-15.0.0. Accessed under the session lock. Each SOAP result settles one slot once. */
final class PollRound {
    private boolean positionDone;
    private boolean transportDone;
    boolean transportAvailable;

    boolean accept(boolean position) {
        if (position ? positionDone : transportDone) return false;
        if (position) positionDone = true;
        else transportDone = true;
        return true;
    }

    boolean finished() { return positionDone && transportDone; }
}
