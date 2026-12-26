package com.clip.button;

/** Turns key down/up into short, long and double presses. No Android classes, so it is tested on the host. */
final class PressDetector {
    static final int LONG_MS = 500, DOUBLE_MS = 300;

    interface Host {
        void later(Runnable r, int ms);
        void cancel(Runnable r);
        /** Is an action set for this press? A short press only waits for a second one if DOUBLE has an action. */
        boolean wants(String press);
        void fire(String press);
    }

    private final Host host;
    private boolean down, longFired, waiting, second;
    private long downTime;
    private final Runnable onLong = this::longPress, onSingle = this::singlePress;

    PressDetector(Host host) { this.host = host; }

    /** @param time the event's down time. A key repeat keeps it; a new press has a new one. */
    void down(long time) {
        if (down && time == downTime) return;   // key repeat
        host.cancel(onLong);                    // still "down": the release was lost (the screen went off)
        down = true;
        downTime = time;
        longFired = false;
        second = waiting;
        if (waiting) {
            waiting = false;
            host.cancel(onSingle);
        }
        host.later(onLong, LONG_MS);
    }

    void up(boolean canceled) {
        if (!down) return;
        down = false;
        host.cancel(onLong);
        if (longFired || canceled) return;
        if (second) {
            host.fire(Config.DOUBLE);
        } else if (host.wants(Config.DOUBLE)) {
            waiting = true;
            host.later(onSingle, DOUBLE_MS);
        } else {
            host.fire(Config.SHORT);
        }
    }

    private void longPress() {
        if (!down || !host.wants(Config.LONG)) return;   // no long action: a slow press still counts as short
        longFired = true;
        host.fire(Config.LONG);
    }

    private void singlePress() {
        waiting = false;
        host.fire(Config.SHORT);
    }
}
