package com.yejun.glasslauncher;

import android.annotation.SuppressLint;
import android.view.Gravity;
import android.view.View;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Calendar;

/**
 * iOS Dynamic Island style pill: minimal black glass capsule showing date + battery; tapping it
 * expands (spring) into a quick panel with clock and shortcuts to lock screen / control center /
 * edit / App Library.
 */
public final class DynamicIslandView extends FrameLayout {

    private final MainActivity host;
    private final TextView dateText;
    private final TextView batteryText;
    private final GlyphView batteryGlyph;
    private TextView islandTime;
    private TextView islandDate;
    private TextView islandBattery;

    public DynamicIslandView(MainActivity host) {
        super(host);
        this.host = host;
        setBackground(Ui.roundRect(0xF20A0A10, Math.max(1, Ui.dp(host, 1f)), 0x26FFFFFF, Ui.dpf(host, 18f)));
        setPadding(Ui.dp(host, 13f), 0, Ui.dp(host, 13f), 0);
        LinearLayout row = new LinearLayout(host);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        dateText = Ui.text(host, "", 11.5f, 0xFFFFFFFF, Ui.TF_BOLD);
        row.addView(dateText, new LinearLayout.LayoutParams(0, -2, 1f));
        batteryGlyph = new GlyphView(host, GlyphView.BATTERY, 0xFFFFFFFF, 14f);
        row.addView(batteryGlyph);
        batteryText = Ui.text(host, "--%", 11.5f, 0xE6FFFFFF, Ui.TF_MED);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-2, -2);
        blp.leftMargin = Ui.dp(host, 4f);
        row.addView(batteryText, blp);
        addView(row, new LayoutParams(-1, -1));
        setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Ui.haptic(v, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                expand();
            }
        });
        Ui.pressable(this, 0.94f);
        update();
    }

    public void update() {
        Calendar c = Calendar.getInstance();
        dateText.setText((c.get(Calendar.MONTH) + 1) + "월 " + c.get(Calendar.DAY_OF_MONTH) + "일");
    }

    public void updateBattery(int pct, boolean charging, boolean full) {
        batteryText.setText(Math.max(0, Math.min(100, pct)) + "%");
        batteryGlyph.setColor(charging || full ? ThemePresets.accent(host.shownConfig().accent) : 0xFFFFFFFF);
    }

    private String batteryStatusLine() {
        try {
            android.content.Intent i = host.registerReceiver(null, new android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED));
            if (i != null) {
                int level = i.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1);
                int scale = i.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100);
                int status = i.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1);
                int pct = Math.round(level * 100f / Math.max(1, scale));
                boolean charging = status == android.os.BatteryManager.BATTERY_STATUS_CHARGING;
                boolean full = status == android.os.BatteryManager.BATTERY_STATUS_FULL;
                return LauncherLogic.batteryStatusText(pct, charging, full);
            }
        } catch (Throwable ignored) { }
        return "배터리";
    }

    @SuppressLint("ClickableViewAccessibility")
    private void expand() {
        final FrameLayout ov = new FrameLayout(host);
        View dim = new View(host);
        dim.setBackgroundColor(0x66000000);
        dim.setAlpha(0f);
        ov.addView(dim, new LayoutParams(-1, -1));
        dim.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { host.closeOverlay(ov); }
        });

        GlassView panel = new GlassView(host);
        host.glassify(panel, 10f);
        panel.setPadding(Ui.dp(host, 18f), Ui.dp(host, 16f), Ui.dp(host, 18f), Ui.dp(host, 16f));
        LinearLayout col = new LinearLayout(host);
        col.setOrientation(LinearLayout.VERTICAL);
        panel.addView(col, new LayoutParams(-1, -2));

        Calendar c = Calendar.getInstance();
        boolean use24 = android.text.format.DateFormat.is24HourFormat(host);
        islandDate = Ui.text(host, LauncherLogic.formatDateKorean(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH)),
                13f, 0xCCFFFFFF, Ui.TF_MED);
        col.addView(islandDate);
        islandTime = Ui.text(host, LauncherLogic.formatClock(c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), use24),
                46f, 0xFFFFFFFF, Ui.TF_BLACK);
        Ui.softShadow(islandTime, Ui.dpf(host, 10f), 0x55000000);
        col.addView(islandTime, new LinearLayout.LayoutParams(-1, -2));

        islandBattery = Ui.text(host, batteryStatusLine(), 12.5f, 0xCCFFFFFF, Ui.TF_MED);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, -2);
        blp.topMargin = Ui.dp(host, 2f);
        blp.bottomMargin = Ui.dp(host, 12f);
        col.addView(islandBattery, blp);

        // quick shortcut row
        LinearLayout row = new LinearLayout(host);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(islandButton("잠금화면", GlyphView.LOCK, new Runnable() {
            @Override public void run() {
                host.closeOverlay(ov);
                host.postDelayed(new Runnable() { @Override public void run() { host.openLockPreview(); } }, 150);
            }
        }), weighted());
        row.addView(islandButton("제어 센터", GlyphView.SLIDERS, new Runnable() {
            @Override public void run() {
                host.closeOverlay(ov);
                host.postDelayed(new Runnable() { @Override public void run() { host.openControlCenter(); } }, 150);
            }
        }), weighted());
        row.addView(islandButton("편집", GlyphView.EDIT, new Runnable() {
            @Override public void run() {
                host.closeOverlay(ov);
                host.postDelayed(new Runnable() { @Override public void run() { host.openEditSheet(); } }, 150);
            }
        }), weighted());
        row.addView(islandButton("보관함", GlyphView.APPS, new Runnable() {
            @Override public void run() {
                host.closeOverlay(ov);
                host.goToLibrary();
            }
        }), weightedLast());
        col.addView(row, new LinearLayout.LayoutParams(-1, -2));

        int width = Math.min(Ui.dp(host, 330f), host.getResources().getDisplayMetrics().widthPixels - Ui.dp(host, 28f));
        FrameLayout.LayoutParams lp = new LayoutParams(width, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        lp.topMargin = host.insetTop() + Ui.dp(host, 6f);
        ov.addView(panel, lp);
        host.pushOverlay(ov);
        dim.animate().alpha(1f).setDuration(200).start();
        panel.setPivotX(width / 2f);
        panel.setPivotY(0f);
        panel.setScaleX(0.42f);
        panel.setScaleY(0.22f);
        panel.setAlpha(0.2f);
        panel.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(520)
                .setInterpolator(new OvershootInterpolator(0.95f)).start();
    }

    private LinearLayout.LayoutParams weighted() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
        lp.rightMargin = Ui.dp(host, 7f);
        return lp;
    }

    private LinearLayout.LayoutParams weightedLast() {
        return new LinearLayout.LayoutParams(0, -2, 1f);
    }

    private View islandButton(String label, int glyph, final Runnable action) {
        GlassView gv = new GlassView(host);
        host.glassify(gv, 6f);
        LinearLayout col = new LinearLayout(host);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        col.setPadding(Ui.dp(host, 8f), Ui.dp(host, 11f), Ui.dp(host, 8f), Ui.dp(host, 10f));
        col.addView(new GlyphView(host, glyph, 0xFFFFFFFF, 20f));
        TextView t = Ui.text(host, label, 11f, 0xE6FFFFFF, Ui.TF_MED);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.topMargin = Ui.dp(host, 5f);
        col.addView(t, lp);
        gv.addView(col, new LayoutParams(-1, -2));
        gv.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Ui.haptic(v, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                action.run();
            }
        });
        Ui.pressable(gv, 0.93f);
        return gv;
    }
}
