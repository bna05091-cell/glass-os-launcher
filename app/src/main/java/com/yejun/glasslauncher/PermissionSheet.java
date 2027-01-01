package com.yejun.glasslauncher;

import android.Manifest;
import android.animation.ValueAnimator;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * iOS grouped-inset permission checklist. Every card explains WHY the permission is needed,
 * shows the exact Samsung Galaxy / stock Android path, and has a button that opens the right
 * settings screen (falling back to the app info page when an OEM blocks the intent).
 *
 * v1.1.2: granted permissions collapse into compact green-check rows (never nag), the default
 * home app card is always the first, prominent card, a labelled [완료] button is always visible
 * in the top-right corner, and statuses are re-read on every resume/focus change.
 *
 * v1.1.5: also the fullscreen mandatory START GATE ({@code gate == true}). MainActivity shows it
 * whenever any of the 13 permissions is still missing, refuses to enter the home screen until
 * every one of them is granted (or does not apply on this device), and BACK / dim tap can never
 * dismiss it. The gate shows the same 13 items with a progress bar (N / 13 허용됨), live check
 * marks that animate in as each one is allowed, a green [GlassOS 시작하기] button that unlocks
 * once everything is granted, and a "제한된 설정 해제 안내" link for Android 13+ sideloaded-APK
 * restricted-settings traps.
 *
 * v1.1.6: the gate footer also shows the one-line offline guarantee ("100% 오프라인 작동
 * (데이터/와이파이 없이 실행)") and a quiet red [GlassOS 런처 삭제] link so someone who does not
 * want to grant everything can uninstall right away.
 */
public final class PermissionSheet extends FrameLayout {

    private final MainActivity host;
    private final boolean gate;

    // ---- checklist (both modes) ----
    private LinearLayout list;
    private ScrollView scroll;
    private int grantedCount, totalCount;

    // ---- fullscreen start gate (v1.1.5) ----
    private ScrollView gateScroll;
    private LinearLayout gateList;
    private TextView gateCountBig, gateCountSub, gatePct, gateHint, gateStartBtn, gateRestrictedLink;
    private FrameLayout gateBarTrack;
    private View gateBarFill;
    private ValueAnimator gateBarAnim;
    private float gateBarTargetRatio = 0f;
    private boolean gateBarLaidOut = false;
    private String gateSignature = "";
    private final Set<Integer> gatePrevSatisfied = new HashSet<>();
    private boolean gateAllAnnounced = false;

    private static final class Item {
        int id;
        String title, reason, path, actionLabel;
        boolean granted;            // raw Android check
        boolean applicable = true;  // false → this device has no such capability (auto-passed in the gate)
        boolean required, home;
        Intent[] intents;
        Runnable extra;

        /** Granted, or not applicable on this device. */
        boolean satisfied() { return granted || !applicable; }
    }

    public PermissionSheet(MainActivity host) {
        this(host, false);
    }

    /** @param gate true → fullscreen mandatory start gate (cannot be dismissed until all granted). */
    public PermissionSheet(MainActivity host, boolean gate) {
        super(host);
        this.host = host;
        this.gate = gate;
        if (gate) buildGate();
        else build();
    }

    /** True when this is the fullscreen mandatory start gate. */
    public boolean isGate() { return gate; }

    private int accent() {
        LauncherConfig c = host.shownConfig();
        return ThemePresets.accent(c != null ? c.accent : 0);
    }

    // =================================================================== regular checklist sheet

    private void build() {
        int accent = accent();

        View dim = new View(host);
        dim.setBackgroundColor(0xCC000000);
        dim.setAlpha(0f);
        addView(dim, new LayoutParams(-1, -1));

        LinearLayout panel = new LinearLayout(host);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(Ui.roundRect(0xFA1C1C1E, Math.max(1, Ui.dp(host, 0.5f)), Ui.HAIRLINE, Ui.dpf(host, 28f)));
        panel.setPadding(Ui.dp(host, 16f), Ui.dp(host, 12f), Ui.dp(host, 16f), Ui.dp(host, 12f));

        View grab = new View(host);
        grab.setBackground(Ui.roundRect(0x55FFFFFF, 0, 0, Ui.dpf(host, 2.5f)));
        panel.addView(grab, new LinearLayout.LayoutParams(Ui.dp(host, 38f), Ui.dp(host, 5f)));

        LinearLayout header = new LinearLayout(host);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-1, -2);
        hlp.topMargin = Ui.dp(host, 10f);
        hlp.bottomMargin = Ui.dp(host, 4f);
        header.addView(Ui.text(host, "권한 한 번에 확인", 20f, 0xFFFFFFFF, Ui.TF_BOLD), new LinearLayout.LayoutParams(0, -2, 1f));

        // Always-visible [완료] button in the top-right corner.
        TextView done = Ui.text(host, "완료", 12.5f, 0xFF0B1030, Ui.TF_BOLD);
        done.setGravity(Gravity.CENTER);
        done.setPadding(Ui.dp(host, 15f), Ui.dp(host, 7f), Ui.dp(host, 15f), Ui.dp(host, 7f));
        done.setBackground(Ui.ripple(Ui.roundRect(accent, 0, 0, Ui.dpf(host, 18f)), 0x33FFFFFF));
        done.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Ui.haptic(v, HapticFeedbackConstants.VIRTUAL_KEY);
                host.closePermissionSheet(PermissionSheet.this);
            }
        });
        Ui.pressable(done, 0.95f);
        header.addView(done, new LinearLayout.LayoutParams(-2, -2));
        panel.addView(header, hlp);

        TextView intro = Ui.text(host, "v1.1.5부터 권한은 하나라도 빠지면 앱을 열 때 시작 게이트가 떠서 홈 화면으로 들어갈 수 없어요. 카드마다 필요한 이유와 삼성 설정 경로를 알려드려요. [바로 이동]을 누르면 해당 설정 화면이 열려요. 화면 내용·연락처·문자는 읽지 않고 외부 전송도 없어요.", 11.5f, 0x99FFFFFF, Ui.TF_REG);
        intro.setLineSpacing(Ui.dpf(host, 1.5f), 1f);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(-1, -2);
        ilp.bottomMargin = Ui.dp(host, 8f);
        panel.addView(intro, ilp);

        scroll = new ScrollView(host);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        list = new LinearLayout(host);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list, new ScrollView.LayoutParams(-1, -2));
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        int screenH = host.getResources().getDisplayMetrics().heightPixels;
        LayoutParams olp = new LayoutParams(-1, (int) (screenH * 0.88f), Gravity.BOTTOM);
        olp.setMargins(Ui.dp(host, 6f), 0, Ui.dp(host, 6f), Ui.dp(host, 6f) + host.insetBottom());
        addView(panel, olp);

        dim.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { host.closePermissionSheet(PermissionSheet.this); }
        });

        refresh();

        panel.setTranslationY(Ui.dpf(host, 90f));
        panel.animate().translationY(0f).setDuration(480).setInterpolator(new OvershootInterpolator(0.9f)).withLayer().start();
        Ui.withHardwareLayer(panel, 580);
        dim.animate().alpha(1f).setDuration(220).start();
    }

    /** Re-checks every permission status (called on resume, on focus and after every dialog). */
    public void refresh() {
        if (gate) { refreshGate(); return; }
        if (list == null) return;
        int keepScroll = scroll != null ? scroll.getScrollY() : 0;
        list.removeAllViews();

        List<Item> items = collectItems(host);
        totalCount = items.size();
        grantedCount = 0;
        for (Item it : items) if (it.satisfied()) grantedCount++;

        list.addView(buildSummary(), new LinearLayout.LayoutParams(-1, -2));

        // 1) Default home app is ALWAYS the first, prominent card.
        for (Item it : items) {
            if (it.home) {
                list.addView(buildFullCard(it, true), bottomMargin());
                break;
            }
        }

        // 2) Still-needed permissions as full cards.
        List<Item> pending = new ArrayList<>();
        for (Item it : items) if (!it.home && !it.satisfied()) pending.add(it);
        if (!pending.isEmpty()) {
            list.addView(sectionLabel(pending.size() == 1 ? "아직 필요한 권한 1개" : "아직 필요한 권한 " + pending.size() + "개", 0xFFFFD166), sectionLp());
            for (Item it : pending) list.addView(buildFullCard(it, false), bottomMargin());
        }

        // 3) Granted permissions collapse into quiet green-check rows (or a tidy-hidden list).
        List<Item> done = new ArrayList<>();
        for (Item it : items) if (!it.home && it.satisfied()) done.add(it);
        if (!done.isEmpty()) {
            list.addView(sectionLabel("허용된 권한 " + done.size() + "개", 0xFF30D158), sectionLp());
            for (Item it : done) list.addView(buildGrantedRow(it), bottomMargin());
        }

        // Restore the scroll position so returning from a Settings screen does not jump.
        if (scroll != null) {
            final int y = keepScroll;
            scroll.post(new Runnable() {
                @Override public void run() { try { scroll.scrollTo(0, y); } catch (Throwable ignored) { } }
            });
        }
    }

    private LinearLayout.LayoutParams bottomMargin() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = Ui.dp(host, 8f);
        return lp;
    }

    private LinearLayout.LayoutParams sectionLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Ui.dp(host, 4f);
        lp.bottomMargin = Ui.dp(host, 6f);
        return lp;
    }

    private TextView sectionLabel(String s, int color) {
        TextView t = Ui.text(host, s, 12f, color, Ui.TF_BOLD);
        t.setPadding(Ui.dp(host, 4f), 0, 0, 0);
        return t;
    }

    // =================================================================== fullscreen start gate (v1.1.5)

    private void buildGate() {
        final int accent = accent();

        // Same wallpaper / photo backdrop as the home screen, under a dark scrim.
        try {
            BackdropView bg = new BackdropView(host);
            try { bg.copyLookFrom(host.homeBackdrop()); } catch (Throwable ignored) { }
            addView(bg, new LayoutParams(-1, -1));
        } catch (Throwable ignored) { }
        View scrim = new View(host);
        scrim.setBackgroundColor(0xC40A0C14);
        addView(scrim, new LayoutParams(-1, -1));

        final LinearLayout content = new LinearLayout(host);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Ui.dp(host, 18f), host.insetTop() + Ui.dp(host, 14f), Ui.dp(host, 18f), host.insetBottom() + Ui.dp(host, 10f));
        addView(content, new LayoutParams(-1, -1));
        // The gate is built in onCreate before the first insets dispatch — keep its edge-to-edge
        // padding in sync with the real status/navigation bar + cutout whenever they arrive.
        setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                try {
                    int top, bottom;
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        android.graphics.Insets i = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                        top = i.top; bottom = i.bottom;
                    } else {
                        top = insets.getSystemWindowInsetTop();
                        bottom = insets.getSystemWindowInsetBottom();
                    }
                    content.setPadding(Ui.dp(host, 18f), top + Ui.dp(host, 14f), Ui.dp(host, 18f), bottom + Ui.dp(host, 10f));
                } catch (Throwable ignored) { }
                return insets;
            }
        });

        int estimatedTotal = 13;
        try { estimatedTotal = collectItems(host).size(); } catch (Throwable ignored) { }

        // ---- header ----
        LinearLayout head = new LinearLayout(host);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout lockWrap = new FrameLayout(host);
        lockWrap.setBackground(Ui.oval((accent & 0x00FFFFFF) | 0x33000000, 0, 0));
        lockWrap.addView(new GlyphView(host, GlyphView.LOCK, accent, 19f), new LayoutParams(Ui.dp(host, 19f), Ui.dp(host, 19f), Gravity.CENTER));
        head.addView(lockWrap, new LinearLayout.LayoutParams(Ui.dp(host, 44f), Ui.dp(host, 44f)));

        LinearLayout headText = new LinearLayout(host);
        headText.setOrientation(LinearLayout.VERTICAL);
        TextView kicker = Ui.text(host, "GLASS OS · 필수 권한 확인", 10f, 0xCCFFFFFF, Ui.TF_BOLD);
        kicker.setLetterSpacing(0.14f);
        headText.addView(kicker);
        TextView title = Ui.text(host, "시작하려면 권한 허용이 필요해요", 19f, 0xFFFFFFFF, Ui.TF_BOLD);
        title.setMaxLines(1);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-1, -2);
        tlp.topMargin = Ui.dp(host, 2f);
        headText.addView(title, tlp);
        LinearLayout.LayoutParams htlp = new LinearLayout.LayoutParams(0, -2, 1f);
        htlp.leftMargin = Ui.dp(host, 12f);
        head.addView(headText, htlp);
        content.addView(head);

        TextView sub = Ui.text(host, "아래 " + estimatedTotal + "개 권한을 모두 허용해야 GlassOS 홈 화면으로 들어갈 수 있어요. 카드의 [허용하러 가기]를 차례로 눌러 주세요.", 11.5f, 0xB3FFFFFF, Ui.TF_REG);
        sub.setLineSpacing(Ui.dpf(host, 1.5f), 1f);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(-1, -2);
        subLp.topMargin = Ui.dp(host, 10f);
        content.addView(sub, subLp);

        // ---- progress card ----
        LinearLayout prog = new LinearLayout(host);
        prog.setOrientation(LinearLayout.VERTICAL);
        prog.setBackground(Ui.roundRect(0xF01C1C1E, Math.max(1, Ui.dp(host, 0.5f)), 0x2EFFFFFF, Ui.dpf(host, 22f)));
        prog.setPadding(Ui.dp(host, 16f), Ui.dp(host, 13f), Ui.dp(host, 16f), Ui.dp(host, 13f));

        LinearLayout progRow = new LinearLayout(host);
        progRow.setOrientation(LinearLayout.HORIZONTAL);
        progRow.setGravity(Gravity.CENTER_VERTICAL);
        gateCountBig = Ui.text(host, "0 / " + estimatedTotal, 26f, 0xFFFFFFFF, Ui.TF_BOLD);
        progRow.addView(gateCountBig);
        gateCountSub = Ui.text(host, "허용됨", 12f, 0x99FFFFFF, Ui.TF_MED);
        LinearLayout.LayoutParams cslp = new LinearLayout.LayoutParams(-2, -2);
        cslp.leftMargin = Ui.dp(host, 8f);
        progRow.addView(gateCountSub, cslp);
        progRow.addView(new View(host), new LinearLayout.LayoutParams(0, 1, 1f));
        gatePct = Ui.text(host, "0%", 16f, accent, Ui.TF_BOLD);
        progRow.addView(gatePct);
        prog.addView(progRow);

        gateBarTrack = new FrameLayout(host);
        gateBarTrack.setBackground(Ui.roundRect(0x26FFFFFF, 0, 0, Ui.dpf(host, 4f)));
        gateBarFill = new View(host);
        gateBarFill.setBackground(Ui.roundRect(accent, 0, 0, Ui.dpf(host, 4f)));
        gateBarTrack.addView(gateBarFill, new FrameLayout.LayoutParams(0, -1, Gravity.START));
        LinearLayout.LayoutParams btlp = new LinearLayout.LayoutParams(-1, Ui.dp(host, 8f));
        btlp.topMargin = Ui.dp(host, 11f);
        prog.addView(gateBarTrack, btlp);

        gateHint = Ui.text(host, "", 11f, 0xFFFFD166, Ui.TF_MED);
        gateHint.setLineSpacing(Ui.dpf(host, 1.3f), 1f);
        LinearLayout.LayoutParams ghlp = new LinearLayout.LayoutParams(-1, -2);
        ghlp.topMargin = Ui.dp(host, 9f);
        prog.addView(gateHint, ghlp);

        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(-1, -2);
        plp.topMargin = Ui.dp(host, 12f);
        content.addView(prog, plp);

        // ---- scrollable 13-item list ----
        gateScroll = new ScrollView(host);
        gateScroll.setVerticalScrollBarEnabled(false);
        gateScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        gateScroll.setClipToPadding(false);
        gateList = new LinearLayout(host);
        gateList.setOrientation(LinearLayout.VERTICAL);
        gateScroll.addView(gateList, new ScrollView.LayoutParams(-1, -2));
        LinearLayout.LayoutParams gslp = new LinearLayout.LayoutParams(-1, 0, 1f);
        gslp.topMargin = Ui.dp(host, 10f);
        content.addView(gateScroll, gslp);

        // ---- bottom: [GlassOS 시작하기] + restricted-settings help link ----
        gateStartBtn = Ui.text(host, "GlassOS 시작하기", 15.5f, 0x80FFFFFF, Ui.TF_BOLD);
        gateStartBtn.setGravity(Gravity.CENTER);
        gateStartBtn.setPadding(Ui.dp(host, 16f), 0, Ui.dp(host, 16f), 0);
        gateStartBtn.setSingleLine(true);
        gateStartBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (LauncherLogic.gateAllPassed(gateStates(host))) {
                    Ui.haptic(v, HapticFeedbackConstants.VIRTUAL_KEY);
                    host.onPermissionGatePassed(PermissionSheet.this);
                } else {
                    Ui.haptic(v, HapticFeedbackConstants.LONG_PRESS);
                    int remaining = LauncherLogic.gateRemainingCount(gateStates(host));
                    host.showToast(remaining > 0
                            ? "아직 " + remaining + "개 권한을 허용해야 시작할 수 있어요"
                            : "모든 권한을 허용해야 시작할 수 있어요");
                    try { gateScroll.smoothScrollTo(0, 0); } catch (Throwable ignored) { }
                    pulse(gateStartBtn);
                }
            }
        });
        Ui.pressable(gateStartBtn, 0.97f);
        LinearLayout.LayoutParams sblp = new LinearLayout.LayoutParams(-1, Ui.dp(host, 56f));
        sblp.topMargin = Ui.dp(host, 8f);
        content.addView(gateStartBtn, sblp);

        gateRestrictedLink = Ui.text(host, "권한이 안 켜지나요?  제한된 설정 해제 안내 ›", 12f, 0xD9FFFFFF, Ui.TF_MED);
        gateRestrictedLink.setGravity(Gravity.CENTER);
        gateRestrictedLink.setPadding(Ui.dp(host, 8f), Ui.dp(host, 11f), Ui.dp(host, 8f), Ui.dp(host, 4f));
        gateRestrictedLink.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Ui.haptic(v, HapticFeedbackConstants.VIRTUAL_KEY);
                showRestrictedSettingsGuide();
            }
        });
        content.addView(gateRestrictedLink, new LinearLayout.LayoutParams(-1, -2));

        // v1.1.6: one-line offline guarantee — GlassOS has zero network code, so it runs exactly
        // the same with mobile data / Wi-Fi off (airplane mode included).
        LinearLayout offlineRow = new LinearLayout(host);
        offlineRow.setOrientation(LinearLayout.HORIZONTAL);
        offlineRow.setGravity(Gravity.CENTER);
        FrameLayout offlineDot = new FrameLayout(host);
        offlineDot.setBackground(Ui.oval(0x3330D158, 0, 0));
        offlineDot.addView(new GlyphView(host, GlyphView.CHECK, Ui.SYSTEM_GREEN, 10f),
                new LayoutParams(Ui.dp(host, 10f), Ui.dp(host, 10f), Gravity.CENTER));
        offlineRow.addView(offlineDot, new LinearLayout.LayoutParams(Ui.dp(host, 18f), Ui.dp(host, 18f)));
        TextView offlineText = Ui.text(host, LauncherLogic.OFFLINE_GUARANTEE, 10.5f, 0xB3FFFFFF, Ui.TF_MED);
        LinearLayout.LayoutParams otlp = new LinearLayout.LayoutParams(-2, -2);
        otlp.leftMargin = Ui.dp(host, 6f);
        offlineRow.addView(offlineText, otlp);
        LinearLayout.LayoutParams orlp = new LinearLayout.LayoutParams(-1, -2);
        orlp.topMargin = Ui.dp(host, 2f);
        content.addView(offlineRow, orlp);

        // v1.1.6: quiet self-uninstall link — someone who does not want to grant all 13
        // permissions can remove GlassOS right from the gate (opens the confirm dialog above it).
        TextView gateUninstallLink = Ui.text(host, "GlassOS 런처 삭제", 12f, Ui.SYSTEM_RED, Ui.TF_MED);
        gateUninstallLink.setGravity(Gravity.CENTER);
        gateUninstallLink.setPadding(Ui.dp(host, 10f), Ui.dp(host, 11f), Ui.dp(host, 10f), Ui.dp(host, 5f));
        gateUninstallLink.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Ui.haptic(v, HapticFeedbackConstants.VIRTUAL_KEY);
                host.confirmUninstallSelf();
            }
        });
        Ui.pressable(gateUninstallLink, 0.96f);
        content.addView(gateUninstallLink, new LinearLayout.LayoutParams(-1, -2));

        refreshGate();

        content.setAlpha(0f);
        content.setTranslationY(Ui.dpf(host, 22f));
        content.animate().alpha(1f).translationY(0f).setDuration(420).setInterpolator(new DecelerateInterpolator(1.5f)).withLayer().start();
        Ui.withHardwareLayer(content, 520);
    }

    /** Re-checks every permission and repaints the gate (called from onResume / onWindowFocusChanged). */
    private void refreshGate() {
        if (gateList == null) return;
        List<Item> items = collectItems(host);
        int total = items.size();
        int[] states = new int[total];
        StringBuilder sig = new StringBuilder();
        for (int i = 0; i < total; i++) {
            Item it = items.get(i);
            states[i] = LauncherLogic.gateSlotState(it.granted, it.applicable);
            sig.append(it.id).append(it.granted ? '1' : '0').append(it.applicable ? 'a' : 'n').append('|');
        }
        totalCount = total;
        int passed = LauncherLogic.gatePassedCount(states);
        grantedCount = passed;
        boolean all = LauncherLogic.gateAllPassed(states);

        boolean firstBuild = gateSignature.length() == 0;
        String sigStr = sig.toString();
        boolean changed = !sigStr.equals(gateSignature);

        Set<Integer> newly = new HashSet<>();
        if (changed) {
            if (!firstBuild) {
                for (Item it : items) {
                    if (it.satisfied() && !gatePrevSatisfied.contains(it.id)) newly.add(it.id);
                }
            }
            gatePrevSatisfied.clear();
            for (Item it : items) if (it.satisfied()) gatePrevSatisfied.add(it.id);
            gateSignature = sigStr;
            rebuildGateList(items, newly);
        }

        updateGateProgress(passed, total, all);

        if (all && !gateAllAnnounced) {
            gateAllAnnounced = true;
            if (!firstBuild) {
                // Just became complete: gentle haptic + green button pop.
                Ui.haptic(this, HapticFeedbackConstants.LONG_PRESS);
                pulse(gateStartBtn);
            }
        } else if (!all) {
            gateAllAnnounced = false;
        }
    }

    private void rebuildGateList(List<Item> items, Set<Integer> newly) {
        int keepScroll = 0;
        try { keepScroll = gateScroll != null ? gateScroll.getScrollY() : 0; } catch (Throwable ignored) { }
        gateList.removeAllViews();

        List<Item> pending = new ArrayList<>();
        List<Item> done = new ArrayList<>();
        for (Item it : items) {
            if (it.satisfied()) done.add(it);
            else pending.add(it);
        }
        // What is still missing comes first; the default-home card leads that list.
        List<Item> pendingOrdered = new ArrayList<>();
        for (Item it : pending) if (it.home) pendingOrdered.add(it);
        for (Item it : pending) if (!it.home) pendingOrdered.add(it);

        if (!pendingOrdered.isEmpty()) {
            gateList.addView(sectionLabel(
                    pendingOrdered.size() == 1
                            ? "아직 필요한 권한 1개 · [허용하러 가기]를 눌러 주세요"
                            : "아직 필요한 권한 " + pendingOrdered.size() + "개 · [허용하러 가기]를 눌러 주세요",
                    0xFFFFD166), sectionLp());
            for (Item it : pendingOrdered) {
                gateList.addView(buildFullCard(it, it.home), bottomMargin());
            }
        }
        if (!done.isEmpty()) {
            gateList.addView(sectionLabel("허용 완료 " + done.size() + "개", 0xFF30D158), sectionLp());
            for (Item it : done) {
                View row = buildGrantedRow(it);
                gateList.addView(row, bottomMargin());
                if (newly.contains(it.id)) {
                    try { Ui.springIn(row, 0, Ui.dpf(host, 6f)); } catch (Throwable ignored) { }
                }
            }
        }
        final int y = keepScroll;
        gateScroll.post(new Runnable() {
            @Override public void run() { try { gateScroll.scrollTo(0, y); } catch (Throwable ignored) { } }
        });
    }

    private void updateGateProgress(int passed, int total, boolean all) {
        int accent = accent();
        int green = Ui.SYSTEM_GREEN;
        int pct = LauncherLogic.gatePercent(passed, total);
        if (gateCountBig != null) {
            gateCountBig.setText(LauncherLogic.gateProgressShort(passed, total));
            gateCountBig.setTextColor(all ? green : 0xFFFFFFFF);
        }
        if (gateCountSub != null) gateCountSub.setText(LauncherLogic.gateProgressLabel(passed, total));
        if (gatePct != null) {
            gatePct.setText(pct + "%");
            gatePct.setTextColor(all ? green : accent);
        }
        if (gateBarFill != null) {
            gateBarFill.setBackground(Ui.roundRect(all ? green : accent, 0, 0, Ui.dpf(host, 4f)));
        }
        setGateBarRatio(pct / 100f, true);
        if (gateHint != null) {
            gateHint.setText(LauncherLogic.gateHintText(passed, total));
            gateHint.setTextColor(all ? green : 0xFFFFD166);
        }
        updateGateButton(all, Math.max(0, total - passed));
    }

    private void updateGateButton(boolean all, int remaining) {
        if (gateStartBtn == null) return;
        if (all) {
            gateStartBtn.setText("GlassOS 시작하기");
            gateStartBtn.setTextColor(0xFF06210F);
            gateStartBtn.setBackground(Ui.ripple(Ui.roundRect(Ui.SYSTEM_GREEN, 0, 0, Ui.dpf(host, 28f)), 0x5500A028));
        } else {
            gateStartBtn.setText("GlassOS 시작하기  ·  " + remaining + "개 남음");
            gateStartBtn.setTextColor(0x80FFFFFF);
            gateStartBtn.setBackground(Ui.roundRect(0xFF2A2A2E, Math.max(1, Ui.dp(host, 0.5f)), 0x26FFFFFF, Ui.dpf(host, 28f)));
        }
    }

    private void setGateBarRatio(float ratio, boolean animate) {
        gateBarTargetRatio = Math.max(0f, Math.min(1f, ratio));
        if (gateBarTrack == null || gateBarFill == null) return;
        int trackW = gateBarTrack.getWidth();
        if (trackW <= 0) return; // applied in onLayout as soon as the track is measured
        final int target = Math.round(trackW * gateBarTargetRatio);
        try { if (gateBarAnim != null) { gateBarAnim.cancel(); gateBarAnim = null; } } catch (Throwable ignored) { }
        ViewGroup.LayoutParams lp = gateBarFill.getLayoutParams();
        int start = Math.max(0, lp.width);
        if (!animate || start == target || !isLaidOut()) {
            lp.width = target;
            gateBarFill.setLayoutParams(lp);
            return;
        }
        final ValueAnimator a = ValueAnimator.ofInt(start, target);
        gateBarAnim = a;
        a.setDuration(420);
        a.setInterpolator(new DecelerateInterpolator(1.6f));
        a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator anim) {
                try {
                    ViewGroup.LayoutParams p = gateBarFill.getLayoutParams();
                    p.width = (Integer) anim.getAnimatedValue();
                    gateBarFill.setLayoutParams(p);
                } catch (Throwable ignored) { }
            }
        });
        a.start();
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        if (!gate || gateBarLaidOut || gateBarTrack == null || gateBarFill == null) return;
        int trackW = gateBarTrack.getWidth();
        if (trackW <= 0) return;
        gateBarLaidOut = true;
        try {
            ViewGroup.LayoutParams lp = gateBarFill.getLayoutParams();
            lp.width = Math.round(trackW * gateBarTargetRatio);
            gateBarFill.setLayoutParams(lp);
        } catch (Throwable ignored) { }
    }

    private void pulse(View v) {
        if (v == null) return;
        try {
            v.animate().cancel();
            v.animate().scaleX(1.06f).scaleY(1.06f).setDuration(160)
                    .setInterpolator(new OvershootInterpolator(3f)).start();
            v.postDelayed(new Runnable() {
                @Override public void run() {
                    try {
                        v.animate().scaleX(1f).scaleY(1f).setDuration(300)
                                .setInterpolator(new OvershootInterpolator(2.2f)).start();
                    } catch (Throwable ignored) { }
                }
            }, 170);
        } catch (Throwable ignored) { }
    }

    /** Android 13+ sideloaded-APK "제한된 설정" (restricted settings) escape hatch. */
    private void showRestrictedSettingsGuide() {
        try {
            String msg =
                    "안드로이드 13 이상 · 삼성 One UI에서 직접 설치한 APK는 [접근성] · [알림 접근] 같은 특별 권한이 '제한된 설정'으로 막혀 있을 수 있어요. 아래 순서대로 한 번만 풀어 주세요.\n\n" +
                    "1. 설정 → 애플리케이션 → GlassOS 런처 → 맨 아래 [제한된 설정]이 보이면 눌러서 [제한된 설정 허용]\n" +
                    "   (또는 앱 정보 화면 오른쪽 위 ⋮ → [제한된 설정 허용])\n\n" +
                    "2. '이 앱은 제한된 설정을 사용할 수 없습니다' 창이 뜨면 → [설정으로 이동] → [제한된 설정 허용]\n\n" +
                    "3. 그다음 설정 → 접근성 → 설치된 앱 → GlassOS 런처 → 사용, 설정 → 알림 → 특별한 접근 → 알림 접근 → GlassOS 런처를 켜 주세요.\n\n" +
                    "4. 사진 · 캘린더 · 카메라 · 알림을 거절한 지 오래돼 허용 창이 다시 안 뜨면 → 앱 정보 → 권한에서 직접 허용해 주세요.\n\n" +
                    "5. Wi‑Fi · 블루투스 · 기본 홈 앱 · 배터리 · 방해금지 설정 화면이 열리지 않으면 카드의 [앱 정보 열기]나 삼성 설정 앱에서 같은 경로를 직접 찾아가면 돼요.\n\n" +
                    "※ 모든 권한이 허용되기 전에는 GlassOS를 시작할 수 없어요.";
            new android.app.AlertDialog.Builder(host, R.style.GlassAlert)
                    .setTitle("제한된 설정 해제 안내")
                    .setMessage(msg)
                    .setPositiveButton("앱 정보 열기", new android.content.DialogInterface.OnClickListener() {
                        @Override public void onClick(android.content.DialogInterface d, int w) {
                            host.openIntentChain(new Intent[]{new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + host.getPackageName()))});
                        }
                    })
                    .setNegativeButton("닫기", null)
                    .show();
        } catch (Throwable t) {
            host.showToast("설정 → 애플리케이션 → GlassOS 런처 → 제한된 설정 허용");
        }
    }

    // =================================================================== permission evaluation (shared)

    /** Slot states of all 13 items for the gate logic (pure-Java LauncherLogic handles the math). */
    static int[] gateStates(MainActivity host) {
        List<Item> items = collectItems(host);
        int[] states = new int[items.size()];
        for (int i = 0; i < items.size(); i++) {
            Item it = items.get(i);
            states[i] = LauncherLogic.gateSlotState(it.granted, it.applicable);
        }
        return states;
    }

    /** True when every one of the 13 permissions is granted (or not applicable on this device). */
    public static boolean gateSatisfied(MainActivity host) {
        return LauncherLogic.gateAllPassed(gateStates(host));
    }

    private static void requestRuntimeGroup(final MainActivity host, final String key, final String hintName,
                                            final String[] perms, final boolean alreadyGranted) {
        if (alreadyGranted || perms == null || perms.length == 0) return;
        SharedPreferences sp = null;
        try { sp = host.store().raw(); } catch (Throwable ignored) { }
        boolean asked = false;
        if (sp != null) {
            try { asked = sp.getBoolean("perm_asked_" + key, false); } catch (Throwable ignored) { }
        }
        boolean rationale = false;
        try { rationale = host.shouldShowRequestPermissionRationale(perms[0]); } catch (Throwable ignored) { }
        // v1.1.5: after "don't ask again" the system dialog never returns — jump straight to App info.
        if (LauncherLogic.isPermanentlyDenied(false, asked, rationale)) {
            host.showToast("앱 정보 → 권한에서 '" + hintName + "' 항목을 허용해 주세요");
            host.openIntentChain(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + host.getPackageName())));
            return;
        }
        if (sp != null) {
            try { sp.edit().putBoolean("perm_asked_" + key, true).apply(); } catch (Throwable ignored) { }
        }
        host.requestRuntimePermissions(perms);
    }

    static List<Item> collectItems(final MainActivity host) {
        List<Item> out = new ArrayList<>();
        final Context ctx = host;
        final String pkg = ctx.getPackageName();
        final PackageManager pm = ctx.getPackageManager();
        final boolean hasWifi = pm.hasSystemFeature(PackageManager.FEATURE_WIFI);
        final boolean hasBluetooth = pm.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH);
        final boolean hasCamera = pm.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY);

        // 1. Default home app — cross-checked: RoleManager.isRoleHeld + resolveActivity.
        Item home = new Item();
        home.id = 1; home.home = true; home.required = true;
        home.title = "기본 홈 앱";
        home.granted = host.isDefaultHomeHeld();
        home.reason = "전원을 켜거나 홈 버튼을 눌렀을 때 GlassOS 런처가 바로 뜨게 해요.";
        home.path = "설정 → 애플리케이션 → 기본 앱 선택 → 홈 앱 → GlassOS 런처 (Android 10+는 원터치 팝업)";
        home.actionLabel = "기본 홈 앱 설정";
        home.intents = new Intent[]{new Intent(Settings.ACTION_HOME_SETTINGS), new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)};
        home.extra = new Runnable() {
            @Override public void run() { host.requestDefaultHome(); }
        };
        out.add(home);

        // 2. Draw over other apps
        boolean overlay = false;
        try { overlay = Settings.canDrawOverlays(ctx); } catch (Throwable ignored) { }
        Item o = new Item();
        o.id = 2; o.title = "다른 앱 위에 표시"; o.granted = overlay;
        o.reason = "화면을 켤 때 iOS 잠금화면을 띄우고, AssistiveTouch 떠다니는 유리 버튼을 화면 위에 표시해요.";
        o.path = "설정 → 애플리케이션 → GlassOS 런처 → 다른 앱 위에 표시 → 허용";
        o.intents = new Intent[]{new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + pkg))};
        out.add(o);

        // 3. Battery optimization
        boolean battery = false;
        try {
            PowerManager powerManager = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
            battery = powerManager != null && powerManager.isIgnoringBatteryOptimizations(pkg);
        } catch (Throwable ignored) { }
        Item b = new Item();
        b.id = 3; b.title = "배터리 제한 없음"; b.granted = battery;
        b.reason = "잠금화면 감지 서비스가 절전 모드에 의해 꺼지지 않고 계속 동작하게 해요.";
        b.path = "설정 → 애플리케이션 → GlassOS 런처 → 배터리 → 제한 없음";
        b.intents = new Intent[]{new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + pkg)),
                new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)};
        out.add(b);

        // 4. Write system settings
        boolean writeSettings = false;
        try { writeSettings = Settings.System.canWrite(ctx); } catch (Throwable ignored) { }
        Item ws = new Item();
        ws.id = 4; ws.title = "시스템 설정 변경 (밝기 · 자동 회전)"; ws.granted = writeSettings;
        ws.reason = "제어 센터의 밝기 슬라이더와 자동 회전 토글을 바로 바꿀 수 있어요.";
        ws.path = "설정 → 애플리케이션 → GlassOS 런처 → 시스템 설정 변경 → 허용";
        ws.intents = new Intent[]{new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + pkg))};
        out.add(ws);

        // 5. Notifications
        boolean notif = false;
        boolean notifRuntimeOk = true;
        try {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            notif = nm != null && nm.areNotificationsEnabled();
            if (Build.VERSION.SDK_INT >= 33) {
                notifRuntimeOk = ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
                if (notif && !notifRuntimeOk) notif = false;
            }
        } catch (Throwable ignored) { }
        final boolean notifGranted = notif;
        final boolean notifRuntimeGranted = notifRuntimeOk;
        Item no = new Item();
        no.id = 5; no.title = "알림 허용"; no.granted = notifGranted;
        no.reason = "잠금화면·AssistiveTouch 서비스가 조용히 실행 중이라는 최소한의 알림을 보여줄 수 있어요. (Android 13+)";
        no.path = "설정 → 애플리케이션 → GlassOS 런처 → 알림 → 허용";
        no.intents = new Intent[]{new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, pkg)};
        no.extra = new Runnable() {
            @Override public void run() {
                if (notifGranted) return;
                if (Build.VERSION.SDK_INT >= 33 && !notifRuntimeGranted) {
                    requestRuntimeGroup(host, "notifications", "알림", new String[]{Manifest.permission.POST_NOTIFICATIONS}, false);
                } else {
                    host.openIntentChain(new Intent[]{new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, host.getPackageName())});
                }
            }
        };
        out.add(no);

        // 6. Photos (Android 14+ partial "선택한 사진만 허용" also counts as allowed)
        boolean photos;
        if (Build.VERSION.SDK_INT >= 33) {
            photos = ctx.checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED;
            if (!photos && Build.VERSION.SDK_INT >= 34) {
                try {
                    photos = ctx.checkSelfPermission(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED;
                } catch (Throwable ignored) { }
            }
        } else {
            photos = ctx.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
        }
        final boolean photosGranted = photos;
        Item ph = new Item();
        ph.id = 6; ph.title = "사진 (배경 사진)"; ph.granted = photosGranted;
        ph.reason = "갤러리에 있는 내 사진을 홈 배경으로 고를 수 있어요.";
        ph.path = "설정 → 애플리케이션 → GlassOS 런처 → 권한 → 사진 및 동영상 → 허용";
        ph.intents = new Intent[]{new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg))};
        ph.extra = new Runnable() {
            @Override public void run() {
                if (photosGranted) return;
                if (Build.VERSION.SDK_INT >= 34) {
                    requestRuntimeGroup(host, "photos", "사진",
                            new String[]{Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED}, false);
                } else if (Build.VERSION.SDK_INT == 33) {
                    requestRuntimeGroup(host, "photos", "사진", new String[]{Manifest.permission.READ_MEDIA_IMAGES}, false);
                } else {
                    requestRuntimeGroup(host, "photos", "사진", new String[]{Manifest.permission.READ_EXTERNAL_STORAGE}, false);
                }
            }
        };
        out.add(ph);

        // 7. Notification access (badges)
        Item na = new Item();
        na.id = 7; na.title = "알림 접근 (빨간 알림 배지)"; na.granted = BadgeStore.isListenerEnabled(ctx);
        na.reason = "홈·독·폴더 아이콘 우상단에 실제 알림 개수 배지를 표시해요. 알림의 패키지 이름만 세고 내용은 읽지 않아요.";
        na.path = "설정 → 애플리케이션 → 특별한 접근 → 알림 접근 → GlassOS 런처 → 허용";
        na.intents = new Intent[]{new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)};
        out.add(na);

        // 8. Accessibility service (system actions)
        Item ax = new Item();
        ax.id = 8; ax.title = "접근성 서비스 (AssistiveTouch 시스템 제어)"; ax.granted = isAccessibilityEnabled(ctx);
        ax.reason = "뒤로가기 · 홈 · 최근 앱 · 알림창 · 화면 잠금을 실행해요. 화면 내용은 읽지 않아요(canRetrieveWindowContent=false).";
        ax.path = "설정 → 접근성 → 설치된 앱 → GlassOS 런처 → 사용";
        ax.intents = new Intent[]{new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)};
        out.add(ax);

        // 9. Calendar (Today View next event)
        final boolean calendar = ctx.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED;
        Item cal = new Item();
        cal.id = 9; cal.title = "캘린더 읽기 (Today View 다음 일정)"; cal.granted = calendar;
        cal.reason = "왼쪽 Today View의 '다음 일정' 카드에 다가오는 일정을 보여줘요. 일정은 기기 밖으로 나가지 않아요.";
        cal.path = "설정 → 애플리케이션 → GlassOS 런처 → 권한 → 캘린더 → 허용";
        cal.intents = new Intent[]{new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg))};
        cal.extra = new Runnable() {
            @Override public void run() {
                if (calendar) return;
                requestRuntimeGroup(host, "calendar", "캘린더", new String[]{Manifest.permission.READ_CALENDAR}, false);
            }
        };
        out.add(cal);

        // 10. Camera (flashlight / quick camera) — a camera-less device auto-passes this slot.
        final boolean camera = ctx.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
        Item cam = new Item();
        cam.id = 10; cam.title = "카메라 (손전등 · 빠른 카메라)"; cam.granted = camera; cam.applicable = hasCamera;
        cam.reason = "제어 센터와 잠금화면의 손전등을 켜고, 카메라 퀵 버튼으로 카메라를 열어요.";
        cam.path = "설정 → 애플리케이션 → GlassOS 런처 → 권한 → 카메라 → 허용";
        cam.intents = new Intent[]{new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg))};
        cam.extra = new Runnable() {
            @Override public void run() {
                if (camera) return;
                requestRuntimeGroup(host, "camera", "카메라", new String[]{Manifest.permission.CAMERA}, false);
            }
        };
        out.add(cam);

        // 11. Wi-Fi state (normal permission)
        Item wifi = new Item();
        wifi.id = 11; wifi.title = "Wi-Fi 상태 (제어 센터)";
        wifi.granted = ctx.checkSelfPermission(Manifest.permission.ACCESS_WIFI_STATE) == PackageManager.PERMISSION_GRANTED;
        wifi.applicable = hasWifi;
        wifi.reason = "제어 센터의 Wi-Fi 버튼과 상태 표시에 사용해요. 실제 켜고 끄기는 Android 10+ 보안 정책상 설정 패널로 연결돼요.";
        wifi.path = "설치 시 자동 허용 · 설정 → 애플리케이션 → GlassOS 런처 → 권한";
        wifi.intents = new Intent[]{new Intent("android.settings.panel.action.WIFI"), new Intent(Settings.ACTION_WIFI_SETTINGS)};
        out.add(wifi);

        // 12. Bluetooth state (normal / runtime Bluetooth Connect) — no Bluetooth hardware auto-passes.
        boolean bt;
        if (Build.VERSION.SDK_INT >= 31) bt = ctx.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
        else bt = ctx.checkSelfPermission(Manifest.permission.BLUETOOTH) == PackageManager.PERMISSION_GRANTED;
        final boolean btGranted = bt;
        Item bl = new Item();
        bl.id = 12; bl.title = "블루투스 상태 (제어 센터)"; bl.granted = bt; bl.applicable = hasBluetooth;
        bl.reason = "제어 센터의 블루투스 버튼과 연결 상태 표시에 사용해요.";
        bl.path = "설정 → 애플리케이션 → GlassOS 런처 → 권한 → 주변 기기 → 허용";
        bl.intents = new Intent[]{new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)};
        bl.extra = new Runnable() {
            @Override public void run() {
                if (btGranted) return;
                if (Build.VERSION.SDK_INT >= 31) {
                    requestRuntimeGroup(host, "bluetooth", "주변 기기", new String[]{Manifest.permission.BLUETOOTH_CONNECT}, false);
                } else {
                    host.openIntentChain(new Intent[]{new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)});
                }
            }
        };
        out.add(bl);

        // 13. Do Not Disturb access
        boolean dnd = false;
        try {
            NotificationManager nm2 = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            dnd = nm2 != null && nm2.isNotificationPolicyAccessGranted();
        } catch (Throwable ignored) { }
        Item dn = new Item();
        dn.id = 13; dn.title = "방해금지 모드 접근"; dn.granted = dnd;
        dn.reason = "제어 센터의 방해금지 버튼을 바로 켜고 끌 수 있어요.";
        dn.path = "설정 → 알림 → 방해금지 모드 → 앱 예외/접근 권한 → GlassOS 런처";
        dn.intents = new Intent[]{new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)};
        out.add(dn);

        return out;
    }

    private static boolean isAccessibilityEnabled(Context ctx) {
        try {
            String flat = Settings.Secure.getString(ctx.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (flat == null) return false;
            String full = ctx.getPackageName() + "/" + GlassAccessibilityService.class.getName();
            String shortName = ctx.getPackageName() + "/." + GlassAccessibilityService.class.getSimpleName();
            return flat.contains(full) || flat.contains(shortName);
        } catch (Throwable t) {
            return false;
        }
    }

    // =================================================================== shared card views

    private View buildSummary() {
        int accent = accent();
        LinearLayout col = new LinearLayout(host);
        col.setOrientation(LinearLayout.VERTICAL);
        boolean all = totalCount > 0 && grantedCount >= totalCount;
        LinearLayout row = new LinearLayout(host);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(host, 4f), Ui.dp(host, 2f), Ui.dp(host, 4f), Ui.dp(host, 8f));
        if (all) row.addView(new GlyphView(host, GlyphView.CHECK, Ui.SYSTEM_GREEN, 14f));
        TextView tv = Ui.text(host,
                all ? "  모든 권한이 허용됐어요" : grantedCount + " / " + totalCount + " 개 권한 허용됨",
                13f, all ? Ui.SYSTEM_GREEN : 0xFFFFD166, Ui.TF_MED);
        row.addView(tv);
        col.addView(row);

        // slim progress bar
        FrameLayout track = new FrameLayout(host);
        track.setBackground(Ui.roundRect(0x26FFFFFF, 0, 0, Ui.dpf(host, 2f)));
        View fill = new View(host);
        fill.setBackground(Ui.roundRect(all ? Ui.SYSTEM_GREEN : accent, 0, 0, Ui.dpf(host, 2f)));
        float ratio = totalCount > 0 ? Math.max(0f, Math.min(1f, grantedCount / (float) totalCount)) : 0f;
        FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(0, Ui.dp(host, 4f), Gravity.START);
        track.addView(fill, flp);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-1, Ui.dp(host, 4f));
        tlp.bottomMargin = Ui.dp(host, 10f);
        tlp.leftMargin = Ui.dp(host, 4f);
        tlp.rightMargin = Ui.dp(host, 4f);
        col.addView(track, tlp);
        track.post(new Runnable() {
            @Override public void run() {
                try {
                    View parent = (View) fill.getParent();
                    int full = parent.getWidth();
                    ViewGroup.LayoutParams lp = fill.getLayoutParams();
                    lp.width = Math.round(full * ratio);
                    fill.setLayoutParams(lp);
                } catch (Throwable ignored) { }
            }
        });
        return col;
    }

    private View buildFullCard(Item it, boolean primary) {
        int accent = accent();
        boolean granted = it.granted;
        boolean essential = gate || primary;

        LinearLayout col = new LinearLayout(host);
        col.setOrientation(LinearLayout.VERTICAL);
        if (primary && !granted) {
            col.setBackground(Ui.roundRect(0xFF2C2C2E, Math.max(1, Ui.dp(host, 1.5f)), accent, Ui.dpf(host, 22f)));
        } else {
            col.setBackground(Ui.roundRect(granted ? 0xFF232A25 : 0xFF2C2C2E, Math.max(1, Ui.dp(host, 0.5f)), granted ? 0x6630D158 : 0x1FFFFFFF, Ui.dpf(host, 20f)));
        }
        col.setPadding(Ui.dp(host, 14f), Ui.dp(host, 12f), Ui.dp(host, 14f), Ui.dp(host, 12f));

        LinearLayout head = new LinearLayout(host);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        View dot = new View(host);
        dot.setBackground(Ui.oval(granted ? Ui.SYSTEM_GREEN : (essential ? accent : 0xFFFF9F0A), 0, 0));
        head.addView(dot, new LinearLayout.LayoutParams(Ui.dp(host, 8f), Ui.dp(host, 8f)));
        TextView titleV = Ui.text(host, it.title, 15f, 0xFFFFFFFF, Ui.TF_BOLD);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, -2, 1f);
        tlp.leftMargin = Ui.dp(host, 8f);
        head.addView(titleV, tlp);
        TextView badge = Ui.text(host, granted ? "허용됨 ✓" : (essential ? "필수" : "선택"), 10.5f,
                granted ? 0xFF0B2A16 : (essential ? 0xFF0B1030 : 0xFFFFF3D6), Ui.TF_BOLD);
        badge.setPadding(Ui.dp(host, 9f), Ui.dp(host, 3f), Ui.dp(host, 9f), Ui.dp(host, 3f));
        badge.setBackground(Ui.roundRect(granted ? Ui.SYSTEM_GREEN : (essential ? accent : 0x40FF9F0A), 0, 0, Ui.dpf(host, 20f)));
        head.addView(badge);
        col.addView(head);

        TextView reasonV = Ui.text(host, it.reason, 12f, 0xCCFFFFFF, Ui.TF_REG);
        reasonV.setLineSpacing(Ui.dpf(host, 1.4f), 1f);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
        rlp.topMargin = Ui.dp(host, 6f);
        col.addView(reasonV, rlp);

        TextView pathV = Ui.text(host, "설정 경로 · " + it.path, 10.5f, 0x80FFFFFF, Ui.TF_REG);
        pathV.setLineSpacing(Ui.dpf(host, 1.4f), 1f);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(-1, -2);
        plp.topMargin = Ui.dp(host, 4f);
        col.addView(pathV, plp);

        LinearLayout actions = new LinearLayout(host);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(-1, -2);
        alp.topMargin = Ui.dp(host, 9f);
        String goLabel;
        if (granted) goLabel = "설정 열기";
        else if (gate) goLabel = "허용하러 가기";
        else goLabel = it.actionLabel != null ? it.actionLabel : "바로 이동";
        TextView go = Ui.text(host, goLabel, 12.5f, granted ? 0xFFFFFFFF : (primary ? 0xFF0B1030 : 0xFFFFFFFF), Ui.TF_BOLD);
        go.setGravity(Gravity.CENTER);
        go.setPadding(Ui.dp(host, 16f), Ui.dp(host, 8f), Ui.dp(host, 16f), Ui.dp(host, 8f));
        go.setBackground(Ui.ripple(Ui.roundRect(granted ? 0x33FFFFFF : accent, Math.max(1, Ui.dp(host, 0.5f)), granted ? Ui.HAIRLINE : 0, Ui.dpf(host, 20f)), 0x33FFFFFF));
        go.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Ui.haptic(v, HapticFeedbackConstants.VIRTUAL_KEY);
                if (it.extra != null && !it.granted) it.extra.run();
                else host.openIntentChain(it.intents);
            }
        });
        Ui.pressable(go, 0.95f);
        actions.addView(go, new LinearLayout.LayoutParams(-2, -2));

        if (it.home && !granted) {
            // Extra escape hatch: jump straight to the system default-apps list if the OEM role popup is blocked.
            TextView settings = Ui.text(host, "기본 앱 설정 열기", 11.5f, 0xAAFFFFFF, Ui.TF_MED);
            settings.setPadding(Ui.dp(host, 12f), Ui.dp(host, 8f), Ui.dp(host, 8f), Ui.dp(host, 8f));
            settings.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    host.openIntentChain(it.intents);
                }
            });
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-2, -2);
            slp.leftMargin = Ui.dp(host, 6f);
            actions.addView(settings, slp);
        } else {
            TextView info = Ui.text(host, "앱 정보 열기", 11.5f, 0xAAFFFFFF, Ui.TF_MED);
            info.setPadding(Ui.dp(host, 12f), Ui.dp(host, 8f), Ui.dp(host, 8f), Ui.dp(host, 8f));
            info.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    host.openIntentChain(new Intent[]{new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + host.getPackageName()))});
                }
            });
            LinearLayout.LayoutParams ilp2 = new LinearLayout.LayoutParams(-2, -2);
            ilp2.leftMargin = Ui.dp(host, 6f);
            actions.addView(info, ilp2);
        }
        col.addView(actions, alp);
        return col;
    }

    /** Compact green-check row for an already granted permission (quiet, never nagging). */
    private View buildGrantedRow(final Item it) {
        boolean na = !it.granted && !it.applicable;
        LinearLayout row = new LinearLayout(host);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(Ui.roundRect(na ? 0xFF1F2326 : 0xFF1F2621, Math.max(1, Ui.dp(host, 0.5f)), na ? 0x33FFFFFF : 0x3330D158, Ui.dpf(host, 16f)));
        row.setPadding(Ui.dp(host, 12f), Ui.dp(host, 10f), Ui.dp(host, 12f), Ui.dp(host, 10f));

        FrameLayout checkWrap = new FrameLayout(host);
        checkWrap.setBackground(Ui.oval(na ? 0x33FFFFFF : 0x3330D158, 0, 0));
        checkWrap.addView(new GlyphView(host, GlyphView.CHECK, na ? 0xB3FFFFFF : Ui.SYSTEM_GREEN, 13f),
                new LayoutParams(Ui.dp(host, 13f), Ui.dp(host, 13f), Gravity.CENTER));
        row.addView(checkWrap, new LinearLayout.LayoutParams(Ui.dp(host, 24f), Ui.dp(host, 24f)));

        TextView title = Ui.text(host, it.title, 12.5f, 0xD9FFFFFF, Ui.TF_MED);
        title.setMaxLines(1);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, -2, 1f);
        tlp.leftMargin = Ui.dp(host, 10f);
        row.addView(title, tlp);

        TextView state = Ui.text(host, na ? "해당 기기 없음 · 자동 통과" : "허용됨", 11f, na ? 0x99FFFFFF : Ui.SYSTEM_GREEN, Ui.TF_BOLD);
        row.addView(state);

        row.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                host.openIntentChain(it.intents);
            }
        });
        Ui.pressable(row, 0.98f);
        return row;
    }
}
