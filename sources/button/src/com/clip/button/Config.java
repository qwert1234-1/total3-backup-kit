package com.clip.button;

/** The names stored in the preferences: one action per kind of press. */
final class Config {
    static final String SHORT = "short", LONG = "long", DOUBLE = "double";
    static final String NONE = "none", VOLUME = "volume", APP = "app:";      // app:package/activity

    /** {id, label}, in the order shown. */
    static final String[][] ACTIONS = {
        {NONE, "Nothing"},
        {VOLUME, "Volume control"},
        {"volume_up", "Volume up"},
        {"volume_down", "Volume down"},
        {"mute", "Mute / unmute media"},
        {"play_pause", "Play / pause"},
        {"home", "Home"},
        {"back", "Back"},
        {"recents", "Recent apps"},
        {"notifications", "Notifications"},
        {"quick_settings", "Quick settings"},
        {"screenshot", "Screenshot"},
        {"lock", "Lock the screen"},
        {"power_menu", "Power menu"},
    };

    static String defaultFor(String press) { return SHORT.equals(press) ? VOLUME : NONE; }

    static String label(String action) {
        for (String[] a : ACTIONS) if (a[0].equals(action)) return a[1];
        return null;
    }

    private Config() {}
}
