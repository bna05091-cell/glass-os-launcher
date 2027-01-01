package com.yejun.glasslauncher;

import android.graphics.drawable.Drawable;

/** One installed launcher app. */
public final class AppEntry {
    public final String packageName;
    public final String label;
    public final Drawable icon;
    public final String category;

    public AppEntry(String packageName, String label, Drawable icon, String category) {
        this.packageName = packageName;
        this.label = label == null ? packageName : label;
        this.icon = icon;
        this.category = category == null ? LauncherLogic.CATEGORY_OTHER : category;
    }
}
