package com.yejun.glasslauncher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.View;

/**
 * App icon with an iOS-style continuous-corner squircle clip and a faint hairline edge.
 * Supports the three icon styles of the editor:
 *   0 default — original squircle icon
 *   1 dark    — deep glass backing with boosted contrast so icons pop on dark wallpapers
 *   2 tinted  — desaturated icon washed with the current point colour (iOS 18 tinted liquid glass)
 */
public final class SquircleIconView extends View {

    public static final int STYLE_DEFAULT = 0;
    public static final int STYLE_DARK = 1;
    public static final int STYLE_TINTED = 2;
    public static final int STYLE_CLEAR = 3;

    private static final int SAMPLES = 96;
    private static final float N = 4.6f; // superellipse exponent ≈ iOS squircle

    private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bgFallback = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint overlayPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private Drawable icon;
    private boolean rebuild = true;
    private float lastW, lastH;
    private int style = STYLE_DEFAULT;
    private int accent = 0xFF0A84FF;

    private ColorMatrixColorFilter contrastFilter;
    private ColorMatrixColorFilter grayFilter;

    public SquircleIconView(Context c) {
        super(c);
        border.setStyle(Paint.Style.STROKE);
        border.setColor(0x26FFFFFF);
        bgFallback.setColor(0x26FFFFFF);
        sheen.setShader(new LinearGradient(0, 0, 0, 1,
                new int[]{0x14FFFFFF, 0x00FFFFFF}, new float[]{0f, 0.5f}, Shader.TileMode.CLAMP));
        overlayPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP));
    }

    public void setIcon(Drawable d) {
        this.icon = d;
        invalidate();
    }

    /** Applies one of the three icon styles with the current point colour. */
    public void setIconStyle(int style, int accent) {
        int s = LauncherLogic.clamp(style, 0, 3);
        if (this.style != s || this.accent != accent) {
            this.style = s;
            this.accent = accent;
            rebuildFilters();
            invalidate();
        }
    }

    public int getIconStyle() { return style; }

    private void rebuildFilters() {
        contrastFilter = null;
        grayFilter = null;
        if (style != STYLE_DEFAULT) {
            // Boost contrast / clarity so icons stay vivid on the dark glass backing.
            ColorMatrix cm = new ColorMatrix();
            cm.setSaturation(style == STYLE_TINTED ? 0f : 1.12f);
            float c = 1.14f;
            float t = 128f * (1f - c) + 6f;
            ColorMatrix contrast = new ColorMatrix(new float[]{
                    c, 0, 0, 0, t,
                    0, c, 0, 0, t,
                    0, 0, c, 0, t,
                    0, 0, 0, 1, 0
            });
            cm.postConcat(contrast);
            contrastFilter = new ColorMatrixColorFilter(cm);
        }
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
        border.setStrokeWidth(Math.max(1f, getResources().getDisplayMetrics().density * 0.5f));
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
        try {
            canvas.save();
            canvas.clipPath(path);

            if (style == STYLE_DARK) {
                // deep frosted glass backing behind the icon
                Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
                bg.setShader(new LinearGradient(0, 0, 0, h,
                        new int[]{0xE61B1D26, 0xE60C0D13}, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawRect(0, 0, w, h, bg);
            } else if (style == STYLE_TINTED) {
                Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
                bg.setShader(new LinearGradient(0, 0, 0, h,
                        new int[]{Ui.colorWithAlpha(accent, 0x66), Ui.colorWithAlpha(accent, 0x2E)},
                        new float[]{0f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawRect(0, 0, w, h, bg);
            } else if (style == STYLE_CLEAR) {
                // translucent "clear" liquid glass tile with the original icon showing through
                Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
                bg.setShader(new LinearGradient(0, 0, 0, h,
                        new int[]{0x40FFFFFF, 0x14FFFFFF}, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawRect(0, 0, w, h, bg);
            }

            if (icon != null) {
                icon.setBounds(0, 0, w, h);
                if (style == STYLE_DEFAULT) {
                    icon.draw(canvas);
                } else if (style == STYLE_CLEAR) {
                    iconPaint.setColorFilter(null);
                    iconPaint.setAlpha(214);
                    int save = canvas.saveLayer(0, 0, w, h, iconPaint);
                    icon.draw(canvas);
                    canvas.restoreToCount(save);
                } else {
                    iconPaint.setColorFilter(contrastFilter);
                    int save = canvas.saveLayer(0, 0, w, h, iconPaint);
                    icon.draw(canvas);
                    canvas.restoreToCount(save);
                }
            } else {
                canvas.drawRect(0, 0, w, h, bgFallback);
            }

            if (style == STYLE_DARK) {
                // dark glass scrim + crisp edge highlight
                Paint scrim = new Paint(Paint.ANTI_ALIAS_FLAG);
                scrim.setShader(new LinearGradient(0, 0, 0, h,
                        new int[]{0x33000000, 0x59000000}, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawRect(0, 0, w, h, scrim);
            } else if (style == STYLE_TINTED) {
                // wash the icon with the point colour (SRC_ATOP keeps the icon's own alpha shape)
                overlayPaint.setColor(Ui.colorWithAlpha(accent, 0x8C));
                canvas.drawRect(0, 0, w, h, overlayPaint);
                overlayPaint.setColor(0x14FFFFFF);
                canvas.drawRect(0, 0, w, h * 0.3f, overlayPaint);
            }

            // glassy top sheen (very faint)
            sheen.setShader(new LinearGradient(0, 0, 0, h,
                    new int[]{0x14FFFFFF, 0x00FFFFFF}, new float[]{0f, 0.52f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h * 0.52f, sheen);
            canvas.restore();
            canvas.drawPath(path, border);
        } catch (Throwable ignored) { }
    }
}
