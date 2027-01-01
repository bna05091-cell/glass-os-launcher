package com.yejun.glasslauncher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

import java.util.Calendar;

/**
 * iOS Clock widget style analog dial: soft white face, crisp minute ticks, Arabic numerals,
 * tapered hour/minute hands and an orange second hand. Ticks once per second while attached.
 */
public final class AnalogClockView extends View {

    private final Paint face = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tick = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint num = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hand = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint second = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final RectF rect = new RectF();
    private boolean ticking = false;

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            invalidate();
            if (ticking) handler.postDelayed(this, 1000);
        }
    };

    public AnalogClockView(Context c) {
        super(c);
        face.setColor(0xFFF5F5F7);
        ring.setStyle(Paint.Style.STROKE);
        ring.setColor(0x33000000);
        tick.setColor(0xFF1C1C1E);
        tick.setStrokeCap(Paint.Cap.ROUND);
        num.setColor(0xFF1C1C1E);
        num.setTextAlign(Paint.Align.CENTER);
        num.setTypeface(Ui.TF_MED);
        hand.setColor(0xFF1C1C1E);
        hand.setStrokeCap(Paint.Cap.ROUND);
        second.setColor(0xFFFF9F0A);
        second.setStrokeCap(Paint.Cap.ROUND);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        ticking = true;
        handler.removeCallbacks(ticker);
        handler.post(ticker);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        ticking = false;
        handler.removeCallbacks(ticker);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        float cx = w / 2f, cy = h / 2f;
        float r = Math.min(w, h) / 2f - 4f * getResources().getDisplayMetrics().density;

        canvas.drawCircle(cx, cy, r, face);
        ring.setStrokeWidth(Math.max(1f, r * 0.012f));
        canvas.drawCircle(cx, cy, r, ring);

        // minute ticks
        for (int i = 0; i < 60; i++) {
            double a = Math.toRadians(i * 6 - 90);
            float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
            boolean major = i % 5 == 0;
            float outer = r * 0.94f;
            float inner = r * (major ? 0.87f : 0.91f);
            tick.setStrokeWidth(r * (major ? 0.026f : 0.010f));
            tick.setAlpha(major ? 255 : 150);
            canvas.drawLine(cx + cos * inner, cy + sin * inner, cx + cos * outer, cy + sin * outer, tick);
        }

        // numerals
        num.setTextSize(r * 0.19f);
        for (int n = 1; n <= 12; n++) {
            double a = Math.toRadians(n * 30 - 90);
            float x = cx + (float) Math.cos(a) * r * 0.72f;
            float y = cy + (float) Math.sin(a) * r * 0.72f;
            boolean quarter = n % 3 == 0;
            num.setTypeface(quarter ? Ui.TF_BOLD : Ui.TF_MED);
            canvas.drawText(String.valueOf(n), x, y + r * 0.068f, num);
        }

        Calendar c = Calendar.getInstance();
        int hour = c.get(Calendar.HOUR);
        int minute = c.get(Calendar.MINUTE);
        int sec = c.get(Calendar.SECOND);
        float hourAngle = (hour + minute / 60f) * 30f;
        float minAngle = (minute + sec / 60f) * 6f;
        float secAngle = sec * 6f;

        drawHand(canvas, cx, cy, hourAngle, r * 0.46f, r * 0.055f, hand);
        drawHand(canvas, cx, cy, minAngle, r * 0.68f, r * 0.038f, hand);
        drawHand(canvas, cx, cy, secAngle, r * 0.78f, r * 0.016f, second);
        // second hand tail
        double sa = Math.toRadians(secAngle - 90);
        float tx = cx - (float) Math.cos(sa) * r * 0.16f;
        float ty = cy - (float) Math.sin(sa) * r * 0.16f;
        canvas.drawLine(cx, cy, tx, ty, second);
        second.setStrokeWidth(r * 0.02f);

        canvas.drawCircle(cx, cy, r * 0.055f, second);
        Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
        dot.setColor(0xFFF5F5F7);
        canvas.drawCircle(cx, cy, r * 0.022f, dot);
    }

    private void drawHand(Canvas canvas, float cx, float cy, float angleDeg, float length, float width, Paint p) {
        double a = Math.toRadians(angleDeg - 90);
        p.setStrokeWidth(Math.max(1.5f, width));
        float x = cx + (float) Math.cos(a) * length;
        float y = cy + (float) Math.sin(a) * length;
        canvas.drawLine(cx, cy, x, y, p);
    }
}
