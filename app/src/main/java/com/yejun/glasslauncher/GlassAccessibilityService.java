package com.yejun.glasslauncher;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.view.accessibility.AccessibilityEvent;

/**
 * Minimal accessibility service used ONLY to run global system actions requested by the user from
 * AssistiveTouch / Control Center: Back, Home, Recents, Notification shade, Lock screen.
 *
 * Privacy: canRetrieveWindowContent="false" and no window content, text or events are read,
 * stored or transmitted. The only thing this class does is call performGlobalAction().
 */
public class GlassAccessibilityService extends AccessibilityService {

    private static volatile GlassAccessibilityService instance;

    public static boolean isConnected() {
        return instance != null;
    }

    /** Runs a GLOBAL_ACTION_* (the int constants match AccessibilityService.GLOBAL_ACTION_*). */
    public static boolean performGlobalActionSafe(int action) {
        GlassAccessibilityService s = instance;
        if (s == null) return false;
        try {
            return s.performGlobalAction(action);
        } catch (Throwable t) {
            return false;
        }
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // Intentionally empty: this service never reads window content or events.
    }

    @Override
    public void onInterrupt() {
        // Intentionally empty.
    }

    @Override
    public boolean onUnbind(Intent intent) {
        instance = null;
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        instance = null;
        super.onDestroy();
    }
}
