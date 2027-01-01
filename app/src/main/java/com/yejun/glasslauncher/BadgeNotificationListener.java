package com.yejun.glasslauncher;

import android.app.Notification;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Reads only the package names of the device's active notifications to drive iOS-style red badges
 * on home / dock / folder / App Library icons. Notification text, title, content and extras are
 * never read, stored, or sent anywhere (the app has zero network code).
 */
public class BadgeNotificationListener extends NotificationListenerService {

    @Override
    public void onListenerConnected() {
        super.onListenerConnected();
        refresh();
    }

    @Override
    public void onListenerDisconnected() {
        super.onListenerDisconnected();
        BadgeStore.clear();
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        refresh();
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        refresh();
    }

    private void refresh() {
        try {
            StatusBarNotification[] active = getActiveNotifications();
            if (active == null) {
                BadgeStore.clear();
                return;
            }
            String self;
            try { self = getPackageName(); } catch (Throwable t) { self = "com.yejun.glasslauncher"; }
            List<String> names = new ArrayList<>();
            List<Boolean> excluded = new ArrayList<>();
            for (StatusBarNotification sbn : active) {
                if (sbn == null) continue;
                names.add(sbn.getPackageName());
                boolean skip = false;
                try {
                    Notification n = sbn.getNotification();
                    if (n != null) {
                        if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) skip = true;
                        if ((n.flags & Notification.FLAG_ONGOING_EVENT) != 0) skip = true;
                    }
                    if (sbn.isOngoing()) skip = true;
                } catch (Throwable ignored) { }
                excluded.add(skip);
            }
            Map<String, Integer> counts = BadgeLogic.tallyBadges(names, excluded, self);
            BadgeStore.setCounts(counts);
        } catch (Throwable ignored) {
            // Listener can be called before binding / after revocation — just skip safely.
        }
    }
}
