package com.yejun.glasslauncher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

/**
 * Liquid-glass backdrop: a high quality aurora gradient preset (or a gallery photo) with soft
 * radial glows and subtle vignette. Also supports "slice" mode: it draws the portion of the
 * full-screen backdrop that lies underneath a glass view (offset/fullW/fullH), so a
 * {@link GlassView} can GPU-blur that slice for real frosted glass on Android 12+.
 */
public final class BackdropView extends View {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint starPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private int preset = 0;
    private Bitmap photo;
    private boolean sliceMode = false;
    private int sliceX, sliceY, fullW, fullH;
    private boolean showVignette = true;
    private boolean dimPhoto = true;

    // cached shaders
    private int cW, cH, cPreset;
    private Bitmap cPhoto;
    private Shader bgShader;
    private Shader photoShader;
    private final Matrix photoMatrix = new Matrix();
    private Shader vignetteShader;

    public BackdropView(Context c) {
        super(c);
        paint.setDither(true);
        starPaint.setColor(0xFFFFFFFF);
    }

    public void setPreset(int preset) {
        if (this.preset != preset) {
            this.preset = LauncherLogic.clamp(preset, 0, ThemePresets.BG_COLORS.length - 1);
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
        invalidateShaders();
        invalidate();
    }

    private void invalidateShaders() {
        cW = -1;
        bgShader = null;
        photoShader = null;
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
        if (cW != fw || cH != fh || cPreset != preset || cPhoto != photo || bgShader == null) {
            buildShaders(fw, fh);
        }

        canvas.save();
        if (sliceMode) canvas.translate(-sliceX, -sliceY);
        // base gradient
        canvas.drawRect(0, 0, fw, fh, paint);

        // photo (center-crop) when chosen
        if (photoShader != null) {
            Paint pp = new Paint(Paint.ANTI_ALIAS_FLAG);
            pp.setShader(photoShader);
            canvas.drawRect(0, 0, fw, fh, pp);
            if (dimPhoto) {
                int scrim = sliceMode ? 0x26000000 : 0x40000000;
                canvas.drawColor(scrim);
            }
        }

        // aurora glow blobs
        int[][] glows = ThemePresets.GLOWS[preset];
        for (int[] g : glows) {
            float cx = fw * g[0] / 1000f;
            float cy = fh * g[1] / 1000f;
            float r = Math.max(fw, fh) * g[2] / 1000f * 1.15f;
            int col = g[3];
            RadialGradient rg = new RadialGradient(cx, cy, r, col, col & 0x00FFFFFF, Shader.TileMode.CLAMP);
            Paint gp = new Paint(Paint.ANTI_ALIAS_FLAG);
            gp.setShader(rg);
            canvas.drawRect(0, 0, fw, fh, gp);
        }

        if (!sliceMode) {
            // tiny deterministic stars for depth
            float density = getResources().getDisplayMetrics().density;
            for (int i = 0; i < 30; i++) {
                double a = Math.sin((i + 1) * 12.9898) * 43758.5453;
                double b = Math.sin((i + 1) * 78.233) * 12543.123;
                float x = (float) (a - Math.floor(a)) * fw;
                float y = (float) (b - Math.floor(b)) * fh * 0.78f;
                float radius = (0.55f + (i % 3) * 0.3f) * density;
                starPaint.setAlpha(14 + (i * 7) % 34);
                canvas.drawCircle(x, y, radius, starPaint);
            }
            if (showVignette && vignetteShader != null) {
                Paint vp = new Paint(Paint.ANTI_ALIAS_FLAG);
                vp.setShader(vignetteShader);
                canvas.drawRect(0, 0, fw, fh, vp);
            }
        }
        canvas.restore();
    }

    private void buildShaders(int fw, int fh) {
        cW = fw;
        cH = fh;
        cPreset = preset;
        cPhoto = photo;
        int p = LauncherLogic.clamp(preset, 0, ThemePresets.BG_COLORS.length - 1);
        bgShader = new LinearGradient(0, 0, fw * 0.42f, fh, ThemePresets.BG_COLORS[p], ThemePresets.BG_STOPS[p], Shader.TileMode.CLAMP);
        paint.setShader(bgShader);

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
                new int[]{0x00000000, 0x00000000, 0x59000000},
                new float[]{0f, 0.62f, 1f}, Shader.TileMode.CLAMP);
    }
}
