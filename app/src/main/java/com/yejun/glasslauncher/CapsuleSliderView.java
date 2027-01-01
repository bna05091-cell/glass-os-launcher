package com.yejun.glasslauncher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;

/** iOS Control Center style tall vertical glass capsule slider (brightness / volume). */
public final class CapsuleSliderView extends FrameLayout {

    public interface OnChange {
        void onChange(int percent, boolean fromUser);
    }

    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path();
    private final RectF r = new RectF();
    private final GlyphView glyph;
    private final int glyphType;
    private int percent = 50;
    private OnChange change;
    private float downY;
    private int downPercent;
    private boolean dragging;

    public CapsuleSliderView(Context c, int glyphType, int glyphColor) {
        super(c);
        this.glyphType = glyphType;
        setWillNotDraw(false);
        bgPaint.setColor(0x24FFFFFF);
        fillPaint.setColor(0xF2FFFFFF);
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setColor(0x66FFFFFF);
        glyph = new GlyphView(c, glyphType, glyphColor, 24f);
        LayoutParams lp = new LayoutParams(Ui.dp(c, 24f), Ui.dp(c, 24f), Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
        lp.bottomMargin = Ui.dp(c, 14f);
        addView(glyph, lp);
        setClickable(true);
    }

    public void setOnChange(OnChange l) { this.change = l; }

    public int getPercent() { return percent; }

    public void setPercent(int p, boolean notify) {
        int np = LauncherLogic.clamp(p, 0, 100);
        if (np == percent) return;
        percent = np;
        updateGlyphColor();
        invalidate();
        if (notify && change != null) change.onChange(percent, false);
    }

    private void updateGlyphColor() {
        boolean fillCoversGlyph = (getHeight() > 0) && (percent / 100f * getHeight() > getHeight() - Ui.dp(getContext(), 42f));
        glyph.setColor(fillCoversGlyph ? 0xDD0B1030 : 0xEEFFFFFF);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        float rad = Math.min(w, h) / 2f;
        r.set(0, 0, w, h);
        clip.reset();
        clip.addRoundRect(r, rad, rad, Path.Direction.CW);
        borderPaint.setStrokeWidth(Math.max(1f, getResources().getDisplayMetrics().density));
        updateGlyphColor();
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

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        int a = ev.getActionMasked();
        int h = getHeight();
        switch (a) {
            case MotionEvent.ACTION_DOWN:
                dragging = true;
                downY = ev.getY();
                downPercent = percent;
                Ui.haptic(this);
                animate().cancel();
                animate().scaleX(1.045f).scaleY(1.04f).setDuration(120).setInterpolator(new DecelerateInterpolator()).start();
                return true;
            case MotionEvent.ACTION_MOVE: {
                float pad = Ui.dpf(getContext(), 6f);
                float usable = Math.max(1f, h - pad * 2);
                float t = 1f - (ev.getY() - pad) / usable;
                int np = Math.round(LauncherLogic.clamp((int) Math.round(t * 100f), 0, 100));
                if (np != percent) {
                    percent = np;
                    updateGlyphColor();
                    invalidate();
                    if (Math.abs(np - downPercent) >= 10 && (np % 10) == 0) Ui.haptic(this, android.view.HapticFeedbackConstants.CLOCK_TICK);
                    if (change != null) change.onChange(percent, true);
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                animate().cancel();
                animate().scaleX(1f).scaleY(1f).setDuration(320).setInterpolator(new OvershootInterpolator(2.4f)).start();
                return true;
        }
        return super.onTouchEvent(ev);
    }
}
