package com.yejun.glasslauncher;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.media.AudioManager;
import android.os.Build;
import android.os.IBinder;
import android.os.SystemClock;

/**
 * Very light foreground service (silent, IMPORTANCE_MIN notification) that watches the screen
 * turning on with a runtime-registered receiver and raises {@link LockScreenActivity}.
 *
 * Default is ON ("선택 넣지 말고 무조건"). It skips when a call is in progress or when the lock
 * screen is already showing, and can be stopped gracefully from the Control Center or from the
 * notification's "잠금화면 끄기" action.
 */
public class LockScreenService extends Service {

    public static final String ACTION_STOP = "com.yejun.glasslauncher.action.STOP_LOCK_SERVICE";
    private static final String CHANNEL_ID = "glassos_lock_service";
    private static final int NOTIF_ID = 4201;

    private boolean screenOffSeen = false;
    private long lastLaunchAt = 0L;
    private BroadcastReceiver screenReceiver;

    public static void start(Context ctx) {
        try {
            Intent i = new Intent(ctx, LockScreenService.class);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ctx.startForegroundService(i);
            else ctx.startService(i);
        } catch (Throwable ignored) { }
    }

    public static void stop(Context ctx) {
        try {
            ctx.stopService(new Intent(ctx, LockScreenService.class));
        } catch (Throwable ignored) { }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        createChannel();
        startForegroundCompat(buildNotification());
        screenReceiver = new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                if (intent == null || intent.getAction() == null) return;
                String a = intent.getAction();
                if (Intent.ACTION_SCREEN_OFF.equals(a)) {
                    screenOffSeen = true;
                } else if (Intent.ACTION_SCREEN_ON.equals(a)) {
                    onScreenOn();
                }
            }
        };
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(screenReceiver, f, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(screenReceiver, f);
    }

    private void onScreenOn() {
        if (new LauncherStore(this).isLockServiceEnabled() == false) return;
        long now = SystemClock.elapsedRealtime();
        if (now - lastLaunchAt < 900) return;
        if (LockScreenActivity.showing) return;
        if (isInCall()) return;
        lastLaunchAt = now;
        try {
            Intent i = new Intent(this, LockScreenActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_SINGLE_TOP
                    | Intent.FLAG_ACTIVITY_NO_ANIMATION
                    | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS);
            startActivity(i);
        } catch (Throwable ignored) { }
    }

    private boolean isInCall() {
        try {
            AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            if (am != null) {
                int mode = am.getMode();
                if (mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION) return true;
            }
        } catch (Throwable ignored) { }
        try {
            android.telephony.TelephonyManager tm = (android.telephony.TelephonyManager) getSystemService(Context.TELEPHONY_SERVICE);
            if (tm != null && checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                int state = tm.getCallState();
                if (state != android.telephony.TelephonyManager.CALL_STATE_IDLE) return true;
            }
        } catch (Throwable ignored) { }
        return false;
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            if (nm.getNotificationChannel(CHANNEL_ID) != null) return;
            NotificationChannel ch = new NotificationChannel(CHANNEL_ID, getString(R.string.lock_notif_channel), NotificationManager.IMPORTANCE_MIN);
            ch.setDescription("화면을 켤 때 GlassOS 잠금화면을 띄우는 조용한 상주 알림");
            ch.setShowBadge(false);
            ch.enableLights(false);
            ch.enableVibration(false);
            ch.setSound(null, null);
            nm.createNotificationChannel(ch);
        }
    }

    private Notification buildNotification() {
        Intent openHome = new Intent(this, MainActivity.class);
        openHome.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent content = PendingIntent.getActivity(this, 1, openHome, pendingFlags());

        Intent stop = new Intent(this, LockScreenService.class).setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(this, 2, stop, pendingFlags());

        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) b = new Notification.Builder(this, CHANNEL_ID);
        else b = new Notification.Builder(this);

        b.setSmallIcon(R.drawable.ic_stat_glass)
                .setContentTitle(getString(R.string.lock_notif_title))
                .setContentText(getString(R.string.lock_notif_text))
                .setContentIntent(content)
                .setOngoing(true)
                .setShowWhen(false)
                .setPriority(Notification.PRIORITY_MIN)
                .setCategory(Notification.CATEGORY_SERVICE)
                .addAction(new Notification.Action.Builder(
                        android.R.drawable.ic_menu_close_clear_cancel,
                        getString(R.string.lock_notif_stop), stopPi).build());
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        return b.build();
    }

    private int pendingFlags() {
        int f = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) f |= PendingIntent.FLAG_IMMUTABLE;
        return f;
    }

    private void startForegroundCompat(Notification n) {
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            } else {
                startForeground(NOTIF_ID, n);
            }
        } catch (Throwable t) {
            // If the system refuses the FGS type, fall back to plain startForeground.
            try { startForeground(NOTIF_ID, n); } catch (Throwable ignored) { }
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            new LauncherStore(this).setLockServiceEnabled(false);
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (screenReceiver != null) {
            try { unregisterReceiver(screenReceiver); } catch (Throwable ignored) { }
        }
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}
