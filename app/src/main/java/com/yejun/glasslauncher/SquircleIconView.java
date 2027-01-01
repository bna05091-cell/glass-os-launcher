package com.yejun.glasslauncher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.Drawable;
import android.view.View;

/** App icon with an iOS-style continuous-corner squircle clip and a faint lit edge. */
public final class SquircleIconView extends View {

    private static final int SAMPLES = 96;
    private static final float N = 4.6f; // superellipse exponent ≈ iOS squircle

    private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bgFallback = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private Drawable icon;
    private boolean rebuild = true;
    private float lastW, lastH;

    public SquircleIconView(Context c) {
        super(c);
        border.setStyle(Paint.Style.STROKE);
        border.setColor(0x33FFFFFF);
        bgFallback.setColor(0x33FFFFFF);
    }

    public void setIcon(Drawable d) {
        this.icon = d;
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        rebuild = true;
    }

    private void buildPath(int w, int h) {
        path.reset();
        float cx = w / 2f, cy = h / 2f;
        float a = w / 2f - 0.5f, b = h / 2f - 0.5f;
        for (int i = 0; i <= SAMPLES; i++) {
            double t = Math.PI * 2.0 * i / SAMPLES;
            double ct = Math.cos(t), st = Math.sin(t);
            float x = cx + a * (float) Math.signum(ct) * (float) Math.pow(Math.abs(ct), 2.0 / N);
            float y = cy + b * (float) Math.signum(st) * (float) Math.pow(Math.abs(st), 2.0 / N);
            if (i == 0) path.moveTo(x, y);
            else path.lineTo(x, y);
        }
        path.close();
        border.setStrokeWidth(Math.max(1f, getResources().getDisplayMetrics().density * 0.9f));
        rebuild = false;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        if (rebuild || lastW != w || lastH != h) {
            buildPath(w, h);
            lastW = w;
            lastH = h;
        }
        canvas.save();
        canvas.clipPath(path);
        if (icon != null) {
            icon.setBounds(0, 0, w, h);
            icon.draw(canvas);
        } else {
            canvas.drawRect(0, 0, w, h, bgFallback);
        }
        // glassy top sheen
        Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
        sheen.setShader(new android.graphics.LinearGradient(0, 0, 0, h,
                new int[]{0x22FFFFFF, 0x00FFFFFF}, new float[]{0f, 0.55f}, android.graphics.Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h * 0.55f, sheen);
        canvas.restore();
        canvas.drawPath(path, border);
    }
}
