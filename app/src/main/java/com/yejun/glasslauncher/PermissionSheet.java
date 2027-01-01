package com.yejun.glasslauncher;

import android.Manifest;
import android.app.NotificationManager;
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
 * iOS grouped-inset permission checklist. Every card explains WHY the permission is needed,
 * shows the exact Samsung Galaxy / stock Android path, and has a [바로 이동] button that opens the
 * right settings screen (falling back to the app info page when an OEM blocks the intent).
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
        FrameLayout close = new FrameLayout(host);
        close.setBackground(Ui.ripple(Ui.oval(0x22FFFFFF, 0, 0), 0x33FFFFFF));
        close.addView(new GlyphView(host, GlyphView.CLOSE, 0xFFFFFFFF, 14f), new LayoutParams(Ui.dp(host, 14f), Ui.dp(host, 14f), Gravity.CENTER));
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { host.closeOverlay(PermissionSheet.this); }
        });
        header.addView(close, new LinearLayout.LayoutParams(Ui.dp(host, 30f), Ui.dp(host, 30f)));
        panel.addView(header, hlp);

        TextView intro = Ui.text(host, "권한이 없어도 홈 화면은 동작해요. 카드마다 필요한 이유와 직접 찾아가는 설정 경로를 알려드려요. [바로 이동]을 누르면 해당 설정 화면이 열려요. 화면 내용·연락처·문자는 읽지 않고 외부 전송도 없어요.", 11.5f, 0x99FFFFFF, Ui.TF_REG);
        intro.setLineSpacing(Ui.dpf(host, 1.5f), 1f);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(-1, -2);
        ilp.bottomMargin = Ui.dp(host, 8f);
        panel.addView(intro, ilp);

        ScrollView sv = new ScrollView(host);
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        list = new LinearLayout(host);
        list.setOrientation(LinearLayout.VERTICAL);
        sv.addView(list, new ScrollView.LayoutParams(-1, -2));
        panel.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));

        int screenH = host.getResources().getDisplayMetrics().heightPixels;
        LayoutParams olp = new LayoutParams(-1, (int) (screenH * 0.88f), Gravity.BOTTOM);
        olp.setMargins(Ui.dp(host, 6f), 0, Ui.dp(host, 6f), Ui.dp(host, 6f) + host.insetBottom());
        addView(panel, olp);

        dim.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { host.closeOverlay(PermissionSheet.this); }
        });

        refresh();

        panel.setTranslationY(Ui.dpf(host, 90f));
        panel.animate().translationY(0f).setDuration(480).setInterpolator(new OvershootInterpolator(0.9f)).withLayer().start();
        Ui.withHardwareLayer(panel, 580);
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
        final String pkg = ctx.getPackageName();

        // 1. Default home app
        boolean homeGranted = false;
        try {
            ResolveInfo ri = pm.resolveActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY);
            homeGranted = ri != null && ri.activityInfo != null && pkg.equals(ri.activityInfo.packageName);
        } catch (Throwable ignored) { }
        addCard("기본 홈 앱", homeGranted,
                "전원을 켜거나 홈 버튼을 눌렀을 때 GlassOS 런처가 바로 뜨게 해요.",
                "설정 → 애플리케이션 → 기본 앱 선택 → 홈 앱 → GlassOS 런처 (Android 10+는 원터치 팝업)",
                new Intent[]{new Intent(Settings.ACTION_HOME_SETTINGS), new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)},
                new Runnable() {
                    @Override public void run() { host.requestDefaultHome(); }
                }, "기본 홈 앱 설정");

        // 2. Draw over other apps (lock screen + AssistiveTouch)
        boolean overlay = false;
        try { overlay = Settings.canDrawOverlays(ctx); } catch (Throwable ignored) { }
        addCard("다른 앱 위에 표시", overlay,
                "화면을 켤 때 iOS 잠금화면을 띄우고, AssistiveTouch 떠다니는 유리 버튼을 화면 위에 표시해요.",
                "설정 → 애플리케이션 → GlassOS 런처 → 다른 앱 위에 표시 → 허용",
                new Intent[]{new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + pkg))}, null);

        // 3. Battery optimization
        boolean battery = false;
        try {
            PowerManager powerManager = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
            battery = powerManager != null && powerManager.isIgnoringBatteryOptimizations(pkg);
        } catch (Throwable ignored) { }
        addCard("배터리 제한 없음", battery,
                "잠금화면 감지 서비스가 절전 모드에 의해 꺼지지 않고 계속 동작하게 해요.",
                "설정 → 애플리케이션 → GlassOS 런처 → 배터리 → 제한 없음",
                new Intent[]{new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + pkg)),
                        new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)}, null);

        // 4. Write system settings
        boolean writeSettings = false;
        try { writeSettings = Settings.System.canWrite(ctx); } catch (Throwable ignored) { }
        addCard("시스템 설정 변경 (밝기 · 자동 회전)", writeSettings,
                "제어 센터의 밝기 슬라이더와 자동 회전 토글을 바로 바꿀 수 있어요.",
                "설정 → 애플리케이션 → GlassOS 런처 → 시스템 설정 변경 → 허용",
                new Intent[]{new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + pkg))}, null);

        // 5. Notifications
        boolean notif = false;
        try {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            notif = nm != null && nm.areNotificationsEnabled();
            if (notif && Build.VERSION.SDK_INT >= 33) {
                notif = ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
            }
        } catch (Throwable ignored) { }
        final boolean notifGranted = notif;
        addCard("알림 허용", notifGranted,
                "잠금화면·AssistiveTouch 서비스가 조용히 실행 중이라는 최소한의 알림을 보여줄 수 있어요. (Android 13+)",
                "설정 → 애플리케이션 → GlassOS 런처 → 알림 → 허용",
                new Intent[]{new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, pkg)},
                new Runnable() {
                    @Override public void run() {
                        if (!notifGranted && Build.VERSION.SDK_INT >= 33) host.requestRuntimePermission(Manifest.permission.POST_NOTIFICATIONS);
                    }
                });

        // 6. Photos
        boolean photos;
        if (Build.VERSION.SDK_INT >= 33) photos = ctx.checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED;
        else photos = ctx.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
        final boolean photosGranted = photos;
        addCard("사진 (배경 사진)", photosGranted,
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

        // 7. Notification access (badges)
        boolean notifAccess = BadgeStore.isListenerEnabled(ctx);
        addCard("알림 접근 (빨간 알림 배지)", notifAccess,
                "홈·독·폴더 아이콘 우상단에 실제 알림 개수 배지를 표시해요. 알림의 패키지 이름만 세고 내용은 읽지 않아요.",
                "설정 → 애플리케이션 → 특별한 접근 → 알림 접근 → GlassOS 런처 → 허용",
                new Intent[]{new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)}, null);

        // 8. Accessibility service (system actions)
        boolean a11y = isAccessibilityEnabled(ctx);
        addCard("접근성 서비스 (AssistiveTouch 시스템 제어)", a11y,
                "뒤로가기 · 홈 · 최근 앱 · 알림창 · 화면 잠금을 실행해요. 화면 내용은 읽지 않아요(canRetrieveWindowContent=false).",
                "설정 → 접근성 → 설치된 앱 → GlassOS 런처 → 사용",
                new Intent[]{new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)}, null);

        // 9. Calendar (Today View next event)
        final boolean calendar = ctx.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED;
        addCard("캘린더 읽기 (Today View 다음 일정)", calendar,
                "왼쪽 Today View의 '다음 일정' 카드에 다가오는 일정을 보여줘요. 일정은 기기 밖으로 나가지 않아요.",
                "설정 → 애플리케이션 → GlassOS 런처 → 권한 → 캘린더 → 허용",
                new Intent[]{new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg))},
                new Runnable() {
                    @Override public void run() {
                        if (!calendar) host.requestRuntimePermission(Manifest.permission.READ_CALENDAR);
                    }
                });

        // 10. Camera (flashlight / quick camera)
        final boolean camera = ctx.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
        addCard("카메라 (손전등 · 빠른 카메라)", camera,
                "제어 센터와 잠금화면의 손전등을 켜고, 카메라 퀵 버튼으로 카메라를 열어요.",
                "설정 → 애플리케이션 → GlassOS 런처 → 권한 → 카메라 → 허용",
                new Intent[]{new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg))},
                new Runnable() {
                    @Override public void run() {
                        if (!camera) host.requestRuntimePermission(Manifest.permission.CAMERA);
                    }
                });

        // 11. Wi-Fi state (normal permission)
        boolean wifi = ctx.checkSelfPermission(Manifest.permission.ACCESS_WIFI_STATE) == PackageManager.PERMISSION_GRANTED;
        addCard("Wi-Fi 상태 (제어 센터)", wifi,
                "제어 센터의 Wi-Fi 버튼과 상태 표시에 사용해요. 실제 켜고 끄기는 Android 10+ 보안 정책상 설정 패널로 연결돼요.",
                "설치 시 자동 허용 · 설정 → 애플리케이션 → GlassOS 런처 → 권한",
                new Intent[]{new Intent("android.settings.panel.action.WIFI"), new Intent(Settings.ACTION_WIFI_SETTINGS)}, null);

        // 12. Bluetooth state (normal / runtime Bluetooth Connect)
        boolean bt;
        if (Build.VERSION.SDK_INT >= 31) bt = ctx.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
        else bt = ctx.checkSelfPermission(Manifest.permission.BLUETOOTH) == PackageManager.PERMISSION_GRANTED;
        final boolean btGranted = bt;
        addCard("블루투스 상태 (제어 센터)", bt,
                "제어 센터의 블루투스 버튼과 연결 상태 표시에 사용해요.",
                "설정 → 애플리케이션 → GlassOS 런처 → 권한 → 주변 기기 → 허용",
                new Intent[]{new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)},
                new Runnable() {
                    @Override public void run() {
                        if (!btGranted && Build.VERSION.SDK_INT >= 31) host.requestRuntimePermission(Manifest.permission.BLUETOOTH_CONNECT);
                    }
                });

        // 13. Do Not Disturb access
        boolean dnd = false;
        try {
            NotificationManager nm2 = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            dnd = nm2 != null && nm2.isNotificationPolicyAccessGranted();
        } catch (Throwable ignored) { }
        addCard("방해금지 모드 접근", dnd,
                "제어 센터의 방해금지 버튼을 바로 켜고 끌 수 있어요.",
                "설정 → 알림 → 방해금지 모드 → 앱 예외/접근 권한 → GlassOS 런처",
                new Intent[]{new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)}, null);

        list.addView(buildSummary(), new LinearLayout.LayoutParams(-1, -2));
    }

    private boolean isAccessibilityEnabled(Context ctx) {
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

    private View buildSummary() {
        LinearLayout row = new LinearLayout(host);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(host, 4f), Ui.dp(host, 4f), Ui.dp(host, 4f), Ui.dp(host, 10f));
        boolean all = grantedCount >= totalCount;
        TextView tv = Ui.text(host, all ? "모든 권한이 허용됐어요" : grantedCount + " / " + totalCount + " 개 권한 허용됨", 13f,
                all ? ThemePresets.accent(host.shownConfig().accent) : 0xFFFFD166, Ui.TF_MED);
        row.addView(tv);
        return row;
    }

    private void addCard(final String title, boolean granted, String reason, String path, final Intent[] intents, final Runnable extraRequest) {
        addCard(title, granted, reason, path, intents, extraRequest, null);
    }

    private void addCard(final String title, boolean granted, String reason, String path, final Intent[] intents, final Runnable extraRequest, String actionLabel) {
        totalCount++;
        if (granted) grantedCount++;
        int accent = ThemePresets.accent(host.shownConfig().accent);

        LinearLayout col = new LinearLayout(host);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackground(Ui.roundRect(0xFF2C2C2E, Math.max(1, Ui.dp(host, 0.5f)), 0x1FFFFFFF, Ui.dpf(host, 20f)));
        col.setPadding(Ui.dp(host, 14f), Ui.dp(host, 12f), Ui.dp(host, 14f), Ui.dp(host, 12f));

        LinearLayout head = new LinearLayout(host);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        View dot = new View(host);
        dot.setBackground(Ui.oval(granted ? accent : 0xFFFF9F0A, 0, 0));
        head.addView(dot, new LinearLayout.LayoutParams(Ui.dp(host, 8f), Ui.dp(host, 8f)));
        TextView titleV = Ui.text(host, title, 14.5f, 0xFFFFFFFF, Ui.TF_BOLD);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, -2, 1f);
        tlp.leftMargin = Ui.dp(host, 8f);
        head.addView(titleV, tlp);
        TextView badge = Ui.text(host, granted ? "허용됨" : "필요", 10.5f, granted ? 0xFFFFFFFF : 0xFFFFF3D6, Ui.TF_BOLD);
        badge.setPadding(Ui.dp(host, 9f), Ui.dp(host, 3f), Ui.dp(host, 9f), Ui.dp(host, 3f));
        badge.setBackground(Ui.roundRect(granted ? accent : 0x40FF9F0A, 0, 0, Ui.dpf(host, 20f)));
        head.addView(badge);
        col.addView(head);

        TextView reasonV = Ui.text(host, reason, 12f, 0xCCFFFFFF, Ui.TF_REG);
        reasonV.setLineSpacing(Ui.dpf(host, 1.4f), 1f);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
        rlp.topMargin = Ui.dp(host, 6f);
        col.addView(reasonV, rlp);

        TextView pathV = Ui.text(host, "설정 경로 · " + path, 10.5f, 0x80FFFFFF, Ui.TF_REG);
        pathV.setLineSpacing(Ui.dpf(host, 1.4f), 1f);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(-1, -2);
        plp.topMargin = Ui.dp(host, 4f);
        col.addView(pathV, plp);

        LinearLayout actions = new LinearLayout(host);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(-1, -2);
        alp.topMargin = Ui.dp(host, 9f);
        TextView go = Ui.text(host, granted ? "설정 열기" : (actionLabel != null ? actionLabel : "바로 이동"), 12.5f, 0xFFFFFFFF, Ui.TF_BOLD);
        go.setGravity(Gravity.CENTER);
        go.setPadding(Ui.dp(host, 16f), Ui.dp(host, 8f), Ui.dp(host, 16f), Ui.dp(host, 8f));
        go.setBackground(Ui.ripple(Ui.roundRect(granted ? 0x33FFFFFF : accent, Math.max(1, Ui.dp(host, 0.5f)), granted ? Ui.HAIRLINE : 0, Ui.dpf(host, 20f)), 0x33FFFFFF));
        final boolean grantedNow = granted;
        go.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Ui.haptic(v, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                if (extraRequest != null && !grantedNow) extraRequest.run();
                else host.openIntentChain(intents);
            }
        });
        Ui.pressable(go, 0.95f);
        actions.addView(go, new LinearLayout.LayoutParams(-2, -2));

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
        col.addView(actions, alp);

        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
        clp.bottomMargin = Ui.dp(host, 8f);
        list.addView(col, clp);
    }
}
