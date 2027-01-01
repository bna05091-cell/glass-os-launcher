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
import java.util.Locale;

/**
 * Full-screen iOS liquid-glass lock screen / StandBy clock preview.
 *
 * Shown over the keyguard when the screen turns on (LockScreenService) or as a preview from the
 * home clock / editor. It never bypasses the device's own PIN/pattern/biometric security: swiping
 * up simply finishes this activity, revealing the OS lock screen or home underneath.
 * Escape hatches: swipe up, double tap, "홈으로" pill button, or the Back button.
 */
public class LockScreenActivity extends Activity {

    public static final String EXTRA_PREVIEW = "preview";
    /** True while a lock screen instance is visible (used by the service to avoid duplicates). */
    public static volatile boolean showing = false;

    private LauncherStore store;
    private LauncherConfig cfg;
    private BackdropView backdrop;
    private FrameLayout root;
    private LinearLayout content;
    private LinearLayout topBlock;
    private View batteryPill;
    private TextView batteryPillText;
    private TextView timeView;
    private TextView dateView;
    private TextView hintView;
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
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        }
        hideSystemBars();

        buildUi();
        loadBackdropPhoto();
        cameraManager = (CameraManager) getSystemService(Context.CAMERA_SERVICE);
        gestures = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDoubleTap(MotionEvent e) { unlock(); return true; }
        });

        batteryReceiver = new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                updateBattery(intent);
            }
        };
        IntentFilter f = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        Intent sticky;
        if (Build.VERSION.SDK_INT >= 33) sticky = registerReceiver(batteryReceiver, f, Context.RECEIVER_NOT_EXPORTED);
        else sticky = registerReceiver(batteryReceiver, f);
        if (sticky != null) updateBattery(sticky);

        handler.post(ticker);
        // entrance: content fades/slides up softly like iOS wake
        content.setAlpha(0f);
        content.setTranslationY(Ui.dpf(this, 26f));
        content.animate().alpha(1f).translationY(0f).setDuration(520)
                .setInterpolator(new DecelerateInterpolator(1.6f)).start();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
    }

    private void hideSystemBars() {
        Window w = getWindow();
        w.getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try { w.setDecorFitsSystemWindows(false); } catch (Throwable ignored) { }
        }
    }

    private void buildUi() {
        root = new FrameLayout(this);
        backdrop = new BackdropView(this);
        backdrop.setPreset(cfg.bgPreset);
        backdrop.setScaleX(1.08f);
        backdrop.setScaleY(1.08f);
        root.addView(backdrop, new FrameLayout.LayoutParams(-1, -1));

        // soft dark gradient scrim for depth/legibility on the lower half
        View scrim = new View(this) {
            private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas canvas) {
                p.setShader(new LinearGradient(0, 0, 0, getHeight(),
                        new int[]{0x33000000, 0x00000000, 0x33000000, 0x8C000000},
                        new float[]{0f, 0.28f, 0.62f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawRect(0, 0, getWidth(), getHeight(), p);
            }
        };
        scrim.setWillNotDraw(true);
        root.addView(scrim, new FrameLayout.LayoutParams(-1, -1));

        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = Ui.dp(this, 22f);
        content.setPadding(pad, 0, pad, 0);

        // mini preview label
        if (preview) {
            TextView pv = Ui.text(this, "잠금화면 미리보기 · 위로 밀어서 해제", 11.5f, 0xCCFFFFFF, Ui.TF_MED);
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(-2, -2);
            plp.topMargin = Ui.dp(this, 14f);
            content.addView(pv, plp);
        }

        // battery pill (iOS lock screen style)
        GlassView pill = new GlassView(this);
        glassify(pill, 999f);
        pill.setPadding(Ui.dp(this, 13f), Ui.dp(this, 7f), Ui.dp(this, 15f), Ui.dp(this, 7f));
        LinearLayout pillRow = new LinearLayout(this);
        pillRow.setOrientation(LinearLayout.HORIZONTAL);
        pillRow.setGravity(Gravity.CENTER_VERTICAL);
        GlyphView bat = new GlyphView(this, GlyphView.BATTERY, 0xFFFFFFFF, 16f);
        pillRow.addView(bat);
        batteryPillText = Ui.text(this, "배터리 --%", 12.5f, 0xEEFFFFFF, Ui.TF_MED);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-2, -2);
        blp.leftMargin = Ui.dp(this, 6f);
        pillRow.addView(batteryPillText, blp);
        pill.addView(pillRow);
        batteryPill = pill;
        LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(-2, -2);
        pillLp.topMargin = Ui.dp(this, preview ? 10f : 26f);
        content.addView(pill, pillLp);

        Space topSpace = new Space(this);
        content.addView(topSpace, new LinearLayout.LayoutParams(1, 0, 0.62f));

        // date
        dateView = Ui.text(this, "", 17.5f, 0xEEFFFFFF, Ui.TF_MED);
        dateView.setLetterSpacing(0.02f);
        Ui.softShadow(dateView, Ui.dpf(this, 8f), 0x40000000);
        content.addView(dateView);

        // huge depth clock
        timeView = Ui.text(this, "00:00", 82f, 0xFFFFFFFF, clockTypeface(cfg.clockStyle));
        timeView.setLetterSpacing(-0.03f);
        timeView.setGravity(Gravity.CENTER);
        Ui.softShadow(timeView, Ui.dpf(this, 18f), 0x66000000);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-2, -2);
        tlp.topMargin = Ui.dp(this, 2f);
        content.addView(timeView, tlp);

        hintView = Ui.text(this, "위로 밀어서 잠금 해제", 12f, 0x99FFFFFF, Ui.TF_REG);
        hintView.setLetterSpacing(0.06f);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-2, -2);
        hlp.topMargin = Ui.dp(this, 6f);
        content.addView(hintView, hlp);

        Space midSpace = new Space(this);
        content.addView(midSpace, new LinearLayout.LayoutParams(1, 0, 1f));

        // glass notification preview card
        GlassView notif = new GlassView(this);
        glassify(notif, 4f);
        notif.setPadding(Ui.dp(this, 14f), Ui.dp(this, 13f), Ui.dp(this, 14f), Ui.dp(this, 13f));
        LinearLayout nrow = new LinearLayout(this);
        nrow.setOrientation(LinearLayout.HORIZONTAL);
        nrow.setGravity(Gravity.CENTER_VERTICAL);
        SquircleIconView nicon = new SquircleIconView(this);
        nicon.setIcon(getDrawable(R.mipmap.ic_launcher));
        nrow.addView(nicon, new LinearLayout.LayoutParams(Ui.dp(this, 38f), Ui.dp(this, 38f)));
        LinearLayout ncol = new LinearLayout(this);
        ncol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams nclp = new LinearLayout.LayoutParams(0, -2, 1f);
        nclp.leftMargin = Ui.dp(this, 11f);
        TextView ntitle = Ui.text(this, "GlassOS 런처", 13.5f, 0xFFFFFFFF, Ui.TF_BOLD);
        TextView nbody = Ui.text(this, "화면을 켜면 이 잠금화면이 나타나요 · 오른쪽 끝 페이지는 앱 보관함", 11.5f, 0xB3FFFFFF, Ui.TF_REG);
        nbody.setMaxLines(2);
        TextView ntime = Ui.text(this, "지금", 11f, 0x99FFFFFF, Ui.TF_REG);
        ncol.addView(ntitle);
        ncol.addView(nbody);
        nrow.addView(ncol, nclp);
        LinearLayout.LayoutParams ntlp = new LinearLayout.LayoutParams(-2, -2);
        ntlp.leftMargin = Ui.dp(this, 6f);
        nrow.addView(ntime, ntlp);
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
        unlock.setPadding(Ui.dp(this, 18f), Ui.dp(this, 11f), Ui.dp(this, 18f), Ui.dp(this, 11f));
        TextView unlockText = Ui.text(this, "홈으로  ↑", 13f, 0xFFFFFFFF, Ui.TF_MED);
        unlock.addView(unlockText, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        unlock.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { unlock(); }
        });
        Ui.pressable(unlockButton);

        bottom.addView(torchButton, new LinearLayout.LayoutParams(Ui.dp(this, 58f), Ui.dp(this, 58f)));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(0, 1, 1f);
        bottom.addView(new Space(this), sp);
        bottom.addView(unlockButton);
        bottom.addView(new Space(this), new LinearLayout.LayoutParams(0, 1, 1f));
        bottom.addView(cameraButton, new LinearLayout.LayoutParams(Ui.dp(this, 58f), Ui.dp(this, 58f)));
        LinearLayout.LayoutParams blp2 = new LinearLayout.LayoutParams(-1, -2);
        blp2.topMargin = Ui.dp(this, 14f);
        content.addView(bottom, blp2);

        root.addView(content, new FrameLayout.LayoutParams(-1, -1));
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    android.graphics.Insets i = insets.getInsets(WindowInsets.Type.systemBars());
                    insetTop = i.top;
                    insetBottom = i.bottom;
                } else {
                    insetTop = insets.getSystemWindowInsetTop();
                    insetBottom = insets.getSystemWindowInsetBottom();
                }
                content.setPadding(content.getPaddingLeft(), insetTop, content.getPaddingRight(), insetBottom + Ui.dp(LockScreenActivity.this, 6f));
                return insets;
            }
        });
        setContentView(root);

        // subtle press animation on quick buttons
        Ui.pressable(torchButton);
        Ui.pressable(cameraButton);
    }

    private android.graphics.Typeface clockTypeface(int style) {
        if (style == 0) return Ui.TF_LIGHT;
        if (style == 2) return Ui.TF_SERIF;
        return Ui.TF_BLACK;
    }

    private void glassify(GlassView gv, float radiusPx) {
        glassViews.add(gv);
        gv.copyBackdropFrom(backdrop);
        int top = LauncherLogic.glassFillAlpha(cfg.glassOpacity);
        gv.setGlass(radiusPx, top, Math.max(6, top / 2), LauncherLogic.glassBorderAlpha(cfg.borderBrightness), true);
        gv.setSliceBlur(Ui.dpf(this, 3f + cfg.bgBlur * 0.30f));
    }

    private View quickCircle(int glyphType, View.OnClickListener click) {
        FrameLayout holder = new FrameLayout(this);
        GlassView bg = new GlassView(this);
        glassify(bg, 999f);
        holder.addView(bg, new FrameLayout.LayoutParams(-1, -1));
        GlyphView glyph = new GlyphView(this, glyphType, 0xFFFFFFFF, 24f);
        FrameLayout.LayoutParams glp = new FrameLayout.LayoutParams(Ui.dp(this, 24f), Ui.dp(this, 24f), Gravity.CENTER);
        holder.addView(glyph, glp);
        holder.setOnClickListener(click);
        return holder;
    }

    private void loadBackdropPhoto() {
        if (cfg.photoUri == null || cfg.photoUri.isEmpty()) {
            Ui.setBlur(backdrop, Ui.dpf(this, 2f + cfg.bgBlur * 0.10f));
            return;
        }
        final String uri = cfg.photoUri;
        final int blur = Math.min(100, cfg.bgBlur + 18);
        new Thread(new Runnable() {
            @Override public void run() {
                final Bitmap bmp = BackdropLoader.loadBlurred(getApplicationContext(), uri, blur);
                if (bmp == null) return;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (isFinishing() || isDestroyed()) return;
                        backdrop.setPhoto(bmp);
                        backdrop.setDimPhoto(true);
                        for (GlassView gv : glassViews) {
                            try { gv.copyBackdropFrom(backdrop); } catch (Throwable ignored) { }
                        }
                    }
                });
            }
        }, "lockscreen-photo").start();
    }

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            updateClock();
            handler.postDelayed(this, 1000);
        }
    };

    private void updateClock() {
        Calendar c = Calendar.getInstance();
        boolean use24 = DateFormat.is24HourFormat(this);
        String t = LauncherLogic.formatClock(c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), use24);
        if (!t.equals(lastClock)) {
            lastClock = t;
            timeView.setText(t);
            float sp = t.length() >= 7 ? 58f : (t.length() >= 6 ? 76f : 88f);
            timeView.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, sp);
            dateView.setText(LauncherLogic.formatDateKorean(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH)));
        }
    }

    private void updateBattery(Intent intent) {
        if (intent == null || batteryPillText == null) return;
        int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        int status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        if (level < 0 || scale <= 0) return;
        int pct = Math.round(level * 100f / scale);
        boolean charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL;
        boolean full = status == BatteryManager.BATTERY_STATUS_FULL;
        String text = LauncherLogic.batteryStatusText(pct, charging, full);
        batteryPillText.setText(text);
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
                android.widget.Toast.makeText(this, "이 기기에는 손전등이 없어요", android.widget.Toast.LENGTH_SHORT).show();
                return;
            }
            torchOn = !torchOn;
            cameraManager.setTorchMode(torchId, torchOn);
            torchGlyph.setColor(torchOn ? ThemePresets.accent(cfg.accent) : 0xFFFFFFFF);
            Ui.haptic(torchButton, HapticFeedbackConstants.VIRTUAL_KEY);
        } catch (CameraAccessException | RuntimeException e) {
            torchOn = false;
            android.widget.Toast.makeText(this, "손전등을 켤 수 없어요 (다른 앱이 카메라를 쓰는 중일 수 있어요)", android.widget.Toast.LENGTH_SHORT).show();
        }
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
                android.widget.Toast.makeText(this, "카메라 앱을 찾을 수 없어요", android.widget.Toast.LENGTH_SHORT).show();
            }
        }
    }

    private boolean unlocking = false;

    private void unlock() {
        if (unlocking) return;
        unlocking = true;
        Ui.haptic(root, HapticFeedbackConstants.VIRTUAL_KEY);
        content.animate().translationY(-Math.max(content.getHeight(), 1) * 0.35f).alpha(0f).setDuration(170)
                .setInterpolator(new DecelerateInterpolator()).start();
        handler.postDelayed(new Runnable() {
            @Override public void run() {
                if (!isFinishing()) finish();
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
                    if (fast || far) {
                        unlock();
                    } else {
                        springBack();
                    }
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
    }

    private void springBack() {
        content.animate().translationY(0f).alpha(1f).setDuration(460)
                .setInterpolator(new OvershootInterpolator(1.4f)).start();
        backdrop.animate().translationY(0f).setDuration(460)
                .setInterpolator(new OvershootInterpolator(1.2f)).start();
    }

    @Override
    public void onBackPressed() {
        // Back = safe escape (never traps the user on the lock screen)
        unlock();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        showing = false;
        handler.removeCallbacks(ticker);
        if (batteryReceiver != null) {
            try { unregisterReceiver(batteryReceiver); } catch (Throwable ignored) { }
        }
        if (torchOn && cameraManager != null && torchId != null) {
            try { cameraManager.setTorchMode(torchId, false); } catch (Throwable ignored) { }
        }
    }
}
