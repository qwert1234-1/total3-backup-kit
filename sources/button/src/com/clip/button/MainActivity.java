package com.clip.button;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Chooses what a short, long and double press of the side button do. Changes apply at once. */
public class MainActivity extends Activity {
    private LinearLayout root;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int p = Math.round(20 * getResources().getDisplayMetrics().density);
        root.setPadding(p, p, p, p);
        ScrollView s = new ScrollView(this);
        s.setFitsSystemWindows(true);
        s.addView(root);
        setContentView(s);
    }

    @Override protected void onResume() {
        super.onResume();
        show();
    }

    private void show() {
        root.removeAllViews();
        if (!enabled()) {
            text("The side button service is off, so the button does nothing.", 16);
            button("Turn it on in Accessibility settings",
                    () -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        }
        row("Short press", Config.SHORT);
        row("Long press", Config.LONG);
        row("Double press", Config.DOUBLE);
        text("With a double press set, a short press reacts a moment later.", 13);
    }

    private void row(String title, String press) {
        text(title, 18);
        button(describe(ButtonService.action(this, press)), () -> chooseAction(title, press));
    }

    private void text(String s, int sp) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setPadding(0, 32, 0, 8);
        root.addView(t);
    }

    private void button(String s, Runnable r) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setOnClickListener(v -> r.run());
        root.addView(b);
    }

    private boolean enabled() {
        String on = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        ComponentName me = new ComponentName(this, ButtonService.class);
        for (String s : (on == null ? "" : on).split(":"))
            if (me.equals(ComponentName.unflattenFromString(s))) return true;
        return false;
    }

    private String describe(String action) {
        if (!action.startsWith(Config.APP)) {
            String l = Config.label(action);
            return l == null ? action : l;
        }
        ComponentName c = ComponentName.unflattenFromString(action.substring(Config.APP.length()));
        try {
            return "Open " + getPackageManager().getActivityInfo(c, 0).loadLabel(getPackageManager());
        } catch (PackageManager.NameNotFoundException e) {
            return "Open an app that is no longer installed";
        }
    }

    private void save(String press, String action) {
        ButtonService.prefs(this).edit().putString(press, action).apply();
        show();
    }

    private void chooseAction(String title, String press) {
        int n = Config.ACTIONS.length;
        String[] labels = new String[n + 1];
        for (int i = 0; i < n; i++) labels[i] = Config.ACTIONS[i][1];
        labels[n] = "Open an app\u2026";
        new AlertDialog.Builder(this).setTitle(title).setItems(labels, (d, i) -> {
            if (i < n) save(press, Config.ACTIONS[i][0]);
            else chooseApp(title, press);
        }).show();
    }

    private void chooseApp(String title, String press) {
        PackageManager pm = getPackageManager();
        List<ResolveInfo> found = pm.queryIntentActivities(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
        List<ResolveInfo> apps = new ArrayList<>(found);
        Collections.sort(apps, new ResolveInfo.DisplayNameComparator(pm));
        String[] labels = new String[apps.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = apps.get(i).loadLabel(pm).toString();
        new AlertDialog.Builder(this).setTitle(title + ": open").setItems(labels, (d, i) -> {
            ResolveInfo r = apps.get(i);
            save(press, Config.APP + new ComponentName(r.activityInfo.packageName, r.activityInfo.name).flattenToString());
        }).show();
    }
}
