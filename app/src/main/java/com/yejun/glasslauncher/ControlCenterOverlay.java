package com.yejun.glasslauncher;

import android.accessibilityservice.AccessibilityService;
import android.provider.AlarmClock;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.Settings;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * iOS 18 style Control Center: dark full-screen blur backdrop, uniform 14dp gaps, a 2×2
 * connectivity group card (Airplane / Cellular / Wi-Fi / Bluetooth), a media control card
 * (previous / play-pause / next via AudioManager.dispatchMediaKeyEvent), tall capsule sliders
 * (brightness / volume), four circular quick buttons (Flashlight / Timer / Calculator / Camera),
 * system navigation via the optional accessibility service, plus lock-screen and permission cards.
 */
public final class ControlCenterOverlay extends FrameLayout {

    private final MainActivity host;
    private final List<View> stagger = new ArrayList<>();
    private final int accent;

    private CapsuleSliderView brightnessSlider, volumeSlider;
    private AudioManager audioManager;
    private int volMax = 15;
    private int lastBrightness = 50;

    private CameraManager cameraManager;
    private String torchId = null;
    private boolean torchOn = false;
    private View torchCircle;
    private GlyphView torchGlyph;
    private boolean closing = false;
    private ScrollView scrollView;

    private TextView lockStatusBadge;
    private TextView lockServiceBtnText;
    private TextView overlayBtnText;
    private View rotateTileGlyph;
    private View dndTileGlyph;

    // now-playing card refs
    private TextView mediaTitle, mediaArtist;
    private ImageView mediaArt;
    private TextView mediaArtFallback;
    private GlyphView mediaPlayGlyph;
    private boolean mediaTicking = false;
    private final Handler mediaHandler = new Handler(Looper.getMainLooper());
    private final Runnable mediaTick = new Runnable() {
        @Override public void run() {
            if (!mediaTicking) return;
            refreshMedia();
            try { mediaHandler.postDelayed(this, 1000); } catch (Throwable ignored) { }
        }
    };

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (!mediaTicking) {
            mediaTicking = true;
            mediaHandler.post(mediaTick);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        mediaTicking = false;
        try { mediaHandler.removeCallbacks(mediaTick); } catch (Throwable ignored) { }
        super.onDetachedFromWindow();
    }

    public ControlCenterOverlay(MainActivity host) {
        super(host);
        this.host = host;
        LauncherConfig c = host.shownConfig();
        this.accent = ThemePresets.accent(c != null ? c.accent : 0);
        build();
    }

    private int dp(float v) { return Ui.dp(host, v); }

    /** Height of the system navigation bar (fallback when the window inset has not landed yet). */
    private int navBarHeightPx() {
        try {
            android.content.res.Resources res = host.getResources();
            int id = res.getIdentifier("navigation_bar_height", "dimen", "android");
            if (id > 0) return res.getDimensionPixelSize(id);
        } catch (Throwable ignored) { }
        return 0;
    }

    private void build() {
        View dim = new View(host);
        dim.setBackgroundColor(0xB8000000);
        dim.setAlpha(0f);
        addView(dim, new LayoutParams(-1, -1));
        dim.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { close(); }
        });

        ScrollView sv = new ScrollView(host);
        scrollView = sv;
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        // v1.1.4: the last card (잠금화면 서비스 끄기) used to sit right on top of Samsung's 3-button
        // navigation bar. The ScrollView itself now carries the navigation-bar inset as bottom
        // padding (+28dp breathing room) with clipToPadding=false, so the content can scroll all
        // the way up above the nav bar.
        int navInset = Math.max(host.insetBottom(), navBarHeightPx());
        sv.setClipToPadding(false);
        sv.setPadding(0, 0, 0, navInset + dp(28));
        LinearLayout col = new LinearLayout(host);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(14), host.insetTop() + dp(10), dp(14), dp(8));

        // ---- header ----
        LinearLayout header = new LinearLayout(host);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = Ui.text(host, "제어 센터", 16f, 0xD9FFFFFF, Ui.TF_BOLD);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        FrameLayout closeBtn = new FrameLayout(host);
        closeBtn.setBackground(Ui.ripple(Ui.oval(0x26FFFFFF, Math.max(1, dp(0.5f)), Ui.HAIRLINE), 0x33FFFFFF));
        closeBtn.addView(new GlyphView(host, GlyphView.CLOSE, 0xE6FFFFFF, 14f), new LayoutParams(dp(14), dp(14), Gravity.CENTER));
        closeBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { close(); }
        });
        Ui.pressable(closeBtn);
        header.addView(closeBtn, new LinearLayout.LayoutParams(dp(34), dp(34)));
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-1, -2);
        hlp.bottomMargin = dp(12);
        col.addView(header, hlp);

        // ---- Row 1: connectivity group (2×2) + brightness / volume capsule sliders ----
        LinearLayout main = new LinearLayout(host);
        main.setOrientation(LinearLayout.HORIZONTAL);
        main.setGravity(Gravity.CENTER_VERTICAL);

        GlassView conn = glassCard(4f);
        conn.setPadding(dp(10), dp(10), dp(10), dp(10));
        LinearLayout connCol = new LinearLayout(host);
        connCol.setOrientation(LinearLayout.VERTICAL);

        LinearLayout connRow1 = new LinearLayout(host);
        connRow1.setOrientation(LinearLayout.HORIZONTAL);
        connRow1.addView(connButton(GlyphView.AIRPLANE, "비행기", new Runnable() {
            @Override public void run() {
                host.openIntentChain(new Intent[]{
                        new Intent("android.settings.panel.action.AIRPLANE_MODE"),
                        new Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)});
                host.showToast("비행기 모드 설정을 열었어요");
            }
        }), new LinearLayout.LayoutParams(0, -1, 1f));
        connRow1.addView(connButton(GlyphView.CELLULAR, "모바일 데이터", new Runnable() {
            @Override public void run() {
                host.openIntentChain(new Intent[]{
                        new Intent("android.settings.panel.action.INTERNET_CONNECTIVITY"),
                        new Intent(Settings.ACTION_DATA_USAGE_SETTINGS)});
                host.showToast("모바일 데이터 설정을 열었어요");
            }
        }), new LinearLayout.LayoutParams(0, -1, 1f));
        connCol.addView(connRow1, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout connRow2 = new LinearLayout(host);
        connRow2.setOrientation(LinearLayout.HORIZONTAL);
        connRow2.addView(connButton(GlyphView.WIFI, "Wi-Fi", new Runnable() {
            @Override public void run() {
                host.openIntentChain(new Intent[]{
                        new Intent("android.settings.panel.action.WIFI"),
                        new Intent(Settings.ACTION_WIFI_SETTINGS)});
            }
        }), new LinearLayout.LayoutParams(0, -1, 1f));
        connRow2.addView(connButton(GlyphView.BLUETOOTH, "블루투스", new Runnable() {
            @Override public void run() {
                host.openIntentChain(new Intent[]{
                        new Intent("android.settings.panel.action.BLUETOOTH"),
                        new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)});
            }
        }), new LinearLayout.LayoutParams(0, -1, 1f));
        connCol.addView(connRow2, new LinearLayout.LayoutParams(-1, 0, 1f));
        conn.addView(connCol, new LayoutParams(-1, -1));
        LinearLayout.LayoutParams connLp = new LinearLayout.LayoutParams(0, -1, 1.55f);
        connLp.rightMargin = dp(12);
        main.addView(conn, connLp);
        stagger.add(conn);

        brightnessSlider = new CapsuleSliderView(host, GlyphView.SUN, 0xFFFFFFFF);
        brightnessSlider.setOnChange(new CapsuleSliderView.OnChange() {
            @Override public void onChange(int percent, boolean fromUser) { onBrightness(percent, fromUser); }
        });
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(74), -1);
        blp.rightMargin = dp(12);
        main.addView(brightnessSlider, blp);

        volumeSlider = new CapsuleSliderView(host, GlyphView.VOLUME, 0xFFFFFFFF);
        volumeSlider.setOnChange(new CapsuleSliderView.OnChange() {
            @Override public void onChange(int percent, boolean fromUser) { onVolume(percent, fromUser); }
        });
        main.addView(volumeSlider, new LinearLayout.LayoutParams(dp(74), -1));
        LinearLayout.LayoutParams mainLp = new LinearLayout.LayoutParams(-1, dp(184));
        col.addView(main, mainLp);
        initSliders();

        // ---- Row 2: now-playing media card (album art + title/artist + transport controls) ----
        GlassView media = glassCard(4f);
        media.setPadding(dp(12), 0, dp(12), 0);
        LinearLayout mediaRow = new LinearLayout(host);
        mediaRow.setOrientation(LinearLayout.HORIZONTAL);
        mediaRow.setGravity(Gravity.CENTER_VERTICAL);

        FrameLayout artWrap = new FrameLayout(host);
        artWrap.setBackground(Ui.roundRect(0x2EFFFFFF, Math.max(1, dp(0.5f)), 0x33FFFFFF, Ui.dpf(host, 12f)));
        artWrap.setClipToOutline(true);
        mediaArt = new ImageView(host);
        mediaArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        artWrap.addView(mediaArt, new FrameLayout.LayoutParams(-1, -1));
        mediaArtFallback = Ui.text(host, "♪", 19f, 0xE6FFFFFF, Ui.TF_BOLD);
        mediaArtFallback.setGravity(Gravity.CENTER);
        artWrap.addView(mediaArtFallback, new FrameLayout.LayoutParams(-1, -1));
        mediaRow.addView(artWrap, new LinearLayout.LayoutParams(dp(44), dp(44)));

        LinearLayout mcol = new LinearLayout(host);
        mcol.setOrientation(LinearLayout.VERTICAL);
        mediaTitle = Ui.text(host, "재생 중인 음악 없음", 13f, 0xFFFFFFFF, Ui.TF_MED);
        mediaTitle.setSingleLine(true);
        mediaTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        mediaArtist = Ui.text(host, "음악 앱에서 재생하면 여기에 표시돼요", 10.5f, 0x99FFFFFF, Ui.TF_REG);
        mediaArtist.setSingleLine(true);
        mediaArtist.setEllipsize(android.text.TextUtils.TruncateAt.END);
        mcol.addView(mediaTitle);
        mcol.addView(mediaArtist);
        LinearLayout.LayoutParams mclp = new LinearLayout.LayoutParams(0, -2, 1f);
        mclp.leftMargin = dp(10);
        mclp.rightMargin = dp(4);
        mediaRow.addView(mcol, mclp);

        mediaRow.addView(mediaCtrl(GlyphView.PREVIOUS, 15f, new Runnable() {
            @Override public void run() { MediaMonitor.control(host, 0); refreshMedia(); }
        }), new LinearLayout.LayoutParams(dp(32), dp(34)));
        FrameLayout playBtn = new FrameLayout(host);
        playBtn.setBackground(Ui.ripple(Ui.oval(0x33FFFFFF, Math.max(1, dp(0.5f)), 0x26FFFFFF), 0x33FFFFFF));
        mediaPlayGlyph = new GlyphView(host, GlyphView.PLAY, 0xFFFFFFFF, 17f);
        playBtn.addView(mediaPlayGlyph, new FrameLayout.LayoutParams(dp(17), dp(17), Gravity.CENTER));
        playBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Ui.haptic(v, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                MediaMonitor.control(host, 1);
                refreshMedia();
            }
        });
        Ui.pressable(playBtn, 0.9f);
        LinearLayout.LayoutParams plp2 = new LinearLayout.LayoutParams(dp(34), dp(34));
        plp2.leftMargin = dp(3);
        plp2.rightMargin = dp(3);
        mediaRow.addView(playBtn, plp2);
        mediaRow.addView(mediaCtrl(GlyphView.NEXT, 15f, new Runnable() {
            @Override public void run() { MediaMonitor.control(host, 2); refreshMedia(); }
        }), new LinearLayout.LayoutParams(dp(32), dp(34)));

        media.addView(mediaRow, new LayoutParams(-1, -1));
        LinearLayout.LayoutParams mediaLp = new LinearLayout.LayoutParams(-1, dp(70));
        mediaLp.topMargin = dp(12);
        col.addView(media, mediaLp);
        stagger.add(media);
        refreshMedia();

        // ---- Row 3: four circular quick buttons ----
        LinearLayout quick = new LinearLayout(host);
        quick.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams quickLp = new LinearLayout.LayoutParams(-1, dp(86));
        quickLp.topMargin = dp(12);
        col.addView(quick, quickLp);

        final FrameLayout torchCell = new FrameLayout(host);
        FrameLayout torchHolder = new FrameLayout(host);
        torchCircle = torusCircle(torchHolder, 58);
        torchGlyph = new GlyphView(host, GlyphView.FLASHLIGHT, 0xFFFFFFFF, 23f);
        torchHolder.addView(torchGlyph, new FrameLayout.LayoutParams(dp(23), dp(23), Gravity.CENTER));
        torchCell.addView(torchHolder, new FrameLayout.LayoutParams(dp(58), dp(58), Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        torchCell.addView(quickLabel("손전등"), labelLp());
        torchCell.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { toggleTorch(); }
        });
        Ui.pressable(torchCell, 0.92f);
        quick.addView(torchCell, new LinearLayout.LayoutParams(0, -1, 1f));

        quick.addView(quickButton(GlyphView.TIMER, "타이머", new Runnable() {
            @Override public void run() {
                host.openIntentChain(new Intent[]{
                        new Intent(AlarmClock.ACTION_SHOW_TIMERS),
                        new Intent(AlarmClock.ACTION_SHOW_ALARMS),
                        new Intent(AlarmClock.ACTION_SET_ALARM)});
            }
        }), new LinearLayout.LayoutParams(0, -1, 1f));

        quick.addView(quickButton(GlyphView.CALCULATOR, "계산기", new Runnable() {
            @Override public void run() {
                if (!host.launchFirstInstalled(new String[]{
                        "com.sec.android.app.popupcalculator", "com.google.android.calculator",
                        "com.android.calculator2", "com.huawei.calculator", "com.miui.calculator"}, "계산기")) {
                    host.showToast("계산기 앱을 찾을 수 없어요");
                }
            }
        }), new LinearLayout.LayoutParams(0, -1, 1f));

        quick.addView(quickButton(GlyphView.CAMERA, "카메라", new Runnable() {
            @Override public void run() {
                if (!host.launchFirstInstalled(new String[]{
                        "com.sec.android.app.camera", "com.samsung.android.camera", "com.google.android.GoogleCamera",
                        "com.android.camera2"}, "카메라")) {
                    host.openIntentChain(new Intent[]{new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)});
                }
            }
        }), new LinearLayout.LayoutParams(0, -1, 1f));

        // ---- Row 4: iOS small tiles (rotate / DND / home / settings) ----
        LinearLayout small = new LinearLayout(host);
        small.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams smallLp = new LinearLayout.LayoutParams(-1, dp(76));
        smallLp.topMargin = dp(12);
        col.addView(small, smallLp);

        small.addView(smallTile(GlyphView.ROTATE, "화면 회전", autoRotateLabel(), new Runnable() {
            @Override public void run() { toggleAutoRotate(); }
        }, true), weightedGap(dp(10)));
        small.addView(smallTile(GlyphView.MOON, "방해금지", dndLabel(), new Runnable() {
            @Override public void run() { toggleDnd(); }
        }, false), weightedGap(dp(10)));
        small.addView(smallTile(GlyphView.HOME, "기본 홈 앱", "홈 앱 선택", new Runnable() {
            @Override public void run() {
                host.requestDefaultHome();
            }
        }, false), weightedGap(dp(10)));
        small.addView(smallTile(GlyphView.SETTINGS, "설정", "열기", new Runnable() {
            @Override public void run() {
                host.openIntentChain(new Intent[]{new Intent(Settings.ACTION_SETTINGS)});
            }
        }, false), new LinearLayout.LayoutParams(0, -1, 1f));

        // ---- Row 5: system navigation via accessibility service ----
        col.addView(buildSystemNavCard(), topLp(dp(12)));

        // ---- lock screen card ----
        col.addView(buildLockCard(), topLp(dp(12)));

        // ---- permissions card ----
        col.addView(buildPermissionCard(), topLp(dp(12)));

        // ---- v1.1.6: quiet red self-uninstall link at the very bottom ----
        // (The ScrollView already carries the navigation-bar inset + 28dp as bottom padding with
        // clipToPadding=false, so this link scrolls clear of Samsung's 3-button nav bar.)
        TextView uninstallLink = Ui.text(host, "GlassOS 런처 삭제", 12f, Ui.SYSTEM_RED, Ui.TF_MED);
        uninstallLink.setGravity(Gravity.CENTER);
        uninstallLink.setPadding(dp(12), dp(12), dp(12), dp(12));
        uninstallLink.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Ui.haptic(v, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                host.confirmUninstallSelf();
            }
        });
        Ui.pressable(uninstallLink, 0.96f);
        col.addView(uninstallLink, topLp(dp(6)));

        sv.addView(col, new ScrollView.LayoutParams(-1, -2));
        addView(sv, new LayoutParams(-1, -1));
        refreshStates();

        dim.animate().alpha(1f).setDuration(220).start();
        sv.setAlpha(0f);
        sv.setTranslationY(-Ui.dpf(host, 60f));
        sv.animate().alpha(1f).translationY(0f).setDuration(460)
                .setInterpolator(new OvershootInterpolator(0.85f)).withLayer().start();
        Ui.withHardwareLayer(sv, 540);
        host.animateHomeBlur(Ui.dpf(host, 12f), 300);
    }

    private LinearLayout.LayoutParams topLp(int top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = top;
        return lp;
    }

    private LinearLayout.LayoutParams weightedGap(int right) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1f);
        lp.rightMargin = right;
        return lp;
    }

    /** Frosted glass card for CC tiles (slightly darker, radius 26dp via extra corner dp). */
    private GlassView glassCard(float extra) {
        GlassView gv = new GlassView(host);
        host.glassify(gv, extra);
        return gv;
    }

    private LinearLayout.LayoutParams labelLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(7);
        return lp;
    }

    private TextView quickLabel(String s) {
        TextView t = Ui.text(host, s, 10.5f, 0xB3FFFFFF, Ui.TF_MED);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    private View torusCircle(FrameLayout holder, int sizeDp) {
        View circle = new View(host);
        circle.setBackground(Ui.oval(0x2EFFFFFF, Math.max(1, dp(0.5f)), Ui.HAIRLINE));
        holder.addView(circle, new FrameLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        holder.setClipToOutline(false);
        return circle;
    }

    private View quickButton(int glyph, String label, final Runnable action) {
        FrameLayout cell = new FrameLayout(host);
        FrameLayout holder = new FrameLayout(host);
        torusCircle(holder, 58);
        holder.addView(new GlyphView(host, glyph, 0xFFFFFFFF, 23f), new FrameLayout.LayoutParams(dp(23), dp(23), Gravity.CENTER));
        cell.addView(holder, new FrameLayout.LayoutParams(dp(58), dp(58), Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        cell.addView(quickLabel(label), labelLp());
        cell.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Ui.haptic(v, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                try { action.run(); } catch (Throwable ignored) { }
            }
        });
        Ui.pressable(cell, 0.92f);
        return cell;
    }

    /** 2×2 connectivity group item: 54dp circular glyph button with a tiny caption. */
    private View connButton(int glyph, String label, final Runnable action) {
        LinearLayout cell = new LinearLayout(host);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER);
        FrameLayout circle = new FrameLayout(host);
        circle.setBackground(Ui.oval(0x33FFFFFF, Math.max(1, dp(0.5f)), 0x1AFFFFFF));
        circle.addView(new GlyphView(host, glyph, 0xFFFFFFFF, 22f), new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
        cell.addView(circle, new LinearLayout.LayoutParams(dp(54), dp(54)));
        TextView t = Ui.text(host, label, 9.5f, 0xB3FFFFFF, Ui.TF_MED);
        t.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(5);
        cell.addView(t, lp);
        cell.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Ui.haptic(v, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                try { action.run(); } catch (Throwable ignored) { }
            }
        });
        Ui.pressable(cell, 0.92f);
        return cell;
    }

    private View mediaCtrl(int glyph, float glyphDp, final Runnable action) {
        FrameLayout circle = new FrameLayout(host);
        circle.setBackground(Ui.ripple(Ui.oval(0x2EFFFFFF, Math.max(1, dp(0.5f)), 0x1AFFFFFF), 0x33FFFFFF));
        circle.addView(new GlyphView(host, glyph, 0xFFFFFFFF, glyphDp), new FrameLayout.LayoutParams(dp(glyphDp + 2f), dp(glyphDp + 2f), Gravity.CENTER));
        circle.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Ui.haptic(v, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                try { action.run(); } catch (Throwable ignored) { }
            }
        });
        Ui.pressable(circle, 0.9f);
        return circle;
    }

    private void refreshMedia() {
        try {
            MediaMonitor.Snapshot s = MediaMonitor.current(host);
            boolean has = s != null && s.hasText();
            if (mediaTitle != null) mediaTitle.setText(has ? s.title : "재생 중인 음악 없음");
            if (mediaArtist != null) {
                mediaArtist.setText(has ? (s.artist.isEmpty() ? "지금 재생 중" : s.artist) : "음악 앱에서 재생하면 여기에 표시돼요");
            }
            if (mediaPlayGlyph != null) mediaPlayGlyph.setGlyph(has && s.playing ? GlyphView.PAUSE : GlyphView.PLAY);
            if (mediaArt != null) {
                if (has && s.art != null) {
                    mediaArt.setImageBitmap(s.art);
                    mediaArt.setVisibility(View.VISIBLE);
                    if (mediaArtFallback != null) mediaArtFallback.setVisibility(View.GONE);
                } else {
                    mediaArt.setImageDrawable(null);
                    mediaArt.setVisibility(View.GONE);
                    if (mediaArtFallback != null) mediaArtFallback.setVisibility(View.VISIBLE);
                }
            }
        } catch (Throwable ignored) { }
    }

    private View mediaButton(int glyph, float sizeDp, final Runnable action) {
        LinearLayout holder = new LinearLayout(host);
        holder.setGravity(Gravity.CENTER);
        FrameLayout circle = new FrameLayout(host);
        circle.setBackground(Ui.oval(0x2EFFFFFF, Math.max(1, dp(0.5f)), 0x1AFFFFFF));
        circle.addView(new GlyphView(host, glyph, 0xFFFFFFFF, sizeDp), new FrameLayout.LayoutParams(dp(sizeDp + 4), dp(sizeDp + 4), Gravity.CENTER));
        int circleSize = (int) (sizeDp * 2.1f);
        holder.addView(circle, new LinearLayout.LayoutParams(dp(circleSize), dp(circleSize)));
        holder.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Ui.haptic(v, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                try { action.run(); } catch (Throwable ignored) { }
            }
        });
        Ui.pressable(holder, 0.92f);
        return holder;
    }

    private View smallTile(int glyph, String title, String status, final Runnable action, boolean rotateState) {
        final LinearLayout tile = new LinearLayout(host);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        tile.setPadding(dp(3), dp(2), dp(3), dp(2));
        tile.setBackground(Ui.ripple(Ui.roundRect(0xCC2C2C2E, Math.max(1, dp(0.5f)), Ui.HAIRLINE, Ui.dpf(host, 22f)), 0x33FFFFFF));
        final GlyphView gv = new GlyphView(host, glyph, 0xFFFFFFFF, 21f);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(dp(21), dp(21));
        glp.gravity = Gravity.CENTER_HORIZONTAL;
        tile.addView(gv, glp);
        // v1.1.4: title + caption were drifting/clipping to the left edge inside the tile.
        // Both now span the full tile width, are centred, single/multi-line with ellipsis.
        TextView t = Ui.text(host, title, 10.5f, 0xE6FFFFFF, Ui.TF_MED);
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(5);
        tile.addView(t, lp);
        final TextView s = Ui.text(host, status, 9f, 0x8CFFFFFF, Ui.TF_REG);
        s.setGravity(Gravity.CENTER_HORIZONTAL);
        s.setMaxLines(2);
        s.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2);
        tile.addView(s, slp);
        if (rotateState) rotateTileGlyph = gv;
        if (glyph == GlyphView.MOON) dndTileGlyph = gv;
        tile.setTag(s);
        tile.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Ui.haptic(v, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                try { action.run(); } catch (Throwable ignored) { }
            }
        });
        Ui.pressable(tile, 0.94f);
        return tile;
    }

    // ---------------------------------------------------------------- system navigation

    private View buildSystemNavCard() {
        LinearLayout card = new LinearLayout(host);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.darkCard(host, 24f));
        card.setPadding(dp(14), dp(12), dp(14), dp(12));

        LinearLayout head = new LinearLayout(host);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(Ui.text(host, "시스템 제어", 13.5f, 0xFFFFFFFF, Ui.TF_BOLD), new LinearLayout.LayoutParams(0, -2, 1f));
        boolean connected = GlassAccessibilityService.isConnected();
        TextView badge = Ui.text(host, connected ? "접근성 켜짐" : "접근성 필요", 10.5f,
                connected ? 0xFF0B1030 : 0xFFFFF3D6, Ui.TF_BOLD);
        badge.setPadding(dp(8), dp(3), dp(8), dp(3));
        badge.setBackground(Ui.roundRect(connected ? accent : 0x44FF9F0A, 0, 0, Ui.dpf(host, 20f)));
        head.addView(badge);
        card.addView(head);

        TextView desc = Ui.text(host, "뒤로가기 · 홈 · 최근 앱 · 알림창 · 화면 잠금을 바로 실행해요. 화면 내용은 읽지 않아요.", 10.5f, 0x8CFFFFFF, Ui.TF_REG);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, -2);
        dlp.topMargin = dp(3);
        dlp.bottomMargin = dp(8);
        card.addView(desc, dlp);

        LinearLayout row = new LinearLayout(host);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(navButton(GlyphView.CHEVRON_LEFT, "뒤로", AccessibilityService.GLOBAL_ACTION_BACK), weightedGap(dp(8)));
        row.addView(navButton(GlyphView.HOME, "홈", AccessibilityService.GLOBAL_ACTION_HOME), weightedGap(dp(8)));
        row.addView(navButton(GlyphView.APPS, "최근 앱", AccessibilityService.GLOBAL_ACTION_RECENTS), weightedGap(dp(8)));
        row.addView(navButton(GlyphView.BELL, "알림", AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS), weightedGap(dp(8)));
        row.addView(navButton(GlyphView.LOCK, "잠금", 99), new LinearLayout.LayoutParams(0, dp(56), 1f));
        card.addView(row, new LinearLayout.LayoutParams(-1, dp(56)));
        return card;
    }

    private View navButton(int glyph, String label, final int globalAction) {
        LinearLayout cell = new LinearLayout(host);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER);
        FrameLayout circle = new FrameLayout(host);
        circle.setBackground(Ui.oval(0x2EFFFFFF, Math.max(1, dp(0.5f)), Ui.HAIRLINE));
        circle.addView(new GlyphView(host, glyph, 0xFFFFFFFF, 17f), new FrameLayout.LayoutParams(dp(17), dp(17), Gravity.CENTER));
        cell.addView(circle, new LinearLayout.LayoutParams(dp(36), dp(36)));
        TextView t = Ui.text(host, label, 9f, 0xA6FFFFFF, Ui.TF_MED);
        t.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(4);
        cell.addView(t, lp);
        cell.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Ui.haptic(v, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                runGlobal(globalAction);
            }
        });
        Ui.pressable(cell, 0.9f);
        return cell;
    }

    private void runGlobal(int action) {
        if (action == 99) { // lock screen
            if (Build.VERSION.SDK_INT >= 28
                    && GlassAccessibilityService.performGlobalActionSafe(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)) {
                close();
                return;
            }
            close();
            host.postDelayed(new Runnable() {
                @Override public void run() { host.openLockPreview(); }
            }, 180);
            return;
        }
        if (GlassAccessibilityService.performGlobalActionSafe(action)) {
            if (action == AccessibilityService.GLOBAL_ACTION_HOME
                    || action == AccessibilityService.GLOBAL_ACTION_RECENTS
                    || action == AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS) {
                close();
            }
            return;
        }
        if (action == AccessibilityService.GLOBAL_ACTION_HOME) {
            close();
            host.postDelayed(new Runnable() {
                @Override public void run() { host.goToHome(); }
            }, 180);
            return;
        }
        host.showToast("접근성 서비스 ‘GlassOS 시스템 제어’를 켜면 바로 실행돼요");
        host.openIntentChain(new Intent[]{new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)});
    }

    // ---------------------------------------------------------------- lock & permissions cards

    private View buildLockCard() {
        LinearLayout card = new LinearLayout(host);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.darkCard(host, 24f));
        card.setPadding(dp(15), dp(14), dp(15), dp(14));

        LinearLayout lockHead = new LinearLayout(host);
        lockHead.setOrientation(LinearLayout.HORIZONTAL);
        lockHead.setGravity(Gravity.CENTER_VERTICAL);
        lockHead.addView(Ui.text(host, "전원 버튼 잠금화면", 14.5f, 0xFFFFFFFF, Ui.TF_BOLD), new LinearLayout.LayoutParams(0, -2, 1f));
        lockStatusBadge = Ui.text(host, "", 10.5f, 0xFF0B1030, Ui.TF_BOLD);
        lockStatusBadge.setPadding(dp(9), dp(3), dp(9), dp(3));
        lockHead.addView(lockStatusBadge);
        card.addView(lockHead);

        TextView lockDesc = Ui.text(host, "화면을 켤 때마다 iOS 잠금화면이 바로 나타나요 (기본 항상 켜짐). 위로 밀면 해제되고, 삼성 지문·PIN 보안 잠금은 그대로 유지돼요.", 11.5f, 0x99FFFFFF, Ui.TF_REG);
        lockDesc.setLineSpacing(Ui.dpf(host, 1.5f), 1f);
        LinearLayout.LayoutParams ldlp = new LinearLayout.LayoutParams(-1, -2);
        ldlp.topMargin = dp(6);
        card.addView(lockDesc, ldlp);

        LinearLayout lockBtns = new LinearLayout(host);
        lockBtns.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lblp = new LinearLayout.LayoutParams(-1, -2);
        lblp.topMargin = dp(11);
        TextView previewBtn = host.pillButton("잠금화면 미리보기", true);
        previewBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                close();
                host.postDelayed(new Runnable() {
                    @Override public void run() { host.openLockPreview(); }
                }, 180);
            }
        });
        lockBtns.addView(previewBtn, weightedGap(dp(8)));
        overlayBtnText = host.pillButton("다른 앱 위에 표시", false);
        overlayBtnText.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                host.openIntentChain(new Intent[]{new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + host.getPackageName()))});
            }
        });
        lockBtns.addView(overlayBtnText, new LinearLayout.LayoutParams(0, -2, 1f));
        card.addView(lockBtns, lblp);

        lockServiceBtnText = host.pillButton("잠금화면 서비스 끄기", false);
        LinearLayout.LayoutParams sl2 = new LinearLayout.LayoutParams(-1, -2);
        sl2.topMargin = dp(8);
        lockServiceBtnText.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean enabled = host.store().isLockServiceEnabled();
                host.setLockServiceEnabled(!enabled);
                refreshStates();
                host.showToast(enabled ? "잠금화면 서비스를 껐어요 (제어 센터에서 다시 켤 수 있어요)" : "잠금화면 서비스를 다시 켰어요");
            }
        });
        card.addView(lockServiceBtnText, sl2);
        return card;
    }

    private View buildPermissionCard() {
        LinearLayout card = new LinearLayout(host);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.darkCard(host, 24f));
        card.setPadding(dp(15), dp(14), dp(15), dp(14));
        card.addView(Ui.text(host, "권한 · 기본 앱 한 번에 설정", 14.5f, 0xFFFFFFFF, Ui.TF_BOLD));
        TextView desc = Ui.text(host, "각 권한이 왜 필요한지와 설정 경로를 카드마다 알려드려요. 버튼을 누르면 해당 설정 화면이 바로 열려요.", 11.5f, 0x99FFFFFF, Ui.TF_REG);
        desc.setLineSpacing(Ui.dpf(host, 1.5f), 1f);
        LinearLayout.LayoutParams pdlp = new LinearLayout.LayoutParams(-1, -2);
        pdlp.topMargin = dp(6);
        card.addView(desc, pdlp);
        TextView permBtn = host.pillButton("권한 체크리스트 열기", true);
        LinearLayout.LayoutParams pblp = new LinearLayout.LayoutParams(-1, -2);
        pblp.topMargin = dp(11);
        permBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { host.openPermissionSheet(); }
        });
        card.addView(permBtn, pblp);
        return card;
    }

    // ---------------------------------------------------------------- sliders & media

    private void initSliders() {
        try {
            int b = Settings.System.getInt(host.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128);
            lastBrightness = Math.round(b * 100f / 255f);
            brightnessSlider.setPercent(lastBrightness, false);
        } catch (Throwable ignored) { }
        try {
            audioManager = (AudioManager) host.getSystemService(Context.AUDIO_SERVICE);
            if (audioManager != null) {
                volMax = Math.max(1, audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
                int cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
                volumeSlider.setPercent(Math.round(cur * 100f / volMax), false);
            }
        } catch (Throwable ignored) { }
    }

    private void onBrightness(int percent, boolean fromUser) {
        if (!fromUser) return;
        if (!Settings.System.canWrite(host)) {
            brightnessSlider.setPercent(lastBrightness, false);
            host.showToast("밝기 조절에는 '시스템 설정 변경' 권한이 필요해요 — 설정 화면으로 이동할게요");
            host.openIntentChain(new Intent[]{new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + host.getPackageName()))});
            return;
        }
        lastBrightness = percent;
        try {
            Settings.System.putInt(host.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
            Settings.System.putInt(host.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, Math.round(percent * 255f / 100f));
        } catch (Throwable t) {
            host.showToast("밝기를 바꾸지 못했어요");
        }
    }

    private void onVolume(int percent, boolean fromUser) {
        if (!fromUser || audioManager == null) return;
        try {
            int v = Math.round(percent * volMax / 100f);
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0);
        } catch (Throwable t) {
            host.showToast("볼륨을 바꾸지 못했어요");
        }
    }

    private void sendMediaKey(int keyCode) {
        try {
            AudioManager am = (AudioManager) host.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return;
            am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, keyCode));
            am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, keyCode));
        } catch (Throwable t) {
            host.showToast("미디어를 제어하지 못했어요");
        }
    }

    // ---------------------------------------------------------------- torch / rotate / dnd

    private void toggleTorch() {
        if (cameraManager == null) cameraManager = (CameraManager) host.getSystemService(Context.CAMERA_SERVICE);
        if (cameraManager == null) {
            host.showToast("이 기기에는 손전등이 없어요");
            return;
        }
        try {
            if (torchId == null) {
                for (String id : cameraManager.getCameraIdList()) {
                    CameraCharacteristics ch = cameraManager.getCameraCharacteristics(id);
                    Boolean hasFlash = ch.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                    if (hasFlash != null && hasFlash) { torchId = id; break; }
                }
            }
            if (torchId == null) {
                host.showToast("이 기기에는 손전등이 없어요");
                return;
            }
            torchOn = !torchOn;
            cameraManager.setTorchMode(torchId, torchOn);
            if (torchCircle != null) torchCircle.setBackground(Ui.oval(torchOn ? accent : 0x2EFFFFFF, Math.max(1, dp(0.5f)), torchOn ? accent : Ui.HAIRLINE));
            if (torchGlyph != null) torchGlyph.setColor(torchOn ? 0xFF0B1030 : 0xFFFFFFFF);
            Ui.haptic(torchCircle);
        } catch (Throwable e) {
            torchOn = false;
            host.showToast("손전등을 켤 수 없어요 (카메라 권한 또는 다른 앱이 카메라를 쓰는 중일 수 있어요)");
            host.requestRuntimePermission(android.Manifest.permission.CAMERA);
        }
    }

    private String autoRotateLabel() {
        try {
            int v = Settings.System.getInt(host.getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 0);
            return v == 1 ? "자동 회전 켜짐" : "자동 회전 꺼짐";
        } catch (Throwable t) {
            return "자동 회전";
        }
    }

    private void toggleAutoRotate() {
        if (!Settings.System.canWrite(host)) {
            host.showToast("자동 회전 변경에는 '시스템 설정 변경' 권한이 필요해요 — 설정 화면으로 이동할게요");
            host.openIntentChain(new Intent[]{new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + host.getPackageName()))});
            return;
        }
        try {
            int v = Settings.System.getInt(host.getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 0);
            int next = v == 1 ? 0 : 1;
            Settings.System.putInt(host.getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, next);
            refreshStates();
            host.showToast(next == 1 ? "자동 회전을 켰어요" : "자동 회전을 껐어요");
        } catch (Throwable t) {
            host.showToast("자동 회전을 바꾸지 못했어요");
        }
    }

    private String dndLabel() {
        try {
            NotificationManager nm = (NotificationManager) host.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                int f = nm.getCurrentInterruptionFilter();
                if (f == NotificationManager.INTERRUPTION_FILTER_PRIORITY || f == NotificationManager.INTERRUPTION_FILTER_NONE) return "방해금지 켜짐";
            }
        } catch (Throwable ignored) { }
        return "방해금지 꺼짐";
    }

    private void toggleDnd() {
        NotificationManager nm = (NotificationManager) host.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        try {
            if (!nm.isNotificationPolicyAccessGranted()) {
                host.showToast("방해금지 전환에는 '방해금지 모드 접근' 권한이 필요해요 — 설정 화면으로 이동할게요");
                host.openIntentChain(new Intent[]{new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)});
                return;
            }
            int f = nm.getCurrentInterruptionFilter();
            boolean on = f == NotificationManager.INTERRUPTION_FILTER_PRIORITY || f == NotificationManager.INTERRUPTION_FILTER_NONE;
            nm.setInterruptionFilter(on ? NotificationManager.INTERRUPTION_FILTER_ALL : NotificationManager.INTERRUPTION_FILTER_PRIORITY);
            refreshStates();
            host.showToast(!on ? "방해금지를 켰어요" : "방해금지를 껐어요");
        } catch (Throwable t) {
            host.showToast("방해금지를 바꾸지 못했어요");
        }
    }

    private void refreshStates() {
        try {
            if (lockStatusBadge == null) return;
            boolean overlay = Settings.canDrawOverlays(host);
            boolean enabled = host.store().isLockServiceEnabled();
            boolean ready = overlay && enabled;
            lockStatusBadge.setText(ready ? "켜짐" : (enabled ? "권한 필요" : "꺼짐"));
            lockStatusBadge.setBackground(Ui.roundRect(ready ? accent : 0x44FF9F0A, 0, 0, Ui.dpf(host, 20f)));
            lockStatusBadge.setTextColor(ready ? 0xFF0B1030 : 0xFFFFF3D6);
            if (overlayBtnText != null) overlayBtnText.setText(overlay ? "다른 앱 위에 표시 허용됨" : "다른 앱 위에 표시 허용");
            if (lockServiceBtnText != null) lockServiceBtnText.setText(enabled ? "잠금화면 서비스 끄기" : "잠금화면 서비스 켜기");
            if (rotateTileGlyph instanceof GlyphView) {
                boolean rotOn = autoRotateLabel().equals("자동 회전 켜짐");
                ((GlyphView) rotateTileGlyph).setColor(rotOn ? accent : 0xFFFFFFFF);
            }
            if (dndTileGlyph instanceof GlyphView) {
                boolean dndOn = dndLabel().equals("방해금지 켜짐");
                ((GlyphView) dndTileGlyph).setColor(dndOn ? accent : 0xFFFFFFFF);
            }
        } catch (Throwable ignored) { }
    }

    public void close() {
        if (closing) return;
        closing = true;
        try { host.animateHomeBlur(0f, 220); } catch (Throwable ignored) { }
        try {
            if (scrollView != null) {
                scrollView.animate().translationY(-Ui.dpf(host, 50f)).alpha(0f).setDuration(190)
                        .setInterpolator(new DecelerateInterpolator(1.8f)).start();
            }
        } catch (Throwable ignored) { }
        host.postDelayed(new Runnable() {
            @Override public void run() {
                host.closeOverlay(ControlCenterOverlay.this);
                // v1.1.4: when no other overlay is open, make sure the home blur is fully gone.
                host.clearHomeBlurIfNoOverlays();
            }
        }, 150);
    }
}
