package com.yejun.glasslauncher;

import android.view.Gravity;
import android.view.View;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/**
 * iOS 26 style compact glass quick menu for a long-pressed app icon.
 *
 * Instead of the tall bottom action sheet, a small frosted glass card springs right out of the
 * icon ("톡!" — 230ms overshoot scale from the icon centre): app icon + name header, then
 * 앱 삭제(빨간 글씨) · 앱 숨기기 · 앱 정보 · 홈 화면 편집, and a 취소 row. Tapping outside or Back
 * closes it through the normal overlay stack.
 */
public final class QuickMenu {

    private QuickMenu() { }

    public static final class Item {
        public final int glyph;
        public final String label;
        public final boolean danger;
        public final boolean muted;
        public final Runnable action;

        public Item(int glyph, String label, boolean danger, boolean muted, Runnable action) {
            this.glyph = glyph;
            this.label = label;
            this.danger = danger;
            this.muted = muted;
            this.action = action;
        }
    }

    public static View show(final MainActivity host, final View anchor, final AppEntry app, final List<Item> items) {
        final FrameLayout ov = new FrameLayout(host);
        ov.setClipChildren(false);

        View dim = new View(host);
        dim.setBackgroundColor(0x26000000); // barely there: the home stays visible behind the card
        dim.setAlpha(0f);
        ov.addView(dim, new FrameLayout.LayoutParams(-1, -1));
        dim.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { closeMenu(host, ov); }
        });

        final GlassView panel = new GlassView(host);
        host.glassify(panel, 0f);
        panel.setAlpha(0f);
        panel.setPivotX(Ui.dpf(host, 120f));
        panel.setPivotY(Ui.dpf(host, 120f));

        int screenW = host.getResources().getDisplayMetrics().widthPixels;
        int panelW = Math.min(Ui.dp(host, 244f), Math.max(Ui.dp(host, 180f), screenW - Ui.dp(host, 24f)));

        LinearLayout col = new LinearLayout(host);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(host, 6f), Ui.dp(host, 10f), Ui.dp(host, 6f), Ui.dp(host, 6f));

        // header: small app icon + name (iOS context-menu title)
        LinearLayout head = new LinearLayout(host);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dp(host, 10f), 0, Ui.dp(host, 10f), Ui.dp(host, 8f));
        if (app != null && app.icon != null) {
            try {
                SquircleIconView icon = new SquircleIconView(host);
                icon.setIcon(app.icon);
                host.applyIconStyle(icon);
                head.addView(icon, new LinearLayout.LayoutParams(Ui.dp(host, 28f), Ui.dp(host, 28f)));
            } catch (Throwable ignored) { }
        }
        TextView title = Ui.text(host, app != null ? app.label : "", 14.5f, 0xFFFFFFFF, Ui.TF_BOLD);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, -2, 1f);
        tlp.leftMargin = Ui.dp(host, 9f);
        head.addView(title, tlp);
        col.addView(head, new LinearLayout.LayoutParams(-1, -2));

        if (items != null) {
            for (int i = 0; i < items.size(); i++) {
                final Item item = items.get(i);
                if (item == null) continue;
                LinearLayout row = new LinearLayout(host);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(Ui.dp(host, 10f), 0, Ui.dp(host, 10f), 0);
                row.setMinimumHeight(Ui.dp(host, 42f));
                row.setClickable(true);
                row.setBackground(Ui.ripple(Ui.roundRect(0x00000000, 0, 0, Ui.dpf(host, 16f)), 0x33FFFFFF));

                int textColor = item.danger ? Ui.SYSTEM_RED : (item.muted ? 0xB3FFFFFF : 0xFFFFFFFF);
                float labelSp = item.muted ? 13.5f : 14.5f;
                if (item.glyph != 0) {
                    int glyphSize = item.muted ? 15 : 16;
                    row.addView(new GlyphView(host, item.glyph, textColor, glyphSize),
                            new LinearLayout.LayoutParams(Ui.dp(host, glyphSize), Ui.dp(host, glyphSize)));
                }
                TextView lbl = Ui.text(host, item.label, labelSp, textColor,
                        item.danger ? Ui.TF_MED : (item.muted ? Ui.TF_REG : Ui.TF_REG));
                LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(0, -2, 1f);
                llp.leftMargin = item.glyph != 0 ? Ui.dp(host, 10f) : 0;
                row.addView(lbl, llp);

                row.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        Ui.haptic(v, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                        closeMenu(host, ov);
                        if (item.action != null) host.post(item.action);
                    }
                });
                Ui.pressable(row, 0.97f);
                col.addView(row, new LinearLayout.LayoutParams(-1, -2));
            }
        }

        // thin divider + 취소
        View div = new View(host);
        div.setBackgroundColor(0x26FFFFFF);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, Math.max(1, Ui.dp(host, 0.5f)));
        dlp.leftMargin = Ui.dp(host, 10f);
        dlp.rightMargin = Ui.dp(host, 10f);
        dlp.topMargin = Ui.dp(host, 4f);
        dlp.bottomMargin = Ui.dp(host, 2f);
        col.addView(div, dlp);

        LinearLayout cancel = new LinearLayout(host);
        cancel.setGravity(Gravity.CENTER);
        cancel.setBackground(Ui.ripple(Ui.roundRect(0x00000000, 0, 0, Ui.dpf(host, 16f)), 0x33FFFFFF));
        cancel.addView(Ui.text(host, "취소", 14f, 0xCCFFFFFF, Ui.TF_MED));
        cancel.setClickable(true);
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Ui.haptic(v, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                closeMenu(host, ov);
            }
        });
        col.addView(cancel, new LinearLayout.LayoutParams(-1, Ui.dp(host, 40f)));

        panel.addView(col, new FrameLayout.LayoutParams(-1, -2));

        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(panelW, -2, Gravity.TOP | Gravity.START);
        plp.leftMargin = Ui.dp(host, 12f);
        plp.topMargin = Ui.dp(host, 12f);
        ov.addView(panel, plp);

        host.pushOverlay(ov);
        dim.animate().alpha(1f).setDuration(140).start();

        // Place after the first measure: centred under/above the pressed icon, clamped on screen.
        final Runnable place = new Runnable() {
            private int tries = 0;
            @Override public void run() {
                try {
                    // v1.1.4: stop retrying when the menu was dismissed before it ever got measured
                    // (the old code re-posted every 16ms forever → tiny leak/loop).
                    if (panel.getParent() == null || !panel.isAttachedToWindow()) return;
                    int pw = panel.getWidth(), ph = panel.getHeight();
                    if (pw <= 0 || ph <= 0) {
                        if (++tries <= 40) panel.postDelayed(this, 16);
                        return;
                    }
                    int screenW = host.getResources().getDisplayMetrics().widthPixels;
                    int screenH = host.getResources().getDisplayMetrics().heightPixels;
                    int margin = Ui.dp(host, 10f);
                    int left = (screenW - pw) / 2;
                    int top = (screenH - ph) / 2;
                    if (anchor != null && anchor.getWidth() > 0) {
                        int[] loc = new int[2];
                        anchor.getLocationInWindow(loc);
                        int aw = anchor.getWidth(), ah = anchor.getHeight();
                        int cx = loc[0] + aw / 2;
                        left = LauncherLogic.clamp(cx - pw / 2, margin, Math.max(margin, screenW - pw - margin));
                        int above = loc[1] - ph - Ui.dp(host, 10f);
                        if (above >= host.insetTop() + margin) {
                            top = above;
                        } else {
                            top = loc[1] + ah + Ui.dp(host, 10f);
                        }
                        top = Math.min(top, screenH - host.insetBottom() - ph - margin);
                        top = Math.max(host.insetTop() + margin, top);
                        panel.setPivotX(LauncherLogic.clamp(cx - left, 0, pw));
                        panel.setPivotY(LauncherLogic.clamp(loc[1] + ah / 2 - top, 0, ph));
                    }
                    FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) panel.getLayoutParams();
                    lp.leftMargin = left;
                    lp.topMargin = top;
                    panel.setLayoutParams(lp);
                    panel.setScaleX(0.72f);
                    panel.setScaleY(0.72f);
                    panel.animate().alpha(1f).scaleX(1f).scaleY(1f)
                            .setDuration(230).setInterpolator(new OvershootInterpolator(1.15f)).withLayer().start();
                    Ui.withHardwareLayer(panel, 280);
                } catch (Throwable ignored) { }
            }
        };
        panel.post(place);
        return ov;
    }

    /** Closes the quick menu overlay and releases the home blur if nothing else is open. */
    private static void closeMenu(MainActivity host, View ov) {
        host.closeOverlay(ov);
        host.clearHomeBlurIfNoOverlays();
    }
}
