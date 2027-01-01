package com.yejun.glasslauncher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Restarts the lock screen service after reboot / app update (default ON). */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null) return;
        try {
            LauncherStore store = new LauncherStore(context);
            if (store.isLockServiceEnabled()) LockScreenService.start(context);
        } catch (Throwable ignored) { }
    }
}
