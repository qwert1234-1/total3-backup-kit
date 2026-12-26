package com.clip.postest.periph;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import com.clip.postest.display.FrontTouch;
import com.clip.postest.display.PanelFormat;
import com.clip.postest.util.Bg;
import com.clip.postest.util.LogView;
import com.clip.postest.util.Ui;
import com.clip.postest.util.ToolPanel;
import com.clip.postest.util.I18n;

import java.io.BufferedReader;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Front (customer) sub-display, AOSP variant: writes the panel node DIRECTLY (no OEM ComponentService).
 * Panel = ST77921, native 172x378 portrait, physically mounted landscape (rot 270). We draw landscape
 * content, rotate -90 into the 172x378 buffer, pack BIG-endian RGB565 (PanelFormat, verified in June 2026)
 * and write all 130032 bytes in one write(). Every drawing path (solid, text, RGB test) goes through
 * {@link #writePanel}.
 *
 * Power / backlight: /sys/class/sublcm/screen_on ("0"/"1") and /sys/class/sublcm/brightness (0..100),
 * plain ASCII without newline; each write is read back. Never touches /sys/class/sublcm/rgb.
 * Needs SELinux/DAC for pos_client_app on /dev/xcspilcm and the two sysfs nodes (image side).
 */
public class FrontDisplayController {
    private static final String TAG = "FDCtl";
    private static final String NODE = "/dev/xcspilcm";
    private static final String BRIGHTNESS = "/sys/class/sublcm/brightness";
    private static final String SCREEN_ON = "/sys/class/sublcm/screen_on";
    private static final int PW = PanelFormat.PW, PH = PanelFormat.PH;
    private static final int LW = PanelFormat.LW, LH = PanelFormat.LH;

    private final Activity act;
    private LogView log;
    private TextView summary;
    private SeekBar bright;

    public FrontDisplayController(Activity a) { this.act = a; }

    public View createView(Context ctx) {
        ToolPanel p = new ToolPanel(ctx, "display",
                I18n.t("Pantalla frontal", "Front display"),
                I18n.t("La pantalla pequeña que ve el cliente.", "The small screen the customer sees."),
                I18n.t("Pulsa \"Mostrar barras de color\" y mira la pantalla.", "Press \"Show colour bars\" and look at the screen."));
        summary = Ui.summary(ctx);
        summary.setText("screen_on: ?   brightness: ?");
        p.detail(summary);

        p.root.addView(Ui.primary(ctx, I18n.t("Mostrar barras de color", "Show colour bars"), v -> showRgbTest()));
        p.root.addView(Ui.button(ctx, I18n.t("Probar táctil de esta pantalla (30 s)", "Test this screen's touch (30 s)"), v -> runTouchTest()));
        p.section(I18n.t("TÁCTIL DEL CLIENTE", "CUSTOMER TOUCH"));
        touchSwitch = Ui.check(ctx, I18n.t("La pantalla frontal responde a los toques", "The front screen reacts to touches"), true);
        p.root.addView(touchSwitch);
        touchNote = new TextView(ctx);
        touchNote.setTextSize(12f);
        touchNote.setTextColor(com.clip.postest.util.Theme.MUTED);
        p.root.addView(touchNote);
        p.section(I18n.t("COLOR SÓLIDO", "SOLID COLOUR"));
        p.root.addView(Ui.weighted(ctx,
                Ui.small(ctx, I18n.t("Rojo", "Red"), v -> showSolid(Color.RED, "red")),
                Ui.small(ctx, I18n.t("Verde", "Green"), v -> showSolid(Color.GREEN, "green")),
                Ui.small(ctx, I18n.t("Azul", "Blue"), v -> showSolid(Color.BLUE, "blue")),
                Ui.small(ctx, I18n.t("Blanco", "White"), v -> showSolid(Color.WHITE, "white")),
                Ui.small(ctx, I18n.t("Negro", "Black"), v -> showSolid(Color.BLACK, "black"))));

        p.section(I18n.t("BRILLO", "BRIGHTNESS"));
        bright = new SeekBar(ctx);
        bright.setMax(PanelFormat.BRIGHTNESS_MAX);
        bright.setProgress(80);
        bright.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int pr, boolean u) {}
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) { setBrightness(s.getProgress()); }
        });
        p.root.addView(bright);

        android.widget.CheckBox helpOn = Ui.check(ctx, I18n.t("Mostrar textos de ayuda en esta pantalla mientras se prueba",
                "Show help texts on this screen while testing"), com.clip.postest.util.Help.enabled());
        helpOn.setOnCheckedChangeListener((b, on) -> com.clip.postest.util.Help.setEnabled(on));
        p.advanced(helpOn,
                Ui.button(ctx, I18n.t("Mostrar texto", "Show text"), v -> showText("CLIP TOTAL3")),
                Ui.weighted(ctx,
                        Ui.button(ctx, I18n.t("Encender pantalla", "Power on"), v -> setScreenOn(true)),
                        Ui.button(ctx, I18n.t("Apagar pantalla", "Power off"), v -> setScreenOn(false))),
                Ui.button(ctx, I18n.t("Leer estado", "Read status"), v -> Bg.run(this::readStatus)));

        log = new LogView(ctx, TAG, "display");
        p.logSection(log.view(), log::clear);
        com.clip.postest.util.Help.setSink(this::showHelp);
        showTouchState();
        new Thread(() -> {
            try { FrontTouch.endLeftoverTest(); } catch (Exception e) { log.log(null, "customer screen touch: " + e.getMessage()); }
            showTouchState();
        }, "front-touch").start();
        Bg.run(this::readStatus);          // initialise the slider from the node if readable
        return p.view();
    }

    // ------------------------------------------------------------------ drawing

    private interface Draw { void draw(Canvas c); }

    /** A help message for the person at the device: accent stripe, title, wrapped body (auto-sized). */
    public void showHelp(final String title, final String body, final int accent) {
        Bg.run(() -> render(c -> {
            c.drawColor(0xFF0E1318);
            Paint f = new Paint();
            f.setColor(accent);
            c.drawRect(0, 0, LW, 10, f);
            android.text.TextPaint tp = new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);
            tp.setFakeBoldText(true);
            tp.setColor(accent);
            tp.setTextSize(34f);
            String t = android.text.TextUtils.ellipsize(title, tp, LW - 32, android.text.TextUtils.TruncateAt.END).toString();
            c.drawText(t, 16, 54, tp);
            android.text.TextPaint bp = new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);
            bp.setColor(Color.WHITE);
            int room = LH - 72 - 8;
            android.text.StaticLayout sl = null;
            for (float size : new float[]{28f, 24f, 20f, 17f, 14f}) {
                bp.setTextSize(size);
                sl = android.text.StaticLayout.Builder.obtain(body, 0, body.length(), bp, LW - 32).build();
                if (sl.getHeight() <= room) break;
            }
            c.translate(16, 72);
            sl.draw(c);
        }, "help: " + title, true));
    }

    // ------------------------------------------------------------------ touch test

    private volatile boolean testing;          // the touch test is running
    private android.widget.CheckBox touchSwitch;
    private TextView touchNote;
    private static final int TOUCH_X_N = 40, TOUCH_Y_N = 88;
    private static final int T_COLS = 3, T_ROWS = 2, T_WINDOW_MS = 30000;

    /** Touch test of the front screen: six squares turn green as they are touched (30 s). */
    public void runTouchTest() { Bg.run(this::touchTest); }

    private void drawTouchGrid(final boolean[] hit, final int next) {
        render(c -> {
            c.drawColor(0xFF0E1318);
            Paint f = new Paint(Paint.ANTI_ALIAS_FLAG);
            Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
            t.setTextSize(40f);
            t.setTextAlign(Paint.Align.CENTER);
            float cw = LW / (float) T_COLS, ch = LH / (float) T_ROWS;
            for (int i = 0; i < T_COLS * T_ROWS; i++) {
                int col = i % T_COLS, row = i / T_COLS;
                f.setColor(hit[i] ? 0xFF3DDC84 : i == next ? 0xFF4F9DFF : 0xFF2A3541);
                c.drawRoundRect(col * cw + 5, row * ch + 5, (col + 1) * cw - 5, (row + 1) * ch - 5, 14, 14, f);
                t.setColor(hit[i] ? 0xFF06210F : i == next ? 0xFF061B33 : 0xFFB9C6D1);
                c.drawText(hit[i] ? "OK" : String.valueOf(i + 1), col * cw + cw / 2f, row * ch + ch / 2f + 14, t);
            }
        }, "touch grid", true);
    }

    private void touchTest() {
        com.clip.postest.util.Help.setHold(true);
        java.io.FileDescriptor fd = null;
        boolean ok = false;
        int count = 0;
        final String node = FrontTouch.node();
        boolean forced = false;
        testing = true;
        try {
            if (node == null) {
                log.log("fronttouch", "touch: the image names no front touch panel (state '" + FrontTouch.state() + "')");
                if (FrontTouch.state().isEmpty()) touchResult(false, "Esta imagen es anterior a la prueba del táctil frontal. Elige Omitir.",
                        "This image is older than the front touch test. Choose Skip.");
                else touchResult(false, "El sistema no encontró el táctil de la pantalla frontal.", "The system did not find the front screen's touch panel.");
                return;
            }
            try {
                fd = android.system.Os.open(node, android.system.OsConstants.O_RDONLY | android.system.OsConstants.O_NONBLOCK, 0);
            } catch (Throwable t) {
                log.log("fronttouch", "touch: cannot open " + node + ": " + t);
                touchResult(false,
                        "Esta imagen no deja a la app leer el táctil de la pantalla frontal (falta un permiso del sistema). Elige Omitir.", "This image does not let the app read the front screen's touch (a system permission is missing). Choose Skip.");
                return;
            }
            if (!FrontTouch.savedOn()) {       // off by choice: on for the test only
                forced = true;
                boolean on = FrontTouch.force(true);
                log.log("fronttouch", "touch is set to off; on for this test: " + (on ? "ok" : "FAILED, state '" + FrontTouch.state() + "'"));
            }
            boolean[] hit = new boolean[T_COLS * T_ROWS];
            int next = 0, lastWrong = -1, wrong = 0;
            drawTouchGrid(hit, next);
            log.log("fronttouch", "touch: reading " + node + " for " + T_WINDOW_MS / 1000 + " s; touch the squares in order 1..6");
            final int sz = android.os.Process.is64Bit() ? 24 : 16, off = sz - 8;
            byte[] ev = new byte[sz];
            int x = -1, y = -1;
            boolean down = false;
            long end = System.currentTimeMillis() + T_WINDOW_MS;
            android.system.StructPollfd[] pf = {new android.system.StructPollfd()};
            pf[0].fd = fd;
            pf[0].events = (short) android.system.OsConstants.POLLIN;
            while (System.currentTimeMillis() < end && count < hit.length) {
                if (android.system.Os.poll(pf, 400) <= 0) continue;
                int n;
                try { n = android.system.Os.read(fd, ev, 0, sz); } catch (android.system.ErrnoException e) { continue; }
                if (n < sz) continue;
                java.nio.ByteBuffer b = java.nio.ByteBuffer.wrap(ev).order(java.nio.ByteOrder.LITTLE_ENDIAN);
                int type = b.getShort(off) & 0xffff, code = b.getShort(off + 2) & 0xffff, val = b.getInt(off + 4);
                if (type == 3 && (code == 0x35 || code == 0x00)) x = val;
                else if (type == 3 && (code == 0x36 || code == 0x01)) y = val;
                else if (type == 1 && code == 0x14a) down = val != 0;
                else if (type == 0 && code == 0 && down && x >= 0 && y >= 0) {
                    // panel coordinates -> landscape (the drawing is rotated -90 into the panel)
                    // the controller reports 0..TOUCH_X_N-1 / 0..TOUCH_Y_N-1 (measured 2026-12-23), not the 171/377 it declares
                    int lx = Math.max(0, Math.min(LW - 1, (int) ((y + 0.5f) / TOUCH_Y_N * LW)));
                    int ly = Math.max(0, Math.min(LH - 1, (int) ((x + 0.5f) / TOUCH_X_N * LH)));
                    int cell = (ly * T_ROWS / LH) * T_COLS + (lx * T_COLS / LW);
                    if (cell == next) {
                        hit[cell] = true;
                        count++;
                        next++;
                        lastWrong = -1;
                        log.log("fronttouch", "touch: x=" + x + " y=" + y + " -> square " + (cell + 1) + " (" + count + "/" + hit.length + ")");
                        drawTouchGrid(hit, next);
                    } else if (!hit[cell] && cell != lastWrong) {
                        lastWrong = cell;
                        wrong++;
                        log.log("fronttouch", "touch: x=" + x + " y=" + y + " -> square " + (cell + 1) + " but square " + (next + 1) + " was expected");
                    }
                }
            }
            ok = count == T_COLS * T_ROWS;
            log.log("fronttouch", "touch: " + count + "/" + (T_COLS * T_ROWS) + " squares touched in order, " + wrong + " out of order");
        } catch (Throwable t) {
            log.log("fronttouch", "touch ERR " + t);
        } finally {
            if (fd != null) try { android.system.Os.close(fd); } catch (Throwable ignore) {}
            if (forced) try {
                log.log("fronttouch", "touch back to off: " + (FrontTouch.force(false) ? "ok" : "FAILED, state '" + FrontTouch.state() + "'"));
            } catch (Exception e) { log.log("fronttouch", "touch back to off FAILED: " + e.getMessage()); }
            testing = false;
            showTouchState();
            com.clip.postest.util.Help.setHold(false);
        }
        final int n = count;
        if (ok) touchResult(true,
                "Los seis cuadros respondieron en orden.", "All six squares responded, in order.");
        else touchResult(false,
                "Solo " + n + " de 6 cuadros respondieron en orden en 30 s.", "Only " + n + " of 6 squares responded in order in 30 s.");
    }

    private static void touchResult(boolean ok, String es, String en) {
        com.clip.postest.util.Results.outcome("fronttouch",
                ok ? com.clip.postest.util.Results.Kind.OK : com.clip.postest.util.Results.Kind.FAIL, es, en);
    }

    // ------------------------------------------------------------------ touch on / off (K55)

    /** The person moved the switch. Not on the drawing thread: a running touch test holds that one for 30 s. */
    private void setTouch(final boolean on) {
        if (testing) { showTouchState(); return; }
        touchSwitch.setEnabled(false);
        new Thread(() -> {
            try {
                boolean ok = FrontTouch.save(on);
                log.log(null, "customer screen touch " + (on ? "on" : "off") + ": " + (ok ? "ok" : "FAILED, state '" + FrontTouch.state() + "'"));
            } catch (Exception e) { log.log(null, "customer screen touch FAILED: " + e.getMessage()); }
            showTouchState();
        }, "front-touch").start();
    }

    /** Shows what the image reports, not what was asked for. */
    private void showTouchState() {
        final String st = FrontTouch.state();
        final boolean works = st.equals("on") || st.equals("off"), saved = FrontTouch.savedOn();
        final String note;
        if (testing) note = I18n.t("Encendido mientras dura la prueba.", "On while the test runs.");
        else if (st.equals("on") != saved && works) note = I18n.t("El sistema no aplicó el cambio.", "The system did not apply the change.");
        else if (st.equals("on")) note = I18n.t("Encendido: la pantalla responde a los toques.", "On: the screen reacts to touches.");
        else if (st.equals("off")) note = I18n.t("Apagado: se ignoran los toques, también después de reiniciar.", "Off: touches are ignored, also after a restart.");
        else if (st.equals("missing")) note = I18n.t("El sistema no encontró este táctil.", "The system did not find this touch panel.");
        else if (st.equals("error")) note = I18n.t("El sistema no pudo cambiarlo.", "The system could not change it.");
        else note = I18n.t("Esta imagen no permite cambiarlo.", "This image cannot change it.");
        Bg.post(() -> {
            touchSwitch.setOnCheckedChangeListener(null);
            touchSwitch.setChecked(works ? st.equals("on") : saved);
            touchSwitch.setEnabled(!testing && (works || st.equals("error")));
            touchSwitch.setOnCheckedChangeListener((b, on) -> setTouch(on));
            touchNote.setText(note);
        });
    }

    /** Guided test entry: the RGB colour bars. */
    public void runDemo() { showRgbTest(); }

    private void showSolid(int color, String name) {
        Bg.run(() -> {
            Bitmap panel = Bitmap.createBitmap(PW, PH, Bitmap.Config.ARGB_8888);
            panel.eraseColor(color);
            byte[] px = PanelFormat.pixelBytes(color);
            writePanel(panel, "solid " + name + " (panel bytes " + String.format("%02X %02X", px[0] & 0xff, px[1] & 0xff) + ")");
        });
    }

    private void showText(String text) {
        Bg.run(() -> render(c -> {
            c.drawColor(Color.BLACK);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(Color.WHITE);
            p.setTextSize(44f);
            p.setTextAlign(Paint.Align.CENTER);
            c.drawText(text, LW / 2f, LH / 2f + 16, p);
        }, "text(" + text + ")"));
    }

    /** Landscape test pattern: R | G | B bars, labelled, plus a white strip - checks colour order + rotation. */
    private void showRgbTest() {
        Bg.run(() -> render(c -> {
            int[] cols = {Color.RED, Color.GREEN, Color.BLUE};
            String[] names = {"R", "G", "B"};
            float w = LW / 3f, barH = LH - 30;
            Paint f = new Paint();
            Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
            t.setTextSize(48f);
            t.setTextAlign(Paint.Align.CENTER);
            t.setColor(Color.WHITE);
            for (int i = 0; i < 3; i++) {
                f.setColor(cols[i]);
                c.drawRect(i * w, 0, (i + 1) * w, barH, f);
                c.drawText(names[i], i * w + w / 2f, barH / 2f + 16, t);
            }
            f.setColor(Color.WHITE);
            c.drawRect(0, barH, LW, LH, f);
            t.setColor(Color.BLACK);
            t.setTextSize(22f);
            c.drawText("RGB TEST  R | G | B", LW / 2f, LH - 8, t);
        }, "RGB test (left->right: red, green, blue; white strip at the bottom)"));
    }

    /** Draw into the landscape space, rotate into the panel buffer, write. */
    private void render(Draw d, String label) { render(d, label, false); }

    private void render(Draw d, String label, boolean quiet) {
        Bitmap panel = Bitmap.createBitmap(PW, PH, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(panel);
        c.save();
        c.translate(0, PH);   // rotate landscape (378x172) -> portrait (172x378)
        c.rotate(-90);
        d.draw(c);
        c.restore();
        writePanel(panel, label, quiet);
    }

    /**
     * A frame written to a panel that is off (or at brightness 0) is invisible, so every draw first makes sure
     * the panel is powered and lit. Already on: nothing is written. Runs on the worker thread.
     */
    private void wake(String key) {
        String on = readNode(SCREEN_ON);
        if (!"'1'".equals(on)) {
            try (OutputStream o = new FileOutputStream(SCREEN_ON)) {
                o.write(PanelFormat.screenOnValue(true).getBytes(StandardCharsets.US_ASCII));
                o.flush();
                log.log(key, "panel was off (screen_on " + on + ") -> powered on");
                try { Thread.sleep(250); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            } catch (Throwable t) {
                log.log(key, "panel power on FAILED: " + PanelFormat.explainIoError(t.getMessage()) + "  [" + t + "]");
            }
        }
        String br = readNode(BRIGHTNESS);
        int[] b = PanelFormat.parseBrightness(br.startsWith("'") ? br.substring(1, br.length() - 1) : null);
        if (b[0] == 0) {
            try (OutputStream o = new FileOutputStream(BRIGHTNESS)) {
                o.write(PanelFormat.brightnessValue(60).getBytes(StandardCharsets.US_ASCII));
                o.flush();
                log.log(key, "backlight was 0 -> set to 60");
                Bg.post(() -> { if (bright != null) bright.setProgress(60); });
            } catch (Throwable t) {
                log.log(key, "backlight set FAILED: " + PanelFormat.explainIoError(t.getMessage()));
            }
        }
    }

    /** The ONLY path to the panel: big-endian RGB565, one 130032-byte write(). */
    private void writePanel(Bitmap panel, String label) { writePanel(panel, label, false); }

    private void writePanel(Bitmap panel, String label, boolean quiet) {
        final String key = quiet ? null : "display";    // help texts and the touch grid are in no report
        try {
            wake(key);
            int[] px = new int[PW * PH];
            panel.getPixels(px, 0, PW, 0, 0, PW, PH);
            panel.recycle();
            byte[] buf = PanelFormat.packFrame(px);
            try (OutputStream o = new FileOutputStream(NODE)) {
                o.write(buf);   // single write() - a split write paints garbage
                o.flush();
            }
            log.log(key, label + " -> ok (" + buf.length + " bytes)");
            if (!quiet) com.clip.postest.util.Results.outcome("display", com.clip.postest.util.Results.Kind.OK, "Imagen enviada a la pantalla frontal. Comprueba que la ves.", "Image sent to the front screen. Check that you can see it.");
        } catch (Throwable t) {
            log.log(key, label + " FAILED: " + PanelFormat.explainIoError(t.getMessage()) + "  [" + t + "]");
            if (!quiet) com.clip.postest.util.Results.outcome("display", com.clip.postest.util.Results.Kind.FAIL, "No se pudo escribir en la pantalla frontal.", "Could not write to the front screen.");
        }
    }

    // ------------------------------------------------------------------ power / backlight

    private void setScreenOn(boolean on) {
        Bg.run(() -> writeSysfs(SCREEN_ON, PanelFormat.screenOnValue(on), on ? "power on" : "power off"));
    }

    private void setBrightness(int level) {
        Bg.run(() -> writeSysfs(BRIGHTNESS, PanelFormat.brightnessValue(level), "brightness"));
    }

    /** Writes plain ASCII (no newline, as the verified June code), then reads the node back. */
    private void writeSysfs(String path, String val, String what) {
        try (OutputStream o = new FileOutputStream(path)) {
            o.write(val.getBytes(StandardCharsets.US_ASCII));
            o.flush();
        } catch (Throwable t) {
            String why = PanelFormat.explainIoError(t.getMessage());
            log.log(what + ": write '" + val + "' to " + path + " FAILED - " + why + "  [" + t + "]");
            setSummary(what + " FAILED: " + why);
            return;
        }
        String back = readNode(path);
        log.log(what + ": " + path + " <- '" + val + "' ok; reads back " + back);
        readStatus();
    }

    private void readStatus() {
        String on = readNode(SCREEN_ON);
        String br = readNode(BRIGHTNESS);
        int[] b = PanelFormat.parseBrightness(br.startsWith("'") ? br.substring(1, br.length() - 1) : null);
        setSummary("screen_on: " + on + "\nbrightness: " + br + (b[1] > 0 ? "  (max " + b[1] + ")" : ""));
        if (b[0] >= 0) Bg.post(() -> { if (bright != null) bright.setProgress(Math.min(PanelFormat.BRIGHTNESS_MAX, b[0])); });
    }

    /** Returns the node content quoted, or "(unreadable: reason)". */
    private static String readNode(String path) {
        try (BufferedReader r = new BufferedReader(new FileReader(path))) {
            String s = r.readLine();
            return "'" + (s == null ? "" : s.trim()) + "'";
        } catch (Throwable t) {
            return "(unreadable: " + PanelFormat.explainIoError(t.getMessage()) + ")";
        }
    }

    private void setSummary(String s) { Bg.post(() -> { if (summary != null) summary.setText(s); }); }

    public void destroy() {}
}
