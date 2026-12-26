package com.clip.button;

import android.accessibilityservice.AccessibilityService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.util.Log;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;
import android.widget.Toast;

/** Receives the side button and runs the chosen action. Other keys pass through. */
public class ButtonService extends AccessibilityService implements PressDetector.Host {
    private static final String TAG = "SideButton";
    static final int KEY = KeyEvent.KEYCODE_F11;      // expected from the K1352 side button; docs/SIDE_BUTTON.md

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final PressDetector detector = new PressDetector(this);

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("button", MODE_PRIVATE); }

    static String action(Context c, String press) {
        return prefs(c).getString(press, Config.defaultFor(press));
    }

    @Override protected boolean onKeyEvent(KeyEvent e) {
        if (e.getKeyCode() != KEY) return false;
        if (e.getAction() == KeyEvent.ACTION_DOWN) detector.down(e.getDownTime());
        else if (e.getAction() == KeyEvent.ACTION_UP) detector.up(e.isCanceled());
        return true;
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {}
    @Override public void onInterrupt() {}

    @Override public void onDestroy() {              // service turned off in the middle of a press
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override public void later(Runnable r, int ms) { handler.postDelayed(r, ms); }
    @Override public void cancel(Runnable r) { handler.removeCallbacks(r); }
    @Override public boolean wants(String press) { return !Config.NONE.equals(action(this, press)); }

    @Override public void fire(String press) {
        if (!getSystemService(PowerManager.class).isInteractive()) return;   // the screen went off meanwhile
        String a = action(this, press);
        Log.i(TAG, press + " -> " + a);
        try {
            run(a);
        } catch (RuntimeException ex) {              // e.g. the chosen app was removed
            Log.w(TAG, a + " failed", ex);
            Toast.makeText(this, "Side button: that action is not available", Toast.LENGTH_SHORT).show();
        }
    }

    private void run(String a) {
        if (a.startsWith(Config.APP)) {
            startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    .setComponent(ComponentName.unflattenFromString(a.substring(Config.APP.length())))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED));
            return;
        }
        switch (a) {
            case Config.VOLUME: volume(AudioManager.ADJUST_SAME); break;
            case "volume_up": volume(AudioManager.ADJUST_RAISE); break;
            case "volume_down": volume(AudioManager.ADJUST_LOWER); break;
            case "mute": volume(AudioManager.ADJUST_TOGGLE_MUTE); break;
            case "play_pause":
                AudioManager am = getSystemService(AudioManager.class);
                am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
                am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
                break;
            case "home": performGlobalAction(GLOBAL_ACTION_HOME); break;
            case "back": performGlobalAction(GLOBAL_ACTION_BACK); break;
            case "recents": performGlobalAction(GLOBAL_ACTION_RECENTS); break;
            case "notifications": performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS); break;
            case "quick_settings": performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS); break;
            case "screenshot": performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT); break;
            case "lock": performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN); break;
            case "power_menu": performGlobalAction(GLOBAL_ACTION_POWER_DIALOG); break;
            default: break;
        }
    }

    /** Media volume, with the system's volume panel (its sliders can then be dragged). */
    private void volume(int direction) {
        getSystemService(AudioManager.class)
                .adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI);
    }
}
