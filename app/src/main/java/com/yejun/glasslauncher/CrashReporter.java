package com.yejun.glasslauncher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.os.Build;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Last-resort crash recorder. When anything in the launcher throws an uncaught exception the
 * message, top stack frames and device/version details are written synchronously to a small file
 * in the app's private storage. On the next launch MainActivity shows the report in a liquid-glass
 * dialog with a [복사] button so 예준님 can paste it back in one tap.
 *
 * Everything here is wrapped in try/catch: a crash reporter must never crash.
 */
public final class CrashReporter implements Thread.UncaughtExceptionHandler {

    private static final String FILE_NAME = "last_crash.txt";
    private static final int MAX_CHARS = 6000;
    private static volatile boolean installed = false;
    private static Thread.UncaughtExceptionHandler previous;
    private static Context appCtx;

    private CrashReporter(Context ctx) {
        appCtx = ctx;
    }

    public static void install(Context ctx) {
        if (installed || ctx == null) return;
        installed = true;
        Context app = ctx.getApplicationContext() != null ? ctx.getApplicationContext() : ctx;
        appCtx = app;
        previous = Thread.getDefaultUncaughtExceptionHandler();
        if (previous instanceof CrashReporter) return;
        Thread.setDefaultUncaughtExceptionHandler(new CrashReporter(app));
    }

    @Override
    public void uncaughtException(Thread thread, Throwable ex) {
        try {
            save(appCtx, thread, ex);
        } catch (Throwable ignored) { }
        // Hand over to the platform so the process still terminates cleanly.
        try {
            if (previous != null && previous != this) {
                previous.uncaughtException(thread, ex);
                return;
            }
        } catch (Throwable ignored) { }
        try {
            android.os.Process.killProcess(android.os.Process.myPid());
        } catch (Throwable ignored) { }
        try { System.exit(10); } catch (Throwable ignored) { }
    }

    private static File file(Context ctx) {
        Context app = ctx.getApplicationContext() != null ? ctx.getApplicationContext() : ctx;
        return new File(app.getFilesDir(), FILE_NAME);
    }

    /** Records a caught-but-serious error so it still shows up in the next report dialog. */
    public static void record(Context ctx, String where, Throwable error) {
        if (ctx == null) return;
        try {
            String detail = where + "\n" + describe(error);
            writeText(ctx, detail);
        } catch (Throwable ignored) { }
    }

    private static void save(Context ctx, Thread thread, Throwable ex) {
        if (ctx == null) return;
        StringBuilder sb = new StringBuilder();
        sb.append("GlassOS 런처 오류 보고서\n");
        sb.append("시간: ").append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.KOREA).format(new Date())).append('\n');
        sb.append("기기: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                .append(" · Android ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(")\n");
        sb.append("앱 버전: ").append(versionName(ctx)).append("\n");
        sb.append("스레드: ").append(thread == null ? "?" : thread.getName()).append('\n');
        sb.append("---\n");
        sb.append(describe(ex));
        writeText(ctx, sb.toString());
    }

    private static String describe(Throwable ex) {
        if (ex == null) return "(알 수 없는 오류)";
        StringWriter sw = new StringWriter();
        try {
            ex.printStackTrace(new PrintWriter(sw));
        } catch (Throwable ignored) { }
        String trace = sw.toString();
        if (trace.length() > MAX_CHARS) trace = trace.substring(0, MAX_CHARS) + "\n… (이하 생략)";
        return trace;
    }

    private static String versionName(Context ctx) {
        try {
            return ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).versionName;
        } catch (Throwable t) {
            return "?";
        }
    }

    private static void writeText(Context ctx, String text) {
        try {
            FileOutputStream out = new FileOutputStream(file(ctx));
            try {
                out.write(text.getBytes(StandardCharsets.UTF_8));
                out.flush();
            } finally {
                try { out.close(); } catch (Throwable ignored) { }
            }
        } catch (Throwable ignored) { }
    }

    public static boolean hasReport(Context ctx) {
        try {
            File f = file(ctx);
            return f != null && f.exists() && f.length() > 0;
        } catch (Throwable t) {
            return false;
        }
    }

    public static String readReport(Context ctx) {
        try {
            File f = file(ctx);
            if (f == null || !f.exists()) return "";
            FileInputStream in = new FileInputStream(f);
            try {
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
                return new String(bos.toByteArray(), StandardCharsets.UTF_8);
            } finally {
                try { in.close(); } catch (Throwable ignored) { }
            }
        } catch (Throwable t) {
            return "";
        }
    }

    public static void clearReport(Context ctx) {
        try {
            File f = file(ctx);
            if (f != null && f.exists()) f.delete();
        } catch (Throwable ignored) { }
    }

    /** Shows the last crash report (if any) with a one-tap copy button. Returns true if shown. */
    public static boolean showDialogIfAny(final Activity activity) {
        if (activity == null || activity.isFinishing()) return false;
        final String report = readReport(activity);
        if (report == null || report.trim().isEmpty()) return false;
        try {
            new AlertDialog.Builder(activity, R.style.GlassAlert)
                    .setTitle("지난번에 앱이 비정상 종료되었어요")
                    .setMessage(report)
                    .setPositiveButton("복사", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface d, int w) {
                            copy(activity, report);
                            clearReport(activity);
                        }
                    })
                    .setNeutralButton("닫기", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface d, int w) {
                            clearReport(activity);
                        }
                    })
                    .setOnCancelListener(new DialogInterface.OnCancelListener() {
                        @Override public void onCancel(DialogInterface d) { clearReport(activity); }
                    })
                    .show();
            return true;
        } catch (Throwable t) {
            clearReport(activity);
            return false;
        }
    }

    public static void copy(Context ctx, String text) {
        try {
            ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("GlassOS crash", text == null ? "" : text));
                if (ctx instanceof MainActivity) ((MainActivity) ctx).showToast("오류 내용을 복사했어요");
            }
        } catch (Throwable ignored) { }
    }
}
