package com.yejun.glasslauncher;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Liquid-glass permission checklist: every card explains WHY it is needed, shows the exact
 * Settings path (Samsung Galaxy / stock Android) and has a [바로 이동] button that opens the
 * right screen — falling back to the app's info page when an OEM blocks the direct intent.
 */
public final class PermissionSheet extends FrameLayout {

    private final MainActivity host;
    private LinearLayout list;
    private int grantedCount, totalCount;

    public PermissionSheet(MainActivity host) {
        super(host);
        this.host = host;
        build();
    }

    private void build() {
        View dim = new View(host);
        dim.setBackgroundColor(0xCC000000);
        dim.setAlpha(0f);
        addView(dim, new LayoutParams(-1, -1));

        GlassView panel = new GlassView(host);
        host.glassify(panel, 10f);
        panel.setPadding(Ui.dp(host, 16f), Ui.dp(host, 14f), Ui.dp(host, 16f), Ui.dp(host, 12f));
        LinearLayout content = new LinearLayout(host);
        content.setOrientation(LinearLayout.VERTICAL);
        panel.addView(content, new LayoutParams(-1, -1));

        View grab = new View(host);
        grab.setBackground(Ui.roundRect(0x55FFFFFF, 0, 0, Ui.dpf(host, 2.5f)));
        content.addView(grab, new LinearLayout.LayoutParams(Ui.dp(host, 38f), Ui.dp(host, 5f)));

        LinearLayout header = new LinearLayout(host);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-1, -2);
        hlp.topMargin = Ui.dp(host, 10f);
        hlp.bottomMargin = Ui.dp(host, 4f);
        TextView title = Ui.text(host, "권한 한 번에 확인", 20f, 0xFFFFFFFF, Ui.TF_BOLD);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        FrameLayout close = new FrameLayout(host);
        close.setBackground(Ui.ripple(Ui.roundRect(0x22FFFFFF, 0, 0, Ui.dpf(host, 15f)), 0x33FFFFFF));
        close.addView(new GlyphView(host, GlyphView.CLOSE, 0xFFFFFFFF, 15f), new LayoutParams(Ui.dp(host, 15f), Ui.dp(host, 15f), Gravity.CENTER));
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { host.closeOverlay(PermissionSheet.this); }
        });
        header.addView(close, new LinearLayout.LayoutParams(Ui.dp(host, 30f), Ui.dp(host, 30f)));
        content.addView(header, hlp);

        TextView intro = Ui.text(host, "권한이 없어도 홈 화면은 동작해요. 아래 카드는 필요한 이유와 직접 찾아가는 설정 경로를 알려드려요. [바로 이동]을 누르면 해당 설정 화면이 열려요.", 12f, 0x99FFFFFF, Ui.TF_REG);
        intro.setLineSpacing(Ui.dpf(host, 1.5f), 1f);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(-1, -2);
        ilp.bottomMargin = Ui.dp(host, 8f);
        content.addView(intro, ilp);

        ScrollView sv = new ScrollView(host);
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        list = new LinearLayout(host);
        list.setOrientation(LinearLayout.VERTICAL);
        sv.addView(list, new ScrollView.LayoutParams(-1, -2));
        content.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));

        int screenH = host.getResources().getDisplayMetrics().heightPixels;
        LayoutParams olp = new LayoutParams(-1, (int) (screenH * 0.86f), Gravity.BOTTOM);
        olp.setMargins(Ui.dp(host, 8f), 0, Ui.dp(host, 8f), Ui.dp(host, 8f) + host.insetBottom());
        addView(panel, olp);

        dim.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { host.closeOverlay(PermissionSheet.this); }
        });

        refresh();

        panel.setTranslationY(Ui.dpf(host, 90f));
        panel.animate().translationY(0f).setDuration(460).setInterpolator(new OvershootInterpolator(0.9f)).start();
        dim.animate().alpha(1f).setDuration(220).start();
    }

    /** Re-checks every permission status (call when returning from a Settings screen). */
    public void refresh() {
        if (list == null) return;
        list.removeAllViews();
        grantedCount = 0;
        totalCount = 0;
        Context ctx = host;
        PackageManager pm = ctx.getPackageManager();
        String pkg = ctx.getPackageName();

        // 1. Default home app
        boolean homeGranted;
        ResolveInfo ri = pm.resolveActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY);
        homeGranted = ri != null && ri.activityInfo != null && pkg.equals(ri.activityInfo.packageName);
        addCard(
                "기본 홈 앱",
                homeGranted,
                "전원을 켜거나 홈 버튼을 눌렀을 때 GlassOS 런처가 바로 뜨게 해요.",
                "설정 → 애플리케이션 → 기본 앱 선택 → 홈 앱 → GlassOS 런처",
                new Intent[]{new Intent(Settings.ACTION_HOME_SETTINGS), new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)});

        // 2. Draw over other apps (lock screen on power on)
        boolean overlay = Settings.canDrawOverlays(ctx);
        addCard(
                "다른 앱 위에 표시",
                overlay,
                "화면을 켤 때 아이폰 스타일 잠금화면을 바로 띄우는 데 필요해요. (Android 10+ 백그라운드 실행 제한 우회)",
                "설정 → 애플리케이션 → GlassOS 런처 → 다른 앱 위에 표시 → 허용",
                new Intent[]{new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + pkg))});

        // 3. Battery optimization
        boolean battery;
        try {
            PowerManager powerManager = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
            battery = powerManager != null && powerManager.isIgnoringBatteryOptimizations(pkg);
        } catch (Throwable t) { battery = false; }
        addCard(
                "배터리 제한 없음",
                battery,
                "잠금화면 서비스가 절전 모드에 의해 꺼지지 않고 계속 동작하게 해요.",
                "설정 → 애플리케이션 → GlassOS 런처 → 배터리 → 제한 없음 (또는 배터리 최적화 예외)",
                new Intent[]{new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + pkg)),
                        new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)});

        // 4. Write system settings (brightness / auto rotate)
        boolean writeSettings = Settings.System.canWrite(ctx);
        addCard(
                "시스템 설정 변경 (화면 밝기)",
                writeSettings,
                "제어 센터의 밝기 슬라이더와 자동 회전 토글을 바로 바꿀 수 있어요.",
                "설정 → 애플리케이션 → GlassOS 런처 → 시스템 설정 변경 → 허용",
                new Intent[]{new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + pkg))});

        // 5. Notifications
        boolean notif;
        try {
            android.app.NotificationManager nm = (android.app.NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            notif = nm != null && nm.areNotificationsEnabled();
            if (notif && Build.VERSION.SDK_INT >= 33) {
                notif = ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
            }
        } catch (Throwable t) { notif = false; }
        final boolean notifGranted = notif;
        addCard(
                "알림 허용",
                notifGranted,
                "잠금화면 서비스가 조용히 실행 중이라는 최소한의 알림을 보여줄 수 있어요. (Android 13+)",
                "설정 → 애플리케이션 → GlassOS 런처 → 알림 → 허용",
                new Intent[]{new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, pkg)},
                new Runnable() {
                    @Override public void run() {
                        if (!notifGranted && Build.VERSION.SDK_INT >= 33) host.requestRuntimePermission(Manifest.permission.POST_NOTIFICATIONS);
                    }
                });

        // 6. Photos
        boolean photos;
        if (Build.VERSION.SDK_INT >= 33) {
            photos = ctx.checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED;
        } else {
            photos = ctx.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
        }
        final boolean photosGranted = photos;
        addCard(
                "사진 및 동영상 (배경 사진)",
                photosGranted,
                "갤러리에 있는 내 사진을 홈 배경으로 고를 수 있어요.",
                "설정 → 애플리케이션 → GlassOS 런처 → 권한 → 사진 및 동영상 → 허용",
                new Intent[]{new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg))},
                new Runnable() {
                    @Override public void run() {
                        if (!photosGranted) {
                            host.requestRuntimePermission(Build.VERSION.SDK_INT >= 33
                                    ? Manifest.permission.READ_MEDIA_IMAGES : Manifest.permission.READ_EXTERNAL_STORAGE);
                        }
                    }
                });

        // summary header card
        View summary = buildSummary();
        list.addView(summary, new LinearLayout.LayoutParams(-1, -2));
    }

    private View buildSummary() {
        LinearLayout row = new LinearLayout(host);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(host, 4f), Ui.dp(host, 2f), Ui.dp(host, 4f), Ui.dp(host, 8f));
        boolean all = grantedCount == totalCount;
        TextView tv = Ui.text(host, (all ? "모든 권한이 허용됐어요 ✓" : grantedCount + " / " + totalCount + " 개 권한 허용됨"), 13f,
                all ? ThemePresets.accent(host.shownConfig().accent) : 0xFFFFD166, Ui.TF_MED);
        row.addView(tv);
        return row;
    }

    private void addCard(final String title, boolean granted, String reason, String path, final Intent[] intents) {
        addCard(title, granted, reason, path, intents, null);
    }

    private void addCard(final String title, boolean granted, String reason, String path, final Intent[] intents, final Runnable extraRequest) {
        totalCount++;
        if (granted) grantedCount++;
        int accent = ThemePresets.accent(host.shownConfig().accent);

        GlassView card = new GlassView(host);
        host.glassify(card, 2f);
        card.setPadding(Ui.dp(host, 14f), Ui.dp(host, 13f), Ui.dp(host, 14f), Ui.dp(host, 13f));
        LinearLayout col = new LinearLayout(host);
        col.setOrientation(LinearLayout.VERTICAL);
        card.addView(col, new LayoutParams(-1, -2));

        LinearLayout head = new LinearLayout(host);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        View dot = new View(host);
        dot.setBackground(Ui.roundRect(granted ? accent : 0xFFFFD166, 0, 0, Ui.dpf(host, 5f)));
        head.addView(dot, new LinearLayout.LayoutParams(Ui.dp(host, 9f), Ui.dp(host, 9f)));
        TextView titleV = Ui.text(host, title, 15.5f, 0xFFFFFFFF, Ui.TF_BOLD);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, -2, 1f);
        tlp.leftMargin = Ui.dp(host, 8f);
        head.addView(titleV, tlp);

        TextView badge = Ui.text(host, granted ? "허용됨 ✓" : "필요", 11.5f, granted ? 0xFF0B1030 : 0xFFFFF3D6, Ui.TF_BOLD);
        badge.setPadding(Ui.dp(host, 9f), Ui.dp(host, 3f), Ui.dp(host, 9f), Ui.dp(host, 3f));
        badge.setBackground(Ui.roundRect(granted ? accent : 0x44FFD166, 0, 0, Ui.dpf(host, 20f)));
        head.addView(badge);
        col.addView(head);

        TextView reasonV = Ui.text(host, reason, 12.5f, 0xCCFFFFFF, Ui.TF_REG);
        reasonV.setLineSpacing(Ui.dpf(host, 1.5f), 1f);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
        rlp.topMargin = Ui.dp(host, 7f);
        col.addView(reasonV, rlp);

        TextView pathV = Ui.text(host, "설정 경로 · " + path, 11f, 0x88FFFFFF, Ui.TF_REG);
        pathV.setLineSpacing(Ui.dpf(host, 1.5f), 1f);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(-1, -2);
        plp.topMargin = Ui.dp(host, 4f);
        col.addView(pathV, plp);

        LinearLayout actions = new LinearLayout(host);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(-1, -2);
        alp.topMargin = Ui.dp(host, 10f);

        TextView go = Ui.text(host, granted ? "설정 열기" : "바로 이동", 13f, 0xFF0B1030, Ui.TF_BOLD);
        go.setGravity(Gravity.CENTER);
        go.setPadding(Ui.dp(host, 16f), Ui.dp(host, 8f), Ui.dp(host, 16f), Ui.dp(host, 8f));
        go.setBackground(Ui.ripple(Ui.roundRect(granted ? 0x66FFFFFF : accent, 0, 0, Ui.dpf(host, 20f)), 0x33FFFFFF));
        final boolean grantedNow = granted;
        go.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Ui.haptic(v, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                if (extraRequest != null && !grantedNow) {
                    extraRequest.run();
                } else {
                    host.openIntentChain(intents);
                }
            }
        });
        Ui.pressable(go, 0.95f);
        actions.addView(go, new LinearLayout.LayoutParams(-2, -2));

        TextView info = Ui.text(host, "앱 정보 열기", 12f, 0xAAFFFFFF, Ui.TF_MED);
        info.setPadding(Ui.dp(host, 12f), Ui.dp(host, 8f), Ui.dp(host, 8f), Ui.dp(host, 8f));
        info.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                host.openIntentChain(new Intent[]{new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + host.getPackageName()))});
            }
        });
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(-2, -2);
        ilp.leftMargin = Ui.dp(host, 6f);
        actions.addView(info, ilp);

        col.addView(actions, alp);

        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
        clp.bottomMargin = Ui.dp(host, 9f);
        list.addView(card, clp);
    }
}
