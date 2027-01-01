package com.yejun.glasslauncher;

import android.view.Gravity;
import android.view.View;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/** Expandable liquid-glass sheet showing every app in one App Library category. */
public final class CategorySheet {
    private CategorySheet() { }

    public static View show(final MainActivity host, String title, List<AppEntry> apps) {
        final FrameLayout ov = new FrameLayout(host);
        View dim = new View(host);
        dim.setBackgroundColor(0xB3000000);
        dim.setAlpha(0f);
        ov.addView(dim, new FrameLayout.LayoutParams(-1, -1));

        int screenH = host.getResources().getDisplayMetrics().heightPixels;
        int maxH = (int) (screenH * 0.78f);

        GlassView panel = new GlassView(host);
        host.glassify(panel, 8f);
        panel.setPadding(Ui.dp(host, 16f), Ui.dp(host, 14f), Ui.dp(host, 16f), Ui.dp(host, 12f));
        LinearLayout panelContent = new LinearLayout(host);
        panelContent.setOrientation(LinearLayout.VERTICAL);
        panel.addView(panelContent, new FrameLayout.LayoutParams(-1, -1));

        // grabber
        View grab = new View(host);
        grab.setBackground(Ui.roundRect(0x55FFFFFF, 0, 0, Ui.dpf(host, 2.5f)));
        panelContent.addView(grab, new LinearLayout.LayoutParams(Ui.dp(host, 38f), Ui.dp(host, 5f)));

        LinearLayout header = new LinearLayout(host);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-1, -2);
        hlp.topMargin = Ui.dp(host, 10f);
        hlp.bottomMargin = Ui.dp(host, 8f);
        TextView titleV = Ui.text(host, title, 20f, 0xFFFFFFFF, Ui.TF_BOLD);
        header.addView(titleV, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView countV = Ui.text(host, apps.size() + "개", 13f, 0x99FFFFFF, Ui.TF_MED);
        header.addView(countV);
        FrameLayout close = new FrameLayout(host);
        close.setBackground(Ui.ripple(Ui.roundRect(0x22FFFFFF, 0, 0, Ui.dpf(host, 15f)), 0x33FFFFFF));
        close.addView(new GlyphView(host, GlyphView.CLOSE, 0xFFFFFFFF, 15f), new FrameLayout.LayoutParams(Ui.dp(host, 15f), Ui.dp(host, 15f), Gravity.CENTER));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(Ui.dp(host, 30f), Ui.dp(host, 30f));
        clp.leftMargin = Ui.dp(host, 10f);
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { host.closeOverlay(ov); }
        });
        header.addView(close, clp);
        panelContent.addView(header, hlp);

        ScrollView sv = new ScrollView(host);
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout grid = new LinearLayout(host);
        grid.setOrientation(LinearLayout.VERTICAL);
        int cols = 4;
        for (int i = 0; i < apps.size(); i += cols) {
            LinearLayout row = new LinearLayout(host);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int c = 0; c < cols; c++) {
                View cell;
                if (i + c < apps.size()) {
                    final AppEntry app = apps.get(i + c);
                    cell = host.buildAppCell(app, Ui.dp(host, 54f), 11f, false);
                    cell.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) { host.closeOverlay(ov); host.launchApp(app); }
                    });
                    cell.setOnLongClickListener(new View.OnLongClickListener() {
                        @Override public boolean onLongClick(View v) { host.showAppMenu(app); return true; }
                    });
                } else {
                    cell = new View(host);
                }
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
                lp.topMargin = Ui.dp(host, 8f);
                lp.bottomMargin = Ui.dp(host, 6f);
                row.addView(cell, lp);
            }
            grid.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
        sv.addView(grid, new ScrollView.LayoutParams(-1, -2));
        panelContent.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));

        FrameLayout.LayoutParams olp = new FrameLayout.LayoutParams(-1, maxH, Gravity.BOTTOM);
        olp.setMargins(Ui.dp(host, 8f), 0, Ui.dp(host, 8f), Ui.dp(host, 8f) + host.insetBottom());
        ov.addView(panel, olp);

        dim.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { host.closeOverlay(ov); }
        });
        host.pushOverlay(ov);
        dim.animate().alpha(1f).setDuration(220).start();
        panel.setTranslationY(Ui.dpf(host, 90f));
        panel.animate().translationY(0f).setDuration(440).setInterpolator(new OvershootInterpolator(0.9f)).start();
        return ov;
    }
}
