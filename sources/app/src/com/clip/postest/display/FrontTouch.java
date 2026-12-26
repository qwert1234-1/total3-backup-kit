package com.clip.postest.display;

import java.util.regex.Pattern;

/**
 * Front (customer) screen touch on/off (K55). The app only sets a property; the image's clip_fronttouch
 * service finds the panel by name, switches it in the kernel and reports back. The setting survives reboots.
 * An image without that service leaves the state empty. Setting may block for a few seconds: worker threads only.
 */
public final class FrontTouch {
    private FrontTouch() {}

    /** Where the properties live (the host test has its own). */
    public interface Props { String get(String key); void set(String key, String value) throws Exception; }

    static final String SAVED = "persist.clip.fronttouch", FORCE = "clip.fronttouch.force";
    static final String STATE = "clip.fronttouch.state", EVENT = "clip.fronttouch.event";
    private static final Pattern EVENT_NAME = Pattern.compile("event[0-9]{1,3}");

    /** Replaced by the host test only. */
    public static Props props = new SystemProps();
    public static int tries = 20, stepMs = 200;

    /** "on", "off", "missing" (no such panel), "error" (the kernel refused) or "" (the image has no switch). */
    public static String state() { return props.get(STATE); }

    /** What the person chose, whatever the panel does right now. */
    public static boolean savedOn() { return !"0".equals(props.get(SAVED)); }

    /** The panel's /dev/input node as the image found it by name, or null. */
    public static String node() {
        String e = props.get(EVENT);
        return EVENT_NAME.matcher(e).matches() ? "/dev/input/" + e : null;
    }

    /** Saves the setting and waits until the panel follows. @return whether it did */
    public static boolean save(boolean on) throws Exception { return ask(SAVED, on ? "1" : "0", on ? "on" : "off"); }

    /** Touch on for a test, whatever the setting; false goes back to the setting. @return whether the panel followed */
    public static boolean force(boolean on) throws Exception {
        return ask(FORCE, on ? "1" : "0", on || savedOn() ? "on" : "off");
    }

    /** A test that was killed half way must not leave the touch on until the next reboot. */
    public static void endLeftoverTest() throws Exception { if ("1".equals(props.get(FORCE))) force(false); }

    private static boolean ask(String key, String value, String want) throws Exception {
        for (int i = 0; i < tries; i++) {
            if (i % 5 == 0) props.set(key, value);      // again now and then: a request can meet the end of the last run
            Thread.sleep(stepMs);
            if (want.equals(state())) return true;
        }
        return false;
    }

    /** android.os.SystemProperties, which is not in the public SDK. */
    private static final class SystemProps implements Props {
        @Override public String get(String key) {
            try {
                return (String) Class.forName("android.os.SystemProperties").getMethod("get", String.class).invoke(null, key);
            } catch (Exception e) { return ""; }
        }
        @Override public void set(String key, String value) throws Exception {
            try {
                Class.forName("android.os.SystemProperties").getMethod("set", String.class, String.class).invoke(null, key, value);
            } catch (java.lang.reflect.InvocationTargetException e) {
                throw new Exception("the system refused to set " + key + ": " + e.getCause().getMessage());
            }
        }
    }
}
