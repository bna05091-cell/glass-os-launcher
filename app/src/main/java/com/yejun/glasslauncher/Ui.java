package com.yejun.glasslauncher;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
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

/** Small UI helpers shared by the frozen-glass screens. */
public final class Ui {
    private Ui() { }

    public static final Typeface TF_THIN = Typeface.create("sans-serif-thin", Typeface.NORMAL);
    public static final Typeface TF_LIGHT = Typeface.create("sans-serif-light", Typeface.NORMAL);
    public static final Typeface TF_REG = Typeface.create("sans-serif", Typeface.NORMAL);
    public static final Typeface TF_MED = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    public static final Typeface TF_BOLD = Typeface.create("sans-serif", Typeface.BOLD);
    public static final Typeface TF_BLACK = Typeface.create("sans-serif-black", Typeface.NORMAL);
    public static final Typeface TF_SERIF = Typeface.create("serif", Typeface.NORMAL);

    public static final int HAIRLINE = 0x26FFFFFF;       // barely visible white hairline (iOS)
    public static final int CARD_DARK = 0xE61C1C1E;      // iOS grouped background
    public static final int CARD_DARK_SOFT = 0xCC2C2C2E; // iOS secondary grouped background
    public static final int TEXT_PRIMARY = 0xFFFFFFFF;
    public static final int TEXT_SECONDARY = 0x99FFFFFF;
    public static final int TEXT_TERTIARY = 0x66FFFFFF;
    public static final int SYSTEM_RED = 0xFFFF453A;
    public static final int SYSTEM_GREEN = 0xFF30D158;
    public static final int SYSTEM_ORANGE = 0xFFFF9F0A;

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
        if (t == null) return;
        try { t.setShadowLayer(radiusPx, 0f, radiusPx * 0.18f, color); } catch (Throwable ignored) { }
    }

    public static GradientDrawable roundRect(int fill, int strokeWidthPx, int strokeColor, float radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(fill);
        d.setCornerRadius(radiusPx);
        if (strokeWidthPx > 0) d.setStroke(strokeWidthPx, strokeColor);
        return d;
    }

    public static GradientDrawable oval(int fill, int strokeWidthPx, int strokeColor) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(fill);
        if (strokeWidthPx > 0) d.setStroke(strokeWidthPx, strokeColor);
        return d;
    }

    /** iOS grouped inset list card: dark #1C1C1E with a 0.5dp hairline. */
    public static GradientDrawable darkCard(Context c, float radiusDp) {
        return roundRect(CARD_DARK, Math.max(1, dp(c, 0.5f)), HAIRLINE, dpf(c, radiusDp));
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
        if (v == null) return;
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

    /** Applies GPU blur to a view's own drawing on Android 12+ (API 31). Never throws. */
    public static void setBlur(View v, float radiusPx) {
        if (v == null) return;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return;
        try {
            if (!(radiusPx >= 1f)) {
                v.setRenderEffect(null);
            } else {
                float r = Math.min(radiusPx, 60f);
                v.setRenderEffect(RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP));
            }
        } catch (Throwable ignored) {
            try { v.setRenderEffect(null); } catch (Throwable ignored2) { }
        }
    }

    /** Runs the animation on a hardware layer for buttery 90/120Hz frames, then releases it. */
    public static void withHardwareLayer(View v, long durationMs) {
        if (v == null) return;
        try {
            v.setLayerType(View.LAYER_TYPE_HARDWARE, null);
            v.postDelayed(new Runnable() {
                @Override public void run() {
                    try {
                        if (v.getLayerType() == View.LAYER_TYPE_HARDWARE) v.setLayerType(View.LAYER_TYPE_NONE, null);
                    } catch (Throwable ignored) { }
                }
            }, Math.max(60L, durationMs));
        } catch (Throwable ignored) { }
    }

    /** Springy entrance: fade + slide up with a gentle overshoot. */
    public static void springIn(View v, long startDelay, float startTranslationY) {
        if (v == null) return;
        v.setAlpha(0f);
        v.setTranslationY(startTranslationY);
        v.animate().alpha(1f).translationY(0f).setStartDelay(startDelay)
                .setDuration(380).setInterpolator(new OvershootInterpolator(1.1f)).withLayer().start();
        withHardwareLayer(v, startDelay + 460);
    }

    public static void fadeSlideIn(View v, long startDelay, float startTranslationY, long duration) {
        if (v == null) return;
        v.setAlpha(0f);
        v.setTranslationY(startTranslationY);
        v.animate().alpha(1f).translationY(0f).setStartDelay(startDelay)
                .setDuration(duration).setInterpolator(new DecelerateInterpolator(1.8f)).withLayer().start();
        withHardwareLayer(v, startDelay + duration + 80);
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
        return new android.widget.FrameLayout.LayoutParams(w, h, gravity);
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
        if (v == null) return;
        ViewGroup.LayoutParams p = v.getLayoutParams();
        if (p instanceof ViewGroup.MarginLayoutParams) {
            ((ViewGroup.MarginLayoutParams) p).setMargins(l, t, r, b);
            v.setLayoutParams(p);
        }
    }

    public static int accentColor(Context c, LauncherConfig cfg) {
        return ThemePresets.accent(cfg == null ? 0 : cfg.accent);
    }

    // ---------------- Android 14 safe broadcast helpers ----------------

    /**
     * Registers a receiver with the mandatory RECEIVER_NOT_EXPORTED flag on Android 13+/14+
     * (targetSdk 34 throws SecurityException when the flag is omitted). Never throws.
     */
    public static boolean safeRegisterReceiver(Context ctx, BroadcastReceiver receiver, IntentFilter filter) {
        if (ctx == null || receiver == null || filter == null) return false;
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                ctx.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                ctx.registerReceiver(receiver, filter);
            }
            return true;
        } catch (Throwable ignored) {
            try {
                ctx.registerReceiver(receiver, filter);
                return true;
            } catch (Throwable ignored2) {
                return false;
            }
        }
    }

    public static void safeUnregisterReceiver(Context ctx, BroadcastReceiver receiver) {
        if (ctx == null || receiver == null) return;
        try { ctx.unregisterReceiver(receiver); } catch (Throwable ignored) { }
    }

    /** Reads the sticky battery broadcast safely on every API level (null when unavailable). */
    public static Intent stickyBattery(Context ctx) {
        if (ctx == null) return null;
        IntentFilter f = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        try {
            if (Build.VERSION.SDK_INT >= 33) return ctx.registerReceiver(null, f, Context.RECEIVER_NOT_EXPORTED);
            return ctx.registerReceiver(null, f);
        } catch (Throwable ignored) {
            try { return ctx.registerReceiver(null, f); } catch (Throwable ignored2) { return null; }
        }
    }

    /** Small mono SF-symbols style glyph view. */
    public static GlyphView glyph(Context c, int type, int color, float sizeDp) {
        return new GlyphView(c, type, color, sizeDp);
    }

    public static int colorWithAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | ((Math.max(0, Math.min(255, alpha))) << 24);
    }
}
