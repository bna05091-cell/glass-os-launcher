package com.yejun.glasslauncher;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.format.DateFormat;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Space;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * Full-screen iOS lock screen: small date, huge thin numeric clock, three mini glass widgets
 * (weather, circular battery ring, time/alarm), a quiet notification card, quick flashlight &
 * camera buttons and swipe-up to unlock. Never bypasses the device's own PIN/biometric security.
 */
public class LockScreenActivity extends Activity {

    public static final String EXTRA_PREVIEW = "preview";
    public static volatile boolean showing = false;

    private LauncherStore store;
    private LauncherConfig cfg;
    private BackdropView backdrop;
    private FrameLayout root;
    private LinearLayout content;
    private TextView timeView;
    private TextView timeStroke;
    private TextView ampmView;
    private TextView dateView;
    private RingView miniBatteryRing;
    private TextView miniBatteryText;
    private TextView miniWeatherTemp;
    private TextView miniTimeText;
    private TextView miniAlarmText;
    private GlyphView torchGlyph;
    private View torchButton;
    private View cameraButton;
    private View unlockButton;

    private final List<GlassView> glassViews = new ArrayList<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private String lastClock = "";
    private boolean torchOn = false;
    private String torchId = null;
    private CameraManager cameraManager;
    private BroadcastReceiver batteryReceiver;
    private GestureDetector gestures;

    private int insetTop, insetBottom;
    private float downY, downX, lastY;
    private long lastTime;
    private float velocityY;
    private boolean tracking = false, dragging = false;
    private int touchSlop;
    private boolean preview = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        showing = true;
        try {
            preview = getIntent() != null && getIntent().getBooleanExtra(EXTRA_PREVIEW, false);
            store = new LauncherStore(this);
            cfg = store.loadConfig();
            touchSlop = ViewConfiguration.get(this).getScaledTouchSlop();

            Window w = getWindow();
            w.setStatusBarColor(Color.TRANSPARENT);
            w.setNavigationBarColor(Color.TRANSPARENT);
            w.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                    | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                    | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                    | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                try { setShowWhenLocked(true); setTurnScreenOn(true); } catch (Throwable ignored) { }
            }
            hideSystemBars();

            buildUi();
            loadBackdrop();
            try { cameraManager = (CameraManager) getSystemService(Context.CAMERA_SERVICE); } catch (Throwable ignored) { }
            gestures = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
                @Override public boolean onDoubleTap(MotionEvent e) { unlock(); return true; }
            });

            batteryReceiver = new BroadcastReceiver() {
                @Override public void onReceive(Context context, Intent intent) {
                    try { updateBattery(intent); } catch (Throwable ignored) { }
                }
            };
            Ui.safeRegisterReceiver(this, batteryReceiver, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            Intent sticky = Ui.stickyBattery(this);
            if (sticky != null) updateBattery(sticky);

            handler.post(ticker);
            content.setAlpha(0f);
            content.setTranslationY(Ui.dpf(this, 26f));
            content.animate().alpha(1f).translationY(0f).setDuration(520)
                    .setInterpolator(new DecelerateInterpolator(1.6f)).withLayer().start();
            Ui.withHardwareLayer(content, 620);
        } catch (Throwable t) {
            CrashReporter.record(this, "LockScreenActivity.onCreate", t);
            try { finish(); } catch (Throwable ignored) { }
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
    }

    private void hideSystemBars() {
        try {
            Window w = getWindow();
            w.getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) w.setDecorFitsSystemWindows(false);
        } catch (Throwable ignored) { }
    }

    private void buildUi() {
        root = new FrameLayout(this);
        backdrop = new BackdropView(this);
        backdrop.setPreset(cfg.bgPreset);
        root.addView(backdrop, new FrameLayout.LayoutParams(-1, -1));

        // soft dark scrim for legibility
        View scrim = new View(this) {
            private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas canvas) {
                p.setShader(new LinearGradient(0, 0, 0, getHeight(),
                        new int[]{0x26000000, 0x00000000, 0x33000000, 0x8C000000},
                        new float[]{0f, 0.28f, 0.62f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawRect(0, 0, getWidth(), getHeight(), p);
            }
        };
        scrim.setWillNotDraw(false);
        root.addView(scrim, new FrameLayout.LayoutParams(-1, -1));

        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = Ui.dp(this, 18f);
        content.setPadding(pad, 0, pad, 0);

        if (preview) {
            TextView pv = Ui.text(this, "잠금화면 미리보기 · 위로 밀어서 해제", 11.5f, 0xB3FFFFFF, Ui.TF_MED);
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(-2, -2);
            plp.topMargin = Ui.dp(this, 18f);
            content.addView(pv, plp);
        }

        // battery pill (small, top of lock screen)
        GlassView pill = new GlassView(this);
        glassify(pill, 999f);
        pill.setPadding(Ui.dp(this, 12f), Ui.dp(this, 6f), Ui.dp(this, 14f), Ui.dp(this, 6f));
        LinearLayout pillRow = new LinearLayout(this);
        pillRow.setOrientation(LinearLayout.HORIZONTAL);
        pillRow.setGravity(Gravity.CENTER_VERTICAL);
        pillRow.addView(new GlyphView(this, GlyphView.BATTERY, 0xFFFFFFFF, 14f));
        TextView pillText = Ui.text(this, "배터리 --%", 11.5f, 0xE6FFFFFF, Ui.TF_MED);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-2, -2);
        blp.leftMargin = Ui.dp(this, 5f);
        pillRow.addView(pillText, blp);
        pill.addView(pillRow);
        pillText.setTag("lockBatteryText");
        LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(-2, -2);
        pillLp.topMargin = Ui.dp(this, preview ? 10f : 22f);
        content.addView(pill, pillLp);

        Space topSpace = new Space(this);
        content.addView(topSpace, new LinearLayout.LayoutParams(1, 0, 0.46f));

        // ---- date + huge thin numeric clock ----
        dateView = Ui.text(this, "", 15f, 0xE6FFFFFF, Ui.TF_MED);
        dateView.setLetterSpacing(0.01f);
        Ui.softShadow(dateView, Ui.dpf(this, 6f), 0x40000000);
        content.addView(dateView);

        LinearLayout timeRow = new LinearLayout(this);
        timeRow.setOrientation(LinearLayout.HORIZONTAL);
        timeRow.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        // iOS 26 liquid-glass numerals: tall, slender, translucent white digits with a soft
        // white stroke + glow so they look like glass rather than flat text.
        FrameLayout timeWrap = new FrameLayout(this);
        timeStroke = Ui.text(this, "0:00", 88f, 0x59FFFFFF, Ui.TF_LIGHT);
        try {
            timeStroke.getPaint().setStyle(Paint.Style.STROKE);
            timeStroke.getPaint().setStrokeWidth(Ui.dpf(this, 1.3f));
            timeStroke.getPaint().setStrokeJoin(Paint.Join.ROUND);
        } catch (Throwable ignored) { }
        timeStroke.setLetterSpacing(-0.04f);
        timeStroke.setGravity(Gravity.CENTER);
        timeStroke.setIncludeFontPadding(false);
        timeWrap.addView(timeStroke, new FrameLayout.LayoutParams(-2, -2));

        timeView = Ui.text(this, "0:00", 88f, 0xCCFFFFFF, Ui.TF_LIGHT);
        timeView.setLetterSpacing(-0.04f);
        timeView.setGravity(Gravity.CENTER);
        timeView.setIncludeFontPadding(false);
        try { timeView.setTextScaleX(1.24f); } catch (Throwable ignored) { }
        Ui.softShadow(timeView, Ui.dpf(this, 18f), 0x40FFFFFF);
        timeWrap.addView(timeView, new FrameLayout.LayoutParams(-2, -2));
        timeRow.addView(timeWrap);
        ampmView = Ui.text(this, "", 15f, 0xB3FFFFFF, Ui.TF_MED);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(-2, -2);
        alp.leftMargin = Ui.dp(this, 8f);
        alp.bottomMargin = Ui.dp(this, 14f);
        timeRow.addView(ampmView, alp);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-2, -2);
        tlp.topMargin = Ui.dp(this, 2f);
        content.addView(timeRow, tlp);

        // ---- three mini frosted widgets under the clock ----
        LinearLayout widgets = new LinearLayout(this);
        widgets.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 66f));
        wlp.topMargin = Ui.dp(this, 14f);
        widgets.addView(buildMiniWeather(), weightedMini());
        widgets.addView(buildMiniBattery(), weightedMini());
        widgets.addView(buildMiniTimeAlarm(), new LinearLayout.LayoutParams(0, -1, 1f));
        content.addView(widgets, wlp);

        hintView();
        Space midSpace = new Space(this);
        content.addView(midSpace, new LinearLayout.LayoutParams(1, 0, 1f));

        // quiet notification card
        GlassView notif = new GlassView(this);
        glassify(notif, 4f);
        notif.setPadding(Ui.dp(this, 14f), Ui.dp(this, 12f), Ui.dp(this, 14f), Ui.dp(this, 12f));
        LinearLayout nrow = new LinearLayout(this);
        nrow.setOrientation(LinearLayout.HORIZONTAL);
        nrow.setGravity(Gravity.CENTER_VERTICAL);
        SquircleIconView nicon = new SquircleIconView(this);
        try { nicon.setIcon(getDrawable(R.mipmap.ic_launcher)); } catch (Throwable ignored) { }
        nrow.addView(nicon, new LinearLayout.LayoutParams(Ui.dp(this, 34f), Ui.dp(this, 34f)));
        LinearLayout ncol = new LinearLayout(this);
        ncol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams nclp = new LinearLayout.LayoutParams(0, -2, 1f);
        nclp.leftMargin = Ui.dp(this, 10f);
        ncol.addView(Ui.text(this, "GlassOS 런처", 13f, 0xFFFFFFFF, Ui.TF_MED));
        TextView nbody = Ui.text(this, "화면을 켜면 이 잠금화면이 나타나요 · 왼쪽 끝 페이지는 Today View", 11f, 0xA6FFFFFF, Ui.TF_REG);
        nbody.setMaxLines(2);
        ncol.addView(nbody);
        nrow.addView(ncol, nclp);
        notif.addView(nrow);
        content.addView(notif, new LinearLayout.LayoutParams(-1, -2));

        // bottom quick actions
        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        torchButton = quickCircle(GlyphView.FLASHLIGHT, new View.OnClickListener() {
            @Override public void onClick(View v) { toggleTorch(); }
        });
        torchGlyph = (GlyphView) ((FrameLayout) torchButton).getChildAt(1);
        cameraButton = quickCircle(GlyphView.CAMERA, new View.OnClickListener() {
            @Override public void onClick(View v) { openCamera(); }
        });

        GlassView unlock = new GlassView(this);
        unlockButton = unlock;
        glassify(unlock, 999f);
        unlock.setPadding(Ui.dp(this, 18f), Ui.dp(this, 10f), Ui.dp(this, 18f), Ui.dp(this, 10f));
        TextView unlockText = Ui.text(this, "위로 밀어 잠금 해제", 12.5f, 0xE6FFFFFF, Ui.TF_MED);
        unlock.addView(unlockText, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        unlock.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { unlock(); }
        });
        Ui.pressable(unlockButton);

        bottom.addView(torchButton, new LinearLayout.LayoutParams(Ui.dp(this, 56f), Ui.dp(this, 56f)));
        bottom.addView(new Space(this), new LinearLayout.LayoutParams(0, 1, 1f));
        bottom.addView(unlockButton);
        bottom.addView(new Space(this), new LinearLayout.LayoutParams(0, 1, 1f));
        bottom.addView(cameraButton, new LinearLayout.LayoutParams(Ui.dp(this, 56f), Ui.dp(this, 56f)));
        LinearLayout.LayoutParams blp2 = new LinearLayout.LayoutParams(-1, -2);
        blp2.topMargin = Ui.dp(this, 14f);
        content.addView(bottom, blp2);

        root.addView(content, new FrameLayout.LayoutParams(-1, -1));
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        android.graphics.Insets i = insets.getInsets(WindowInsets.Type.systemBars());
                        insetTop = i.top;
                        insetBottom = i.bottom;
                    } else {
                        insetTop = insets.getSystemWindowInsetTop();
                        insetBottom = insets.getSystemWindowInsetBottom();
                    }
                    content.setPadding(content.getPaddingLeft(), insetTop, content.getPaddingRight(), insetBottom + Ui.dp(LockScreenActivity.this, 6f));
                } catch (Throwable ignored) { }
                return insets;
            }
        });
        setContentView(root);

        Ui.pressable(torchButton);
        Ui.pressable(cameraButton);
        updateClock(true);
    }

    private void hintView() {
        TextView hint = Ui.text(this, "위로 밀어서 잠금 해제", 11.5f, 0x80FFFFFF, Ui.TF_REG);
        hint.setLetterSpacing(0.05f);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-2, -2);
        hlp.topMargin = Ui.dp(this, 8f);
        content.addView(hint, hlp);
    }

    private LinearLayout.LayoutParams weightedMini() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1f);
        lp.rightMargin = Ui.dp(this, 8f);
        return lp;
    }

    private GlassView miniCard() {
        GlassView card = new GlassView(this);
        glassify(card, 2f);
        card.setPadding(Ui.dp(this, 10f), Ui.dp(this, 8f), Ui.dp(this, 10f), Ui.dp(this, 8f));
        return card;
    }

    private View buildMiniWeather() {
        GlassView card = miniCard();
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(new GlyphView(this, GlyphView.WEATHER, 0xE6FFFFFF, 14f));
        miniWeatherTemp = Ui.text(this, "--°", 16f, 0xFFFFFFFF, Ui.TF_MED);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.topMargin = Ui.dp(this, 3f);
        col.addView(miniWeatherTemp, lp);
        TextView cap = Ui.text(this, "날씨", 9.5f, 0x99FFFFFF, Ui.TF_MED);
        col.addView(cap);
        card.addView(col, new FrameLayout.LayoutParams(-1, -2));
        card.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                // opens the installed weather app (offline launcher has no network code)
                MainActivity host = null;
                try {
                    Intent i = getPackageManager().getLaunchIntentForPackage("com.sec.android.daemonapp");
                    if (i == null) i = getPackageManager().getLaunchIntentForPackage("com.google.android.apps.weather");
                    if (i != null) { i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(i); }
                    else android.widget.Toast.makeText(LockScreenActivity.this, "날씨 앱을 찾을 수 없어요", android.widget.Toast.LENGTH_SHORT).show();
                } catch (Throwable ignored) { }
            }
        });
        return card;
    }

    private View buildMiniBattery() {
        GlassView card = miniCard();
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout ringWrap = new FrameLayout(this);
        miniBatteryRing = new RingView(this);
        ringWrap.addView(miniBatteryRing, new FrameLayout.LayoutParams(-1, -1));
        row.addView(ringWrap, new LinearLayout.LayoutParams(Ui.dp(this, 32f), Ui.dp(this, 32f)));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-2, -2);
        clp.leftMargin = Ui.dp(this, 8f);
        miniBatteryText = Ui.text(this, "--%", 14f, 0xFFFFFFFF, Ui.TF_MED);
        col.addView(miniBatteryText);
        col.addView(Ui.text(this, "배터리", 9.5f, 0x99FFFFFF, Ui.TF_MED));
        row.addView(col, clp);
        card.addView(row, new FrameLayout.LayoutParams(-1, -2));
        return card;
    }

    private View buildMiniTimeAlarm() {
        GlassView card = miniCard();
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(new GlyphView(this, GlyphView.ALARM, 0xE6FFFFFF, 14f));
        miniTimeText = Ui.text(this, "--:--", 16f, 0xFFFFFFFF, Ui.TF_MED);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.topMargin = Ui.dp(this, 3f);
        col.addView(miniTimeText, lp);
        miniAlarmText = Ui.text(this, "알람", 9.5f, 0x99FFFFFF, Ui.TF_MED);
        miniAlarmText.setMaxLines(1);
        col.addView(miniAlarmText);
        card.addView(col, new FrameLayout.LayoutParams(-1, -2));
        return card;
    }

    private void glassify(GlassView gv, float extraRadiusDp) {
        glassViews.add(gv);
        gv.copyBackdropFrom(backdrop);
        float r = Ui.dpf(this, cfg.cornerRadiusDp + extraRadiusDp);
        int top = LauncherLogic.glassFillAlpha(cfg.glassOpacity);
        gv.setGlass(r, top, Math.max(4, (int) Math.round(top * 0.72)), LauncherLogic.glassBorderAlpha(cfg.borderBrightness), true);
        gv.setSliceBlur(Ui.dpf(this, 3f + cfg.bgBlur * 0.26f));
    }

    private View quickCircle(int glyphType, View.OnClickListener click) {
        FrameLayout holder = new FrameLayout(this);
        GlassView bg = new GlassView(this);
        glassify(bg, 999f);
        holder.addView(bg, new FrameLayout.LayoutParams(-1, -1));
        GlyphView glyph = new GlyphView(this, glyphType, 0xFFFFFFFF, 22f);
        holder.addView(glyph, new FrameLayout.LayoutParams(Ui.dp(this, 22f), Ui.dp(this, 22f), Gravity.CENTER));
        holder.setOnClickListener(click);
        return holder;
    }

    private void loadBackdrop() {
        // high-resolution wallpaper (async) then optional personal photo
        final int preset = cfg.bgPreset;
        try {
            new Thread(new Runnable() {
                @Override public void run() {
                    final Bitmap bmp = WallpaperLoader.loadWallpaper(getApplicationContext(), preset,
                            Math.max(getResources().getDisplayMetrics().widthPixels, getResources().getDisplayMetrics().heightPixels));
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            try {
                                if (bmp == null || isFinishing() || isDestroyed()) return;
                                backdrop.setWallpaper(bmp);
                                for (GlassView gv : new ArrayList<>(glassViews)) gv.copyBackdropFrom(backdrop);
                            } catch (Throwable ignored) { }
                        }
                    });
                }
            }, "lockscreen-wallpaper").start();
        } catch (Throwable ignored) { }

        if (cfg.photoUri == null || cfg.photoUri.isEmpty()) return;
        final String uri = cfg.photoUri;
        final int blur = Math.min(100, cfg.bgBlur + 18);
        try {
            new Thread(new Runnable() {
                @Override public void run() {
                    final Bitmap bmp = BackdropLoader.loadBlurred(getApplicationContext(), uri, blur);
                    if (bmp == null) return;
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            try {
                                if (isFinishing() || isDestroyed()) return;
                                backdrop.setPhoto(bmp);
                                backdrop.setDimPhoto(true);
                                for (GlassView gv : new ArrayList<>(glassViews)) {
                                    try { gv.copyBackdropFrom(backdrop); } catch (Throwable ignored) { }
                                }
                            } catch (Throwable ignored) { }
                        }
                    });
                }
            }, "lockscreen-photo").start();
        } catch (Throwable ignored) { }
    }

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            try { updateClock(false); } catch (Throwable ignored) { }
            if (!isFinishing() && !isDestroyed()) handler.postDelayed(this, 1000);
        }
    };

    private void updateClock(boolean force) {
        Calendar c = Calendar.getInstance();
        boolean use24 = DateFormat.is24HourFormat(this);
        int hour = c.get(Calendar.HOUR_OF_DAY);
        int minute = c.get(Calendar.MINUTE);
        String t = LauncherLogic.formatClockNumeric(hour, minute, use24);
        if (force || !t.equals(lastClock)) {
            lastClock = t;
            timeView.setText(t);
            if (timeStroke != null) timeStroke.setText(t);
            float sp = t.length() >= 7 ? 68f : (t.length() >= 6 ? 84f : 94f);
            timeView.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, sp);
            if (timeStroke != null) timeStroke.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, sp);
            ampmView.setText(use24 ? "" : LauncherLogic.formatAmPm(hour));
            dateView.setText(LauncherLogic.formatDateKorean(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH)));
            if (miniTimeText != null) miniTimeText.setText(t);
        }
    }

    private void updateBattery(Intent intent) {
        if (intent == null) return;
        int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        int status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        if (level < 0 || scale <= 0) return;
        int pct = Math.round(level * 100f / scale);
        boolean charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL;
        boolean full = status == BatteryManager.BATTERY_STATUS_FULL;
        String text = LauncherLogic.batteryStatusText(pct, charging, full);
        try {
            View tv = content.findViewWithTag("lockBatteryText");
            if (tv instanceof TextView) ((TextView) tv).setText(text);
            if (miniBatteryRing != null) miniBatteryRing.setProgress(pct, charging || full ? Ui.SYSTEM_GREEN : ThemePresets.accent(cfg.accent));
            if (miniBatteryText != null) miniBatteryText.setText(pct + "%");
        } catch (Throwable ignored) { }
    }

    private void toggleTorch() {
        if (cameraManager == null) return;
        try {
            if (torchId == null) {
                for (String id : cameraManager.getCameraIdList()) {
                    CameraCharacteristics ch = cameraManager.getCameraCharacteristics(id);
                    Boolean hasFlash = ch.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                    if (hasFlash != null && hasFlash) { torchId = id; break; }
                }
            }
            if (torchId == null) {
                toast("이 기기에는 손전등이 없어요");
                return;
            }
            torchOn = !torchOn;
            cameraManager.setTorchMode(torchId, torchOn);
            if (torchGlyph != null) torchGlyph.setColor(torchOn ? ThemePresets.accent(cfg.accent) : 0xFFFFFFFF);
            Ui.haptic(torchButton, HapticFeedbackConstants.VIRTUAL_KEY);
        } catch (CameraAccessException | RuntimeException e) {
            torchOn = false;
            toast("손전등을 켤 수 없어요 (카메라 권한 또는 다른 앱이 카메라를 쓰는 중일 수 있어요)");
        } catch (Throwable t) {
            torchOn = false;
        }
    }

    private void toast(String s) {
        try { android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_SHORT).show(); } catch (Throwable ignored) { }
    }

    private void openCamera() {
        try {
            Intent i = new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            finish();
        } catch (Throwable t) {
            try {
                Intent i = new Intent("android.media.action.IMAGE_CAPTURE");
                startActivity(i);
                finish();
            } catch (Throwable t2) {
                toast("카메라 앱을 찾을 수 없어요");
            }
        }
    }

    private boolean unlocking = false;

    private void unlock() {
        if (unlocking) return;
        unlocking = true;
        Ui.haptic(root, HapticFeedbackConstants.VIRTUAL_KEY);
        try {
            content.animate().translationY(-Math.max(content.getHeight(), 1) * 0.35f).alpha(0f).setDuration(170)
                    .setInterpolator(new DecelerateInterpolator()).start();
        } catch (Throwable ignored) { }
        handler.postDelayed(new Runnable() {
            @Override public void run() {
                try { if (!isFinishing()) finish(); } catch (Throwable ignored) { }
            }
        }, 150);
    }

    @Override
    public void finish() {
        super.finish();
        try { overridePendingTransition(0, 0); } catch (Throwable ignored) { }
    }

    // ---- swipe up gesture ----

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        try {
            if (gestures != null) gestures.onTouchEvent(ev);
            int action = ev.getActionMasked();
            switch (action) {
                case MotionEvent.ACTION_DOWN:
                    downY = ev.getRawY();
                    downX = ev.getRawX();
                    lastY = downY;
                    lastTime = ev.getEventTime();
                    velocityY = 0;
                    tracking = true;
                    dragging = false;
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (tracking && !dragging) {
                        float dy = ev.getRawY() - downY;
                        float dx = ev.getRawX() - downX;
                        if (dy < -touchSlop && Math.abs(dy) > Math.abs(dx) * 1.15f) {
                            dragging = true;
                            MotionEvent cancel = MotionEvent.obtain(ev);
                            cancel.setAction(MotionEvent.ACTION_CANCEL);
                            super.dispatchTouchEvent(cancel);
                            cancel.recycle();
                        }
                    }
                    if (dragging) {
                        float dy = ev.getRawY() - downY;
                        long dt = Math.max(1, ev.getEventTime() - lastTime);
                        velocityY = (ev.getRawY() - lastY) / dt * 1000f;
                        lastY = ev.getRawY();
                        lastTime = ev.getEventTime();
                        float drag = Math.min(0, dy);
                        content.setTranslationY(drag * 0.88f);
                        float frac = Math.min(1f, -drag / (getResources().getDisplayMetrics().heightPixels * 0.55f));
                        content.setAlpha(1f - frac * 0.75f);
                        backdrop.setTranslationY(drag * 0.35f);
                        return true;
                    }
                    break;
                case MotionEvent.ACTION_UP:
                    if (dragging) {
                        float dy = ev.getRawY() - downY;
                        boolean fast = velocityY < -900f;
                        boolean far = dy < -getResources().getDisplayMetrics().heightPixels * 0.10f;
                        dragging = false;
                        tracking = false;
                        if (fast || far) unlock(); else springBack();
                        return true;
                    }
                    tracking = false;
                    break;
                case MotionEvent.ACTION_CANCEL:
                    if (dragging) {
                        dragging = false;
                        tracking = false;
                        springBack();
                        return true;
                    }
                    tracking = false;
                    break;
            }
            return super.dispatchTouchEvent(ev);
        } catch (Throwable t) {
            return false;
        }
    }

    private void springBack() {
        try {
            content.animate().translationY(0f).alpha(1f).setDuration(460)
                    .setInterpolator(new OvershootInterpolator(1.4f)).start();
            backdrop.animate().translationY(0f).setDuration(460)
                    .setInterpolator(new OvershootInterpolator(1.2f)).start();
        } catch (Throwable ignored) { }
    }

    @Override
    public void onBackPressed() {
        unlock();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        showing = false;
        handler.removeCallbacksAndMessages(null);
        if (batteryReceiver != null) {
            Ui.safeUnregisterReceiver(this, batteryReceiver);
            batteryReceiver = null;
        }
        if (torchOn && cameraManager != null && torchId != null) {
            try { cameraManager.setTorchMode(torchId, false); } catch (Throwable ignored) { }
        }
    }
}
