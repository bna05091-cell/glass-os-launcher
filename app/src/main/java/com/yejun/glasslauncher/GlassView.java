package com.yejun.glasslauncher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;
import android.view.View;
import android.widget.FrameLayout;

/**
 * iOS 26 style frozen-glass surface.
 *
 * Layers: [backdrop slice → GPU liquid-glass effect | restrained tint | soft sheen | content],
 * clipped to a rounded rect and finished with a 0.5dp hairline border that is barely visible.
 *
 * GPU pipeline (never throws, degrades gracefully):
 *  - Android 13+ (API 33): RenderEffect blur chained with an AGSL {@link RuntimeShader} that adds
 *    curved-edge refraction + specular light, plus a liquid sheen paint pass.
 *  - Android 12 (API 31-32): RenderEffect.createBlurEffect on the backdrop slice.
 *  - Android 11 and below: sharp high-resolution wallpaper slice + layered translucency.
 */
public final class GlassView extends FrameLayout {

    private final BackdropView slice;
    private final Paint tintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glossPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint liquidPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clipPath = new Path();
    private final RectF rect = new RectF();

    private RuntimeShader liquidShader;
    private RuntimeShader sheenShader;
    private float liquidTime = 0f;

    private float cornerPx = 60f;
    private int fillTopAlpha = 24, fillBottomAlpha = 12, borderAlpha = 20;
    private boolean glossOn = true;
    private boolean withSlice = true;
    private float sliceBlurPx = 24f;
    private boolean needsShader = true;

    public GlassView(Context c) {
        super(c);
        setWillNotDraw(false);
        slice = new BackdropView(c);
        slice.setSliceMode(true);
        slice.setShowVignette(false);
        slice.setDimPhoto(true);
        slice.setClickable(false);
        slice.setFocusable(false);
        slice.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(slice, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        borderPaint.setStyle(Paint.Style.STROKE);
        glossPaint.setStyle(Paint.Style.FILL);
        glossPaint.setShader(new LinearGradient(0, 0, 0, 1,
                new int[]{0x0FFFFFFF, 0x00FFFFFF}, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        if (Build.VERSION.SDK_INT >= 33) {
            try { liquidShader = Agsl.load(c, R.raw.liquid_glass); } catch (Throwable ignored) { }
            try { sheenShader = Agsl.load(c, R.raw.glass_sheen); } catch (Throwable ignored) { }
        }
    }

    public BackdropView sliceView() { return slice; }

    /** cornerPx radius; alphas 0..255. */
    public void setGlass(float cornerPx, int fillTopAlpha, int fillBottomAlpha, int borderAlpha, boolean gloss) {
        this.cornerPx = Math.max(0f, cornerPx);
        this.fillTopAlpha = LauncherLogic.clamp(fillTopAlpha, 0, 255);
        this.fillBottomAlpha = LauncherLogic.clamp(fillBottomAlpha, 0, 255);
        this.borderAlpha = LauncherLogic.clamp(borderAlpha, 0, 255);
        this.glossOn = gloss;
        needsShader = true;
        rebuildClip();
        applySliceEffect();
        invalidate();
    }

    public void setGlassFromConfig(LauncherConfig cfg, float extraCornerDp) {
        if (cfg == null) return;
        float r = Ui.dpf(getContext(), cfg.cornerRadiusDp + extraCornerDp);
        int top = LauncherLogic.glassFillAlpha(cfg.glassOpacity);
        setGlass(r, top, Math.max(4, (int) Math.round(top * 0.72)), LauncherLogic.glassBorderAlpha(cfg.borderBrightness), true);
        setSliceBlur(Ui.dpf(getContext(), 2f + cfg.bgBlur * 0.30f));
    }

    public void setSliceBlur(float blurPx) {
        this.sliceBlurPx = Math.max(0f, Math.min(blurPx, 48f));
        applySliceEffect();
    }

    public void setSliceEnabled(boolean enabled) {
        this.withSlice = enabled;
        slice.setVisibility(enabled ? VISIBLE : INVISIBLE);
        applySliceEffect();
        invalidate();
    }

    /** Applies GPU blur + AGSL liquid refraction to the backdrop slice (all guarded). */
    private void applySliceEffect() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return;
        try {
            if (!withSlice) {
                slice.setRenderEffect(null);
                return;
            }
            RenderEffect blur = sliceBlurPx >= 1f
                    ? RenderEffect.createBlurEffect(sliceBlurPx, sliceBlurPx, Shader.TileMode.CLAMP) : null;
            RenderEffect effect = blur;
            if (Agsl.supported() && liquidShader != null) {
                updateLiquidUniforms();
                RenderEffect liquid = RenderEffect.createRuntimeShaderEffect(liquidShader, "content");
                effect = blur != null ? RenderEffect.createChainEffect(liquid, blur) : liquid;
            }
            slice.setRenderEffect(effect);
        } catch (Throwable t) {
            try { Ui.setBlur(slice, withSlice ? sliceBlurPx : 0f); } catch (Throwable ignored) { }
        }
    }

    private void updateLiquidUniforms() {
        if (liquidShader == null) return;
        try {
            liquidShader.setFloatUniform("resolution", Math.max(1f, getWidth()), Math.max(1f, getHeight()));
            liquidShader.setFloatUniform("radius", Math.max(1f, cornerPx));
            liquidShader.setFloatUniform("time", liquidTime);
        } catch (Throwable ignored) { }
    }

    public void copyBackdropFrom(BackdropView src) {
        slice.copyLookFrom(src);
        slice.setSliceMode(true);
        slice.setShowVignette(false);
        applySliceEffect();
        invalidate();
    }

    private void rebuildClip() {
        int w = getWidth(), h = getHeight();
        clipPath.reset();
        if (w > 0 && h > 0) {
            rect.set(0, 0, w, h);
            float r = Math.min(cornerPx, Math.min(w, h) / 2f);
            clipPath.addRoundRect(rect, r, r, Path.Direction.CW);
        }
        // Hairline: 0.5dp (iOS forst glass edge). Never a thick plastic border.
        borderPaint.setStrokeWidth(Math.max(1f, getResources().getDisplayMetrics().density * 0.5f));
        needsShader = true;
        updateLiquidUniforms();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        rebuildClip();
        applySliceEffect();
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        if (slice != null && getWidth() > 0 && getHeight() > 0) {
            slice.layout(0, 0, getWidth(), getHeight());
        }
        syncSlice();
    }

    private void syncSlice() {
        if (!withSlice) return;
        try {
            int[] loc = new int[2];
            getLocationInWindow(loc);
            View root = getRootView();
            int fw = root.getWidth();
            int fh = root.getHeight();
            if (fw <= 0 || fh <= 0) return;
            slice.setSlice(loc[0], loc[1], fw, fh);
        } catch (Throwable ignored) { }
    }

    private void ensureShaders() {
        int h = Math.max(1, getHeight());
        int w = Math.max(1, getWidth());
        borderPaint.setColor((LauncherLogic.clamp(borderAlpha, 0, 255) << 24) | 0x00FFFFFF);
        tintPaint.setShader(new LinearGradient(0, 0, 0, h,
                new int[]{(fillTopAlpha << 24) | 0x00FFFFFF, (fillBottomAlpha << 24) | 0x00FFFFFF},
                new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        glossPaint.setShader(new LinearGradient(0, 0, 0, Math.max(2f, h * 0.34f),
                new int[]{0x0FFFFFFF, 0x00FFFFFF}, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        needsShader = false;
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0 || clipPath.isEmpty()) {
            try { super.dispatchDraw(canvas); } catch (Throwable ignored) { }
            return;
        }
        if (needsShader) ensureShaders();
        long time = getDrawingTime();

        canvas.save();
        canvas.clipPath(clipPath);

        // Layer order matters: backdrop slice → glass tint / gloss / AGSL sheen → content.
        // The glass decorations are drawn RIGHT AFTER the slice, before any icon or text child,
        // so a shader bug or bright sheen can never paint over the card's content.
        boolean decorDrawn = false;
        for (int i = 0; i < getChildCount(); i++) {
            View ch = getChildAt(i);
            if (ch == slice) {
                if (withSlice && ch.getVisibility() == VISIBLE) drawChild(canvas, ch, time);
                drawGlassDecor(canvas, w, h);
                decorDrawn = true;
                continue;
            }
            if (!decorDrawn) {
                drawGlassDecor(canvas, w, h);
                decorDrawn = true;
            }
            if (ch.getVisibility() == VISIBLE) drawChild(canvas, ch, time);
        }
        if (!decorDrawn) drawGlassDecor(canvas, w, h);
        canvas.restore();

        // hairline border sits on top of the clipped content
        if (borderAlpha > 0 && borderPaint.getAlpha() > 0) canvas.drawPath(clipPath, borderPaint);
    }

    /** Tint, barely-there top gloss and the AGSL liquid sheen — surface layer only. */
    private void drawGlassDecor(Canvas canvas, int w, int h) {
        if (needsShader || tintPaint.getShader() == null) {
            try { ensureShaders(); } catch (Throwable ignored) { }
        }
        if (tintPaint.getShader() != null) canvas.drawRect(0, 0, w, h, tintPaint);
        if (!glossOn) return;
        if (glossPaint.getShader() != null) canvas.drawRect(0, 0, w, h * 0.34f, glossPaint);
        // AGSL liquid specular highlight on API 33+ (standalone sheen shader — no content sampler).
        // Skip silently when the shader is unavailable or fails to draw.
        if (Agsl.supported() && sheenShader != null) {
            try {
                sheenShader.setFloatUniform("resolution", (float) Math.max(1, w), (float) Math.max(1, h));
                sheenShader.setFloatUniform("radius", Math.max(1f, cornerPx));
                sheenShader.setFloatUniform("time", liquidTime);
                liquidPaint.setXfermode(null);
                liquidPaint.setAlpha(255);
                liquidPaint.setStyle(Paint.Style.FILL);
                liquidPaint.setShader(sheenShader);
                canvas.drawRect(0, 0, w, h, liquidPaint);
            } catch (Throwable ignored) {
                try { liquidPaint.setShader(null); } catch (Throwable ignored2) { }
            }
        }
    }
}
