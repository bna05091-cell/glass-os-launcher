package com.yejun.glasslauncher;

import android.graphics.Rect;
import android.view.Gravity;
import android.view.View;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/**
 * iOS folder overlay: a frosted glass panel that springs open out of the folder icon, shows its
 * apps in a 4-column grid with live notification badges, lets the folder be renamed by tapping the
 * title, and offers "폴더에서 꺼내기" on long-press. Tapping outside or Back closes it.
 */
public final class FolderOverlay extends FrameLayout {

    private final MainActivity host;
    private final String folderId;
    private final View origin;
    private final GlassView panel;
    private final int accent;
    private boolean closing = false;
    private boolean opened = false;

    public FolderOverlay(MainActivity host, String folderId, View origin) {
        super(host);
        this.host = host;
        this.folderId = folderId;
        this.origin = origin;
        this.accent = ThemePresets.accent(host.shownConfig().accent);

        View dim = new View(host);
        dim.setBackgroundColor(0x8C000000);
        dim.setAlpha(0f);
        addView(dim, new LayoutParams(-1, -1));
        dim.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { close(); }
        });

        panel = new GlassView(host);
        host.glassify(panel, 4f);
        panel.setPadding(Ui.dp(host, 16f), Ui.dp(host, 16f), Ui.dp(host, 16f), Ui.dp(host, 16f));
        int width = Math.min(Ui.dp(host, 356f), host.getResources().getDisplayMetrics().widthPixels - Ui.dp(host, 36f));
        LayoutParams plp = new LayoutParams(width, -2, Gravity.CENTER);
        addView(panel, plp);

        rebuild();

        panel.setAlpha(0f);
        panel.setScaleX(0.3f);
        panel.setScaleY(0.3f);
        panel.post(new Runnable() {
            @Override public void run() {
                try {
                    // pivot from the folder icon so the panel appears to grow out of it
                    float px = panel.getWidth() / 2f;
                    float py = panel.getHeight() / 2f;
                    if (origin != null) {
                        Rect o = new Rect();
                        Rect p = new Rect();
                        origin.getGlobalVisibleRect(o);
                        panel.getGlobalVisibleRect(p);
                        if (!o.isEmpty() && !p.isEmpty()) {
                            px = o.exactCenterX() - p.left;
                            py = o.exactCenterY() - p.top;
                        }
                    }
                    panel.setPivotX(px);
                    panel.setPivotY(py);
                    panel.animate().alpha(1f).scaleX(1f).scaleY(1f)
                            .setDuration(420).setInterpolator(new OvershootInterpolator(1.05f))
                            .withLayer().start();
                    Ui.withHardwareLayer(panel, 500);
                } catch (Throwable ignored) { }
            }
        });
        dim.animate().alpha(1f).setDuration(240).start();
        opened = true;
    }

    /** Rebuilds the panel content (after rename / removing an app). */
    public void rebuild() {
        try {
            panel.removeAllViews();
            AppFolder folder = host.getFolder(folderId);
            if (folder == null) { close(); return; }
            LinearLayout col = new LinearLayout(host);
            col.setOrientation(LinearLayout.VERTICAL);

            // header: editable title + close button
            LinearLayout header = new LinearLayout(host);
            header.setOrientation(LinearLayout.HORIZONTAL);
            header.setGravity(Gravity.CENTER_VERTICAL);
            TextView title = Ui.text(host, folder.name, 19f, 0xFFFFFFFF, Ui.TF_BOLD);
            title.setSingleLine(true);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            title.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    host.renameFolderDialog(folderId, new Runnable() {
                        @Override public void run() { rebuild(); }
                    });
                }
            });
            header.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));

            FrameLayout closeBtn = new FrameLayout(host);
            closeBtn.setBackground(Ui.ripple(Ui.oval(0x1FFFFFFF, Math.max(1, Ui.dp(host, 0.5f)), 0x26FFFFFF), 0x33FFFFFF));
            closeBtn.addView(new GlyphView(host, GlyphView.CLOSE, 0xCCFFFFFF, 13f),
                    new LayoutParams(Ui.dp(host, 13f), Ui.dp(host, 13f), Gravity.CENTER));
            closeBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { close(); }
            });
            header.addView(closeBtn, new LinearLayout.LayoutParams(Ui.dp(host, 28f), Ui.dp(host, 28f)));
            col.addView(header, new LinearLayout.LayoutParams(-1, -2));

            // hint under the title
            TextView hint = Ui.text(host, "이름을 탭하면 바꿀 수 있어요 · 앱을 길게 누르면 꺼내기", 10.5f, 0x80FFFFFF, Ui.TF_REG);
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-1, -2);
            hlp.topMargin = Ui.dp(host, 2f);
            hlp.bottomMargin = Ui.dp(host, 8f);
            col.addView(hint, hlp);

            List<AppEntry> apps = host.folderApps(folderId);
            if (apps.isEmpty()) {
                TextView empty = Ui.text(host, "빈 폴더예요", 13f, 0x99FFFFFF, Ui.TF_REG);
                empty.setGravity(Gravity.CENTER);
                empty.setPadding(0, Ui.dp(host, 26f), 0, Ui.dp(host, 26f));
                col.addView(empty, new LinearLayout.LayoutParams(-1, -2));
            } else {
                int cols = 4;
                int iconPx = Ui.dp(host, 56f);
                for (int i = 0; i < apps.size(); i += cols) {
                    LinearLayout row = new LinearLayout(host);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    for (int c = 0; c < cols; c++) {
                        View cell;
                        if (i + c < apps.size()) {
                            final AppEntry app = apps.get(i + c);
                            cell = host.buildAppCell(app, iconPx, 10.5f, false);
                            cell.setOnClickListener(new View.OnClickListener() {
                                @Override public void onClick(View v) { closeThenLaunch(app); }
                            });
                            cell.setOnLongClickListener(new View.OnLongClickListener() {
                                @Override public boolean onLongClick(View v) {
                                    Ui.haptic(v, android.view.HapticFeedbackConstants.LONG_PRESS);
                                    host.showFolderAppMenu(folderId, app, new Runnable() {
                                        @Override public void run() { rebuild(); }
                                    });
                                    return true;
                                }
                            });
                        } else {
                            cell = new View(host);
                        }
                        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
                        lp.topMargin = Ui.dp(host, 6f);
                        lp.bottomMargin = Ui.dp(host, 6f);
                        row.addView(cell, lp);
                    }
                    col.addView(row, new LinearLayout.LayoutParams(-1, -2));
                }
            }
            panel.addView(col, new LayoutParams(-1, -2));
        } catch (Throwable ignored) { }
    }

    private void closeThenLaunch(AppEntry app) {
        if (closing) return;
        closing = true;
        host.closeOverlay(this);
        host.clearHomeBlurIfNoOverlays();
        host.launchAppAfterClose(app);
    }

    public void close() {
        if (closing) return;
        closing = true;
        try {
            panel.animate().alpha(0f).scaleX(0.85f).scaleY(0.85f).setDuration(150)
                    .withLayer().withEndAction(new Runnable() {
                        @Override public void run() {
                            host.closeOverlay(FolderOverlay.this);
                            host.clearHomeBlurIfNoOverlays();
                        }
                    }).start();
        } catch (Throwable t) {
            host.closeOverlay(this);
            host.clearHomeBlurIfNoOverlays();
        }
    }

    public String folderId() { return folderId; }
}
