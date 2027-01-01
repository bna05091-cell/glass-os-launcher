package com.yejun.glasslauncher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

/**
 * Frozen-glass backdrop: a rendered 1080×2400 Apple-style wallpaper (or gallery photo) with soft
 * light bloom, a live GPU aurora ribbon on Android 13+ (AGSL RuntimeShader, ~24fps, GPU
 * accelerated) and a gentle vignette to add depth.
 *
 * Also supports "slice" mode: it draws the portion of the full-screen backdrop that lies underneath
 * a glass view (offset/fullW/fullH), so a {@link GlassView} can GPU-process that slice for real
 * frosted / liquid glass on Android 12+.
 */
public final class BackdropView extends View {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint auroraPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private int preset = 0;
    private Bitmap photo;
    private Bitmap wallpaper;
    private boolean sliceMode = false;
    private int sliceX, sliceY, fullW, fullH;
    private boolean showVignette = true;
    private boolean dimPhoto = true;

    // cached shaders
    private int cW, cH, cPreset;
    private Bitmap cPhoto, cWallpaper;
    private Shader bgShader;
    private Shader photoShader;
    private Shader wallpaperShader;
    private final Matrix photoMatrix = new Matrix();
    private final Matrix wallpaperMatrix = new Matrix();
    private Shader vignetteShader;

    // GPU aurora flow (API 33+)
    private RuntimeShader auroraShader;
    private float auroraTime = 0f;
    private boolean auroraTicking = false;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable auroraTick = new Runnable() {
        @Override public void run() {
            if (!auroraTicking) return;
            try {
                auroraTime += 0.042f;
                if (isAttachedToWindow() && isShown()) invalidate();
            } catch (Throwable ignored) { }
            try { handler.postDelayed(this, 42); } catch (Throwable ignored) { }
        }
    };

    public BackdropView(Context c) {
        super(c);
        paint.setDither(true);
        bitmapPaint.setDither(true);
        if (Build.VERSION.SDK_INT >= 33) {
            try { auroraShader = Agsl.load(c, R.raw.aurora_flow); } catch (Throwable ignored) { }
        }
    }

    public void setPreset(int preset) {
        int p = LauncherLogic.clamp(preset, 0, ThemePresets.BG_COLORS.length - 1);
        if (this.preset != p) {
            this.preset = p;
            invalidateShaders();
        }
        invalidate();
    }

    public void setPhoto(Bitmap bmp) {
        if (this.photo != bmp) {
            this.photo = bmp;
            invalidateShaders();
        }
        invalidate();
    }

    /** High-resolution rendered wallpaper for the current preset. */
    public void setWallpaper(Bitmap bmp) {
        if (this.wallpaper != bmp) {
            this.wallpaper = bmp;
            invalidateShaders();
        }
        invalidate();
    }

    public void setShowVignette(boolean v) { showVignette = v; invalidate(); }

    public void setDimPhoto(boolean v) { dimPhoto = v; invalidate(); }

    /** Makes this view draw only the rectangle under a glass surface (coordinates in screen px). */
    public void setSlice(int x, int y, int fullWidth, int fullHeight) {
        if (sliceX != x || sliceY != y || fullW != fullWidth || fullH != fullHeight) {
            sliceX = x;
            sliceY = y;
            fullW = fullWidth;
            fullH = fullHeight;
            invalidate();
        }
    }

    public void setSliceMode(boolean slice) { sliceMode = slice; invalidate(); }

    public void copyLookFrom(BackdropView other) {
        if (other == null) return;
        this.preset = other.preset;
        this.photo = other.photo;
        this.wallpaper = other.wallpaper;
        invalidateShaders();
        invalidate();
    }

    private void invalidateShaders() {
        cW = -1;
        bgShader = null;
        photoShader = null;
        wallpaperShader = null;
    }

    /**
     * A plain View returns the full AT_MOST spec from getDefaultSize(), which made every
     * WRAP_CONTENT GlassView (its slice child is MATCH_PARENT) inflate to the whole screen —
     * the giant white capsule on the lock screen in v1.1.1. Only accept an EXACT spec here;
     * in wrap-content situations the slice contributes 0 and GlassView sizes itself from its
     * real content, then lays the slice out to fill in GlassView.onLayout().
     */
    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.EXACTLY
                ? MeasureSpec.getSize(widthMeasureSpec) : 0;
        int h = MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY
                ? MeasureSpec.getSize(heightMeasureSpec) : 0;
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (auroraShader != null && !auroraTicking) {
            auroraTicking = true;
            handler.postDelayed(auroraTick, 60);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        auroraTicking = false;
        handler.removeCallbacks(auroraTick);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        invalidateShaders();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        int fw = sliceMode ? Math.max(1, fullW) : w;
        int fh = sliceMode ? Math.max(1, fullH) : h;
        if (cW != fw || cH != fh || cPreset != preset || cPhoto != photo || cWallpaper != wallpaper || bgShader == null) {
            buildShaders(fw, fh);
        }

        canvas.save();
        if (sliceMode) canvas.translate(-sliceX, -sliceY);

        // base gradient (instant first paint / fallback)
        canvas.drawRect(0, 0, fw, fh, paint);

        // rendered wallpaper (center-crop), unless a personal photo is set
        if (photoShader == null && wallpaperShader != null) {
            bitmapPaint.setShader(wallpaperShader);
            canvas.drawRect(0, 0, fw, fh, bitmapPaint);
        }

        // aurora light bloom glows for the gradient fallback (kept subtle over photos)
        if (wallpaperShader == null || photoShader != null) {
            int[][] glows = ThemePresets.GLOWS[preset];
            for (int[] g : glows) {
                float cx = fw * g[0] / 1000f;
                float cy = fh * g[1] / 1000f;
                float r = Math.max(fw, fh) * g[2] / 1000f * 1.15f;
                int col = g[3];
                RadialGradient rg = new RadialGradient(cx, cy, r, col, col & 0x00FFFFFF, Shader.TileMode.CLAMP);
                glowPaint.setShader(rg);
                canvas.drawRect(0, 0, fw, fh, glowPaint);
            }
        }

        // personal photo (center-crop) when chosen
        if (photoShader != null) {
            bitmapPaint.setShader(photoShader);
            canvas.drawRect(0, 0, fw, fh, bitmapPaint);
            if (dimPhoto) {
                canvas.drawColor(sliceMode ? 0x26000000 : 0x40000000);
            }
        }

        // live GPU aurora ribbon (Android 13+ AGSL) — soft flowing light
        if (auroraShader != null) {
            try {
                auroraShader.setFloatUniform("resolution", (float) fw, (float) fh);
                auroraShader.setFloatUniform("time", auroraTime);
                int[][] glows = ThemePresets.GLOWS[preset];
                int a = glows[0][3];
                int b = glows[1][3];
                auroraShader.setColorUniform("colorA", a | 0xFF000000);
                auroraShader.setColorUniform("colorB", b | 0xFF000000);
                auroraShader.setFloatUniform("intensity", photoShader != null ? 0.10f : 0.16f);
                auroraPaint.setShader(auroraShader);
                canvas.drawRect(0, 0, fw, fh, auroraPaint);
            } catch (Throwable ignored) { }
        }

        if (!sliceMode && showVignette && vignetteShader != null) {
            glowPaint.setShader(vignetteShader);
            canvas.drawRect(0, 0, fw, fh, glowPaint);
        }
        canvas.restore();
    }

    private void buildShaders(int fw, int fh) {
        cW = fw;
        cH = fh;
        cPreset = preset;
        cPhoto = photo;
        cWallpaper = wallpaper;
        int p = LauncherLogic.clamp(preset, 0, ThemePresets.BG_COLORS.length - 1);
        bgShader = new LinearGradient(0, 0, fw * 0.42f, fh, ThemePresets.BG_COLORS[p], ThemePresets.BG_STOPS[p], Shader.TileMode.CLAMP);
        paint.setShader(bgShader);

        if (wallpaper != null && wallpaper.getWidth() > 0 && wallpaper.getHeight() > 0) {
            BitmapShader bs = new BitmapShader(wallpaper, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            float scale = Math.max(fw / (float) wallpaper.getWidth(), fh / (float) wallpaper.getHeight());
            float dx = (fw - wallpaper.getWidth() * scale) / 2f;
            float dy = (fh - wallpaper.getHeight() * scale) / 2f;
            wallpaperMatrix.reset();
            wallpaperMatrix.setScale(scale, scale);
            wallpaperMatrix.postTranslate(dx, dy);
            bs.setLocalMatrix(wallpaperMatrix);
            wallpaperShader = bs;
        } else {
            wallpaperShader = null;
        }

        if (photo != null && photo.getWidth() > 0 && photo.getHeight() > 0) {
            BitmapShader bs = new BitmapShader(photo, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            float scale = Math.max(fw / (float) photo.getWidth(), fh / (float) photo.getHeight());
            float dx = (fw - photo.getWidth() * scale) / 2f;
            float dy = (fh - photo.getHeight() * scale) / 2f;
            photoMatrix.reset();
            photoMatrix.setScale(scale, scale);
            photoMatrix.postTranslate(dx, dy);
            bs.setLocalMatrix(photoMatrix);
            photoShader = bs;
        } else {
            photoShader = null;
        }

        // vignette: transparent centre → soft dark edges
        float vr = Math.max(fw, fh) * 0.78f;
        vignetteShader = new RadialGradient(fw / 2f, fh * 0.46f, vr,
                new int[]{0x00000000, 0x00000000, 0x4D000000},
                new float[]{0f, 0.62f, 1f}, Shader.TileMode.CLAMP);
    }
}
