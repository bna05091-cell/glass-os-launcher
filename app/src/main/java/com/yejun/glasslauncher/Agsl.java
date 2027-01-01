package com.yejun.glasslauncher;

import android.content.Context;
import android.graphics.RuntimeShader;
import android.os.Build;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Android 13+ (API 33) GPU shader helper: loads AGSL sources from res/raw and compiles them with
 * {@link RuntimeShader}. On older devices every method simply returns null so callers fall back to
 * RenderEffect blur (API 31-32) or the high-resolution wallpaper + translucent glass (API 24-30).
 * Nothing here ever throws.
 */
public final class Agsl {
    private Agsl() { }

    public static boolean supported() {
        return Build.VERSION.SDK_INT >= 33;
    }

    public static RuntimeShader load(Context ctx, int rawRes) {
        if (!supported() || ctx == null) return null;
        try {
            InputStream in = ctx.getResources().openRawResource(rawRes);
            try {
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[2048];
                int n;
                while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
                String source = new String(bos.toByteArray(), StandardCharsets.UTF_8);
                return new RuntimeShader(source);
            } finally {
                try { in.close(); } catch (Throwable ignored) { }
            }
        } catch (Throwable t) {
            return null;
        }
    }
}
