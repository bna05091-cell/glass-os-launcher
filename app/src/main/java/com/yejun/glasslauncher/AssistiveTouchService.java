package com.yejun.glasslauncher;

import android.accessibilityservice.AccessibilityService;
import android.animation.ValueAnimator;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * iOS AssistiveTouch style floating frozen-glass button (editor toggle, default OFF).
 *
 * - Draggable translucent glass circle that snaps to the nearest screen edge on release
 * - Fades to 42% after ~3 seconds of inactivity and brightens on touch
 * - Tap opens a 3×3 glass menu: Home / Recents / Back · Control Center / Lock / Notifications ·
 *   Spotlight / App Library / Sound mode
 * - Uses SYSTEM_ALERT_WINDOW (already required for the lock screen) and the optional
 *   GlassAccessibilityService for real system actions (Back / Home / Recents / Notifications /
 *   Lock screen); when accessibility is not enabled those items gently open its settings.
 */
public class AssistiveTouchService extends Service {

    public static final String ACTION_HOME = "com.yejun.glasslauncher.action.AT_HOME";
    public static final String ACTION_CONTROL_CENTER = "com.yejun.glasslauncher.action.AT_CONTROL_CENTER";
    public static final String ACTION_LOCK = "com.yejun.glasslauncher.action.AT_LOCK";
    public static final String ACTION_SPOTLIGHT = "com.yejun.glasslauncher.action.AT_SPOTLIGHT";
    public static final String ACTION_LIBRARY = "com.yejun.glasslauncher.action.AT_LIBRARY";
    private static final String ACTION_STOP = "com.yejun.glasslauncher.action.AT_STOP";
    private static final String CHANNEL_ID = "glassos_assistive_touch";
    private static final int NOTIF_ID = 4310;

    private static volatile boolean running = false;
    private boolean foregroundStarted = false;

    private WindowManager wm;
    private View button;
    private FrameLayout menuWindow;
    private WindowManager.LayoutParams buttonLp;
    private ValueAnimator snapAnim;
    private int sizePx;
    private int touchSlop;
    private float downRawX, downRawY;
    private int downX, downY;
    private boolean dragging = false;
    private boolean moved = false;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private final Runnable dimRunnable = new Runnable() {
        @Override public void run() {
            try {
                if (button != null) button.animate().alpha(0.42f).setDuration(600).start();
            } catch (Throwable ignored) { }
        }
    };

    public static void start(Context ctx) {
        if (ctx == null) return;
        try {
            if (running) return; // already a foreground service — never re-issue startForegroundService
            if (!Settings.canDrawOverlays(ctx)) return;
            Intent i = new Intent(ctx, AssistiveTouchService.class);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ctx.startForegroundService(i);
            else ctx.startService(i);
        } catch (Throwable ignored) { }
    }

    public static void stop(Context ctx) {
        if (ctx == null) return;
        try {
            running = false;
            ctx.stopService(new Intent(ctx, AssistiveTouchService.class));
        } catch (Throwable ignored) { }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        running = true;
        try {
            sizePx = Ui.dp(this, 54f);
            touchSlop = ViewConfiguration.get(this).getScaledTouchSlop();
            wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
            createChannel();
            if (!startForegroundCompat()) {
                running = false;
                stopSelf();
                return;
            }
            addOverlay();
        } catch (Throwable t) {
            running = false;
            try { stopSelf(); } catch (Throwable ignored) { }
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        try {
            if (intent != null && ACTION_STOP.equals(intent.getAction())) {
                new LauncherStore(this).setAssistiveTouch(false);
                stopForegroundCompat();
                stopSelf();
                return START_NOT_STICKY;
            }
            if (!foregroundStarted) {
                foregroundStarted = startForegroundCompat();
                if (!foregroundStarted) {
                    running = false;
                    stopSelf();
                    return START_NOT_STICKY;
                }
            } else {
                // re-assert foreground to satisfy the FGS start timeout contract
                startForegroundCompat();
            }
        } catch (Throwable ignored) { }
        return START_STICKY;
    }

    // ---------------------------------------------------------------- foreground notification

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null || nm.getNotificationChannel(CHANNEL_ID) != null) return;
            NotificationChannel ch = new NotificationChannel(CHANNEL_ID, getString(R.string.assistive_channel), NotificationManager.IMPORTANCE_MIN);
            ch.setDescription(getString(R.string.assistive_channel_desc));
            ch.setShowBadge(false);
            ch.enableLights(false);
            ch.enableVibration(false);
            ch.setSound(null, null);
            nm.createNotificationChannel(ch);
        }
    }

    private boolean startForegroundCompat() {
        Notification n;
        try { n = buildNotification(); } catch (Throwable t) { return false; }
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            } else {
                startForeground(NOTIF_ID, n);
            }
            return true;
        } catch (Throwable t) {
            try {
                startForeground(NOTIF_ID, n);
                return true;
            } catch (Throwable t2) {
                return false;
            }
        }
    }

    private void stopForegroundCompat() {
        try { stopForeground(true); } catch (Throwable ignored) { }
        foregroundStarted = false;
    }

    private Notification buildNotification() {
        Intent open = new Intent(this, MainActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent content = PendingIntent.getActivity(this, 11, open, pendingFlags());

        Intent stop = new Intent(this, AssistiveTouchService.class).setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(this, 12, stop, pendingFlags());

        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) b = new Notification.Builder(this, CHANNEL_ID);
        else b = new Notification.Builder(this);

        b.setSmallIcon(R.drawable.ic_stat_glass)
                .setContentTitle(getString(R.string.assistive_notif_title))
                .setContentText(getString(R.string.assistive_notif_text))
                .setContentIntent(content)
                .setOngoing(true)
                .setShowWhen(false)
                .setPriority(Notification.PRIORITY_MIN)
                .setCategory(Notification.CATEGORY_SERVICE)
                .addAction(new Notification.Action.Builder(
                        android.R.drawable.ic_menu_close_clear_cancel,
                        getString(R.string.assistive_notif_stop), stopPi).build());
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        return b.build();
    }

    private int pendingFlags() {
        int f = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) f |= PendingIntent.FLAG_IMMUTABLE;
        return f;
    }

    // ---------------------------------------------------------------- floating button

    /**
     * iOS AssistiveTouch look: a translucent light glass disc with a soft inner ring and a centre
     * dot, hairline edge. Drawn with GradientDrawables so no bitmap asset is needed.
     */
    private View buildButton() {
        FrameLayout holder = new FrameLayout(this);
        View disc = new View(this);
        GradientDrawable outer = new GradientDrawable();
        outer.setShape(GradientDrawable.OVAL);
        outer.setColor(0xD9F2F2F7);
        outer.setStroke(Math.max(1, Ui.dp(this, 0.5f)), 0x33000000);
        disc.setBackground(outer);
        disc.setElevation(Ui.dpf(this, 8f));
        holder.addView(disc, new FrameLayout.LayoutParams(sizePx, sizePx));

        View ring = new View(this);
        GradientDrawable ringBg = new GradientDrawable();
        ringBg.setShape(GradientDrawable.OVAL);
        ringBg.setColor(0x00000000);
        ringBg.setStroke(Math.max(1, Ui.dp(this, 2f)), 0x991C1C1E);
        ring.setBackground(ringBg);
        int ringSize = Math.round(sizePx * 0.52f);
        FrameLayout.LayoutParams rlp = new FrameLayout.LayoutParams(ringSize, ringSize, Gravity.CENTER);
        holder.addView(ring, rlp);

        View dot = new View(this);
        GradientDrawable dotBg = new GradientDrawable();
        dotBg.setShape(GradientDrawable.OVAL);
        dotBg.setColor(0x991C1C1E);
        dot.setBackground(dotBg);
        int dotSize = Math.round(sizePx * 0.20f);
        holder.addView(dot, new FrameLayout.LayoutParams(dotSize, dotSize, Gravity.CENTER));
        return holder;
    }

    private WindowManager.LayoutParams newOverlayLp(int w, int h) {
        int type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(w, h, type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        return lp;
    }

    private void addOverlay() {
        int screenW = getResources().getDisplayMetrics().widthPixels;
        button = buildButton();
        buttonLp = newOverlayLp(sizePx, sizePx);
        buttonLp.x = screenW - sizePx - Ui.dp(this, 6f);
        buttonLp.y = Math.round(getResources().getDisplayMetrics().heightPixels * 0.56f);
        button.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent ev) {
                int action = ev.getActionMasked();
                switch (action) {
                    case MotionEvent.ACTION_DOWN:
                        handler.removeCallbacks(dimRunnable);
                        try { button.animate().cancel(); button.setAlpha(1f); } catch (Throwable ignored) { }
                        downRawX = ev.getRawX();
                        downRawY = ev.getRawY();
                        downX = buttonLp.x;
                        downY = buttonLp.y;
                        dragging = true;
                        moved = false;
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        if (!dragging) return true;
                        float dx = ev.getRawX() - downRawX;
                        float dy = ev.getRawY() - downRawY;
                        if (!moved && (Math.abs(dx) > touchSlop || Math.abs(dy) > touchSlop)) moved = true;
                        if (moved) {
                            int screenW = getResources().getDisplayMetrics().widthPixels;
                            int screenH = getResources().getDisplayMetrics().heightPixels;
                            buttonLp.x = LauncherLogic.clamp(downX + Math.round(dx), 0, Math.max(0, screenW - sizePx));
                            buttonLp.y = LauncherLogic.clamp(downY + Math.round(dy), Ui.dp(AssistiveTouchService.this, 8f),
                                    Math.max(0, screenH - sizePx - Ui.dp(AssistiveTouchService.this, 8f)));
                            try { wm.updateViewLayout(button, buttonLp); } catch (Throwable ignored) { }
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        dragging = false;
                        if (moved) {
                            snapToEdge();
                            scheduleDim();
                        } else if (action == MotionEvent.ACTION_UP) {
                            Ui.haptic(button, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                            toggleMenu();
                            scheduleDim();
                        } else {
                            scheduleDim();
                        }
                        return true;
                }
                return false;
            }
        });
        try {
            wm.addView(button, buttonLp);
            scheduleDim();
        } catch (Throwable t) {
            try { wm.removeView(button); } catch (Throwable ignored) { }
            button = null;
            running = false;
            stopSelf();
        }
    }

    private void snapToEdge() {
        try {
            int screenW = getResources().getDisplayMetrics().widthPixels;
            int margin = Ui.dp(this, 6f);
            int target = (buttonLp.x + sizePx / 2 < screenW / 2) ? margin : screenW - sizePx - margin;
            final int start = buttonLp.x;
            try { if (snapAnim != null) snapAnim.cancel(); } catch (Throwable ignored) { }
            ValueAnimator va = ValueAnimator.ofInt(start, target);
            snapAnim = va;
            va.setDuration(260);
            va.setInterpolator(new OvershootInterpolator(1.15f));
            va.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(ValueAnimator a) {
                    try {
                        buttonLp.x = (Integer) a.getAnimatedValue();
                        if (button != null) wm.updateViewLayout(button, buttonLp);
                    } catch (Throwable ignored) { }
                }
            });
            Ui.withHardwareLayer(button, 320);
            va.start();
        } catch (Throwable ignored) { }
    }

    private void scheduleDim() {
        handler.removeCallbacks(dimRunnable);
        handler.postDelayed(dimRunnable, 3000);
    }

    // ---------------------------------------------------------------- menu

    private void toggleMenu() {
        if (menuWindow != null) {
            hideMenu();
            return;
        }
        try {
            menuWindow = new FrameLayout(this);
            View scrim = new View(this);
            scrim.setBackgroundColor(0x59000000);
            scrim.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { hideMenu(); }
            });
            menuWindow.addView(scrim, new FrameLayout.LayoutParams(-1, -1));

            LinearLayout panel = new LinearLayout(this);
            panel.setOrientation(LinearLayout.VERTICAL);
            panel.setBackground(Ui.roundRect(0xF21C1C1E, Math.max(1, Ui.dp(this, 0.5f)), Ui.HAIRLINE, Ui.dpf(this, 26f)));
            panel.setPadding(Ui.dp(this, 10f), Ui.dp(this, 10f), Ui.dp(this, 10f), Ui.dp(this, 10f));

            panel.addView(buildMenuRow(
                    menuItem("홈", GlyphView.HOME, new Runnable() { @Override public void run() { doHome(); } }),
                    menuItem("최근 앱", GlyphView.APPS, new Runnable() { @Override public void run() { doGlobal(AccessibilityService.GLOBAL_ACTION_RECENTS, "recents"); } }),
                    menuItem("뒤로", GlyphView.CHEVRON_LEFT, new Runnable() { @Override public void run() { doGlobal(AccessibilityService.GLOBAL_ACTION_BACK, "back"); } })));
            panel.addView(buildMenuRow(
                    menuItem("제어 센터", GlyphView.SLIDERS, new Runnable() { @Override public void run() { sendLauncherAction(ACTION_CONTROL_CENTER); } }),
                    menuItem("잠금화면", GlyphView.LOCK, new Runnable() { @Override public void run() { doLock(); } }),
                    menuItem("알림", GlyphView.BELL, new Runnable() { @Override public void run() { doGlobal(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS, "notifications"); } })));
            panel.addView(buildMenuRow(
                    menuItem("스포트라이트", GlyphView.SEARCH, new Runnable() { @Override public void run() { sendLauncherAction(ACTION_SPOTLIGHT); } }),
                    menuItem("앱 보관함", GlyphView.LIBRARY, new Runnable() { @Override public void run() { sendLauncherAction(ACTION_LIBRARY); } }),
                    menuItem("소리 모드", GlyphView.VOLUME, new Runnable() { @Override public void run() { cycleSoundMode(); } })));

            int panelW = Ui.dp(this, 252f);
            int panelH = Ui.dp(this, 244f);
            int screenW = getResources().getDisplayMetrics().widthPixels;
            int screenH = getResources().getDisplayMetrics().heightPixels;
            int cx = buttonLp.x + sizePx / 2;
            int cy = buttonLp.y + sizePx / 2;
            int margin = Ui.dp(this, 10f);
            int px = LauncherLogic.clamp(cx - panelW / 2, margin, Math.max(margin, screenW - panelW - margin));
            int py = cy - panelH - Ui.dp(this, 14f);
            if (py < Ui.dp(this, 40f)) py = Math.min(screenH - panelH - margin, cy + Ui.dp(this, 14f));
            FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(panelW, panelH, Gravity.TOP | Gravity.START);
            plp.leftMargin = px;
            plp.topMargin = py;
            menuWindow.addView(panel, plp);

            WindowManager.LayoutParams mlp = newOverlayLp(
                    WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
            wm.addView(menuWindow, mlp);
            panel.setAlpha(0f);
            panel.setScaleX(0.86f);
            panel.setScaleY(0.86f);
            panel.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(260)
                    .setInterpolator(new OvershootInterpolator(1.1f)).withLayer().start();
            Ui.withHardwareLayer(panel, 340);
        } catch (Throwable t) {
            hideMenu();
        }
    }

    private View buildMenuRow(View... items) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (View v : items) row.addView(v, new LinearLayout.LayoutParams(0, Ui.dp(this, 74f), 1f));
        return row;
    }

    private View menuItem(String label, int glyph, final Runnable action) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER);
        FrameLayout circle = new FrameLayout(this);
        circle.setBackground(Ui.oval(0x26FFFFFF, Math.max(1, Ui.dp(this, 0.5f)), 0x1AFFFFFF));
        circle.addView(new GlyphView(this, glyph, 0xFFFFFFFF, 19f), new FrameLayout.LayoutParams(Ui.dp(this, 19f), Ui.dp(this, 19f), Gravity.CENTER));
        cell.addView(circle, new LinearLayout.LayoutParams(Ui.dp(this, 44f), Ui.dp(this, 44f)));
        TextView t = Ui.text(this, label, 10.5f, 0xD9FFFFFF, Ui.TF_MED);
        t.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Ui.dp(this, 6f);
        cell.addView(t, lp);
        cell.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Ui.haptic(v, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                hideMenu();
                try { action.run(); } catch (Throwable ignored) { }
            }
        });
        Ui.pressable(cell, 0.9f);
        return cell;
    }

    private void hideMenu() {
        if (menuWindow == null) return;
        try { wm.removeView(menuWindow); } catch (Throwable ignored) { }
        menuWindow = null;
    }

    // ---------------------------------------------------------------- actions

    private void sendLauncherAction(String action) {
        try {
            Intent i = new Intent(this, MainActivity.class);
            i.setAction(action);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            startActivity(i);
        } catch (Throwable ignored) { }
    }

    private void doHome() {
        if (GlassAccessibilityService.performGlobalActionSafe(AccessibilityService.GLOBAL_ACTION_HOME)) return;
        sendLauncherAction(ACTION_HOME);
    }

    private void doLock() {
        if (Build.VERSION.SDK_INT >= 28
                && GlassAccessibilityService.performGlobalActionSafe(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)) return;
        if (GlassAccessibilityService.isConnected()) {
            sendLauncherAction(ACTION_LOCK);
            return;
        }
        toast("화면 잠금은 접근성 서비스를 켜면 바로 실행돼요 — 설정으로 이동할게요");
        openAccessibilitySettings();
    }

    private void doGlobal(int globalAction, String what) {
        if (GlassAccessibilityService.performGlobalActionSafe(globalAction)) return;
        toast("'" + what + "' 동작은 접근성 서비스(GlasOS 시스템 제어)를 켜면 바로 실행돼요");
        openAccessibilitySettings();
    }

    private void openAccessibilitySettings() {
        try {
            Intent i = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable t) {
            sendLauncherAction(ACTION_HOME);
        }
    }

    private void cycleSoundMode() {
        try {
            AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return;
            int cur = am.getRingerMode();
            int next = cur == AudioManager.RINGER_MODE_NORMAL ? AudioManager.RINGER_MODE_VIBRATE
                    : (cur == AudioManager.RINGER_MODE_VIBRATE ? AudioManager.RINGER_MODE_SILENT : AudioManager.RINGER_MODE_NORMAL);
            am.setRingerMode(next);
            toast(next == AudioManager.RINGER_MODE_NORMAL ? "소리 모드" : (next == AudioManager.RINGER_MODE_VIBRATE ? "진동 모드" : "무음 모드"));
        } catch (Throwable t) {
            toast("소리 모드를 바꾸지 못했어요");
        }
    }

    private void toast(String msg) {
        try { Toast.makeText(this, msg, Toast.LENGTH_SHORT).show(); } catch (Throwable ignored) { }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        running = false;
        foregroundStarted = false;
        try { if (snapAnim != null) snapAnim.cancel(); } catch (Throwable ignored) { }
        snapAnim = null;
        handler.removeCallbacks(dimRunnable);
        hideMenu();
        try { if (button != null && wm != null) wm.removeView(button); } catch (Throwable ignored) { }
        button = null;
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}
