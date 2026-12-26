package com.clip.postest.util;

import android.content.Context;
import android.util.Log;
import android.widget.TextView;

/**
 * Status/log pane: newest line first, bounded length, thread-safe (posts to the main thread).
 * Everything passed to {@link #log} also goes to logcat under the given tag, so callers must
 * only pass log-safe text (never magstripe track data).
 */
public final class LogView {
    private static final int MAX_CHARS = 24000;
    private final String tag;
    private final TextView view;

    private final String key;

    /** @param key the check (Results key) these lines belong to */
    public LogView(Context c, String tag, String key) {
        this.tag = tag;
        this.key = key;
        this.view = Ui.status(c);
    }

    private static final java.util.Map<String, java.util.ArrayDeque<String>> RECENT = new java.util.HashMap<>();

    /** Last lines logged for one check (its Results key), newest first: the guided test's detail and report. */
    public static synchronized String recent(String key, int n) {
        java.util.ArrayDeque<String> q = RECENT.get(key);
        if (q == null) return "";
        StringBuilder sb = new StringBuilder();
        java.util.Iterator<String> it = q.descendingIterator();
        for (int i = 0; i < n && it.hasNext(); i++) sb.append(sb.length() == 0 ? "" : "\n").append(it.next());
        return sb.toString();
    }

    public static synchronized void clearRecent(String key) { RECENT.remove(key); }

    /** Keeps a line for the report. A contactless card's UID identifies the card, so it stays out. */
    public static synchronized void remember(String key, String s) {
        s = s.replaceAll("UID[ =]+[0-9A-Fa-f]{4,}", "UID=(hidden)");
        java.util.ArrayDeque<String> q = RECENT.get(key);
        if (q == null) RECENT.put(key, q = new java.util.ArrayDeque<>());
        q.addLast(s.length() > 400 ? s.substring(0, 400) + "..." : s);
        while (q.size() > 300) q.removeFirst();
    }

    public TextView view() { return view; }

    public void log(String s) { log(key, s); }

    /** For a line of another check, or of none (null: not in any report). */
    public void log(String key, String s) {
        Log.i(tag, s);
        if (key != null) remember(key, s);
        final String line = s;
        Bg.post(() -> {
            CharSequence old = view.getText();
            String next = line + "\n" + old;
            if (next.length() > MAX_CHARS) next = next.substring(0, MAX_CHARS);
            view.setText(next);
        });
    }

    public void clear() { Bg.post(() -> view.setText("")); }
}
