package com.yejun.glasslauncher;

import android.app.Application;

/** Installs the crash reporter before any Activity/Service starts in this process. */
public class GlassApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        try { CrashReporter.install(this); } catch (Throwable ignored) { }
    }
}
