package com.yejun.glasslauncher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** Circular progress ring for the battery card. */
public final class RingView extends View {
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private float sweep = 0f;
    private float stroke = 8f;

    public RingView(Context c) {
        super(c);
        track.setStyle(Paint.Style.STROKE);
        track.setStrokeCap(Paint.Cap.ROUND);
        arc.setStyle(Paint.Style.STROKE);
        arc.setStrokeCap(Paint.Cap.ROUND);
        track.setColor(0x30FFFFFF);
        arc.setColor(0xFFB7A6FF);
    }

    public void setProgress(int percent, int color) {
        sweep = LauncherLogic.ringSweep(percent);
        arc.setColor(color);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        float s = Math.min(w, h);
        stroke = s * 0.12f;
        track.setStrokeWidth(stroke);
        arc.setStrokeWidth(stroke);
        float inset = stroke / 2f + 1f;
        rect.set(inset, inset, w - inset, h - inset);
        canvas.drawArc(rect, 0, 360, false, track);
        if (sweep > 0.5f) canvas.drawArc(rect, -90, sweep, false, arc);
    }
}
