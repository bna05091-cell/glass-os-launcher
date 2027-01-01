package com.yejun.glasslauncher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;

/**
 * Decodes the rendered 1080×2400 wallpapers from res/drawable-nodpi down-sampled to the screen size
 * (saves memory, keeps GPU upload fast) and caches the last few. Also provides small thumbnails
 * for the editor's background picker. Never throws — returns null to fall back to gradients.
 */
public final class WallpaperLoader {
    private WallpaperLoader() { }

    private static final LruCache<Integer, Bitmap> CACHE = new LruCache<Integer, Bitmap>(4) {
        @Override protected int sizeOf(Integer key, Bitmap value) {
            return value == null ? 0 : value.getByteCount() / 1024;
        }
    };

    public static void clear() {
        try { CACHE.evictAll(); } catch (Throwable ignored) { }
    }

    /** Full screen wallpaper for {@code preset}, down-sampled so the largest side ≈ maxSide. */
    public static Bitmap loadWallpaper(Context ctx, int preset, int maxSide) {
        int res = ThemePresets.wallpaperRes(preset);
        Bitmap cached = null;
        try { cached = CACHE.get(res); } catch (Throwable ignored) { }
        if (cached != null && !cached.isRecycled()) return cached;
        Bitmap bmp = decode(ctx, res, Math.max(360, maxSide));
        if (bmp != null) {
            try { CACHE.put(res, bmp); } catch (Throwable ignored) { }
        }
        return bmp;
    }

    /** Small thumbnail (maxSide px) for the background picker grid. */
    public static Bitmap loadThumb(Context ctx, int preset, int maxSide) {
        return decode(ctx, ThemePresets.wallpaperRes(preset), Math.max(32, maxSide));
    }

    public static Bitmap decode(Context ctx, int resId, int maxSide) {
        if (ctx == null) return null;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeResource(ctx.getResources(), resId, bounds);
            int w = bounds.outWidth, h = bounds.outHeight;
            if (w <= 0 || h <= 0) return null;
            int sample = 1;
            int larger = Math.max(w, h);
            while (larger / (sample * 2) >= maxSide) sample *= 2;
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            return BitmapFactory.decodeResource(ctx.getResources(), resId, opts);
        } catch (Throwable t) {
            return null;
        }
    }
}
