package com.yejun.glasslauncher;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.role.RoleManager;
import android.app.DatePickerDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.provider.Settings;
import android.text.InputType;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.view.animation.RotateAnimation;
import android.widget.DatePicker;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * GlassOS Launcher — refined iOS 18/26 style Android home screen (HOME intent).
 *
 * Three-page structure: [left] Today View widgets → [middle] home app grid with glass folders →
 * [right] App Library. 100% offline: the INTERNET permission is declared but no code sends data.
 * Every risky path (app loading, view building, timers) is guarded so a single bad icon can never
 * take down the launcher; uncaught crashes are recorded by {@link CrashReporter}.
 */
public class MainActivity extends Activity {

    private static final int REQ_PHOTO = 1001;
    private static final int REQ_PERM = 1002;
    private static final int REQ_HOME_ROLE = 1003;

    // ---- state ----
    private LauncherStore store;
    private LauncherConfig cfg;      // committed
    private LauncherConfig shown;    // rendered (live preview while editing)
    private AppLayout layoutData;
    private List<AppEntry> apps = new ArrayList<>();
    private final Map<String, AppEntry> appMap = new HashMap<>();
    private final Set<String> installedSet = new HashSet<>();
    private List<String> recent = new ArrayList<>();
    private boolean appsLoaded = false;
    private boolean appsLoading = false;
    private String appsLoadError = "";
    private boolean destroyed = false;

    // ---- views ----
    private FrameLayout root;
    private BackdropView backdrop;
    private LinearLayout homeContent;
    private SnapPager pager;
    private LinearLayout dotsRow;
    private DynamicIslandView island;
    private AppLibraryPage libraryPage;
    private EditSheetView editSheet;
    private TodayViewPage todayPage;
    private final List<View> overlayStack = new ArrayList<>();
    private final List<GlassView> activeGlassViews = new ArrayList<>();
    private final List<View> jiggleViews = new ArrayList<>();
    private final List<View> dockJiggleViews = new ArrayList<>();
    private final List<Runnable> badgeRefreshers = new ArrayList<>();
    private int badgeStartForPages = -1;

    private final List<View> dotViews = new ArrayList<>();
    private final List<Integer> dotPages = new ArrayList<>();
    private final List<Boolean> dotIcons = new ArrayList<>();

    // ---- clock / battery / storage refs ----
    private TextView clockTime, clockDate, clockAmPm;
    private TextView homeBatteryPct, homeBatteryStatus, homeStorageLine;
    private RingView batteryRing;
    private TextView batteryRingText, batteryCardStatus;
    private TextView storageFree, storageDetail;
    private ProgressBar storageBar;
    private String lastClockText = "";
    private int lastBatteryPct = 100;
    private boolean lastBatteryCharging = false, lastBatteryFull = false;
    private String lastIslandClock = "";

    // ---- misc ----
    private final Handler handler = new Handler(Looper.getMainLooper());
    private int insetTop = 0, insetBottom = 0;
    private int pagerRows = 3;
    private int maxPagerHeight = 0;
    private boolean editMode = false;
    private int pagerPage = 1; // page 0 = Today View, page 1 = first home page
    private boolean batteryRegistered = false;
    private BroadcastReceiver batteryReceiver;
    private BroadcastReceiver packageReceiver;
    private boolean rebuilding = false;
    private boolean lastOverlayGranted = true;
    private PermissionSheet gateSheet; // v1.1.5: mandatory permission start gate

    // ---- photo & wallpaper ----
    private Bitmap currentPhoto;
    private String loadedPhotoUri = "";
    private int loadedPhotoBlur = -1;
    private int photoToken = 0;
    private final Runnable photoReload = new Runnable() {
        @Override public void run() { loadPhotoNow(); }
    };
    private Bitmap currentWallpaper;
    private int loadedWallpaperPreset = -1;
    private int wallpaperToken = 0;

    // ---- live preview coalescing ----
    private boolean rebuildScheduled = false;
    private final Runnable rebuildRunnable = new Runnable() {
        @Override public void run() {
            rebuildScheduled = false;
            rebuildHome();
        }
    };

    // ---- home blur animation ----
    private android.animation.ValueAnimator homeBlurAnim;
    private float homeBlurCurrent = 0f;

    // ---- gestures ----
    private int touchSlop;
    private float gDownX, gDownY;
    private boolean gTracking = false, gConsumed = false;
    private int gMode = 0; // 0 none · 1 pull-down → Spotlight · 2 top-right pull-down → Control Center
    private boolean gAllowUp = false; // swipe up on the home grid → App Library

    private final Runnable badgeListener = new Runnable() {
        @Override public void run() {
            runBadgeRefreshers();
        }
    };

    // =================================================================== lifecycle

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        try {
            touchSlop = ViewConfiguration.get(this).getScaledTouchSlop();
            store = new LauncherStore(this);
            cfg = store.loadConfig();
            shown = cfg.copy();
            recent = store.loadRecent();
            layoutData = store.loadLayout();

            setupWindow();

            // Load installed apps synchronously so the very first frame shows the full icon grid
            // and dock (no "앱을 불러오는 중" state on a normal device).
            loadAppsBlocking();

            root = new FrameLayout(this);
            root.setBackgroundColor(0xFF0B0E17);
            lastOverlayGranted = Settings.canDrawOverlays(this);

            backdrop = new BackdropView(this);
            backdrop.setPreset(shown.bgPreset);
            root.addView(backdrop, new FrameLayout.LayoutParams(-1, -1));

            homeContent = new LinearLayout(this);
            homeContent.setOrientation(LinearLayout.VERTICAL);
            root.addView(homeContent, new FrameLayout.LayoutParams(-1, -1));

            island = new DynamicIslandView(this);
            island.setVisibility(View.GONE);

            root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
                @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                    try {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            android.graphics.Insets i = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                            insetTop = i.top;
                            insetBottom = i.bottom;
                        } else {
                            insetTop = insets.getSystemWindowInsetTop();
                            insetBottom = insets.getSystemWindowInsetBottom();
                            if (Build.VERSION.SDK_INT >= 28) {
                                try {
                                    android.view.DisplayCutout dc = insets.getDisplayCutout();
                                    if (dc != null) {
                                        insetTop = Math.max(insetTop, dc.getSafeInsetTop());
                                        insetBottom = Math.max(insetBottom, dc.getSafeInsetBottom());
                                    }
                                } catch (Throwable ignored) { }
                            }
                        }
                        applyInsets();
                    } catch (Throwable ignored) { }
                    return insets;
                }
            });

            setContentView(root);
            applyInsets();
            rebuildHome();

            handler.post(ticker);
            ensureLockService();
            applyAssistiveTouchSetting();

            // v1.1.5: mandatory start gate — the home screen is never entered until every
            // permission is granted (or does not apply on this device).
            enforcePermissionGate();

            if (CrashReporter.hasReport(this)) {
                handler.postDelayed(new Runnable() {
                    @Override public void run() {
                        if (destroyed) return;
                        if (gateSheet != null) return; // the permission gate always comes first
                        try { CrashReporter.showDialogIfAny(MainActivity.this); } catch (Throwable ignored) { }
                    }
                }, 450);
            } else if (!store.isWelcomeDone() && !store.isOnboardingDone()) {
                handler.postDelayed(new Runnable() {
                    @Override public void run() {
                        if (!destroyed && overlayStack.isEmpty() && gateSheet == null) showWelcome();
                    }
                }, 650);
            }

            final Intent launchIntent = getIntent();
            handler.postDelayed(new Runnable() {
                @Override public void run() {
                    if (!destroyed) handleActionIntent(launchIntent);
                }
            }, 500);
        } catch (Throwable t) {
            CrashReporter.record(this, "MainActivity.onCreate", t);
            try { showFatalFallback(t); } catch (Throwable ignored) { }
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        try {
            setIntent(intent);
            handleActionIntent(intent);
        } catch (Throwable ignored) { }
    }

    private void handleActionIntent(Intent intent) {
        if (gateSheet != null) return; // v1.1.5: while the start gate is up no launcher shortcut can act
        if (intent == null || intent.getAction() == null) return;
        String a = intent.getAction();
        if (AssistiveTouchService.ACTION_HOME.equals(a)) goToHome();
        else if (AssistiveTouchService.ACTION_CONTROL_CENTER.equals(a)) {
            if (overlayStack.isEmpty()) openControlCenter();
        } else if (AssistiveTouchService.ACTION_LOCK.equals(a)) openLockPreview();
        else if (AssistiveTouchService.ACTION_SPOTLIGHT.equals(a)) { if (overlayStack.isEmpty()) openSpotlight(); }
        else if (AssistiveTouchService.ACTION_LIBRARY.equals(a)) goToLibrary();
    }

    private void setupWindow() {
        // Edge-to-edge, full-bleed on all four sides (status bar, nav bar, punch-hole cutout).
        Window w = getWindow();
        w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        w.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS | WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION);
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                w.setStatusBarContrastEnforced(false);
                w.setNavigationBarContrastEnforced(false);
            } catch (Throwable ignored) { }
        }
        if (Build.VERSION.SDK_INT >= 28) {
            try {
                WindowManager.LayoutParams attrs = w.getAttributes();
                attrs.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
                w.setAttributes(attrs);
            } catch (Throwable ignored) { }
        }
        w.getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                w.setDecorFitsSystemWindows(false);
                android.view.WindowInsetsController c = w.getInsetsController();
                if (c != null) {
                    c.setSystemBarsAppearance(0,
                            android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                                    | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
                }
            } catch (Throwable ignored) { }
        }
    }

    private void applyInsets() {
        if (homeContent != null) {
            homeContent.setPadding(Ui.dp(this, 14f), insetTop + Ui.dp(this, 3f), Ui.dp(this, 14f), insetBottom + Ui.dp(this, 2f));
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        registerBattery();
        BadgeStore.addListener(badgeListener);
        if (packageReceiver == null) {
            packageReceiver = new BroadcastReceiver() {
                @Override public void onReceive(Context context, Intent intent) {
                    try { loadAppsAsync(); } catch (Throwable ignored) { }
                }
            };
            IntentFilter f = new IntentFilter();
            f.addAction(Intent.ACTION_PACKAGE_ADDED);
            f.addAction(Intent.ACTION_PACKAGE_REMOVED);
            f.addAction(Intent.ACTION_PACKAGE_REPLACED);
            f.addAction(Intent.ACTION_PACKAGE_CHANGED);
            f.addDataScheme("package");
            if (!Ui.safeRegisterReceiver(this, packageReceiver, f)) { /* ignore */ }
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        BadgeStore.removeListener(badgeListener);
        if (batteryRegistered && batteryReceiver != null) {
            Ui.safeUnregisterReceiver(this, batteryReceiver);
            batteryRegistered = false;
        }
        if (packageReceiver != null) {
            Ui.safeUnregisterReceiver(this, packageReceiver);
            packageReceiver = null;
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        try {
            ensureLockService();
            applyAssistiveTouchSetting();
            refreshBatteryFromSticky();
            updateStorageViews();
            // v1.1.4 blur-leak guard: whenever we come back with no overlay on screen the home
            // content must be completely blur-free (e.g. an overlay was dismissed while away).
            if (overlayStack.isEmpty()) clearHomeBlur();
            if (!overlayStack.isEmpty()) {
                View top = overlayStack.get(overlayStack.size() - 1);
                if (top instanceof PermissionSheet) ((PermissionSheet) top).refresh();
            }
            // Hide the "draw over other apps" banner as soon as the permission comes back granted.
            boolean overlayNow = false;
            try { overlayNow = Settings.canDrawOverlays(this); } catch (Throwable ignored) { }
            if (overlayNow != lastOverlayGranted) {
                lastOverlayGranted = overlayNow;
                rebuildHome();
            }
            // badge listener state may have changed while the user was in Settings
            runBadgeRefreshers();
            // v1.1.5: re-check on every resume — if a permission is still missing or was revoked,
            // the fullscreen start gate holds the home screen back.
            enforcePermissionGate();
            // v1.1.6: the user picked [기본 홈 바꾸기] in the self-uninstall flow and came back
            // after actually switching the default home app — continue to the delete confirmation.
            // If they came back with GlassOS still the default home they backed out: drop the flag.
            if (store != null && store.isUninstallPendingHomeChange()) {
                if (LauncherLogic.uninstallResumeAfterHomeChange(true, isDefaultHomeHeld())) {
                    store.setUninstallPendingHomeChange(false);
                    handler.postDelayed(new Runnable() {
                        @Override public void run() {
                            if (!destroyed) confirmUninstallSelf();
                        }
                    }, 320);
                } else if (isDefaultHomeHeld()) {
                    store.setUninstallPendingHomeChange(false);
                }
            }
        } catch (Throwable ignored) { }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (!hasFocus) return;
        try {
            if (!overlayStack.isEmpty()) {
                View top = overlayStack.get(overlayStack.size() - 1);
                if (top instanceof PermissionSheet) ((PermissionSheet) top).refresh();
            }
            enforcePermissionGate();
        } catch (Throwable ignored) { }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        destroyed = true;
        handler.removeCallbacksAndMessages(null);
        try { if (homeBlurAnim != null) homeBlurAnim.cancel(); } catch (Throwable ignored) { }
        BackdropLoader.clearCache();
        WallpaperLoader.clear();
        BadgeStore.removeListener(badgeListener);
    }

    // =================================================================== apps

    /** Synchronous, offline PackageManager scan (≈100–400ms) so the first frame is complete. */
    private void loadAppsBlocking() {
        List<AppEntry> loaded = null;
        String error = "";
        try {
            loaded = AppRepository.load(getApplicationContext());
        } catch (Throwable t) {
            error = "앱 목록을 읽지 못했어요: " + t.getClass().getSimpleName();
            CrashReporter.record(this, "AppRepository.load", t);
        }
        if (loaded == null) loaded = new ArrayList<>();
        if (loaded.isEmpty() && error.isEmpty()) {
            error = "설치된 앱을 찾지 못했어요 (앱 목록 접근 결과 0개)";
        }
        appsLoadError = loaded.isEmpty() ? error : "";
        applyAppsList(loaded);
    }

    private void loadAppsAsync() {
        if (appsLoading) return;
        appsLoading = true;
        try {
            Thread t = new Thread(new Runnable() {
                @Override public void run() {
                    List<AppEntry> loaded;
                    try {
                        loaded = AppRepository.load(getApplicationContext());
                    } catch (Throwable e) {
                        loaded = new ArrayList<>();
                    }
                    final List<AppEntry> result = loaded;
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            appsLoading = false;
                            if (destroyed) return;
                            try {
                                if (result.isEmpty() && appsLoaded && !apps.isEmpty()) return; // keep what we have
                                if (result.isEmpty()) appsLoadError = "설치된 앱을 찾지 못했어요";
                                else appsLoadError = "";
                                applyAppsList(result);
                                rebuildHome();
                            } catch (Throwable t) {
                                CrashReporter.record(MainActivity.this, "onAppsLoaded", t);
                            }
                        }
                    });
                }
            }, "glassos-apps");
            t.setPriority(Thread.NORM_PRIORITY - 1);
            t.start();
        } catch (Throwable t) {
            appsLoading = false;
        }
    }

    /** Applies a loaded app list to maps + layout (never throws out). */
    private void applyAppsList(List<AppEntry> loaded) {
        try {
            apps = loaded != null ? loaded : new ArrayList<>();
            appMap.clear();
            installedSet.clear();
            List<String> pkgs = new ArrayList<>();
            for (AppEntry e : apps) {
                if (e == null || e.packageName == null) continue;
                appMap.put(e.packageName, e);
                installedSet.add(e.packageName);
                pkgs.add(e.packageName);
            }
            appsLoaded = true;
            boolean changed;
            if (layoutData == null) {
                layoutData = AppLayout.createDefault(pkgs, cfg.dockCount);
                changed = true;
            } else {
                changed = layoutData.reconcile(pkgs, layoutData.dockCount);
            }
            if (changed) store.saveLayout(layoutData);
            List<String> cleanRecent = new ArrayList<>();
            for (String p : recent) if (installedSet.contains(p)) cleanRecent.add(p);
            if (!cleanRecent.equals(recent)) {
                recent = cleanRecent;
                store.saveRecent(recent);
            }
        } catch (Throwable t) {
            appsLoadError = "앱 배치를 정리하다 문제가 생겼어요: " + t.getClass().getSimpleName();
            CrashReporter.record(this, "applyAppsList", t);
        }
    }

    // =================================================================== home build

    private void scheduleRebuild() {
        if (rebuildScheduled || destroyed) return;
        rebuildScheduled = true;
        handler.postDelayed(rebuildRunnable, 16);
    }

    /** Live preview while the editor is open (does not touch persisted layout data). */
    public void previewConfig(LauncherConfig c) {
        shown = c.copy().sanitize();
        scheduleRebuild();
    }

    private void rebuildHome() {
        if (destroyed || homeContent == null || rebuilding) return;
        rebuilding = true;
        try {
            rebuildHomeInternal();
        } catch (Throwable t) {
            CrashReporter.record(this, "rebuildHome", t);
            try { showSafeError(t); } catch (Throwable ignored) { }
        } finally {
            rebuilding = false;
        }
    }

    private void rebuildHomeInternal() {
        final LauncherConfig c = shown != null ? shown : LauncherConfig.defaults();
        final int accent = ThemePresets.accent(c.accent);

        // wallpaper + photo
        backdrop.setPreset(c.bgPreset);
        backdrop.setPhoto(currentPhoto);
        ensureWallpaperLoaded();
        ensurePhotoLoaded();

        int savedPager = pagerPage;
        maxPagerHeight = 0;
        activeGlassViews.clear();
        stopJiggle();
        jiggleViews.clear();
        dockJiggleViews.clear();
        badgeRefreshers.clear();
        badgeStartForPages = -1;
        pageBadgeRefreshers.clear();
        homeContent.removeAllViews();
        clockTime = null;
        clockDate = null;
        clockAmPm = null;
        homeBatteryPct = null;
        homeBatteryStatus = null;
        homeStorageLine = null;
        batteryRing = null;
        batteryRingText = null;
        batteryCardStatus = null;
        storageFree = null;
        storageDetail = null;
        storageBar = null;
        todayPage = null;

        // permission notice banner (only when overlay permission missing and not dismissed)
        if (!Settings.canDrawOverlays(this) && !store.isPermBannerDismissed() && store.isLockServiceEnabled()) {
            homeContent.addView(buildPermBanner(accent), new LinearLayout.LayoutParams(-1, -2));
        }

        // Dynamic Island sits in-flow (never overlaps the toolbar below)
        if (island != null) {
            if (island.getParent() instanceof ViewGroup) {
                try { ((ViewGroup) island.getParent()).removeView(island); } catch (Throwable ignored) { }
            }
            if (c.showIsland) {
                FrameLayout wrap = new FrameLayout(this);
                FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(Ui.dp(this, 126f), Ui.dp(this, 30f), Gravity.CENTER);
                wrap.addView(island, ilp);
                island.setVisibility(View.VISIBLE);
                island.update();
                LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 34f));
                wlp.bottomMargin = Ui.dp(this, 2f);
                homeContent.addView(wrap, wlp);
            } else {
                island.setVisibility(View.GONE);
            }
        }

        homeContent.addView(buildTopBar(c, accent), new LinearLayout.LayoutParams(-1, Ui.dp(this, 36f)));

        if (c.showClock) {
            homeContent.addView(buildClock(c, accent), new LinearLayout.LayoutParams(-1, -2));
        }

        // two iOS square widgets (battery-weather glass card + dark calendar / analog clock)
        if (c.homeTopWidgets) {
            try {
                View topWidgets = buildHomeTopWidgets(c, accent);
                if (topWidgets != null) {
                    LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(-1, -2);
                    wlp.topMargin = Ui.dp(this, c.showClock ? 8f : 6f);
                    homeContent.addView(topWidgets, wlp);
                }
            } catch (Throwable t) {
                CrashReporter.record(this, "homeTopWidgets", t);
            }
        }

        // optional home widget cards (all OFF by default in v1.1.0 — they live in Today View)
        buildWidgets(c, accent);

        // pager area (weight 1)
        final FrameLayout pagerArea = new FrameLayout(this);
        pager = new SnapPager(this);
        pagerArea.addView(pager, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout.LayoutParams palp = new LinearLayout.LayoutParams(-1, 0, 1f);
        palp.topMargin = Ui.dp(this, 4f);
        homeContent.addView(pagerArea, palp);

        // page dots (Today icon · at most 7 sliding dots · Library icon)
        dotsRow = new LinearLayout(this);
        dotsRow.setOrientation(LinearLayout.HORIZONTAL);
        dotsRow.setGravity(Gravity.CENTER);
        dotsRow.setClipChildren(false);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 24f));
        homeContent.addView(dotsRow, dlp);
        dotViews.clear();
        dotPages.clear();
        dotIcons.clear();

        // bottom bar: centered compact search capsule + small library button (symmetric weights)
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 40f));
        blp.topMargin = Ui.dp(this, 2f);
        homeContent.addView(buildBottomBar(c, accent), blp);

        // floating glass dock (92dp capsule, 32dp radius)
        LinearLayout.LayoutParams dockLp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 92f));
        dockLp.topMargin = Ui.dp(this, 8f);
        dockLp.bottomMargin = Ui.dp(this, 10f);
        homeContent.addView(buildDock(c, accent), dockLp);

        pager.setListener(new SnapPager.Listener() {
            @Override public void onPageChanged(int page, float position) {
                pagerPage = page;
                updateDots(page);
            }
        });

        badgeStartForPages = badgeRefreshers.size();
        buildPages(c, accent, savedPager);

        pagerArea.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                try {
                    int h = b - t;
                    if (h > maxPagerHeight) maxPagerHeight = h;
                    int rows = computeRows(maxPagerHeight, c);
                    if (rows > 0 && rows != pagerRows) {
                        pagerRows = rows;
                        buildPages(shown, ThemePresets.accent(shown.accent), pagerPage);
                    }
                } catch (Throwable ignored) { }
            }
        });

        updateClock(true);
        refreshBatteryFromSticky();
        updateStorageViews();
    }

    /** Last-resort minimal UI when rebuildHome itself failed (keeps the launcher usable). */
    private void showSafeError(Throwable t) {
        if (homeContent == null) return;
        try {
            homeContent.removeAllViews();
            TextView tv = Ui.text(this, "홈 화면을 그리는 중 문제가 생겼어요.\n" + (t == null ? "" : t.getClass().getSimpleName() + ": " + t.getMessage()), 13f, 0xFFFFD6D6, Ui.TF_REG);
            tv.setPadding(Ui.dp(this, 16f), Ui.dp(this, 16f), Ui.dp(this, 16f), Ui.dp(this, 16f));
            homeContent.addView(tv, new LinearLayout.LayoutParams(-1, -2));
            TextView retry = pillButton("다시 시도", true);
            retry.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { rebuildHome(); }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.setMargins(Ui.dp(this, 16f), Ui.dp(this, 10f), Ui.dp(this, 16f), 0);
            homeContent.addView(retry, lp);
        } catch (Throwable ignored) { }
    }

    private void showFatalFallback(Throwable t) {
        try {
            TextView tv = Ui.text(this, "GlassOS 런처를 시작하는 중 문제가 생겼어요.\n" + (t == null ? "" : t.toString()), 14f, 0xFFFFFFFF, Ui.TF_REG);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(Ui.dp(this, 24f), Ui.dp(this, 24f), Ui.dp(this, 24f), Ui.dp(this, 24f));
            FrameLayout f = new FrameLayout(this);
            f.setBackgroundColor(0xFF0B0E17);
            f.addView(tv, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
            setContentView(f);
        } catch (Throwable ignored) { }
    }

    private int computeRows(int heightPx, LauncherConfig c) {
        if (heightPx <= 0) return pagerRows;
        int iconPx = Ui.dp(this, c.iconSizeDp);
        int labelPx = c.showLabels ? Ui.dp(this, 22f) : 0;
        int rowH = iconPx + labelPx + Ui.dp(this, 16f);
        int rows = heightPx / Math.max(1, rowH);
        return LauncherLogic.clamp(rows, 1, 6);
    }

    private View buildPermBanner(int accent) {
        FrameLayout gv = new FrameLayout(this);
        gv.setBackground(Ui.roundRect(0xCC2C2C2E, Math.max(1, Ui.dp(this, 0.5f)), Ui.HAIRLINE, Ui.dpf(this, 22f)));
        gv.setPadding(Ui.dp(this, 14f), Ui.dp(this, 10f), Ui.dp(this, 8f), Ui.dp(this, 10f));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = Ui.text(this, "화면을 켤 때 잠금화면을 띄우려면 '다른 앱 위에 표시' 권한이 필요해요", 11.5f, 0xFFFFF3D6, Ui.TF_MED);
        t.setMaxLines(2);
        row.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView allow = Ui.text(this, "허용", 11.5f, 0xFFFFFFFF, Ui.TF_BOLD);
        allow.setPadding(Ui.dp(this, 10f), Ui.dp(this, 5f), Ui.dp(this, 10f), Ui.dp(this, 5f));
        allow.setBackground(Ui.roundRect(accent, 0, 0, Ui.dpf(this, 14f)));
        allow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                openIntentChain(new Intent[]{new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()))});
            }
        });
        row.addView(allow);
        TextView dismiss = Ui.text(this, "숨기기", 11.5f, 0xCCFFFFFF, Ui.TF_MED);
        dismiss.setPadding(Ui.dp(this, 8f), Ui.dp(this, 5f), Ui.dp(this, 6f), Ui.dp(this, 5f));
        dismiss.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                store.setPermBannerDismissed(true);
                rebuildHome();
            }
        });
        row.addView(dismiss);
        gv.addView(row, new FrameLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = Ui.dp(this, 6f);
        gv.setLayoutParams(lp);
        return gv;
    }

    /** Slim circular icon buttons at the far left/right so they can never collide with the top. */
    private View buildTopBar(final LauncherConfig c, int accent) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        final GlassView editBtn = new GlassView(this);
        glassify(editBtn, 999f);
        editBtn.addView(new GlyphView(this, GlyphView.EDIT, 0xF2FFFFFF, 15f),
                new FrameLayout.LayoutParams(Ui.dp(this, 15f), Ui.dp(this, 15f), Gravity.CENTER));
        editBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openEditSheet(); }
        });
        Ui.pressable(editBtn, 0.92f);
        row.addView(editBtn, new LinearLayout.LayoutParams(Ui.dp(this, 34f), Ui.dp(this, 34f)));

        row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));

        final GlassView ccBtn = new GlassView(this);
        glassify(ccBtn, 999f);
        if (editMode && editSheet == null) {
            // jiggle (홈 화면 편집) mode: [완료] button ends it
            ccBtn.setPadding(Ui.dp(this, 12f), 0, Ui.dp(this, 12f), 0);
            TextView done = Ui.text(this, "완료", 12.5f, 0xFFFFFFFF, Ui.TF_BOLD);
            ccBtn.addView(done, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
            ccBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { endEditMode(); }
            });
            Ui.pressable(ccBtn, 0.92f);
            row.addView(ccBtn, new LinearLayout.LayoutParams(-2, Ui.dp(this, 34f)));
            return row;
        }
        ccBtn.addView(new GlyphView(this, GlyphView.SLIDERS, 0xF2FFFFFF, 15f),
                new FrameLayout.LayoutParams(Ui.dp(this, 15f), Ui.dp(this, 15f), Gravity.CENTER));
        ccBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openControlCenter(); }
        });
        Ui.pressable(ccBtn, 0.92f);
        row.addView(ccBtn, new LinearLayout.LayoutParams(Ui.dp(this, 34f), Ui.dp(this, 34f)));
        return row;
    }

    /** iOS home clock: tiny date above, thin numeric digits only (+ small AM/PM when 12h). */
    private View buildClock(final LauncherConfig c, int accent) {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setGravity(Gravity.CENTER_HORIZONTAL);

        if (c.clockStyle == 2) {
            GlassView card = new GlassView(this);
            glassify(card, 2f);
            card.setPadding(Ui.dp(this, 22f), Ui.dp(this, 12f), Ui.dp(this, 22f), Ui.dp(this, 14f));
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.CENTER_HORIZONTAL);
            clockDate = Ui.text(this, "", 12.5f, 0xCCFFFFFF, Ui.TF_MED);
            clockDate.setLetterSpacing(0.02f);
            col.addView(clockDate);
            LinearLayout timeRow = new LinearLayout(this);
            timeRow.setOrientation(LinearLayout.HORIZONTAL);
            timeRow.setGravity(Gravity.BOTTOM);
            clockTime = Ui.text(this, "0:00", 46f, 0xFFFFFFFF, Ui.TF_LIGHT);
            clockTime.setLetterSpacing(-0.02f);
            timeRow.addView(clockTime);
            clockAmPm = Ui.text(this, "", 12.5f, 0x99FFFFFF, Ui.TF_MED);
            LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(-2, -2);
            al.leftMargin = Ui.dp(this, 5f);
            al.bottomMargin = Ui.dp(this, 7f);
            timeRow.addView(clockAmPm, al);
            col.addView(timeRow);
            card.addView(col, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
            clp.topMargin = Ui.dp(this, 4f);
            wrap.addView(card, clp);
        } else {
            clockDate = Ui.text(this, "", 13f, 0xD9FFFFFF, Ui.TF_MED);
            clockDate.setLetterSpacing(0.02f);
            clockDate.setGravity(Gravity.CENTER);
            Ui.softShadow(clockDate, Ui.dpf(this, 4f), 0x33000000);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-2, -2);
            dlp.topMargin = Ui.dp(this, 6f);
            wrap.addView(clockDate, dlp);

            LinearLayout timeRow = new LinearLayout(this);
            timeRow.setOrientation(LinearLayout.HORIZONTAL);
            timeRow.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            boolean regular = c.clockStyle == 1;
            clockTime = Ui.text(this, "0:00", regular ? 52f : 58f, 0xFFFFFFFF, regular ? Ui.TF_REG : Ui.TF_LIGHT);
            clockTime.setLetterSpacing(regular ? -0.025f : -0.02f);
            clockTime.setGravity(Gravity.CENTER);
            Ui.softShadow(clockTime, Ui.dpf(this, 10f), 0x40000000);
            timeRow.addView(clockTime, new LinearLayout.LayoutParams(-2, -2));
            clockAmPm = Ui.text(this, "", 13f, 0xB3FFFFFF, Ui.TF_MED);
            LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(-2, -2);
            al.leftMargin = Ui.dp(this, 6f);
            al.bottomMargin = Ui.dp(this, 9f);
            timeRow.addView(clockAmPm, al);
            wrap.addView(timeRow, new LinearLayout.LayoutParams(-2, -2));
        }
        wrap.setClickable(true);
        wrap.setPadding(Ui.dp(this, 10f), 0, Ui.dp(this, 10f), Ui.dp(this, 2f));
        wrap.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openLockPreview(); }
        });
        Ui.pressable(wrap, 0.97f);
        return wrap;
    }

    /** Two 2-column square widgets above the grid, like the reference Fluid OS / iOS home. */
    private View buildHomeTopWidgets(LauncherConfig c, int accent) {
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int gap = Ui.dp(this, 12f);
        int widgetSize = Math.max(Ui.dp(this, 120f), (screenW - Ui.dp(this, 28f) - gap) / 2);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);

        // ---- left: deep-blue glass battery / storage widget (weather-card look) ----
        final FrameLayout batteryWidget = new FrameLayout(this);
        android.graphics.drawable.GradientDrawable grad = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF3A7BF0, 0xFF1F4BB8, 0xFF122558});
        grad.setCornerRadius(Ui.dpf(this, 24f));
        batteryWidget.setBackground(grad);
        batteryWidget.setClipToOutline(false);
        batteryWidget.setPadding(Ui.dp(this, 16f), Ui.dp(this, 14f), Ui.dp(this, 16f), Ui.dp(this, 14f));
        LinearLayout bcol = new LinearLayout(this);
        bcol.setOrientation(LinearLayout.VERTICAL);
        TextView bt = Ui.text(this, "배터리", 11f, 0xD9FFFFFF, Ui.TF_MED);
        bcol.addView(bt);
        homeBatteryPct = Ui.text(this, "--%", Math.min(46f, widgetSize / Ui.dpf(this, 1f) * 0.24f), 0xFFFFFFFF, Ui.TF_LIGHT);
        homeBatteryPct.setLetterSpacing(-0.02f);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(-1, -2);
        plp.topMargin = Ui.dp(this, 2f);
        bcol.addView(homeBatteryPct, plp);
        homeBatteryStatus = Ui.text(this, "배터리 잔량", 11.5f, 0xD9FFFFFF, Ui.TF_MED);
        homeBatteryStatus.setMaxLines(1);
        bcol.addView(homeBatteryStatus);
        homeStorageLine = Ui.text(this, "여유 --", 10.5f, 0xA6FFFFFF, Ui.TF_REG);
        homeStorageLine.setMaxLines(1);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2);
        slp.topMargin = Ui.dp(this, 2f);
        bcol.addView(homeStorageLine, slp);
        batteryWidget.addView(bcol, new FrameLayout.LayoutParams(-1, -2));
        batteryWidget.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { goToToday(); }
        });
        Ui.pressable(batteryWidget, 0.97f);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, widgetSize, 1f);
        blp.rightMargin = gap;
        row.addView(batteryWidget, blp);

        // ---- right: dark calendar widget (today red circle) or analog clock widget ----
        final FrameLayout clockWidget = new FrameLayout(this);
        android.graphics.drawable.GradientDrawable cg = new android.graphics.drawable.GradientDrawable();
        cg.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
        cg.setColor(0xF21C1C1E);
        cg.setCornerRadius(Ui.dpf(this, 24f));
        cg.setStroke(Math.max(1, Ui.dp(this, 0.5f)), 0x26FFFFFF);
        clockWidget.setBackground(cg);
        if (c.homeClockWidget == 1) {
            AnalogClockView analog = new AnalogClockView(this);
            int inner = widgetSize - Ui.dp(this, 20f);
            clockWidget.addView(analog, new FrameLayout.LayoutParams(inner, inner, Gravity.CENTER));
        } else {
            CalendarWidgetView cal = new CalendarWidgetView(this);
            // transparent background inside our rounded container is fine: CalendarWidgetView paints its own
            clockWidget.addView(cal, new FrameLayout.LayoutParams(-1, -1));
        }
        clockWidget.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { goToToday(); }
        });
        Ui.pressable(clockWidget, 0.97f);
        row.addView(clockWidget, new LinearLayout.LayoutParams(0, widgetSize, 1f));
        return row;
    }

    private GlassView widgetCard() {
        GlassView gv = new GlassView(this);
        glassify(gv, 2f);
        gv.setPadding(Ui.dp(this, 12f), Ui.dp(this, 10f), Ui.dp(this, 12f), Ui.dp(this, 10f));
        return gv;
    }

    private void buildWidgets(LauncherConfig c, int accent) {
        if (c.showBattery || c.showStorage) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 72f));
            rlp.topMargin = Ui.dp(this, 8f);
            if (c.showBattery) row.addView(buildBatteryCard(accent), weightedCell(c.showStorage ? Ui.dp(this, 8f) : 0));
            if (c.showStorage) row.addView(buildStorageCard(accent), weightedCell(0));
            homeContent.addView(row, rlp);
        }
        if (c.showMemo || c.showDday) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 74f));
            rlp.topMargin = Ui.dp(this, 8f);
            if (c.showMemo) row.addView(buildMemoCard(), weightedCell(c.showDday ? Ui.dp(this, 8f) : 0));
            if (c.showDday) row.addView(buildDdayCard(), weightedCell(0));
            homeContent.addView(row, rlp);
        }
    }

    private LinearLayout.LayoutParams weightedCell(int rightMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1f);
        lp.rightMargin = rightMargin;
        return lp;
    }

    private View buildBatteryCard(int accent) {
        GlassView card = widgetCard();
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        FrameLayout ringWrap = new FrameLayout(this);
        batteryRing = new RingView(this);
        ringWrap.addView(batteryRing, new FrameLayout.LayoutParams(-1, -1));
        batteryRingText = Ui.text(this, "100%", 11f, 0xFFFFFFFF, Ui.TF_BOLD);
        batteryRingText.setGravity(Gravity.CENTER);
        ringWrap.addView(batteryRingText, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        row.addView(ringWrap, new LinearLayout.LayoutParams(Ui.dp(this, 44f), Ui.dp(this, 44f)));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, -2, 1f);
        clp.leftMargin = Ui.dp(this, 10f);
        col.addView(Ui.text(this, "배터리", 10.5f, 0x99FFFFFF, Ui.TF_MED));
        batteryCardStatus = Ui.text(this, "배터리", 12f, 0xFFFFFFFF, Ui.TF_MED);
        batteryCardStatus.setMaxLines(1);
        col.addView(batteryCardStatus);
        row.addView(col, clp);
        card.addView(row, new FrameLayout.LayoutParams(-1, -2));
        return card;
    }

    private View buildStorageCard(int accent) {
        GlassView card = widgetCard();
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(Ui.text(this, "저장공간", 10.5f, 0x99FFFFFF, Ui.TF_MED));
        storageFree = Ui.text(this, "여유 --", 12.5f, 0xFFFFFFFF, Ui.TF_MED);
        col.addView(storageFree);
        storageBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        storageBar.setMax(100);
        storageBar.setProgressTintList(android.content.res.ColorStateList.valueOf(accent));
        storageBar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0x26FFFFFF));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 5f));
        plp.topMargin = Ui.dp(this, 5f);
        col.addView(storageBar, plp);
        storageDetail = Ui.text(this, "", 9.5f, 0x80FFFFFF, Ui.TF_REG);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, -2);
        dlp.topMargin = Ui.dp(this, 2f);
        col.addView(storageDetail, dlp);
        card.addView(col, new FrameLayout.LayoutParams(-1, -2));
        updateStorageViews();
        return card;
    }

    private View buildMemoCard() {
        final GlassView card = widgetCard();
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(Ui.text(this, "빠른 메모", 10.5f, 0x99FFFFFF, Ui.TF_MED));
        String memo = cfg.memo == null ? "" : cfg.memo.trim();
        TextView mt = Ui.text(this, memo.isEmpty() ? "탭해서 메모 입력" : memo, 12f,
                memo.isEmpty() ? 0x66FFFFFF : 0xE6FFFFFF, memo.isEmpty() ? Ui.TF_REG : Ui.TF_MED);
        mt.setMaxLines(2);
        mt.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(-1, -2);
        mlp.topMargin = Ui.dp(this, 2f);
        col.addView(mt, mlp);
        card.addView(col, new FrameLayout.LayoutParams(-1, -2));
        card.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showMemoDialog(); }
        });
        Ui.pressable(card, 0.96f);
        return card;
    }

    private View buildDdayCard() {
        final GlassView card = widgetCard();
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        String title = (cfg.ddayTitle == null || cfg.ddayTitle.trim().isEmpty()) ? "디데이" : cfg.ddayTitle.trim();
        TextView t = Ui.text(this, title, 10.5f, 0x99FFFFFF, Ui.TF_MED);
        t.setMaxLines(1);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        col.addView(t);
        Calendar now = Calendar.getInstance();
        int days = LauncherLogic.daysUntil(cfg.ddayDate, now.get(Calendar.YEAR), now.get(Calendar.MONTH) + 1, now.get(Calendar.DAY_OF_MONTH));
        if (days == Integer.MIN_VALUE) {
            TextView empty = Ui.text(this, "날짜 설정", 14f, 0xCCFFFFFF, Ui.TF_MED);
            LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(-1, -2);
            elp.topMargin = Ui.dp(this, 3f);
            col.addView(empty, elp);
        } else {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(Ui.text(this, LauncherLogic.formatDday(days), 18f, ThemePresets.accent(shown.accent), Ui.TF_BOLD));
            row.addView(Ui.text(this, "  " + cfg.ddayDate, 10.5f, 0x99FFFFFF, Ui.TF_REG));
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
            rlp.topMargin = Ui.dp(this, 1f);
            col.addView(row, rlp);
        }
        card.addView(col, new FrameLayout.LayoutParams(-1, -2));
        card.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showDdayDialog(); }
        });
        Ui.pressable(card, 0.96f);
        return card;
    }

    /** Small centered Search capsule + subtle App Library button, perfectly symmetric. */
    private View buildBottomBar(final LauncherConfig c, int accent) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        // left spacer keeps the search capsule exactly centered
        row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));

        final GlassView search = new GlassView(this);
        glassify(search, 999f);
        LinearLayout sr = new LinearLayout(this);
        sr.setOrientation(LinearLayout.HORIZONTAL);
        sr.setGravity(Gravity.CENTER);
        sr.addView(new GlyphView(this, GlyphView.SEARCH, 0xD9FFFFFF, 14f));
        TextView st = Ui.text(this, " 검색", 13f, 0xE6FFFFFF, Ui.TF_MED);
        sr.addView(st);
        search.addView(sr, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        search.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openSpotlight(); }
        });
        Ui.pressable(search, 0.96f);
        row.addView(search, new LinearLayout.LayoutParams(Ui.dp(this, 92f), Ui.dp(this, 32f)));

        // right cell: circular App Library button (crisp 4-square grid glyph) — jumps to the library from any page
        FrameLayout rightCell = new FrameLayout(this);
        final GlassView libBtn = new GlassView(this);
        glassify(libBtn, 999f);
        libBtn.addView(new GlyphView(this, GlyphView.LIBRARY, 0xFFFFFFFF, 17f),
                new FrameLayout.LayoutParams(Ui.dp(this, 17f), Ui.dp(this, 17f), Gravity.CENTER));
        libBtn.setContentDescription("앱 보관함");
        libBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { Ui.haptic(v, HapticFeedbackConstants.CLOCK_TICK); goToLibrary(); }
        });
        Ui.pressable(libBtn, 0.92f);
        FrameLayout.LayoutParams libLp = new FrameLayout.LayoutParams(Ui.dp(this, 36f), Ui.dp(this, 36f), Gravity.CENTER_VERTICAL | Gravity.END);
        rightCell.addView(libBtn, libLp);
        row.addView(rightCell, new LinearLayout.LayoutParams(0, Ui.dp(this, 40f), 1f));

        return row;
    }

    private View buildDock(LauncherConfig c, int accent) {
        final GlassView dock = new GlassView(this);
        glassify(dock, 8f); // 24dp default + 8 = 32dp capsule radius
        dock.setPadding(Ui.dp(this, 10f), Ui.dp(this, 8f), Ui.dp(this, 10f), Ui.dp(this, 8f));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        int iconPx = Ui.dp(this, Math.min(58f, Math.max(48f, c.iconSizeDp + 2f)));
        int count = c.dockCount;
        for (int i = 0; i < count; i++) {
            String pkg = layoutData != null ? layoutData.dockSlot(i) : "";
            AppEntry app = (pkg == null || pkg.isEmpty()) ? null : appMap.get(pkg);
            if (app != null && !installedSet.contains(app.packageName)) app = null;
            View cell;
            if (app != null) {
                final AppEntry dockApp = app;
                FrameLayout holder = new FrameLayout(this);
                SquircleIconView icon = new SquircleIconView(this);
                icon.setIcon(dockApp.icon);
                applyIconStyle(icon);
                FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(iconPx, iconPx, Gravity.CENTER);
                holder.addView(icon, ilp);
                bindBadge(holder, new java.util.function.Supplier<String>() {
                    @Override public String get() { return BadgeStore.badgeText(dockApp.packageName); }
                }, iconPx);
                holder.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (editMode) { Ui.haptic(v, HapticFeedbackConstants.VIRTUAL_KEY); showAppMenu(dockApp, holder); return; }
                        launchFromView(v, dockApp);
                    }
                });
                holder.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override public boolean onLongClick(View v) {
                        Ui.haptic(v, HapticFeedbackConstants.LONG_PRESS);
                        showAppMenu(dockApp, holder);
                        return true;
                    }
                });
                if (editMode) {
                    dockJiggleViews.add(holder);
                    FrameLayout minus = new FrameLayout(this);
                    minus.setBackground(Ui.oval(0xE68E8E93, Math.max(1, Ui.dp(this, 0.5f)), 0x66FFFFFF));
                    minus.addView(new GlyphView(this, GlyphView.MINUS, 0xFFFFFFFF, 9f), new FrameLayout.LayoutParams(Ui.dp(this, 9f), Ui.dp(this, 9f), Gravity.CENTER));
                    FrameLayout.LayoutParams mlp = new FrameLayout.LayoutParams(Ui.dp(this, 20f), Ui.dp(this, 20f), Gravity.TOP | Gravity.START);
                    mlp.leftMargin = -Ui.dp(this, 4f);
                    mlp.topMargin = -Ui.dp(this, 4f);
                    minus.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) { Ui.haptic(v, HapticFeedbackConstants.VIRTUAL_KEY); showRemoveMenu(dockApp, holder); }
                    });
                    holder.addView(minus, mlp);
                }
                Ui.pressable(holder, 0.9f);
                cell = holder;
            } else {
                cell = new View(this);
            }
            row.addView(cell, new LinearLayout.LayoutParams(0, -1, 1f));
        }
        dock.addView(row, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 92f));
        dlp.topMargin = Ui.dp(this, 8f);
        dlp.bottomMargin = Ui.dp(this, 10f);
        dock.setLayoutParams(dlp);
        return dock;
    }

    // =================================================================== pages

    private List<Object> homeItems() {
        List<Object> out = new ArrayList<>();
        if (layoutData == null) return out;
        try {
            for (String token : layoutData.gridEntries(installedSet)) {
                if (AppLayout.isFolderToken(token)) {
                    AppFolder f = layoutData.folderByToken(token);
                    if (f != null) out.add(f);
                } else {
                    AppEntry e = appMap.get(token);
                    if (e != null) out.add(e);
                }
            }
        } catch (Throwable t) {
            CrashReporter.record(this, "homeItems", t);
        }
        return out;
    }

    private final List<Runnable> pageBadgeRefreshers = new ArrayList<>();

    private void buildPages(LauncherConfig c, int accent, int restorePage) {
        if (pager == null) return;
        jiggleViews.clear();
        // drop badge refreshers belonging to the previous page build (dock/bottom ones stay)
        if (badgeStartForPages >= 0 && badgeStartForPages < badgeRefreshers.size()) {
            try { badgeRefreshers.subList(badgeStartForPages, badgeRefreshers.size()).clear(); } catch (Throwable ignored) { }
        }
        pageBadgeRefreshers.clear();
        badgeStartForPages = badgeRefreshers.size();

        List<View> pageViews = new ArrayList<>();
        // 1) left: Today View widgets
        TodayViewPage today = new TodayViewPage(this);
        todayPage = today;
        addPageView(pageViews, today);

        // 2) middle: home app pages (with folders)
        List<Object> items = homeItems();
        int perPage = Math.max(1, c.columns * Math.max(1, pagerRows));
        boolean loading = !appsLoaded;
        if (items.isEmpty()) {
            addPageView(pageViews, buildEmptyHomePage(loading));
        } else {
            List<List<Object>> pages = LauncherLogic.paginate(items, perPage);
            for (List<Object> pageItems : pages) {
                addPageView(pageViews, buildHomePage(pageItems, c, accent));
            }
        }

        // 3) right: App Library (cached instance reused across rebuilds — detach it from the
        //    previous SnapPager's strip before it is handed to the new pager)
        if (libraryPage == null) libraryPage = new AppLibraryPage(this);
        try { libraryPage.refresh(); } catch (Throwable t) { CrashReporter.record(this, "library.refresh", t); }
        addPageView(pageViews, libraryPage);

        // final guard: nulls / duplicate instances never reach setPages (v1.1.3 crash fix)
        pager.setPages(LauncherLogic.uniqueNonNull(pageViews));
        final int targetPage = LauncherLogic.clamp(restorePage, 0, pageViews.size() - 1);
        pagerPage = targetPage;
        pager.post(new Runnable() {
            @Override public void run() {
                try { if (pager != null) pager.goToPage(targetPage, false); } catch (Throwable ignored) { }
            }
        });
        rebuildDots(pageViews.size());
        updateDots(targetPage);
        if (editMode) startJiggle();
    }

    /** Adds a page once (nulls and duplicates skipped) and detaches it from any previous parent. */
    private void addPageView(List<View> out, View page) {
        if (out == null || page == null || out.contains(page)) return;
        try {
            android.view.ViewParent parent = page.getParent();
            if (parent instanceof ViewGroup) ((ViewGroup) parent).removeView(page);
        } catch (Throwable ignored) { }
        out.add(page);
    }

    private View buildEmptyHomePage(boolean loading) {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER);
        page.setLongClickable(true);
        page.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                if (!editMode) enterJiggleMode();
                return true;
            }
        });
        String msg;
        if (loading) msg = "앱을 불러오는 중이에요…";
        else if (appsLoadError != null && !appsLoadError.isEmpty()) msg = appsLoadError;
        else msg = "홈에 표시할 앱이 없어요.\n오른쪽 끝 앱 보관함에서 모든 앱을 볼 수 있어요.";
        TextView hint = Ui.text(this, msg, 13f, 0x99FFFFFF, Ui.TF_REG);
        hint.setGravity(Gravity.CENTER);
        page.addView(hint);
        return page;
    }

    private View buildHomePage(List<Object> pageItems, LauncherConfig c, int accent) {
        final LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setLongClickable(true);
        page.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                if (!editMode) {
                    Ui.haptic(v, HapticFeedbackConstants.LONG_PRESS);
                    enterJiggleMode();
                    return true;
                }
                return false;
            }
        });
        page.setPadding(0, Ui.dp(this, 4f), 0, 0);

        int cols = c.columns;
        int rows = Math.max(1, pagerRows);
        int iconPx = Ui.dp(this, c.iconSizeDp);
        float labelSp = c.columns == 5 ? 10f : 11f;
        int index = 0;

        for (int r = 0; r < rows; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, Ui.dp(this, 2.5f), 0, Ui.dp(this, 4.5f)); // vertical rhythm ~8-10% airier than horizontal
            page.addView(row, new LinearLayout.LayoutParams(-1, 0, 1f));
            for (int col = 0; col < cols; col++) {
                View cell;
                if (index < pageItems.size()) {
                    Object item = pageItems.get(index);
                    if (item instanceof AppFolder) {
                        final AppFolder folder = (AppFolder) item;
                        cell = buildFolderCell(folder, iconPx, labelSp);
                    } else if (item instanceof AppEntry) {
                        final AppEntry app = (AppEntry) item;
                        cell = buildAppCell(app, iconPx, labelSp, editMode);
                        cell.setOnClickListener(new View.OnClickListener() {
                            @Override public void onClick(View v) {
                                if (editMode) {
                                    Ui.haptic(v, HapticFeedbackConstants.VIRTUAL_KEY);
                                    showAppMenu(app, v);
                                    return;
                                }
                                launchFromView(v, app);
                            }
                        });
                        cell.setOnLongClickListener(new View.OnLongClickListener() {
                            @Override public boolean onLongClick(View v) {
                                Ui.haptic(v, HapticFeedbackConstants.LONG_PRESS);
                                showAppMenu(app, v);
                                return true;
                            }
                        });
                    } else {
                        cell = new View(this);
                    }
                    if (editMode) jiggleViews.add(cell);
                } else {
                    cell = new View(this);
                }
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1f);
                row.addView(cell, lp);
                index++;
            }
        }
        return page;
    }

    private List<Drawable> folderDrawables(AppFolder folder) {
        List<Drawable> out = new ArrayList<>();
        if (folder == null) return out;
        for (String p : folder.packages) {
            AppEntry e = appMap.get(p);
            if (e != null && installedSet.contains(p)) out.add(e.icon);
        }
        return out;
    }

    private View buildFolderCell(final AppFolder folder, int iconPx, float labelSp) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER);

        final FrameLayout iconWrap = new FrameLayout(this);
        final int drawFolderPx = shown.showLabels ? iconPx : Math.round(iconPx * 1.12f);
        FolderIconView fi = new FolderIconView(this);
        fi.setApps(folderDrawables(folder), shown.iconStyle, ThemePresets.accent(shown.accent));
        iconWrap.addView(fi, new FrameLayout.LayoutParams(drawFolderPx, drawFolderPx, Gravity.CENTER));
        final List<String> pkgs = new ArrayList<>(folder.packages);
        bindBadge(iconWrap, new java.util.function.Supplier<String>() {
            @Override public String get() { return BadgeStore.folderBadgeText(pkgs); }
        }, iconPx);
        cell.addView(iconWrap, new LinearLayout.LayoutParams(drawFolderPx, drawFolderPx));

        if (shown.showLabels) {
            TextView label = Ui.text(this, folder.name, labelSp, 0xEBFFFFFF, Ui.TF_MED);
            label.setGravity(Gravity.CENTER);
            label.setMaxLines(1);
            label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            label.setShadowLayer(Ui.dpf(this, 3f), 0, Ui.dpf(this, 1f), 0x59000000);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(-1, -2);
            llp.topMargin = Ui.dp(this, 6f);
            label.setPadding(Ui.dp(this, 2f), 0, Ui.dp(this, 2f), 0);
            cell.addView(label, llp);
        }
        cell.setClickable(true);
        cell.setLongClickable(true);
        cell.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (editMode) return;
                Ui.haptic(v, HapticFeedbackConstants.VIRTUAL_KEY);
                openFolder(folder.id, iconWrap);
            }
        });
        cell.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                if (editMode) return false;
                Ui.haptic(v, HapticFeedbackConstants.LONG_PRESS);
                showFolderMenu(folder.id);
                return true;
            }
        });
        return cell;
    }

    /** App icon + optional label cell (home grid, App Library cards, folder overlay, Today View). */
    public View buildAppCell(final AppEntry app, int iconPx, float labelSp, boolean withEditBadge) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER);

        final int drawIconPx = shown.showLabels ? iconPx : Math.round(iconPx * 1.12f);
        FrameLayout iconWrap = new FrameLayout(this);
        SquircleIconView icon = new SquircleIconView(this);
        icon.setIcon(app.icon);
        applyIconStyle(icon);
        iconWrap.addView(icon, new FrameLayout.LayoutParams(drawIconPx, drawIconPx, Gravity.CENTER));

        if (withEditBadge && editMode) {
            FrameLayout badge = new FrameLayout(this);
            badge.setBackground(Ui.oval(0xE68E8E93, Math.max(1, Ui.dp(this, 0.5f)), 0x66FFFFFF));
            badge.addView(new GlyphView(this, GlyphView.MINUS, 0xFFFFFFFF, 10f), new FrameLayout.LayoutParams(Ui.dp(this, 10f), Ui.dp(this, 10f), Gravity.CENTER));
            FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(Ui.dp(this, 22f), Ui.dp(this, 22f), Gravity.TOP | Gravity.START);
            blp.leftMargin = -Ui.dp(this, 5f);
            blp.topMargin = -Ui.dp(this, 5f);
            badge.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Ui.haptic(v, HapticFeedbackConstants.VIRTUAL_KEY);
                    showRemoveMenu(app, iconWrap);
                }
            });
            iconWrap.addView(badge, blp);
        } else {
            bindBadge(iconWrap, new java.util.function.Supplier<String>() {
                @Override public String get() { return BadgeStore.badgeText(app.packageName); }
            }, iconPx);
        }
        cell.addView(iconWrap, new LinearLayout.LayoutParams(drawIconPx, drawIconPx));

        if (shown.showLabels) {
            TextView label = Ui.text(this, app.label, labelSp, 0xEBFFFFFF, Ui.TF_MED);
            label.setGravity(Gravity.CENTER);
            label.setMaxLines(1);
            label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            label.setShadowLayer(Ui.dpf(this, 3f), 0, Ui.dpf(this, 1f), 0x59000000);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(-1, -2);
            llp.topMargin = Ui.dp(this, 6f);
            label.setPadding(Ui.dp(this, 2f), 0, Ui.dp(this, 2f), 0);
            cell.addView(label, llp);
        }
        cell.setClickable(true);
        cell.setLongClickable(true);
        return cell;
    }

    /** Red iOS notification badge bound live to BadgeStore. */
    private void bindBadge(final FrameLayout iconWrap, final java.util.function.Supplier<String> supplier, int iconPx) {
        try {
            final TextView badge = new TextView(this);
            badge.setGravity(Gravity.CENTER);
            badge.setTextColor(0xFFFFFFFF);
            badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
            badge.setTypeface(Ui.TF_BOLD);
            badge.setIncludeFontPadding(false);
            badge.setMinWidth(Ui.dp(this, 18f));
            badge.setMinimumWidth(Ui.dp(this, 18f));
            badge.setMinHeight(Ui.dp(this, 18f));
            badge.setMinimumHeight(Ui.dp(this, 18f));
            badge.setPadding(Ui.dp(this, 5f), Ui.dp(this, 1f), Ui.dp(this, 5f), Ui.dp(this, 1f));
            badge.setBackground(Ui.oval(Ui.SYSTEM_RED, 0, 0));
            badge.setVisibility(View.GONE);
            FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
            blp.topMargin = -Ui.dp(this, 5f);
            blp.rightMargin = -Ui.dp(this, 5f);
            iconWrap.addView(badge, blp);
            Runnable r = new Runnable() {
                @Override public void run() {
                    try {
                        String t = supplier.get();
                        if (t == null) t = "";
                        badge.setText(t);
                        badge.setVisibility(t.isEmpty() ? View.GONE : View.VISIBLE);
                    } catch (Throwable ignored) { }
                }
            };
            badgeRefreshers.add(r);
            r.run();
        } catch (Throwable ignored) { }
    }

    private void runBadgeRefreshers() {
        List<Runnable> copy = new ArrayList<>(badgeRefreshers);
        for (Runnable r : copy) {
            try { r.run(); } catch (Throwable ignored) { }
        }
    }

    public void applyIconStyle(SquircleIconView v) {
        if (v == null) return;
        LauncherConfig c = shown != null ? shown : cfg;
        if (c == null) c = LauncherConfig.defaults();
        v.setIconStyle(c.iconStyle, ThemePresets.accent(c.accent));
    }

    private void startJiggle() {
        if (!editMode) return;
        List<View> all = new ArrayList<>(jiggleViews);
        for (View v : dockJiggleViews) if (v != null && !all.contains(v)) all.add(v);
        int i = 0;
        for (View v : all) {
            try {
                float amp = 2.0f + ((i * 7) % 5) * 0.12f; // ±2.0°..±2.48°, like iOS
                RotateAnimation anim = new RotateAnimation(-amp, amp,
                        RotateAnimation.RELATIVE_TO_SELF, 0.5f, RotateAnimation.RELATIVE_TO_SELF, 0.5f);
                anim.setDuration(120 + (i % 4) * 14);
                anim.setStartOffset((i * 31) % 170);
                anim.setRepeatCount(RotateAnimation.INFINITE);
                anim.setRepeatMode(RotateAnimation.REVERSE);
                v.startAnimation(anim);
            } catch (Throwable ignored) { }
            i++;
        }
    }

    private void stopJiggle() {
        try {
            for (View v : jiggleViews) if (v != null) v.clearAnimation();
            for (View v : dockJiggleViews) if (v != null) v.clearAnimation();
        } catch (Throwable ignored) { }
    }

    /**
     * iPhone jiggle mode: entered from the quick menu's [홈 화면 편집] or by long-pressing empty
     * home space. Every home + dock icon rocks left/right continuously, each – badge offers
     * [홈 화면에서 제거 / 앱 삭제], and [완료] or Back leaves safely (v1.1.3 SnapPager fix).
     */
    public void enterJiggleMode() {
        if (editSheet != null) return;
        editMode = true;
        rebuildHome();
        showToast("흔들리는 아이콘의 – 를 탭하면 제거·삭제 · [완료] 또는 뒤로가기로 종료");
    }

    // =================================================================== dots

    private static final int MAX_PAGE_DOTS = 7;
    private int dotsCount = 0;
    private int lastDotsPage = -1;

    private void rebuildDots(int count) {
        lastDotsPage = -1;
        dotsCount = 0;
        buildDots(count, pagerPage);
    }

    /** Today icon + at most 7 sliding page dots (iOS style, shrinking at hidden-page edges) + Library icon. */
    private void buildDots(int count, int selected) {
        if (dotsRow == null) return;
        dotsRow.removeAllViews();
        dotViews.clear();
        dotPages.clear();
        dotIcons.clear();
        dotsCount = count;
        lastDotsPage = selected;
        if (count <= 0) return;
        int sel = LauncherLogic.clamp(selected, 0, count - 1);

        // left: Today View icon (always page 0)
        addIconDot(GlyphView.TODAY, 0, sel == 0);

        // middle: at most 7 sliding dots for the home pages (pages 1 .. count-2)
        int middle = Math.max(0, count - 2);
        int[] win = LauncherLogic.dotWindow(middle, sel - 1, MAX_PAGE_DOTS);
        int start = win[0], visible = win[1];
        for (int i = 0; i < visible; i++) {
            int page = 1 + start + i;
            float edge = LauncherLogic.dotEdgeScale(middle, start, visible, i);
            addPillDot(page, page == sel, edge);
        }

        // right: App Library icon (always the last page) — tap jumps straight to the library
        if (count >= 2) addIconDot(GlyphView.LIBRARY, count - 1, sel == count - 1);
    }

    private void addIconDot(int glyphType, final int page, boolean selected) {
        FrameLayout holder = new FrameLayout(this);
        int alpha = ThemePresets.accentWithAlpha(shown != null ? shown.accent : 0, 0x2E);
        if (selected) holder.setBackground(Ui.oval(alpha, 0, 0));
        int tint = selected ? ThemePresets.accent(shown != null ? shown.accent : 0) : 0x8CFFFFFF;
        GlyphView g = new GlyphView(this, glyphType, tint, 15f);
        holder.addView(g, new FrameLayout.LayoutParams(Ui.dp(this, 15f), Ui.dp(this, 15f), Gravity.CENTER));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 26f), Ui.dp(this, 22f));
        lp.setMargins(Ui.dp(this, 2f), 0, Ui.dp(this, 2f), 0);
        holder.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (pager != null) { Ui.haptic(v, HapticFeedbackConstants.CLOCK_TICK); pager.goToPage(page, true); }
            }
        });
        dotsRow.addView(holder, lp);
        dotViews.add(holder);
        dotPages.add(page);
        dotIcons.add(Boolean.TRUE);
    }

    private void addPillDot(final int page, boolean selected, float edgeScale) {
        int accent = ThemePresets.accent(shown != null ? shown.accent : 0);
        // fixed-width slot so dots can never grow into the Today / Library icons
        FrameLayout slot = new FrameLayout(this);
        slot.setClipChildren(false);
        View dot = new View(this);
        FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(
                Ui.dp(this, selected ? 16f : 6f), Ui.dp(this, 6f), Gravity.CENTER);
        dot.setBackground(Ui.roundRect(selected ? accent : 0x59FFFFFF, 0, 0, Ui.dpf(this, 3f)));
        if (!selected) {
            dot.setAlpha(Math.max(0.35f, edgeScale));
            dot.setScaleY(Math.max(0.72f, edgeScale));
        }
        slot.addView(dot, dlp);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 16f), Ui.dp(this, 22f));
        lp.setMargins(Ui.dp(this, 1f), 0, Ui.dp(this, 1f), 0);
        slot.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (pager != null) { Ui.haptic(v, HapticFeedbackConstants.CLOCK_TICK); pager.goToPage(page, true); }
            }
        });
        dotsRow.addView(slot, lp);
        dotViews.add(slot);
        dotPages.add(page);
        dotIcons.add(Boolean.FALSE);
    }

    private void updateDots(int selected) {
        if (dotsRow == null || pager == null) return;
        int count = pager.getPageCount();
        if (count <= 0) return;
        int sel = LauncherLogic.clamp(selected, 0, count - 1);
        if (sel == lastDotsPage && dotsCount == count && dotsRow.getChildCount() > 0) return;
        buildDots(count, sel);
    }

    // =================================================================== clock / battery / storage

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            try { updateClock(false); } catch (Throwable ignored) { }
            try {
                if (island != null && island.getVisibility() == View.VISIBLE) island.updateMediaState();
            } catch (Throwable ignored) { }
            if (!destroyed) handler.postDelayed(this, 1000);
        }
    };

    private void updateClock(boolean force) {
        Calendar cal = Calendar.getInstance();
        boolean use24 = DateFormat.is24HourFormat(this);
        int hour = cal.get(Calendar.HOUR_OF_DAY);
        int minute = cal.get(Calendar.MINUTE);
        String t = LauncherLogic.formatClockNumeric(hour, minute, use24);
        String d = LauncherLogic.formatDateKorean(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH));
        if (force || !t.equals(lastClockText)) {
            lastClockText = t;
            if (clockTime != null) clockTime.setText(t);
            if (clockDate != null) clockDate.setText(d);
            if (clockAmPm != null) clockAmPm.setText(use24 ? "" : LauncherLogic.formatAmPm(hour));
        }
        if (island != null && island.getVisibility() == View.VISIBLE) {
            String key = d + " " + hour + ":" + minute;
            if (force || !key.equals(lastIslandClock)) {
                lastIslandClock = key;
                island.update();
            }
        }
    }

    private void registerBattery() {
        if (batteryRegistered) return;
        batteryReceiver = new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                try { applyBatteryIntent(intent); } catch (Throwable ignored) { }
            }
        };
        batteryRegistered = Ui.safeRegisterReceiver(this, batteryReceiver, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
    }

    private void refreshBatteryFromSticky() {
        try {
            Intent sticky = Ui.stickyBattery(this);
            if (sticky != null) applyBatteryIntent(sticky);
        } catch (Throwable ignored) { }
    }

    private void applyBatteryIntent(Intent intent) {
        if (intent == null) return;
        int level = intent.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1);
        int scale = intent.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100);
        int status = intent.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1);
        if (level < 0 || scale <= 0) return;
        int pct = Math.round(level * 100f / scale);
        boolean charging = status == android.os.BatteryManager.BATTERY_STATUS_CHARGING;
        boolean full = status == android.os.BatteryManager.BATTERY_STATUS_FULL;
        lastBatteryPct = pct;
        lastBatteryCharging = charging;
        lastBatteryFull = full;
        int accent = ThemePresets.accent(shown != null ? shown.accent : cfg.accent);
        try {
            if (batteryRing != null) batteryRing.setProgress(pct, accent);
            if (batteryRingText != null) batteryRingText.setText(pct + "%");
            if (batteryCardStatus != null) batteryCardStatus.setText(LauncherLogic.batteryStatusText(pct, charging, full));
            if (homeBatteryPct != null) homeBatteryPct.setText(pct + "%");
            if (homeBatteryStatus != null) homeBatteryStatus.setText(LauncherLogic.batteryStatusText(pct, charging, full));
            if (island != null) island.updateBattery(pct, charging, full);
            if (todayPage != null) todayPage.updateBattery(pct, charging, full);
        } catch (Throwable ignored) { }
    }

    private void updateStorageViews() {
        if (storageFree == null && storageBar == null && homeStorageLine == null) return;
        try {
            StatFs stat = new StatFs(Environment.getDataDirectory().getPath());
            long total = stat.getTotalBytes();
            long free = stat.getAvailableBytes();
            long used = Math.max(0, total - free);
            if (storageFree != null) storageFree.setText("여유 " + LauncherLogic.formatBytes(free));
            if (storageBar != null) storageBar.setProgress(LauncherLogic.storageUsedPercent(total, free));
            if (storageDetail != null) storageDetail.setText(LauncherLogic.formatBytes(used) + " 사용 / " + LauncherLogic.formatBytes(total));
            if (homeStorageLine != null) homeStorageLine.setText("저장공간 여유 " + LauncherLogic.formatBytes(free));
        } catch (Throwable t) {
            if (storageFree != null) storageFree.setText("저장공간 정보 없음");
        }
    }

    // =================================================================== glass helpers

    public void glassify(GlassView gv) { glassify(gv, 0); }

    public void glassify(GlassView gv, float extraCornerDp) {
        LauncherConfig c = shown != null ? shown : cfg;
        if (c == null) c = LauncherConfig.defaults();
        gv.setGlassFromConfig(c, extraCornerDp);
        gv.copyBackdropFrom(backdrop);
        activeGlassViews.add(gv);
    }

    public LauncherConfig shownConfig() { return shown; }

    public LauncherConfig committedConfig() { return cfg; }

    public BackdropView homeBackdrop() { return backdrop; }

    public LauncherStore store() { return store; }

    public int insetTop() { return insetTop; }

    public int insetBottom() { return insetBottom; }

    public List<AppEntry> allApps() { return apps; }

    public List<String> recentApps() { return recent; }

    public String appsLoadError() { return appsLoadError; }

    // =================================================================== wallpaper & photo

    private void ensureWallpaperLoaded() {
        final int preset = shown.bgPreset;
        if (preset == loadedWallpaperPreset && currentWallpaper != null && !currentWallpaper.isRecycled()) {
            backdrop.setWallpaper(currentWallpaper);
            return;
        }
        backdrop.setWallpaper(null); // gradient fallback until the bitmap is decoded
        final int token = ++wallpaperToken;
        int maxSide = Math.max(getResources().getDisplayMetrics().widthPixels, getResources().getDisplayMetrics().heightPixels);
        final int side = Math.max(720, maxSide);
        try {
            new Thread(new Runnable() {
                @Override public void run() {
                    final Bitmap bmp = WallpaperLoader.loadWallpaper(getApplicationContext(), preset, side);
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            try {
                                if (destroyed || token != wallpaperToken || bmp == null) return;
                                currentWallpaper = bmp;
                                loadedWallpaperPreset = preset;
                                backdrop.setWallpaper(bmp);
                                for (GlassView gv : new ArrayList<>(activeGlassViews)) {
                                    try { gv.copyBackdropFrom(backdrop); } catch (Throwable ignored) { }
                                }
                            } catch (Throwable ignored) { }
                        }
                    });
                }
            }, "glassos-wallpaper").start();
        } catch (Throwable ignored) { }
    }

    private void ensurePhotoLoaded() {
        String uri = shown.photoUri == null ? "" : shown.photoUri;
        int blur = shown.bgBlur;
        if (uri.isEmpty()) {
            if (currentPhoto != null) {
                currentPhoto = null;
                loadedPhotoUri = "";
                loadedPhotoBlur = -1;
                backdrop.setPhoto(null);
            }
            return;
        }
        if (uri.equals(loadedPhotoUri) && blur == loadedPhotoBlur && currentPhoto != null) {
            backdrop.setPhoto(currentPhoto);
            return;
        }
        photoToken++;
        handler.removeCallbacks(photoReload);
        handler.postDelayed(photoReload, 60);
    }

    private void loadPhotoNow() {
        final String uri = shown.photoUri == null ? "" : shown.photoUri;
        final int blur = shown.bgBlur;
        if (uri.isEmpty()) return;
        final int token = photoToken;
        try {
            new Thread(new Runnable() {
                @Override public void run() {
                    final Bitmap bmp = BackdropLoader.loadBlurred(getApplicationContext(), uri, blur);
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            try {
                                if (destroyed || token != photoToken) return;
                                if (bmp == null) {
                                    showToast("사진을 불러오지 못했어요");
                                    return;
                                }
                                currentPhoto = bmp;
                                loadedPhotoUri = uri;
                                loadedPhotoBlur = blur;
                                backdrop.setPhoto(bmp);
                                for (GlassView gv : new ArrayList<>(activeGlassViews)) {
                                    try { gv.copyBackdropFrom(backdrop); } catch (Throwable ignored) { }
                                }
                            } catch (Throwable ignored) { }
                        }
                    });
                }
            }, "glassos-photo").start();
        } catch (Throwable ignored) { }
    }

    public void pickPhoto() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("image/*");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            startActivityForResult(i, REQ_PHOTO);
        } catch (Throwable t) {
            try {
                Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                i.setType("image/*");
                i.addCategory(Intent.CATEGORY_OPENABLE);
                startActivityForResult(Intent.createChooser(i, "배경 사진 선택"), REQ_PHOTO);
            } catch (Throwable t2) {
                showToast("갤러리를 열 수 없어요");
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        try {
            if (requestCode == REQ_HOME_ROLE) {
                try {
                    if (!overlayStack.isEmpty()) {
                        View top = overlayStack.get(overlayStack.size() - 1);
                        if (top instanceof PermissionSheet) ((PermissionSheet) top).refresh();
                    }
                } catch (Throwable ignored) { }
                if (resultCode == RESULT_OK) showToast("기본 홈 앱으로 설정했어요");
                return;
            }
            if (requestCode == REQ_PHOTO && resultCode == RESULT_OK && data != null && data.getData() != null) {
                Uri uri = data.getData();
                try {
                    getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                } catch (Throwable ignored) { }
                String uriStr = uri.toString();
                if (editSheet != null) {
                    editSheet.onPhotoPicked(uriStr);
                } else {
                    cfg.photoUri = uriStr;
                    cfg.sanitize();
                    store.saveConfig(cfg);
                    shown = cfg.copy();
                    rebuildHome();
                    showToast("배경 사진을 적용했어요");
                }
            }
        } catch (Throwable t) {
            CrashReporter.record(this, "onActivityResult", t);
            showToast("사진을 적용하지 못했어요");
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        try {
            if (!overlayStack.isEmpty()) {
                View top = overlayStack.get(overlayStack.size() - 1);
                if (top instanceof PermissionSheet) ((PermissionSheet) top).refresh();
            }
        } catch (Throwable ignored) { }
    }

    public void requestRuntimePermission(String permission) {
        requestRuntimePermissions(new String[]{permission});
    }

    /** v1.1.5: runtime permission groups (e.g. READ_MEDIA_IMAGES + READ_MEDIA_VISUAL_USER_SELECTED). */
    public void requestRuntimePermissions(String[] permissions) {
        try {
            if (permissions != null && permissions.length > 0) requestPermissions(permissions, REQ_PERM);
        } catch (Throwable ignored) { }
    }

    // =================================================================== overlays

    public void pushOverlay(View v) {
        if (v == null || root == null) return;
        overlayStack.add(v);
        root.addView(v, new FrameLayout.LayoutParams(-1, -1));
        v.setElevation(Ui.dpf(this, 2f));
    }

    public void closeOverlay(final View v) {
        if (v == null || root == null) return;
        if (!overlayStack.remove(v)) {
            try { root.removeView(v); } catch (Throwable ignored) { }
            return;
        }
        if (v == editSheet) editSheet = null;
        // v1.1.4: Spotlight can be dismissed by BACK (without its own close()) — drop the IME here.
        if (v instanceof SpotlightOverlay) {
            try { ((SpotlightOverlay) v).hideKeyboard(); } catch (Throwable ignored) { }
        }
        // v1.1.4 blur-leak fix: every overlay close path (X button, dim tap, back press, action)
        // funnels through here. Once the stack is empty the home blur MUST be gone — no matter
        // whether the blur-out animation was cancelled, skipped or interrupted.
        if (overlayStack.isEmpty()) clearHomeBlur();
        try {
            v.animate().alpha(0f).setDuration(170).setInterpolator(new DecelerateInterpolator(1.6f))
                    .withEndAction(new Runnable() {
                        @Override public void run() {
                            try { root.removeView(v); } catch (Throwable ignored) { }
                        }
                    }).start();
        } catch (Throwable t) {
            try { root.removeView(v); } catch (Throwable ignored) { }
        }
    }

    public void openSpotlight() {
        if (!overlayStack.isEmpty()) return;
        try { pushOverlay(new SpotlightOverlay(this)); } catch (Throwable t) { CrashReporter.record(this, "openSpotlight", t); }
    }

    public void openControlCenter() {
        if (!overlayStack.isEmpty()) return;
        try { pushOverlay(new ControlCenterOverlay(this)); } catch (Throwable t) { CrashReporter.record(this, "openControlCenter", t); showToast("제어 센터를 열지 못했어요"); }
    }

    public void openPermissionSheet() {
        // v1.1.5: while the start gate is up it is the only permission screen.
        if (gateSheet != null) {
            try { gateSheet.refresh(); } catch (Throwable ignored) { }
            return;
        }
        // v1.1.4: never stack a second permission sheet on a double-tap (one may already sit above
        // the Control Center, which is why we check for an existing sheet instead of an empty stack).
        try {
            for (int i = overlayStack.size() - 1; i >= 0; i--) {
                if (overlayStack.get(i) instanceof PermissionSheet) {
                    try { ((PermissionSheet) overlayStack.get(i)).refresh(); } catch (Throwable ignored) { }
                    return;
                }
            }
        } catch (Throwable ignored) { }
        try { pushOverlay(new PermissionSheet(this)); } catch (Throwable t) { CrashReporter.record(this, "openPermissionSheet", t); }
    }

    /** True while any overlay (Control Center, Spotlight, folder, sheet…) is on screen. */
    public boolean hasOverlay() {
        return !overlayStack.isEmpty();
    }

    public void openEditSheet() {
        if (editSheet != null) return;
        try {
            editMode = true;
            editSheet = new EditSheetView(this);
            shown = cfg.copy();
            rebuildHome();
            pushOverlay(editSheet);
        } catch (Throwable t) {
            editMode = false;
            editSheet = null;
            CrashReporter.record(this, "openEditSheet", t);
            showToast("편집기를 열지 못했어요");
        }
    }

    public void endEditMode() {
        if (!editMode && editSheet == null) return;
        editMode = false;
        editSheet = null;
        stopJiggle();
        rebuildHome();
    }

    public void applyConfigFromEditor(LauncherConfig c) {
        try {
            c.sanitize();
            boolean dockChanged = layoutData != null && c.dockCount != layoutData.dockCount;
            cfg = c.copy();
            if (dockChanged) {
                layoutData.resizeDock(cfg.dockCount);
                store.saveLayout(layoutData);
            }
            store.saveConfig(cfg);
            store.clearDraft();
            shown = cfg.copy();
            editMode = false;
            editSheet = null;
            stopJiggle();
            rebuildHome();
            applyAssistiveTouchSetting();
            if (cfg.assistiveTouch && !Settings.canDrawOverlays(this)) {
                showToast("AssistiveTouch를 쓰려면 '다른 앱 위에 표시' 권한을 허용해 주세요");
                openIntentChain(new Intent[]{new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()))});
            }
        } catch (Throwable t) {
            CrashReporter.record(this, "applyConfigFromEditor", t);
        }
    }

    public void openLockPreview() {
        try {
            Intent i = new Intent(this, LockScreenActivity.class);
            i.putExtra(LockScreenActivity.EXTRA_PREVIEW, true);
            i.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION);
            startActivity(i);
            overridePendingTransition(0, 0);
        } catch (Throwable t) {
            showToast("잠금화면 미리보기를 열 수 없어요");
        }
    }

    public void goToLibrary() {
        try { if (pager != null && pager.getPageCount() > 0) pager.goToLastPage(); } catch (Throwable ignored) { }
    }

    /** First home page (index 1 because page 0 is the Today View). */
    public void goToHome() {
        try {
            if (pager != null && pager.getPageCount() > 1) pager.goToPage(1, true);
        } catch (Throwable ignored) { }
    }

    public void goToToday() {
        try { if (pager != null && pager.getPageCount() > 0) pager.goToPage(0, true); } catch (Throwable ignored) { }
    }

    /**
     * v1.1.4 blur-leak fix: strips the GPU blur from the home content unconditionally and resets
     * the animator state. Idempotent, never throws — safe to call from any close/cancel path.
     */
    public void clearHomeBlur() {
        try {
            if (homeBlurAnim != null) {
                android.animation.ValueAnimator a = homeBlurAnim;
                homeBlurAnim = null;
                a.cancel();
            }
        } catch (Throwable ignored) { }
        homeBlurAnim = null;
        homeBlurCurrent = 0f;
        try { Ui.setBlur(homeContent, 0f); } catch (Throwable ignored) { }
    }

    /** Clears the home blur when no overlay is left open (called by every overlay close path). */
    public void clearHomeBlurIfNoOverlays() {
        if (overlayStack.isEmpty()) clearHomeBlur();
    }

    public void animateHomeBlur(float targetPx, long duration) {
        if (Build.VERSION.SDK_INT < 31 || homeContent == null) return;
        final float target = Math.max(0f, targetPx);
        try {
            // Cancel first: the old animator's onAnimationEnd (snap-to-zero) runs synchronously,
            // so homeBlurCurrent below already reflects the forced clean state.
            if (homeBlurAnim != null) homeBlurAnim.cancel();
            final float start = homeBlurCurrent;
            if (target <= 0.1f && duration <= 0) { clearHomeBlur(); return; }
            final android.animation.ValueAnimator anim = android.animation.ValueAnimator.ofFloat(start, target);
            homeBlurAnim = anim;
            anim.setDuration(Math.max(1L, duration));
            anim.setInterpolator(new DecelerateInterpolator(1.6f));
            anim.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(android.animation.ValueAnimator a) {
                    try {
                        homeBlurCurrent = (Float) a.getAnimatedValue();
                        Ui.setBlur(homeContent, homeBlurCurrent);
                    } catch (Throwable ignored) { }
                }
            });
            anim.addListener(new android.animation.AnimatorListenerAdapter() {
                private boolean cancelled = false;
                @Override public void onAnimationCancel(android.animation.Animator a) { cancelled = true; }
                @Override public void onAnimationEnd(android.animation.Animator a) {
                    // v1.1.4: a blur-out that is cancelled or ends mid-way must never leave blur
                    // behind — when the target is 0 always snap homeContent to a clean effect-free view.
                    try {
                        if (target <= 0.1f) {
                            homeBlurCurrent = 0f;
                            Ui.setBlur(homeContent, 0f);
                            if (homeBlurAnim == anim) homeBlurAnim = null;
                        } else if (!cancelled) {
                            homeBlurCurrent = target;
                            Ui.setBlur(homeContent, target);
                            if (homeBlurAnim == anim) homeBlurAnim = null;
                        }
                    } catch (Throwable ignored) { }
                }
            });
            anim.start();
        } catch (Throwable ignored) {
            if (target <= 0.1f) clearHomeBlur();
        }
    }

    public void post(Runnable r) { handler.post(r); }

    public void postDelayed(Runnable r, long ms) { handler.postDelayed(r, ms); }

    public void showToast(String msg) {
        try {
            android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_SHORT).show();
        } catch (Throwable ignored) { }
    }

    // =================================================================== launching apps

    public void launchApp(AppEntry app) {
        if (app == null) return;
        try {
            recent.remove(app.packageName);
            recent.add(0, app.packageName);
            while (recent.size() > 8) recent.remove(recent.size() - 1);
            store.saveRecent(recent);
        } catch (Throwable ignored) { }
        Intent i = null;
        try { i = getPackageManager().getLaunchIntentForPackage(app.packageName); } catch (Throwable ignored) { }
        if (i == null) {
            showToast("이 앱을 실행할 수 없어요");
            return;
        }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try {
            startActivity(i);
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        } catch (Throwable t) {
            showToast("앱을 실행하지 못했어요");
        }
    }

    /** Launches the first installed app among the given package candidates (calculator/camera…). */
    public boolean launchFirstInstalled(String[] packages, String label) {
        if (packages != null) {
            for (String p : packages) {
                try {
                    AppEntry e = appMap.get(p);
                    if (e != null && getPackageManager().getLaunchIntentForPackage(p) != null) {
                        launchApp(e);
                        return true;
                    }
                } catch (Throwable ignored) { }
            }
        }
        showToast(label + " 앱을 찾을 수 없어요");
        return false;
    }

    private void launchFromView(final View v, final AppEntry app) {
        Ui.haptic(v, HapticFeedbackConstants.VIRTUAL_KEY);
        v.animate().cancel();
        v.animate().scaleX(1.12f).scaleY(1.12f).alpha(0.55f).setDuration(120)
                .setInterpolator(new DecelerateInterpolator()).withEndAction(new Runnable() {
                    @Override public void run() {
                        launchApp(app);
                        v.postDelayed(new Runnable() {
                            @Override public void run() {
                                v.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(300)
                                        .setInterpolator(new OvershootInterpolator(2.0f)).start();
                            }
                        }, 160);
                    }
                }).start();
    }

    public void launchAppAfterClose(final AppEntry app) {
        handler.postDelayed(new Runnable() {
            @Override public void run() { launchApp(app); }
        }, 140);
    }

    // =================================================================== folders

    public AppFolder getFolder(String id) {
        return layoutData == null ? null : layoutData.findFolder(id);
    }

    public List<AppEntry> folderApps(String folderId) {
        List<AppEntry> out = new ArrayList<>();
        AppFolder f = getFolder(folderId);
        if (f == null) return out;
        for (String p : f.packages) {
            AppEntry e = appMap.get(p);
            if (e != null && installedSet.contains(p)) out.add(e);
        }
        return out;
    }

    private void openFolder(String folderId, View origin) {
        if (!overlayStack.isEmpty()) return;
        try {
            pushOverlay(new FolderOverlay(this, folderId, origin));
        } catch (Throwable t) {
            CrashReporter.record(this, "openFolder", t);
            showToast("폴더를 열지 못했어요");
        }
    }

    private void saveLayoutAndRebuild() {
        try { if (layoutData != null) store.saveLayout(layoutData); } catch (Throwable ignored) { }
        rebuildHome();
    }

    public void renameFolderDialog(final String folderId, final Runnable onChanged) {
        final AppFolder f = getFolder(folderId);
        if (f == null) return;
        final EditText input = new EditText(this);
        input.setText(f.name);
        input.setHint("폴더 이름");
        input.setHintTextColor(0x88FFFFFF);
        input.setTextColor(0xFFFFFFFF);
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setBackground(Ui.roundRect(0x22FFFFFF, Math.max(1, Ui.dp(this, 0.5f)), 0x40FFFFFF, Ui.dpf(this, 14f)));
        input.setPadding(Ui.dp(this, 14f), Ui.dp(this, 12f), Ui.dp(this, 14f), Ui.dp(this, 12f));
        FrameLayout wrap = new FrameLayout(this);
        wrap.setPadding(Ui.dp(this, 18f), Ui.dp(this, 8f), Ui.dp(this, 18f), 0);
        wrap.addView(input, new FrameLayout.LayoutParams(-1, -2));
        try {
            new AlertDialog.Builder(this, R.style.GlassAlert)
                    .setTitle("폴더 이름 바꾸기")
                    .setView(wrap)
                    .setPositiveButton("저장", new android.content.DialogInterface.OnClickListener() {
                        @Override public void onClick(android.content.DialogInterface d, int w) {
                            String name = input.getText() == null ? "" : input.getText().toString().trim();
                            if (name.isEmpty()) {
                                showToast("이름을 입력해 주세요");
                                return;
                            }
                            layoutData.renameFolder(folderId, name);
                            saveLayoutAndRebuild();
                            if (onChanged != null) onChanged.run();
                        }
                    })
                    .setNegativeButton("취소", null)
                    .show();
        } catch (Throwable ignored) { }
    }

    private void showFolderMenu(final String folderId) {
        final AppFolder f = getFolder(folderId);
        if (f == null) return;
        List<ActionSheet.Item> items = new ArrayList<>();
        items.add(new ActionSheet.Item("폴더 열기", new Runnable() {
            @Override public void run() { openFolder(folderId, null); }
        }));
        items.add(new ActionSheet.Item("이름 바꾸기", "‘" + f.name + "’", new Runnable() {
            @Override public void run() { renameFolderDialog(folderId, null); }
        }));
        items.add(new ActionSheet.Item("폴더 해체", "안의 앱 " + f.size() + "개를 홈 화면에 그대로 꺼내요", true, new Runnable() {
            @Override public void run() {
                if (layoutData != null && layoutData.dissolveFolder(folderId)) {
                    saveLayoutAndRebuild();
                    showToast("폴더를 해체했어요 — 앱들이 원래 자리에 그대로 있어요");
                }
            }
        }));
        ActionSheet.show(this, "‘" + f.name + "’", items);
    }

    public void showFolderAppMenu(final String folderId, final AppEntry app, final Runnable onChanged) {
        List<ActionSheet.Item> items = new ArrayList<>();
        items.add(new ActionSheet.Item("열기", new Runnable() {
            @Override public void run() { launchApp(app); }
        }));
        items.add(new ActionSheet.Item("폴더에서 꺼내기", "홈 화면, 이 폴더 바로 옆에 놓여요", new Runnable() {
            @Override public void run() {
                try {
                    if (layoutData != null && layoutData.removeFromFolder(folderId, app.packageName)) {
                        saveLayoutAndRebuild();
                        if (onChanged != null) onChanged.run();
                        showToast("‘" + app.label + "’을(를) 폴더에서 꺼냈어요");
                    }
                } catch (Throwable t) { CrashReporter.record(MainActivity.this, "removeFromFolder", t); }
            }
        }));
        items.add(new ActionSheet.Item("앱 정보", new Runnable() {
            @Override public void run() {
                openIntentChain(new Intent[]{new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + app.packageName))});
            }
        }));
        items.add(new ActionSheet.Item("제거 (시스템 제거 창)", "Android 확인 창이 뜹니다", true, new Runnable() {
            @Override public void run() {
                openIntentChain(new Intent[]{new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + app.packageName))});
            }
        }));
        ActionSheet.show(this, app.label, items);
    }

    private void showFolderChooser(final AppEntry app) {
        List<ActionSheet.Item> items = new ArrayList<>();
        final String pkg = app.packageName;
        if (layoutData != null) {
            for (final AppFolder f : layoutData.folders) {
                if (f.contains(pkg)) continue;
                items.add(new ActionSheet.Item("‘" + f.name + "’ 폴더에 넣기", f.size() + "개 앱이 들어 있어요", new Runnable() {
                    @Override public void run() {
                        try {
                            if (layoutData.addToFolder(f.id, pkg)) {
                                saveLayoutAndRebuild();
                                showToast("‘" + app.label + "’을(를) ‘" + f.name + "’ 폴더에 넣었어요");
                            }
                        } catch (Throwable t) { CrashReporter.record(MainActivity.this, "addToFolder", t); }
                    }
                }));
            }
        }
        items.add(new ActionSheet.Item("＋ 새 폴더 만들기", "‘" + app.label + "’을(를) 첫 앱으로 넣어요", new Runnable() {
            @Override public void run() {
                try {
                    String name = (app.category != null && !app.category.equals(LauncherLogic.CATEGORY_OTHER))
                            ? app.category : "새 폴더";
                    String id = layoutData.createFolderWith(pkg, name);
                    if (id != null) {
                        saveLayoutAndRebuild();
                        showToast("새 폴더에 넣었어요 — 폴더 이름을 탭하면 바꿀 수 있어요");
                    }
                } catch (Throwable t) { CrashReporter.record(MainActivity.this, "createFolder", t); }
            }
        }));
        ActionSheet.show(this, "‘" + app.label + "’ 폴더로 묶기", items);
    }

    // =================================================================== app menu

    private Set<String> notVisibleSet() {
        Set<String> s = new HashSet<>();
        if (layoutData == null) return s;
        for (String p : layoutData.homeOrder) {
            if (AppLayout.isFolderToken(p)) continue;
            if (layoutData.isHidden(p) || layoutData.isInDock(p) || layoutData.isInFolder(p)) s.add(p);
        }
        return s;
    }

    /**
     * iPhone-style compact glass quick menu that pops right next to the long-pressed app icon:
     * 앱 삭제(빨간 글씨) · 앱 숨기기 · 앱 정보 · 홈 화면 편집 (+ 폴더·독·순서 정리…).
     */
    public void showAppMenu(final AppEntry app) {
        showAppMenu(app, null);
    }

    public void showAppMenu(final AppEntry app, final View anchor) {
        if (layoutData == null || app == null) return;
        final String pkg = app.packageName;
        final boolean hidden = layoutData.isHidden(pkg);
        List<QuickMenu.Item> items = new ArrayList<>();
        items.add(new QuickMenu.Item(GlyphView.TRASH, "앱 삭제", true, false, new Runnable() {
            @Override public void run() { confirmUninstall(app); }
        }));
        items.add(new QuickMenu.Item(GlyphView.EYE_OFF, hidden ? "홈에 다시 표시" : "앱 숨기기", false, false, new Runnable() {
            @Override public void run() { toggleHidden(app); }
        }));
        items.add(new QuickMenu.Item(GlyphView.INFO, "앱 정보", false, false, new Runnable() {
            @Override public void run() {
                openIntentChain(new Intent[]{new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg))});
            }
        }));
        items.add(new QuickMenu.Item(GlyphView.EDIT, "홈 화면 편집", false, false, new Runnable() {
            @Override public void run() { enterJiggleMode(); }
        }));
        items.add(new QuickMenu.Item(0, "폴더·독·순서 정리…", false, true, new Runnable() {
            @Override public void run() { showAppAdvancedMenu(app); }
        }));
        QuickMenu.show(this, anchor, app, items);
    }

    /** – badge flow (jiggle mode): 홈 화면에서 제거 / 앱 삭제 확인. */
    public void showRemoveMenu(final AppEntry app, final View anchor) {
        if (layoutData == null || app == null) return;
        List<QuickMenu.Item> items = new ArrayList<>();
        items.add(new QuickMenu.Item(GlyphView.MINUS, "홈 화면에서 제거", false, false, new Runnable() {
            @Override public void run() { removeFromHome(app); }
        }));
        items.add(new QuickMenu.Item(GlyphView.TRASH, "앱 삭제", true, false, new Runnable() {
            @Override public void run() { confirmUninstall(app); }
        }));
        QuickMenu.show(this, anchor, app, items);
    }

    /** Removes the app from the home grid (and dock) without uninstalling it — stays in the App Library. */
    private void removeFromHome(final AppEntry app) {
        try {
            if (layoutData == null || app == null) return;
            String pkg = app.packageName;
            if (layoutData.isInDock(pkg)) {
                layoutData.clearDockSlot(layoutData.dockSlotOf(pkg));
            }
            layoutData.hide(pkg);
            saveLayoutAndRebuild();
            showToast("‘" + app.label + "’을(를) 홈 화면에서 제거했어요 — 앱 보관함에 그대로 있어요");
        } catch (Throwable t) { CrashReporter.record(MainActivity.this, "removeFromHome", t); }
    }

    private void toggleHidden(final AppEntry app) {
        try {
            if (layoutData == null || app == null) return;
            String pkg = app.packageName;
            if (layoutData.isHidden(pkg)) {
                layoutData.unhide(pkg);
                showToast("‘" + app.label + "’을(를) 원래 자리에 다시 표시했어요");
            } else {
                if (layoutData.isInDock(pkg)) {
                    layoutData.clearDockSlot(layoutData.dockSlotOf(pkg));
                }
                layoutData.hide(pkg);
                showToast("‘" + app.label + "’을(를) 홈에서 숨겼어요 — 앱 보관함에서 찾을 수 있어요");
            }
            saveLayoutAndRebuild();
        } catch (Throwable t) { CrashReporter.record(MainActivity.this, "hideToggle", t); }
    }

    /** Hands over to Android's own uninstall confirmation dialog. */
    private void confirmUninstall(final AppEntry app) {
        if (app == null) return;
        try {
            openIntentChain(new Intent[]{new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + app.packageName))});
        } catch (Throwable t) { CrashReporter.record(MainActivity.this, "confirmUninstall", t); }
    }

    /** The full organising menu (folder · dock · reorder · hide · info · uninstall). */
    public void showAppAdvancedMenu(final AppEntry app) {
        if (layoutData == null) return;
        final String pkg = app.packageName;
        boolean inDock = layoutData.isInDock(pkg);
        boolean hidden = layoutData.isHidden(pkg);
        final AppFolder inFolder = layoutData.folderContaining(pkg);
        boolean onHome = layoutData.homeOrder.contains(pkg) && !inDock && !hidden && inFolder == null;
        List<ActionSheet.Item> items = new ArrayList<>();
        items.add(new ActionSheet.Item("열기", new Runnable() {
            @Override public void run() { launchApp(app); }
        }));
        items.add(new ActionSheet.Item("홈 화면 편집 (흔들기)", "아이콘이 아이폰처럼 흔들려요 · – 로 숨기고 정리", new Runnable() {
            @Override public void run() { enterJiggleMode(); }
        }));
        if (inFolder != null) {
            items.add(new ActionSheet.Item("폴더에서 꺼내기", "‘" + inFolder.name + "’ 폴더에서 홈 화면으로", new Runnable() {
                @Override public void run() {
                    try {
                        if (layoutData.removeFromFolder(inFolder.id, pkg)) {
                            saveLayoutAndRebuild();
                            showToast("‘" + app.label + "’을(를) 폴더에서 꺼냈어요");
                        }
                    } catch (Throwable t) { CrashReporter.record(MainActivity.this, "removeFromFolder", t); }
                }
            }));
        } else {
            items.add(new ActionSheet.Item("폴더로 묶기 · 폴더에 넣기…", "새 유리 폴더를 만들거나 기존 폴더에 넣어요", new Runnable() {
                @Override public void run() { showFolderChooser(app); }
            }));
        }
        items.add(new ActionSheet.Item(inDock ? "독에서 빼기" : "독에 추가 · 교체…",
                inDock ? "원래 홈 자리로 돌아가요" : "독 " + cfg.dockCount + "칸 중 원하는 자리를 골라요", false, new Runnable() {
            @Override public void run() {
                try {
                    if (layoutData.isInDock(pkg)) {
                        layoutData.clearDockSlot(layoutData.dockSlotOf(pkg));
                        saveLayoutAndRebuild();
                        showToast("독에서 뺐어요 — 원래 홈 자리로 돌아왔어요");
                    } else {
                        showDockSlotChooser(app);
                    }
                } catch (Throwable t) { CrashReporter.record(MainActivity.this, "dockToggle", t); }
            }
        }));
        items.add(new ActionSheet.Item(hidden ? "홈에 다시 표시" : "홈에서 숨기기",
                hidden ? "원래 자리 그대로 다시 보여요" : "앱 보관함(오른쪽 끝 페이지)에는 계속 남아 있어요", false, new Runnable() {
            @Override public void run() {
                try {
                    if (layoutData.isHidden(pkg)) {
                        layoutData.unhide(pkg);
                        showToast("‘" + app.label + "’을(를) 원래 자리에 다시 표시했어요");
                    } else {
                        layoutData.hide(pkg);
                        showToast("‘" + app.label + "’을(를) 홈에서 숨겼어요 — 앱 보관함에서 찾을 수 있어요");
                    }
                    saveLayoutAndRebuild();
                } catch (Throwable t) { CrashReporter.record(MainActivity.this, "hideToggle", t); }
            }
        }));
        if (onHome) {
            items.add(new ActionSheet.Item("앞으로 이동", "이전 앱과 자리를 바꿔요", new Runnable() {
                @Override public void run() { moveApp(app, -1); }
            }));
            items.add(new ActionSheet.Item("뒤로 이동", "다음 앱과 자리를 바꿔요", new Runnable() {
                @Override public void run() { moveApp(app, 1); }
            }));
            items.add(new ActionSheet.Item("맨 앞으로 (고정)", "첫 페이지 맨 앞으로", new Runnable() {
                @Override public void run() { moveAppEdge(app, true); }
            }));
            items.add(new ActionSheet.Item("맨 뒤로", "마지막 홈 페이지 맨 뒤로", new Runnable() {
                @Override public void run() { moveAppEdge(app, false); }
            }));
        }
        items.add(new ActionSheet.Item("앱 정보", new Runnable() {
            @Override public void run() {
                openIntentChain(new Intent[]{new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg))});
            }
        }));
        items.add(new ActionSheet.Item("제거 (시스템 제거 창)", "Android 확인 창이 뜹니다", true, new Runnable() {
            @Override public void run() {
                openIntentChain(new Intent[]{new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + pkg))});
            }
        }));
        ActionSheet.show(this, "‘" + app.label + "’ 정리", items);
    }

    private void moveApp(AppEntry app, int delta) {
        boolean changed = LauncherLogic.moveVisible(layoutData.homeOrder, app.packageName, delta, notVisibleSet());
        if (changed) {
            saveLayoutAndRebuild();
            Ui.haptic(homeContent, HapticFeedbackConstants.CLOCK_TICK);
        } else {
            showToast("더 이상 이동할 수 없어요");
        }
    }

    private void moveAppEdge(AppEntry app, boolean toFront) {
        boolean changed = LauncherLogic.moveVisibleToEdge(layoutData.homeOrder, app.packageName, toFront, notVisibleSet());
        if (changed) {
            saveLayoutAndRebuild();
            Ui.haptic(homeContent, HapticFeedbackConstants.CLOCK_TICK);
            showToast(toFront ? "‘" + app.label + "’을(를) 맨 앞으로 고정했어요" : "‘" + app.label + "’을(를) 맨 뒤로 보냈어요");
        } else {
            showToast("이미 그 자리에 있어요");
        }
    }

    private void showDockSlotChooser(final AppEntry app) {
        List<ActionSheet.Item> items = new ArrayList<>();
        int count = cfg.dockCount;
        for (int i = 0; i < count; i++) {
            final int slot = i;
            String pkg = layoutData.dockSlot(i);
            AppEntry cur = pkg.isEmpty() ? null : appMap.get(pkg);
            String sub = cur == null ? "비어 있음" : "현재: " + cur.label + (layoutData.isInDock(app.packageName) ? " (자리 바뀜)" : " (교체)");
            items.add(new ActionSheet.Item((i + 1) + "번 자리", sub, new Runnable() {
                @Override public void run() {
                    try {
                        boolean changed = layoutData.setDockSlot(slot, app.packageName);
                        if (changed) {
                            saveLayoutAndRebuild();
                            showToast("‘" + app.label + "’을(를) 독 " + (slot + 1) + "번 자리에 넣었어요");
                        }
                    } catch (Throwable t) { CrashReporter.record(MainActivity.this, "setDockSlot", t); }
                }
            }));
        }
        ActionSheet.show(this, "‘" + app.label + "’ 독 자리 선택", items);
    }

    public void openCategorySheet(String title, List<AppEntry> list) {
        if (list == null || list.isEmpty()) {
            showToast("이 카테고리에 앱이 없어요");
            return;
        }
        try { CategorySheet.show(this, title, list); } catch (Throwable t) { CrashReporter.record(this, "CategorySheet", t); }
    }

    // =================================================================== memo / dday dialogs

    public void showMemoDialog() {
        try {
            final EditText input = new EditText(this);
            input.setText(cfg.memo == null ? "" : cfg.memo);
            input.setHint("메모를 입력하세요 (예: 수학 숙제 3시까지)");
            input.setHintTextColor(0x88FFFFFF);
            input.setTextColor(0xFFFFFFFF);
            input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
            input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            input.setBackground(Ui.roundRect(0x22FFFFFF, Math.max(1, Ui.dp(this, 0.5f)), 0x40FFFFFF, Ui.dpf(this, 16f)));
            input.setPadding(Ui.dp(this, 14f), Ui.dp(this, 12f), Ui.dp(this, 14f), Ui.dp(this, 12f));
            input.setMinLines(2);
            input.setMaxLines(4);
            FrameLayout wrap = new FrameLayout(this);
            wrap.setPadding(Ui.dp(this, 18f), Ui.dp(this, 8f), Ui.dp(this, 18f), 0);
            wrap.addView(input, new FrameLayout.LayoutParams(-1, -2));

            new AlertDialog.Builder(this, R.style.GlassAlert)
                    .setTitle("빠른 메모")
                    .setView(wrap)
                    .setPositiveButton("저장", new android.content.DialogInterface.OnClickListener() {
                        @Override public void onClick(android.content.DialogInterface d, int w) {
                            cfg.memo = input.getText().toString().trim();
                            persistContentChange();
                        }
                    })
                    .setNegativeButton("취소", null)
                    .show();
        } catch (Throwable ignored) { }
    }

    public void showDdayDialog() {
        try {
            final EditText titleInput = new EditText(this);
            titleInput.setText(cfg.ddayTitle == null ? "" : cfg.ddayTitle);
            titleInput.setHint("문구 (예: 리센느 컴백)");
            titleInput.setHintTextColor(0x88FFFFFF);
            titleInput.setTextColor(0xFFFFFFFF);
            titleInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
            titleInput.setBackground(Ui.roundRect(0x22FFFFFF, Math.max(1, Ui.dp(this, 0.5f)), 0x40FFFFFF, Ui.dpf(this, 14f)));
            titleInput.setPadding(Ui.dp(this, 14f), Ui.dp(this, 11f), Ui.dp(this, 14f), Ui.dp(this, 11f));

            final String[] dateHolder = new String[]{cfg.ddayDate == null ? "" : cfg.ddayDate};
            final TextView dateBtn = Ui.text(this, dateHolder[0].isEmpty() ? "날짜 선택" : dateHolder[0], 14f, 0xFFFFFFFF, Ui.TF_MED);
            dateBtn.setGravity(Gravity.CENTER);
            dateBtn.setPadding(Ui.dp(this, 14f), Ui.dp(this, 11f), Ui.dp(this, 14f), Ui.dp(this, 11f));
            dateBtn.setBackground(Ui.ripple(Ui.roundRect(0x22FFFFFF, Math.max(1, Ui.dp(this, 0.5f)), 0x40FFFFFF, Ui.dpf(this, 14f)), 0x33FFFFFF));
            dateBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Calendar init = Calendar.getInstance();
                    int[] parsed = LauncherLogic.parseDate(dateHolder[0]);
                    if (parsed != null) init.set(parsed[0], parsed[1] - 1, parsed[2]);
                    DatePickerDialog dp = new DatePickerDialog(MainActivity.this, new DatePickerDialog.OnDateSetListener() {
                        @Override public void onDateSet(DatePicker view, int year, int month, int dayOfMonth) {
                            dateHolder[0] = LauncherLogic.formatDateYmd(year, month + 1, dayOfMonth);
                            dateBtn.setText(dateHolder[0]);
                        }
                    }, init.get(Calendar.YEAR), init.get(Calendar.MONTH), init.get(Calendar.DAY_OF_MONTH));
                    dp.show();
                }
            });

            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setPadding(Ui.dp(this, 18f), Ui.dp(this, 8f), Ui.dp(this, 18f), 0);
            col.addView(titleInput, new LinearLayout.LayoutParams(-1, -2));
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, -2);
            dlp.topMargin = Ui.dp(this, 10f);
            col.addView(dateBtn, dlp);
            TextView clearDate = Ui.text(this, "날짜 지우기", 11.5f, 0x99FFFFFF, Ui.TF_MED);
            clearDate.setPadding(Ui.dp(this, 4f), Ui.dp(this, 8f), Ui.dp(this, 4f), 0);
            clearDate.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    dateHolder[0] = "";
                    dateBtn.setText("날짜 선택");
                }
            });
            col.addView(clearDate, new LinearLayout.LayoutParams(-2, -2));

            new AlertDialog.Builder(this, R.style.GlassAlert)
                    .setTitle("디데이 카드")
                    .setView(col)
                    .setPositiveButton("저장", new android.content.DialogInterface.OnClickListener() {
                        @Override public void onClick(android.content.DialogInterface d, int w) {
                            cfg.ddayTitle = titleInput.getText().toString().trim();
                            cfg.ddayDate = dateHolder[0];
                            cfg.sanitize();
                            persistContentChange();
                        }
                    })
                    .setNegativeButton("취소", null)
                    .show();
        } catch (Throwable ignored) { }
    }

    private void persistContentChange() {
        cfg.sanitize();
        store.saveConfig(cfg);
        shown = cfg.copy();
        rebuildHome();
    }

    // =================================================================== permissions & lock service

    /**
     * Cross-checks whether GlassOS is the default home app:
     * {@link RoleManager#isRoleHeld} (system role, reliable on Samsung Android 10+) OR the
     * resolved default HOME activity being our own package. Either signal counts as "held" so
     * OEMs that misreport one of them never leave the checklist stuck on "필요".
     */
    public boolean isDefaultHomeHeld() {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                RoleManager rm = getSystemService(RoleManager.class);
                if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME) && rm.isRoleHeld(RoleManager.ROLE_HOME)) return true;
            }
        } catch (Throwable ignored) { }
        try {
            android.content.pm.ResolveInfo ri = getPackageManager().resolveActivity(
                    new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY);
            if (ri != null && ri.activityInfo != null && getPackageName().equals(ri.activityInfo.packageName)) {
                // Guard against a system ResolverActivity sharing our package (never happens, but be strict).
                String name = ri.activityInfo.name;
                return name == null || !name.contains("Resolver");
            }
        } catch (Throwable ignored) { }
        return false;
    }

    /**
     * Android 10+ (API 29+) one-tap "기본 홈 앱으로 설정하시겠습니까?" system dialog via
     * {@link RoleManager#ROLE_HOME}. Falls back to the Home settings screen below API 29 or on failure.
     */
    public void requestDefaultHome() {
        if (isDefaultHomeHeld()) {
            showToast("이미 기본 홈 앱으로 설정되어 있어요");
            return;
        }
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                RoleManager rm = getSystemService(RoleManager.class);
                if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME) && !rm.isRoleHeld(RoleManager.ROLE_HOME)) {
                    startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_HOME), REQ_HOME_ROLE);
                    return;
                }
            } catch (Throwable t) {
                CrashReporter.record(this, "requestDefaultHome", t);
            }
        }
        openIntentChain(new Intent[]{new Intent(Settings.ACTION_HOME_SETTINGS), new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)});
    }

    /** Closes the permission sheet, remembers onboarding is finished and stops the banner nagging. */
    public void closePermissionSheet(View sheet) {
        if (sheet instanceof PermissionSheet && ((PermissionSheet) sheet).isGate()) {
            // v1.1.5: the mandatory start gate can never be dismissed — only [GlassOS 시작하기] passes it.
            try { ((PermissionSheet) sheet).refresh(); } catch (Throwable ignored) { }
            return;
        }
        try {
            store.setWelcomeDone(true);
            store.setOnboardingDone(true);
            store.setPermBannerDismissed(true);
        } catch (Throwable ignored) { }
        closeOverlay(sheet);
        clearHomeBlurIfNoOverlays();
        try { rebuildHome(); } catch (Throwable ignored) { }
    }

    // =================================================================== permission start gate (v1.1.5)

    /** True while the fullscreen mandatory-permission gate is on screen. */
    public boolean isPermissionGateActive() { return gateSheet != null; }

    /**
     * v1.1.5: GlassOS refuses to enter the home screen until all 13 permissions are granted
     * (or do not apply on this device). Safe to call often — onCreate, onResume, onWindowFocusChanged.
     */
    public void enforcePermissionGate() {
        try {
            if (gateSheet != null) return;
            if (PermissionSheet.gateSatisfied(this)) return;
            showPermissionGate();
        } catch (Throwable t) {
            CrashReporter.record(this, "enforcePermissionGate", t);
        }
    }

    private void showPermissionGate() {
        if (gateSheet != null) {
            try { gateSheet.refresh(); } catch (Throwable ignored) { }
            return;
        }
        try {
            // Nothing from the home screen may stay open underneath the gate.
            while (!overlayStack.isEmpty()) {
                closeOverlay(overlayStack.get(overlayStack.size() - 1));
            }
            PermissionSheet g = new PermissionSheet(this, true);
            gateSheet = g;
            pushOverlay(g);
            if (homeContent != null) homeContent.setVisibility(View.INVISIBLE);
            clearHomeBlur();
        } catch (Throwable t) {
            gateSheet = null;
            CrashReporter.record(this, "showPermissionGate", t);
        }
    }

    /** Called by the gate's [GlassOS 시작하기] button — only honoured once every permission is granted. */
    public void onPermissionGatePassed(PermissionSheet sheet) {
        if (sheet == null || !sheet.isGate()) return;
        if (!PermissionSheet.gateSatisfied(this)) {
            try { sheet.refresh(); } catch (Throwable ignored) { }
            showToast("모든 권한을 허용해야 시작할 수 있어요");
            return;
        }
        try {
            store.setWelcomeDone(true);
            store.setOnboardingDone(true);
            store.setPermBannerDismissed(true);
        } catch (Throwable ignored) { }
        gateSheet = null;
        closeOverlay(sheet);
        if (homeContent != null) homeContent.setVisibility(View.VISIBLE);
        clearHomeBlurIfNoOverlays();
        try { rebuildHome(); } catch (Throwable ignored) { }
        showToast("모든 권한 허용 완료 · GlassOS를 시작합니다");
    }

    public void openIntentChain(Intent... intents) {
        if (intents != null) {
            for (Intent i : intents) {
                if (i == null) continue;
                try {
                    startActivity(i);
                    return;
                } catch (Throwable ignored) { }
            }
        }
        try {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
            showToast("설정 화면을 대신 열었어요 — 앱 정보에서 권한을 켜 주세요");
        } catch (Throwable t) {
            showToast("설정 화면을 열 수 없어요");
        }
    }

    private void ensureLockService() {
        try {
            if (store.isLockServiceEnabled()) LockScreenService.start(this);
        } catch (Throwable ignored) { }
    }

    // =================================================================== self uninstall (v1.1.6)

    /**
     * "GlassOS 런처 삭제" flow shared by the permission gate, the editor and the Control Center.
     *
     * 1) Shows a confirmation dialog. When GlassOS is the current default HOME app the dialog
     *    instead warns that switching to another launcher (One UI 홈 등) first is safer, and
     *    offers [기본 홈 바꾸기] (opens the system Home-app picker, then continues on return)
     *    and [바로 삭제].
     * 2) Deletion hands over to Android's own uninstall window via ACTION_DELETE for our own
     *    package ("package:com.yejun.glasslauncher"); when that intent cannot be opened it falls
     *    back to the App info screen where [삭제] is available.
     */
    public void confirmUninstallSelf() {
        try {
            final boolean defaultHome = isDefaultHomeHeld();
            AlertDialog.Builder b = new AlertDialog.Builder(this, R.style.GlassAlert)
                    .setTitle("GlassOS 런처 삭제")
                    .setMessage(LauncherLogic.uninstallDialogMessage(defaultHome))
                    .setNegativeButton("취소", null);
            if (defaultHome) {
                b.setPositiveButton("기본 홈 바꾸기", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) {
                        try { store.setUninstallPendingHomeChange(true); } catch (Throwable ignored) { }
                        showToast("다른 런처를 고른 뒤 GlassOS를 다시 열면 삭제를 이어서 할 수 있어요");
                        openIntentChain(new Intent[]{new Intent(Settings.ACTION_HOME_SETTINGS),
                                new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)});
                    }
                });
                b.setNeutralButton("바로 삭제", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) {
                        requestSelfUninstall();
                    }
                });
            } else {
                b.setPositiveButton("삭제", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) {
                        requestSelfUninstall();
                    }
                });
            }
            b.show();
        } catch (Throwable t) {
            CrashReporter.record(this, "confirmUninstallSelf", t);
            requestSelfUninstall();
        }
    }

    /** Opens Android's uninstall confirmation window for our own package (App info fallback). */
    public void requestSelfUninstall() {
        Uri uri = Uri.parse(LauncherLogic.uninstallPackageUri(getPackageName()));
        try {
            startActivity(new Intent(Intent.ACTION_DELETE, uri));
        } catch (Throwable t) {
            CrashReporter.record(this, "requestSelfUninstall", t);
            try {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri));
                showToast("앱 정보 화면에서 [삭제]를 눌러 주세요");
            } catch (Throwable t2) {
                showToast("설정 → 애플리케이션 → GlassOS 런처 → [삭제]를 눌러 주세요");
            }
        }
    }

    public void setLockServiceEnabled(boolean enabled) {
        store.setLockServiceEnabled(enabled);
        try {
            if (enabled) LockScreenService.start(this);
            else LockScreenService.stop(this);
        } catch (Throwable ignored) { }
    }

    private void applyAssistiveTouchSetting() {
        try {
            boolean on = (cfg != null && cfg.assistiveTouch);
            store.setAssistiveTouch(on);
            if (on) {
                if (Settings.canDrawOverlays(this)) AssistiveTouchService.start(this);
            } else {
                AssistiveTouchService.stop(this);
            }
        } catch (Throwable ignored) { }
    }

    public TextView pillButton(String text, boolean primary) {
        int accent = ThemePresets.accent(shown != null ? shown.accent : cfg.accent);
        TextView t = Ui.text(this, text, 13.5f, primary ? 0xFF0B1030 : 0xFFFFFFFF, Ui.TF_BOLD);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dp(this, 12f), Ui.dp(this, 10f), Ui.dp(this, 12f), Ui.dp(this, 10f));
        t.setMaxLines(1);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setBackground(Ui.ripple(Ui.roundRect(primary ? accent : 0x26FFFFFF,
                Math.max(1, Ui.dp(this, 0.5f)), primary ? 0 : Ui.HAIRLINE, Ui.dpf(this, 20f)), 0x33FFFFFF));
        Ui.pressable(t, 0.95f);
        return t;
    }

    // =================================================================== welcome

    private void showWelcome() {
        try {
            final FrameLayout ov = new FrameLayout(this);
            View dim = new View(this);
            dim.setBackgroundColor(0xCC05060A);
            dim.setAlpha(0f);
            ov.addView(dim, new FrameLayout.LayoutParams(-1, -1));
            dim.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { closeWelcome(ov); }
            });

            GlassView panel = new GlassView(this);
            glassify(panel, 6f);
            panel.setPadding(Ui.dp(this, 22f), Ui.dp(this, 22f), Ui.dp(this, 22f), Ui.dp(this, 20f));
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            panel.addView(col, new FrameLayout.LayoutParams(-1, -2));

            TextView badge = Ui.text(this, "GLASS OS · 100% OFFLINE", 10f, 0x99FFFFFF, Ui.TF_MED);
            badge.setLetterSpacing(0.16f);
            col.addView(badge);
            TextView title = Ui.text(this, "GlassOS 런처", 26f, 0xFFFFFFFF, Ui.TF_LIGHT);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-1, -2);
            tlp.topMargin = Ui.dp(this, 4f);
            col.addView(title, tlp);
            TextView desc = Ui.text(this,
                    "아이폰 스타일 프로스트 글래스 홈 화면이에요.\n" +
                            "· 왼쪽 끝 페이지 = Today View 위젯\n" +
                            "· 가운데 = 앱 그리드 · 유리 폴더\n" +
                            "· 오른쪽 끝 페이지 = 앱 보관함\n" +
                            "· 아래로 스와이프 = 스포트라이트 검색 · 위로 = 앱 보관함\n" +
                            "· 빈 곳 길게 누르기 = 커스텀 UI 편집\n" +
                            "· 전원 버튼으로 화면을 켜면 잠금화면이 자동으로 떠요 (기본 켜짐)",
                    13f, 0xCCFFFFFF, Ui.TF_REG);
            desc.setLineSpacing(Ui.dpf(this, 2.4f), 1f);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, -2);
            dlp.topMargin = Ui.dp(this, 10f);
            col.addView(desc, dlp);

            TextView permBtn = pillButton("권한 한 번에 확인 (이유 · 설정 경로 안내)", true);
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(-1, -2);
            plp.topMargin = Ui.dp(this, 16f);
            permBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    closeWelcome(ov);
                    postDelayed(new Runnable() {
                        @Override public void run() { openPermissionSheet(); }
                    }, 200);
                }
            });
            col.addView(permBtn, plp);

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
            rlp.topMargin = Ui.dp(this, 8f);
            final FrameLayout welcomeOv = ov;
            TextView homeBtn = pillButton("기본 홈 앱으로 설정", false);
            homeBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    closeWelcome(welcomeOv);
                    postDelayed(new Runnable() {
                        @Override public void run() { requestDefaultHome(); }
                    }, 200);
                }
            });
            LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(0, -2, 1f);
            hl.rightMargin = Ui.dp(this, 8f);
            row.addView(homeBtn, hl);
            TextView startBtn = pillButton("시작하기", false);
            startBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { closeWelcome(ov); }
            });
            row.addView(startBtn, new LinearLayout.LayoutParams(0, -2, 1f));
            col.addView(row, rlp);

            FrameLayout.LayoutParams olp = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER);
            olp.setMargins(Ui.dp(this, 16f), 0, Ui.dp(this, 16f), 0);
            ov.addView(panel, olp);
            ov.setTag("glassos_welcome");
            pushOverlay(ov);
            dim.animate().alpha(1f).setDuration(260).start();
            Ui.springIn(panel, 60, Ui.dpf(this, 30f));
        } catch (Throwable ignored) { }
    }

    private void closeWelcome(View ov) {
        try {
            store.setWelcomeDone(true);
            store.setOnboardingDone(true);
        } catch (Throwable ignored) { }
        closeOverlay(ov);
    }

    // =================================================================== gestures / back

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        try {
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                gDownX = ev.getX();
                gDownY = ev.getY();
                gConsumed = false;
                gMode = 0;
                gTracking = false;
                gAllowUp = false;
                if (overlayStack.isEmpty()) {
                    int w = root != null && root.getWidth() > 0 ? root.getWidth() : getResources().getDisplayMetrics().widthPixels;
                    // top-right corner (status/top-bar band) pull-down → Control Center
                    boolean topRight = ev.getX() >= w * 0.62f && ev.getY() <= insetTop + Ui.dp(this, 88f);
                    if (topRight) {
                        gMode = 2;
                    } else {
                        boolean onLibrary = pager != null && pager.getPageCount() > 0
                                && pager.getCurrentPage() >= pager.getPageCount() - 1;
                        boolean onToday = pager != null && pager.getCurrentPage() == 0;
                        boolean todayAtTop = onToday && (todayPage == null || todayPage.getScrollY() <= 0);
                        // left / middle pull-down → Spotlight (Today View only when scrolled to the top)
                        if (!onLibrary && (!onToday || todayAtTop)) gMode = 1;
                        // swipe up on a home grid page → App Library
                        gAllowUp = !onLibrary && !onToday;
                    }
                    gTracking = gMode != 0;
                }
            } else if (action == MotionEvent.ACTION_MOVE && gTracking && !gConsumed) {
                float dy = ev.getY() - gDownY;
                float dx = ev.getX() - gDownX;
                if (dy > touchSlop * 1.5f && dy > Math.abs(dx) * 1.25f) {
                    MotionEvent cancel = MotionEvent.obtain(ev);
                    cancel.setAction(MotionEvent.ACTION_CANCEL);
                    super.dispatchTouchEvent(cancel);
                    cancel.recycle();
                    gConsumed = true;
                    gTracking = false;
                    Ui.haptic(root, HapticFeedbackConstants.VIRTUAL_KEY);
                    if (gMode == 2) openControlCenter();
                    else openSpotlight();
                    return true;
                }
                if (gAllowUp && dy < -touchSlop * 1.5f && -dy > Math.abs(dx) * 1.25f) {
                    MotionEvent cancel = MotionEvent.obtain(ev);
                    cancel.setAction(MotionEvent.ACTION_CANCEL);
                    super.dispatchTouchEvent(cancel);
                    cancel.recycle();
                    gConsumed = true;
                    gTracking = false;
                    Ui.haptic(root, HapticFeedbackConstants.VIRTUAL_KEY);
                    goToLibrary();
                    return true;
                }
                if (Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy) * 1.2f) {
                    // horizontal page swipe — hand it over to the pager untouched
                    gTracking = false;
                }
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                gTracking = false;
                gConsumed = false;
                gMode = 0;
                gAllowUp = false;
            }
            if (gConsumed) return true;
            return super.dispatchTouchEvent(ev);
        } catch (Throwable t) {
            return false;
        }
    }

    @Override
    public void onBackPressed() {
        // v1.1.5: BACK must never dismiss the mandatory permission start gate.
        if (gateSheet != null) {
            try { Ui.haptic(root, HapticFeedbackConstants.VIRTUAL_KEY); } catch (Throwable ignored) { }
            showToast("모든 권한을 허용해야 시작할 수 있어요");
            return;
        }
        if (editMode && editSheet == null && overlayStack.isEmpty()) {
            endEditMode();
            return;
        }
        if (!overlayStack.isEmpty()) {
            View top = overlayStack.get(overlayStack.size() - 1);
            try {
                if (top instanceof EditSheetView) ((EditSheetView) top).cancel();
                else if (top instanceof FolderOverlay) ((FolderOverlay) top).close();
                else if (top instanceof PermissionSheet) closePermissionSheet(top);
                else if (top instanceof ControlCenterOverlay) ((ControlCenterOverlay) top).close();
                else if (top instanceof SpotlightOverlay) ((SpotlightOverlay) top).close();
                else if ("glassos_welcome".equals(top.getTag())) closeWelcome(top);
                else closeOverlay(top);
            } catch (Throwable t) {
                if (top instanceof PermissionSheet) closePermissionSheet(top);
                else closeOverlay(top);
            }
            // v1.1.4: back press is a close like any other — never leave the home blurred behind.
            clearHomeBlurIfNoOverlays();
            return;
        }
        // Home screen: back does nothing (never exits the launcher)
    }
}
