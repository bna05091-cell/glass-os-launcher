package com.yejun.glasslauncher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.ViewParent;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;

/**
 * iOS Control Center style tall vertical glass capsule slider (brightness / volume).
 *
 * v1.1.4: the capsule is driven by an UP/DOWN slide. Because it lives inside the Control Center's
 * vertical ScrollView, every touch on the capsule calls requestDisallowInterceptTouchEvent(true)
 * from ACTION_DOWN through ACTION_MOVE — otherwise the ScrollView steals the gesture after a few
 * pixels and the slider never follows the finger. The value is mapped live from the touch Y
 * (0% at the bottom, 100% at the top), a quick tap also sets the value, and the glyph flips to a
 * dark charcoal (#1C1C1E) as soon as the white fill rises past it so the icon never disappears.
 */
public final class CapsuleSliderView extends FrameLayout {

    public interface OnChange {
        void onChange(int percent, boolean fromUser);
    }

    private static final int GLYPH_DARK = 0xFF1C1C1E;
    private static final int GLYPH_LIGHT = 0xFFFFFFFF;

    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path();
    private final RectF r = new RectF();
    private final GlyphView glyph;
    private final int glyphType;
    private final int touchSlop;
    private int percent = 50;
    private OnChange change;
    private float downY;
    private int downPercent;
    private boolean dragging;
    private boolean moved;
    private boolean glyphDark = false;

    public CapsuleSliderView(Context c, int glyphType, int glyphColor) {
        super(c);
        this.glyphType = glyphType;
        this.touchSlop = Math.max(1, ViewConfiguration.get(c).getScaledTouchSlop());
        setWillNotDraw(false);
        bgPaint.setColor(0x24FFFFFF);
        fillPaint.setColor(0xF2FFFFFF);
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setColor(0x66FFFFFF);
        glyph = new GlyphView(c, glyphType, GLYPH_LIGHT, 24f);
        LayoutParams lp = new LayoutParams(Ui.dp(c, 24f), Ui.dp(c, 24f), Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
        lp.bottomMargin = Ui.dp(c, 14f);
        addView(glyph, lp);
        setClickable(true);
    }

    public void setOnChange(OnChange l) { this.change = l; }

    public int getPercent() { return percent; }

    public void setPercent(int p, boolean notify) {
        int np = LauncherLogic.clamp(p, 0, 100);
        if (np == percent) {
            updateGlyphColor();
            return;
        }
        percent = np;
        updateGlyphColor();
        invalidate();
        if (notify && change != null) change.onChange(percent, false);
    }

    /** Top edge (px) of the glyph inside the capsule: 14dp bottom margin + 24dp glyph height. */
    private float glyphTopPx() {
        return getHeight() - Ui.dpf(getContext(), 14f + 24f);
    }

    private void updateGlyphColor() {
        int h = getHeight();
        if (h <= 0) return;
        float fillTop = h * (1f - percent / 100f);
        // The white fill now reaches (or covers) the icon → flip the glyph to dark charcoal.
        boolean fillCoversGlyph = fillTop < glyphTopPx();
        if (fillCoversGlyph != glyphDark) {
            glyphDark = fillCoversGlyph;
            glyph.setColor(glyphDark ? GLYPH_DARK : GLYPH_LIGHT);
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        float rad = Math.min(w, h) / 2f;
        r.set(0, 0, w, h);
        clip.reset();
        clip.addRoundRect(r, rad, rad, Path.Direction.CW);
        borderPaint.setStrokeWidth(Math.max(1f, getResources().getDisplayMetrics().density));
        applyGlyphColorForced();
    }

    private void applyGlyphColorForced() {
        int h = getHeight();
        if (h <= 0) return;
        float fillTop = h * (1f - percent / 100f);
        glyphDark = fillTop < glyphTopPx();
        glyph.setColor(glyphDark ? GLYPH_DARK : GLYPH_LIGHT);
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) { super.dispatchDraw(canvas); return; }
        canvas.save();
        canvas.clipPath(clip);
        canvas.drawRect(0, 0, w, h, bgPaint);
        float fillH = h * percent / 100f;
        float rad = Math.min(w, h) / 2f;
        r.set(0, h - fillH, w, h + rad);
        canvas.drawRoundRect(r, rad, rad, fillPaint);
        canvas.restore();
        super.dispatchDraw(canvas);
        canvas.save();
        canvas.clipPath(clip);
        float inset = borderPaint.getStrokeWidth() / 2f;
        r.set(inset, inset, w - inset, h - inset);
        canvas.drawRoundRect(r, rad, rad, borderPaint);
        canvas.restore();
    }

    private void disallowParentIntercept(boolean disallow) {
        try {
            ViewParent p = getParent();
            if (p != null) p.requestDisallowInterceptTouchEvent(disallow);
        } catch (Throwable ignored) { }
    }

    /** Maps a local touch Y (px) to a 0..100 percent: bottom = 0, top = 100. */
    private int percentForY(float y) {
        int h = getHeight();
        if (h <= 0) return percent;
        float pad = Ui.dpf(getContext(), 6f);
        float usable = Math.max(1f, h - pad * 2f);
        float t = 1f - (y - pad) / usable;
        if (t < 0f) t = 0f;
        if (t > 1f) t = 1f;
        return LauncherLogic.clamp(Math.round(t * 100f), 0, 100);
    }

    private void applyPercent(int np, boolean fromUser) {
        if (np == percent) return;
        percent = np;
        updateGlyphColor();
        invalidate();
        if (change != null) change.onChange(percent, fromUser);
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        int a = ev.getActionMasked();
        switch (a) {
            case MotionEvent.ACTION_DOWN:
                dragging = true;
                moved = false;
                downY = ev.getY();
                downPercent = percent;
                // Keep the gesture: the ScrollView behind must not take over the vertical drag.
                disallowParentIntercept(true);
                Ui.haptic(this, android.view.HapticFeedbackConstants.CLOCK_TICK);
                animate().cancel();
                animate().scaleX(1.045f).scaleY(1.04f).setDuration(120).setInterpolator(new DecelerateInterpolator()).start();
                return true;
            case MotionEvent.ACTION_MOVE: {
                if (!dragging) return true;
                disallowParentIntercept(true);
                if (Math.abs(ev.getY() - downY) > touchSlop) moved = true;
                int np = percentForY(ev.getY());
                if (np != percent) {
                    int prev = percent;
                    percent = np;
                    updateGlyphColor();
                    invalidate();
                    // soft tick every 10% while sliding
                    if ((np / 10) != (prev / 10)) Ui.haptic(this, android.view.HapticFeedbackConstants.CLOCK_TICK);
                    if (change != null) change.onChange(percent, true);
                }
                return true;
            }
            case MotionEvent.ACTION_UP: {
                disallowParentIntercept(false);
                boolean wasDrag = moved;
                dragging = false;
                moved = false;
                if (!wasDrag) {
                    // Quick tap on the capsule also sets the value at that point.
                    applyPercent(percentForY(ev.getY()), true);
                }
                animate().cancel();
                animate().scaleX(1f).scaleY(1f).setDuration(320).setInterpolator(new OvershootInterpolator(2.4f)).start();
                return true;
            }
            case MotionEvent.ACTION_CANCEL: {
                disallowParentIntercept(false);
                dragging = false;
                moved = false;
                animate().cancel();
                animate().scaleX(1f).scaleY(1f).setDuration(320).setInterpolator(new OvershootInterpolator(2.4f)).start();
                return true;
            }
        }
        return super.onTouchEvent(ev);
    }
}
