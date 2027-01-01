package com.yejun.glasslauncher;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** SharedPreferences + JSON persistence for config, app layout, drafts, undo history and recent apps. */
public final class LauncherStore {
    private static final String PREFS = "glass_os_prefs";
    private static final String KEY_CONFIG = "config";
    private static final String KEY_LAYOUT = "layout";
    private static final String KEY_DRAFT = "draft_config";
    private static final String KEY_UNDO = "undo_history";
    private static final String KEY_RECENT = "recent_apps";
    private static final String KEY_WELCOME = "welcome_done";
    private static final String KEY_ONBOARD_DONE = "onboarding_done";
    private static final String KEY_LOCK_ENABLED = "lock_service_enabled";
    private static final String KEY_BANNER_DISMISSED = "perm_banner_dismissed";
    private static final String KEY_ASSISTIVE = "assistive_touch_enabled";
    private static final String KEY_UNINSTALL_PENDING = "uninstall_pending_home_change";
    private static final int MAX_UNDO = 20;
    private static final int MAX_RECENT = 8;

    private final SharedPreferences sp;

    public LauncherStore(Context ctx) {
        this.sp = ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public SharedPreferences raw() { return sp; }

    // ---- config ----
    public LauncherConfig loadConfig() {
        String j = sp.getString(KEY_CONFIG, null);
        if (j == null) return LauncherConfig.defaults();
        return LauncherConfig.fromJson(j);
    }

    public void saveConfig(LauncherConfig c) {
        sp.edit().putString(KEY_CONFIG, c.toJson()).apply();
    }

    // ---- app layout (placement by package name) ----
    public AppLayout loadLayout() {
        String j = sp.getString(KEY_LAYOUT, null);
        if (j == null) return null;
        return AppLayout.fromJson(j);
    }

    public void saveLayout(AppLayout l) {
        if (l != null) sp.edit().putString(KEY_LAYOUT, l.toJson()).apply();
    }

    // ---- draft ----
    public String loadDraft() { return sp.getString(KEY_DRAFT, null); }
    public void saveDraft(String json) { sp.edit().putString(KEY_DRAFT, json).apply(); }
    public void clearDraft() { sp.edit().remove(KEY_DRAFT).apply(); }
    public boolean hasDraft() { return sp.contains(KEY_DRAFT); }

    // ---- undo history (persisted list of previous configs) ----
    public List<LauncherConfig> loadUndo() {
        List<LauncherConfig> out = new ArrayList<>();
        Object parsed = MiniJson.parse(sp.getString(KEY_UNDO, null));
        if (parsed instanceof List) {
            for (Object o : (List<?>) parsed) {
                if (o instanceof String) out.add(LauncherConfig.fromJson((String) o));
            }
        }
        return out;
    }

    public void saveUndo(List<LauncherConfig> stack) {
        List<String> arr = new ArrayList<>();
        if (stack != null) {
            int start = Math.max(0, stack.size() - MAX_UNDO);
            for (int i = start; i < stack.size(); i++) {
                if (stack.get(i) != null) arr.add(stack.get(i).toJson());
            }
        }
        sp.edit().putString(KEY_UNDO, MiniJson.stringify(arr)).apply();
    }

    // ---- recent apps ----
    public List<String> loadRecent() {
        List<String> out = new ArrayList<>();
        Object parsed = MiniJson.parse(sp.getString(KEY_RECENT, "[]"));
        if (parsed instanceof List) {
            for (Object o : (List<?>) parsed) {
                if (o instanceof String) out.add((String) o);
            }
        }
        return out;
    }

    public void saveRecent(List<String> recent) {
        List<String> arr = new ArrayList<>();
        if (recent != null) {
            for (int i = 0; i < recent.size() && i < MAX_RECENT; i++) arr.add(recent.get(i));
        }
        sp.edit().putString(KEY_RECENT, MiniJson.stringify(arr)).apply();
    }

    public void pushRecent(String pkg) {
        List<String> r = loadRecent();
        r.remove(pkg);
        r.add(0, pkg);
        while (r.size() > MAX_RECENT) r.remove(r.size() - 1);
        saveRecent(r);
    }

    // ---- flags ----
    public boolean isWelcomeDone() { return sp.getBoolean(KEY_WELCOME, false); }
    public void setWelcomeDone(boolean v) { sp.edit().putBoolean(KEY_WELCOME, v).apply(); }

    /** First-run onboarding finished (welcome closed or permission sheet completed). */
    public boolean isOnboardingDone() { return sp.getBoolean(KEY_ONBOARD_DONE, false); }
    public void setOnboardingDone(boolean v) { sp.edit().putBoolean(KEY_ONBOARD_DONE, v).apply(); }

    /** Lock screen on power-on is ON by default (사용자 지시: "선택 넣지 말고 무조건"). */
    public boolean isLockServiceEnabled() { return sp.getBoolean(KEY_LOCK_ENABLED, true); }
    public void setLockServiceEnabled(boolean v) { sp.edit().putBoolean(KEY_LOCK_ENABLED, v).apply(); }

    public boolean isPermBannerDismissed() { return sp.getBoolean(KEY_BANNER_DISMISSED, false); }
    public void setPermBannerDismissed(boolean v) { sp.edit().putBoolean(KEY_BANNER_DISMISSED, v).apply(); }

    /** AssistiveTouch floating button — OFF by default (editor toggle). */
    public boolean isAssistiveTouchEnabled() { return sp.getBoolean(KEY_ASSISTIVE, false); }
    public void setAssistiveTouch(boolean v) { sp.edit().putBoolean(KEY_ASSISTIVE, v).apply(); }

    /**
     * v1.1.6: the user picked [기본 홈 바꾸기] in the self-uninstall flow — once the default home
     * app has changed away from GlassOS the delete confirmation continues (survives process death).
     */
    public boolean isUninstallPendingHomeChange() { return sp.getBoolean(KEY_UNINSTALL_PENDING, false); }
    public void setUninstallPendingHomeChange(boolean v) { sp.edit().putBoolean(KEY_UNINSTALL_PENDING, v).apply(); }

    public int undoLimit() { return MAX_UNDO; }

    public Map<String, String> debugDump() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put(KEY_CONFIG, sp.getString(KEY_CONFIG, ""));
        m.put(KEY_LAYOUT, sp.getString(KEY_LAYOUT, ""));
        return m;
    }
}
