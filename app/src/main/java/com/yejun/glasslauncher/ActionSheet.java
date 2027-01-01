package com.yejun.glasslauncher;

import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/** iOS-style liquid glass action sheet (long-press app menu, dock slot chooser, guides). */
public final class ActionSheet {
    private ActionSheet() { }

    public static final class Item {
        public final String label;
        public final String sub;
        public final boolean danger;
        public final Runnable action;

        public Item(String label, String sub, boolean danger, Runnable action) {
            this.label = label;
            this.sub = sub;
            this.danger = danger;
            this.action = action;
        }

        public Item(String label, Runnable action) {
            this(label, null, false, action);
        }

        public Item(String label, String sub, Runnable action) {
            this(label, sub, false, action);
        }
    }

    public static View show(final MainActivity host, String title, List<Item> items) {
        final FrameLayout ov = new FrameLayout(host);
        View dim = new View(host);
        dim.setBackgroundColor(0xC0000000);
        dim.setAlpha(0f);
        ov.addView(dim, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout col = new LinearLayout(host);
        col.setOrientation(LinearLayout.VERTICAL);

        GlassView panel = new GlassView(host);
        host.glassify(panel, 8f);
        panel.setPadding(Ui.dp(host, 8f), Ui.dp(host, 12f), Ui.dp(host, 8f), Ui.dp(host, 8f));
        LinearLayout panelContent = new LinearLayout(host);
        panelContent.setOrientation(LinearLayout.VERTICAL);
        panel.addView(panelContent, new FrameLayout.LayoutParams(-1, -2));

        if (title != null && !title.isEmpty()) {
            TextView tv = Ui.text(host, title, 12.5f, 0xB3FFFFFF, Ui.TF_MED);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(0, Ui.dp(host, 4f), 0, Ui.dp(host, 10f));
            panelContent.addView(tv, new LinearLayout.LayoutParams(-1, -2));
        }

        for (int i = 0; i < items.size(); i++) {
            final Item item = items.get(i);
            LinearLayout row = new LinearLayout(host);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Ui.dp(host, 14f), 0, Ui.dp(host, 14f), 0);
            row.setMinimumHeight(Ui.dp(host, 52f));
            row.setClickable(true);
            row.setBackground(Ui.ripple(Ui.roundRect(0x00000000, 0, 0, Ui.dp(host, 14f)), 0x33FFFFFF));

            LinearLayout texts = new LinearLayout(host);
            texts.setOrientation(LinearLayout.VERTICAL);
            TextView lbl = Ui.text(host, item.label, 15.5f, item.danger ? 0xFFFF7A8A : 0xFFFFFFFF,
                    item.danger ? Ui.TF_MED : Ui.TF_REG);
            texts.addView(lbl);
            if (item.sub != null && !item.sub.isEmpty()) {
                TextView sub = Ui.text(host, item.sub, 11.5f, 0x99FFFFFF, Ui.TF_REG);
                sub.setMaxLines(2);
                LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-2, -2);
                slp.topMargin = Ui.dp(host, 2f);
                texts.addView(sub, slp);
            }
            row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));

            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Ui.haptic(v, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                    host.closeOverlay(ov);
                    if (item.action != null) host.post(item.action);
                }
            });
            Ui.pressable(row, 0.98f);
            panelContent.addView(row, new LinearLayout.LayoutParams(-1, -2));

            if (i < items.size() - 1) {
                View div = new View(host);
                div.setBackgroundColor(0x1FFFFFFF);
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, Math.max(1, Ui.dp(host, 0.6f)));
                dlp.leftMargin = Ui.dp(host, 14f);
                dlp.rightMargin = Ui.dp(host, 14f);
                panelContent.addView(div, dlp);
            }
        }
        col.addView(panel, new LinearLayout.LayoutParams(-1, -2));

        // separate cancel pill
        GlassView cancel = new GlassView(host);
        host.glassify(cancel, 999f);
        cancel.setClickable(true);
        cancel.setBackground(Ui.ripple(Ui.roundRect(0x00000000, 0, 0, Ui.dp(host, 30f)), 0x33FFFFFF));
        TextView cancelText = Ui.text(host, "취소", 15.5f, 0xFFFFFFFF, Ui.TF_MED);
        cancel.addView(cancelText, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        cancel.setMinimumHeight(Ui.dp(host, 52f));
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Ui.haptic(v, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                host.closeOverlay(ov);
            }
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, Ui.dp(host, 52f));
        clp.topMargin = Ui.dp(host, 8f);
        col.addView(cancel, clp);

        int side = Ui.dp(host, 10f);
        int bottom = Ui.dp(host, 10f) + host.insetBottom();
        FrameLayout.LayoutParams olp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        olp.setMargins(side, 0, side, bottom);
        ov.addView(col, olp);

        dim.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { host.closeOverlay(ov); }
        });

        host.pushOverlay(ov);
        dim.animate().alpha(1f).setDuration(200).start();
        col.setTranslationY(Ui.dpf(host, 70f));
        col.setAlpha(0f);
        col.animate().translationY(0f).alpha(1f).setDuration(400)
                .setInterpolator(new OvershootInterpolator(1.0f)).start();
        return ov;
    }
}
