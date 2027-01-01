package com.yejun.glasslauncher;

import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * In-memory notification badge counts per package plus a tiny listener list the home screen uses
 * to refresh badge views without rebuilding the whole grid. Updated by {@link BadgeNotificationListener}.
 */
public final class BadgeStore {
    private BadgeStore() { }

    private static final Map<String, Integer> COUNTS = new HashMap<>();
    private static final List<Runnable> LISTENERS = new ArrayList<>();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    public static synchronized void setCounts(Map<String, Integer> counts) {
        COUNTS.clear();
        if (counts != null) {
            for (Map.Entry<String, Integer> e : counts.entrySet()) {
                if (e.getKey() != null && e.getValue() != null && e.getValue() > 0) {
                    COUNTS.put(e.getKey(), e.getValue());
                }
            }
        }
        notifyListeners();
    }

    public static synchronized void clear() {
        COUNTS.clear();
        notifyListeners();
    }

    public static synchronized int get(String pkg) {
        if (pkg == null) return 0;
        Integer c = COUNTS.get(pkg);
        return c == null ? 0 : c;
    }

    /** Badge text for one app: "" / "n" / "99+". */
    public static String badgeText(String pkg) {
        return BadgeLogic.formatBadge(get(pkg));
    }

    /** Badge text for a folder = sum of its apps' badges, formatted iOS style. */
    public static String folderBadgeText(List<String> pkgs) {
        if (pkgs == null) return "";
        int total = 0;
        synchronized (BadgeStore.class) {
            total = BadgeLogic.sum(pkgs, COUNTS);
        }
        return BadgeLogic.formatBadge(total);
    }

    public static synchronized void addListener(Runnable r) {
        if (r != null && !LISTENERS.contains(r)) LISTENERS.add(r);
    }

    public static synchronized void removeListener(Runnable r) {
        LISTENERS.remove(r);
    }

    private static void notifyListeners() {
        final List<Runnable> copy;
        synchronized (BadgeStore.class) {
            copy = new ArrayList<>(LISTENERS);
        }
        if (copy.isEmpty()) return;
        MAIN.post(new Runnable() {
            @Override public void run() {
                for (Runnable r : copy) {
                    try { r.run(); } catch (Throwable ignored) { }
                }
            }
        });
    }

    /** True when the user has granted Notification access to our listener service. */
    public static boolean isListenerEnabled(Context ctx) {
        if (ctx == null) return false;
        try {
            if (Build.VERSION.SDK_INT >= 27) {
                NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
                if (nm != null) {
                    ComponentName cn = new ComponentName(ctx, BadgeNotificationListener.class);
                    return nm.isNotificationListenerAccessGranted(cn);
                }
            }
        } catch (Throwable ignored) { }
        try {
            ContentResolver cr = ctx.getContentResolver();
            String flat = Settings.Secure.getString(cr, "enabled_notification_listeners");
            if (flat == null) return false;
            String full = ctx.getPackageName() + "/" + BadgeNotificationListener.class.getName();
            return flat.contains(full) || flat.contains(ctx.getPackageName() + "/" + BadgeNotificationListener.class.getName());
        } catch (Throwable ignored) {
            return false;
        }
    }
}
