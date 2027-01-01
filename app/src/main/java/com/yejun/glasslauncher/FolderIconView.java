package com.yejun.glasslauncher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.FrameLayout;

import java.util.ArrayList;
import java.util.List;

/**
 * iOS home folder icon: a translucent frosted squircle holding a 2×2 preview of the first four app
 * icons (each drawn with the current icon style) and a hairline edge.
 */
public final class FolderIconView extends FrameLayout {

    private static final int SAMPLES = 96;
    private static final float N = 4.6f;

    private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final List<SquircleIconView> minis = new ArrayList<>();
    private int miniSize;
    private int gap;

    public FolderIconView(Context c) {
        super(c);
        setWillNotDraw(false);
        bg.setColor(0x3D8E8E93);
        border.setStyle(Paint.Style.STROKE);
        border.setColor(0x26FFFFFF);
        border.setStrokeWidth(Math.max(1f, c.getResources().getDisplayMetrics().density * 0.5f));
    }

    public void setApps(List<Drawable> icons, int iconStyle, int accent) {
        removeAllViews();
        minis.clear();
        if (icons != null) {
            int count = Math.min(4, icons.size());
            for (int i = 0; i < count; i++) {
                SquircleIconView v = new SquircleIconView(getContext());
                v.setIcon(icons.get(i));
                v.setIconStyle(iconStyle, accent);
                addView(v);
                minis.add(v);
            }
        }
        requestLayout();
        invalidate();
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
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        buildPath(w, h);
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        if (path.isEmpty()) buildPath(w, h);
        if (minis.isEmpty()) return;
        miniSize = Math.round(w * 0.36f);
        gap = Math.round(w * 0.085f);
        int total = miniSize * 2 + gap;
        int startX = (w - total) / 2;
        int startY = (h - total) / 2;
        for (int i = 0; i < minis.size(); i++) {
            int col = i % 2;
            int row = i / 2;
            int x = startX + col * (miniSize + gap);
            int y = startY + row * (miniSize + gap);
            minis.get(i).layout(x, y, x + miniSize, y + miniSize);
        }
    }

    @Override
    protected void measureChild(View child, int parentWidthMeasureSpec, int parentHeightMeasureSpec) {
        if (miniSize <= 0) {
            int w = MeasureSpec.getSize(parentWidthMeasureSpec);
            if (w > 0) {
                miniSize = Math.round(w * 0.36f);
            }
        }
        int size = miniSize > 0 ? miniSize : Math.round(getResources().getDisplayMetrics().density * 20f);
        child.measure(MeasureSpec.makeMeasureSpec(size, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(size, MeasureSpec.EXACTLY));
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        if (w > 0 && h > 0 && !path.isEmpty()) {
            canvas.drawPath(path, bg);
            try { super.dispatchDraw(canvas); } catch (Throwable ignored) { }
            canvas.drawPath(path, border);
        } else {
            try { super.dispatchDraw(canvas); } catch (Throwable ignored) { }
        }
    }
}
