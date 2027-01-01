package com.yejun.glasslauncher;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Loads every launchable installed app (offline, PackageManager only). */
public final class AppRepository {
    private AppRepository() { }

    public static List<AppEntry> load(Context ctx) {
        List<AppEntry> out = new ArrayList<>();
        try {
            PackageManager pm = ctx.getPackageManager();
            Intent main = new Intent(Intent.ACTION_MAIN, null);
            main.addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> ris = pm.queryIntentActivities(main, 0);
            String self = ctx.getPackageName();
            Set<String> seen = new HashSet<>();
            for (ResolveInfo ri : ris) {
                ActivityInfo ai = ri.activityInfo;
                if (ai == null) continue;
                String pkg = ai.packageName;
                if (pkg == null || pkg.equals(self)) continue;
                if (!seen.add(pkg)) continue;
                CharSequence cs = ri.loadLabel(pm);
                String label = cs == null ? pkg : cs.toString().trim();
                if (label.isEmpty()) label = pkg;
                Drawable icon = null;
                try { icon = ri.loadIcon(pm); } catch (Throwable ignored) { }
                out.add(new AppEntry(pkg, label, icon, LauncherLogic.categorize(pkg, label)));
            }
        } catch (Throwable ignored) { }
        final Collator ko = Collator.getInstance(Locale.KOREAN);
        Collections.sort(out, new Comparator<AppEntry>() {
            @Override
            public int compare(AppEntry a, AppEntry b) {
                int c = ko.compare(a.label, b.label);
                return c != 0 ? c : a.packageName.compareTo(b.packageName);
            }
        });
        return out;
    }
}
