package com.yejun.glasslauncher;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.TextView;

/** Small UI helpers shared by the liquid-glass screens. */
public final class Ui {
    private Ui() { }

    public static final Typeface TF_LIGHT = Typeface.create("sans-serif-light", Typeface.NORMAL);
    public static final Typeface TF_REG = Typeface.create("sans-serif", Typeface.NORMAL);
    public static final Typeface TF_MED = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    public static final Typeface TF_BOLD = Typeface.create("sans-serif", Typeface.BOLD);
    public static final Typeface TF_BLACK = Typeface.create("sans-serif-black", Typeface.NORMAL);
    public static final Typeface TF_SERIF = Typeface.create("serif", Typeface.NORMAL);

    public static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    public static float dpf(Context c, float v) {
        return v * c.getResources().getDisplayMetrics().density;
    }

    public static int spToPx(Context c, float sp) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, c.getResources().getDisplayMetrics()));
    }

    public static TextView text(Context c, CharSequence s, float sp, int color, Typeface tf) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(tf == null ? TF_REG : tf);
        t.setIncludeFontPadding(false);
        return t;
    }

    public static void softShadow(TextView t, float radiusPx, int color) {
        t.setShadowLayer(radiusPx, 0f, radiusPx * 0.18f, color);
    }

    public static GradientDrawable roundRect(int fill, int strokeWidthPx, int strokeColor, float radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(fill);
        d.setCornerRadius(radiusPx);
        if (strokeWidthPx > 0) d.setStroke(strokeWidthPx, strokeColor);
        return d;
    }

    public static GradientDrawable verticalGradient(int top, int bottom, float radiusPx) {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{top, bottom});
        d.setShape(GradientDrawable.RECTANGLE);
        d.setCornerRadius(radiusPx);
        return d;
    }

    /** Wraps a drawable in a soft white ripple (Android 21+). */
    public static Drawable ripple(Drawable content, int rippleColor) {
        if (content != null) content = content.mutate();
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), content, null);
    }

    public static void haptic(View v) {
        haptic(v, HapticFeedbackConstants.KEYBOARD_TAP);
    }

    public static void haptic(View v, int constant) {
        if (v == null) return;
        try {
            v.performHapticFeedback(constant, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
        } catch (Throwable ignored) { }
    }

    /**
     * iOS-like touch response: quick press down to 0.92 scale with a light haptic tick, then a
     * springy overshoot return on release. Returns false so normal click handling still works.
     */
    public static void pressable(View v) {
        pressable(v, 0.92f);
    }

    public static void pressable(View v, float pressedScale) {
        v.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View view, MotionEvent event) {
                int action = event.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    haptic(view);
                    view.animate().cancel();
                    view.animate().scaleX(pressedScale).scaleY(pressedScale)
                            .setDuration(90).setInterpolator(new DecelerateInterpolator(2f)).start();
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    view.animate().cancel();
                    view.animate().scaleX(1f).scaleY(1f)
                            .setDuration(320).setInterpolator(new OvershootInterpolator(2.2f)).start();
                }
                return false;
            }
        });
    }

    /** Applies GPU blur to a view's own drawing on Android 12+ (API 31). No-op below. */
    public static void setBlur(View v, float radiusPx) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                if (radiusPx <= 0.01f) v.setRenderEffect(null);
                else v.setRenderEffect(RenderEffect.createBlurEffect(radiusPx, radiusPx, Shader.TileMode.CLAMP));
            } catch (Throwable ignored) { }
        }
    }

    /** Springy entrance: fade + slide up with a gentle overshoot. */
    public static void springIn(View v, long startDelay, float startTranslationY) {
        v.setAlpha(0f);
        v.setTranslationY(startTranslationY);
        v.animate().alpha(1f).translationY(0f).setStartDelay(startDelay)
                .setDuration(380).setInterpolator(new OvershootInterpolator(1.1f)).start();
    }

    public static void fadeSlideIn(View v, long startDelay, float startTranslationY, long duration) {
        v.setAlpha(0f);
        v.setTranslationY(startTranslationY);
        v.animate().alpha(1f).translationY(0f).setStartDelay(startDelay)
                .setDuration(duration).setInterpolator(new DecelerateInterpolator(1.8f)).start();
    }

    public static LinearLayoutParamsBuilder lp() {
        return new LinearLayoutParamsBuilder();
    }

    /** Tiny fluent helper for LinearLayout.LayoutParams. */
    public static final class LinearLayoutParamsBuilder {
        int w = ViewGroup.LayoutParams.WRAP_CONTENT;
        int h = ViewGroup.LayoutParams.WRAP_CONTENT;
        float weight = 0f;
        int ml, mt, mr, mb;

        public LinearLayoutParamsBuilder w(int v) { w = v; return this; }
        public LinearLayoutParamsBuilder h(int v) { h = v; return this; }
        public LinearLayoutParamsBuilder matchW() { w = ViewGroup.LayoutParams.MATCH_PARENT; return this; }
        public LinearLayoutParamsBuilder matchH() { h = ViewGroup.LayoutParams.MATCH_PARENT; return this; }
        public LinearLayoutParamsBuilder weight(float v) { weight = v; return this; }
        public LinearLayoutParamsBuilder m(int l, int t, int r, int b) { ml = l; mt = t; mr = r; mb = b; return this; }
        public LinearLayoutParamsBuilder mt(int t) { mt = t; return this; }
        public LinearLayoutParamsBuilder ml(int l) { ml = l; return this; }
        public LinearLayoutParamsBuilder mr(int r) { mr = r; return this; }

        public android.widget.LinearLayout.LayoutParams build() {
            android.widget.LinearLayout.LayoutParams p =
                    new android.widget.LinearLayout.LayoutParams(w, h, weight);
            p.setMargins(ml, mt, mr, mb);
            return p;
        }
    }

    public static android.widget.FrameLayout.LayoutParams flp(int w, int h, int gravity) {
        android.widget.FrameLayout.LayoutParams p = new android.widget.FrameLayout.LayoutParams(w, h, gravity);
        return p;
    }

    public static android.widget.FrameLayout.LayoutParams flpMargins(int w, int h, int gravity, int l, int t, int r, int b) {
        android.widget.FrameLayout.LayoutParams p = new android.widget.FrameLayout.LayoutParams(w, h, gravity);
        p.setMargins(l, t, r, b);
        return p;
    }

    /** 1dp hairline divider colour. */
    public static int hairline(int alpha) {
        return (Math.max(0, Math.min(255, alpha)) << 24) | 0x00FFFFFF;
    }

    public static void setMargins(View v, int l, int t, int r, int b) {
        ViewGroup.LayoutParams p = v.getLayoutParams();
        if (p instanceof ViewGroup.MarginLayoutParams) {
            ((ViewGroup.MarginLayoutParams) p).setMargins(l, t, r, b);
            v.setLayoutParams(p);
        }
    }

    public static int accentColor(Context c, LauncherConfig cfg) {
        return ThemePresets.accent(cfg == null ? 0 : cfg.accent);
    }
}
