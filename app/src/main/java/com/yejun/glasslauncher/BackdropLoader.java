package com.yejun.glasslauncher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;

import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

/** Loads a gallery photo and produces a blur-strength-dependent soft version (pure bitmap math). */
public final class BackdropLoader {
    private BackdropLoader() { }

    private static final Map<String, Bitmap> SOURCE_CACHE = new HashMap<>();

    public static synchronized void clearCache() {
        SOURCE_CACHE.clear();
    }

    /** Decodes (and caches) the source photo down-sampled to at most ~1400px. */
    public static synchronized Bitmap loadSource(Context ctx, String uriStr) {
        if (uriStr == null || uriStr.isEmpty()) return null;
        Bitmap cached = SOURCE_CACHE.get(uriStr);
        if (cached != null && !cached.isRecycled()) return cached;
        Bitmap decoded = null;
        try {
            Uri uri = Uri.parse(uriStr);
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream in = ctx.getContentResolver().openInputStream(uri)) {
                BitmapFactory.decodeStream(in, null, bounds);
            }
            int maxDim = Math.max(bounds.outWidth, bounds.outHeight);
            int sample = 1;
            while (maxDim / sample > 1600) sample *= 2;
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            try (InputStream in = ctx.getContentResolver().openInputStream(uri)) {
                decoded = BitmapFactory.decodeStream(in, null, opts);
            }
        } catch (Throwable ignored) { }
        if (decoded != null) SOURCE_CACHE.put(uriStr, decoded);
        return decoded;
    }

    /**
     * Returns a blurry rendition of {@code source} matching {@code blurPercent} (0..100).
     * Implemented as downscale → filtered upscale (works on every API level, very fast).
     */
    public static Bitmap blurred(Bitmap source, int blurPercent) {
        if (source == null) return null;
        int b = LauncherLogic.clamp(blurPercent, 0, 100);
        if (b == 0) return source;
        int sw = source.getWidth(), sh = source.getHeight();
        float divisor = 1f + b * 0.42f;
        int lw = Math.max(8, Math.round(sw / divisor));
        int lh = Math.max(8, Math.round(sh / divisor));
        Bitmap small = Bitmap.createScaledBitmap(source, lw, lh, true);
        Bitmap out = Bitmap.createScaledBitmap(small, sw, sh, true);
        if (small != out) small.recycle();
        return out;
    }

    /** Loads + blurs in one call (call from a background thread). */
    public static Bitmap loadBlurred(Context ctx, String uriStr, int blurPercent) {
        Bitmap src = loadSource(ctx, uriStr);
        if (src == null) return null;
        try {
            return blurred(src, blurPercent);
        } catch (OutOfMemoryError e) {
            return src;
        }
    }
}
