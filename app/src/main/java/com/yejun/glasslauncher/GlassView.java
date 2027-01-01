package com.yejun.glasslauncher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;
import android.widget.FrameLayout;

/**
 * iOS 26 style liquid-glass surface.
 * Layering: [backdrop slice → GPU blur (API 31+) | gradient tint | specular gloss | content]
 * all clipped to a rounded rect, finished with a 1dp lit border. On older Android versions the
 * slice stays sharp and the multi-layer translucency + gloss + border still sell the glass look.
 */
public final class GlassView extends FrameLayout {

    private final BackdropView slice;
    private final Paint tintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glossPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint specPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clipPath = new Path();
    private final RectF rect = new RectF();

    private float cornerPx = 60f;
    private int fillTopAlpha = 46, fillBottomAlpha = 20, borderAlpha = 70;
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
        specPaint.setStyle(Paint.Style.STROKE);
        specPaint.setStrokeCap(Paint.Cap.ROUND);
    }

    public BackdropView sliceView() { return slice; }

    /** cornerPx radius; alphas 0..255. */
    public void setGlass(float cornerPx, int fillTopAlpha, int fillBottomAlpha, int borderAlpha, boolean gloss) {
        this.cornerPx = cornerPx;
        this.fillTopAlpha = fillTopAlpha;
        this.fillBottomAlpha = fillBottomAlpha;
        this.borderAlpha = borderAlpha;
        this.glossOn = gloss;
        needsShader = true;
        rebuildClip();
        invalidate();
    }

    public void setGlassFromConfig(LauncherConfig cfg, float extraCornerDp) {
        float r = Ui.dpf(getContext(), cfg.cornerRadiusDp + extraCornerDp);
        int top = LauncherLogic.glassFillAlpha(cfg.glassOpacity);
        setGlass(r, top, Math.max(6, top / 2), LauncherLogic.glassBorderAlpha(cfg.borderBrightness), true);
        setSliceBlur(Ui.dpf(getContext(), 2f + cfg.bgBlur * 0.30f));
    }

    public void setSliceBlur(float blurPx) {
        this.sliceBlurPx = blurPx;
        Ui.setBlur(slice, withSlice ? blurPx : 0f);
    }

    public void setSliceEnabled(boolean enabled) {
        this.withSlice = enabled;
        slice.setVisibility(enabled ? VISIBLE : INVISIBLE);
        Ui.setBlur(slice, enabled ? sliceBlurPx : 0f);
        invalidate();
    }

    public void copyBackdropFrom(BackdropView src) {
        slice.copyLookFrom(src);
        slice.setSliceMode(true);
        slice.setShowVignette(false);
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
        borderPaint.setStrokeWidth(Math.max(1f, getResources().getDisplayMetrics().density * 1.0f));
        specPaint.setStrokeWidth(Math.max(1f, getResources().getDisplayMetrics().density * 1.1f));
        needsShader = true;
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        rebuildClip();
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        // the blurred backdrop slice must always cover the whole glass surface, ignoring padding
        if (slice != null && getWidth() > 0 && getHeight() > 0) {
            slice.layout(0, 0, getWidth(), getHeight());
        }
        syncSlice();
    }

    private void syncSlice() {
        if (!withSlice) return;
        int[] loc = new int[2];
        getLocationInWindow(loc);
        View root = getRootView();
        int fw = root.getWidth();
        int fh = root.getHeight();
        if (fw <= 0 || fh <= 0) return;
        slice.setSlice(loc[0], loc[1], fw, fh);
    }

    private void ensureShaders() {
        int h = Math.max(1, getHeight());
        int w = Math.max(1, getWidth());
        float cc = cornerPx;
        borderPaint.setColor((LauncherLogic.clamp(borderAlpha, 0, 255) << 24) | 0x00FFFFFF);
        tintPaint.setShader(new LinearGradient(0, 0, 0, h,
                new int[]{(fillTopAlpha << 24) | 0x00FFFFFF, (fillBottomAlpha << 24) | 0x00FFFFFF},
                new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        glossPaint.setShader(new LinearGradient(0, 0, 0, h * 0.42f,
                new int[]{0x1FFFFFFF, 0x00FFFFFF}, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        specPaint.setShader(new LinearGradient(0, 0, w, 0,
                new int[]{0x00FFFFFF, 0x66FFFFFF, 0x00FFFFFF},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        needsShader = false;
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0 || clipPath.isEmpty()) {
            super.dispatchDraw(canvas);
            return;
        }
        if (needsShader) ensureShaders();
        long time = getDrawingTime();

        canvas.save();
        canvas.clipPath(clipPath);

        for (int i = 0; i < getChildCount(); i++) {
            View ch = getChildAt(i);
            if (ch == slice) {
                if (withSlice && ch.getVisibility() == VISIBLE) drawChild(canvas, ch, time);
                canvas.drawRect(0, 0, w, h, tintPaint);
                continue;
            }
            if (ch.getVisibility() == VISIBLE) drawChild(canvas, ch, time);
        }

        if (glossOn) {
            // soft top reflection
            canvas.drawRect(0, 0, w, h * 0.42f, glossPaint);
            // top specular edge
            float inset = Math.max(2f, cornerPx * 0.75f);
            canvas.drawLine(inset, Math.max(1f, specPaint.getStrokeWidth() * 0.5f), w - inset,
                    Math.max(1f, specPaint.getStrokeWidth() * 0.5f), specPaint);
        }
        canvas.restore();

        // lit 1dp border sits on top of the clipped content
        canvas.drawPath(clipPath, borderPaint);
    }
}
