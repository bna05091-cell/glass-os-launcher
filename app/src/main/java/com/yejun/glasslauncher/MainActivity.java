package com.yejun.glasslauncher;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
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
import android.view.inputmethod.InputMethodManager;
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
 * GlassOS Launcher — iOS 26 liquid glass style Android home screen (HOME intent).
 * 100% offline launcher logic; INTERNET permission is declared but never used by any code.
 */
public class MainActivity extends Activity {

    private static final int REQ_PHOTO = 1001;
    private static final int REQ_PERM = 1002;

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
    private final List<View> overlayStack = new ArrayList<>();
    private final List<GlassView> activeGlassViews = new ArrayList<>();
    private final List<View> jiggleViews = new ArrayList<>();

    // ---- clock / battery / storage refs ----
    private TextView clockTime, clockDate;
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
    private int pagerPage = 0;
    private int dotPageCount = -1;
    private int dotSelected = -1;
    private boolean batteryRegistered = false;
    private BroadcastReceiver batteryReceiver;
    private BroadcastReceiver packageReceiver;

    // ---- photo ----
    private Bitmap currentPhoto;
    private String loadedPhotoUri = "";
    private int loadedPhotoBlur = -1;
    private int photoToken = 0;
    private final Runnable photoReload = new Runnable() {
        @Override public void run() { loadPhotoNow(); }
    };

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

    // =================================================================== lifecycle

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        touchSlop = ViewConfiguration.get(this).getScaledTouchSlop();
        store = new LauncherStore(this);
        cfg = store.loadConfig();
        shown = cfg.copy();
        recent = store.loadRecent();
        layoutData = store.loadLayout();

        setupWindow();

        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF070B18);

        backdrop = new BackdropView(this);
        backdrop.setPreset(shown.bgPreset);
        root.addView(backdrop, new FrameLayout.LayoutParams(-1, -1));

        homeContent = new LinearLayout(this);
        homeContent.setOrientation(LinearLayout.VERTICAL);
        root.addView(homeContent, new FrameLayout.LayoutParams(-1, -1));

        island = new DynamicIslandView(this);
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(Ui.dp(this, 126f), Ui.dp(this, 32f), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        ilp.topMargin = insetTop + Ui.dp(this, 6f);
        root.addView(island, ilp);

        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    android.graphics.Insets i = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.ime());
                    insetTop = i.top;
                    insetBottom = i.bottom;
                } else {
                    insetTop = insets.getSystemWindowInsetTop();
                    insetBottom = insets.getSystemWindowInsetBottom();
                }
                applyInsets();
                return insets;
            }
        });

        setContentView(root);
        applyInsets();
        rebuildHome();

        handler.post(ticker);

        // async app list
        loadAppsAsync();

        // lock screen service: default ON (사용자 지시: 선택 넣지 말고 무조건)
        ensureLockService();

        if (!store.isWelcomeDone()) {
            handler.postDelayed(new Runnable() {
                @Override public void run() {
                    if (!destroyed && overlayStack.isEmpty()) showWelcome();
                }
            }, 650);
        }
    }

    private void setupWindow() {
        Window w = getWindow();
        w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        w.getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try { w.setDecorFitsSystemWindows(false); } catch (Throwable ignored) { }
        }
    }

    private void applyInsets() {
        if (homeContent != null) {
            homeContent.setPadding(Ui.dp(this, 14f), insetTop + Ui.dp(this, 2f), Ui.dp(this, 14f), insetBottom + Ui.dp(this, 2f));
        }
        if (island != null) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) island.getLayoutParams();
            lp.topMargin = insetTop + Ui.dp(this, 7f);
            island.setLayoutParams(lp);
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        registerBattery();
        if (packageReceiver == null) {
            packageReceiver = new BroadcastReceiver() {
                @Override public void onReceive(Context context, Intent intent) {
                    loadAppsAsync();
                }
            };
            IntentFilter f = new IntentFilter();
            f.addAction(Intent.ACTION_PACKAGE_ADDED);
            f.addAction(Intent.ACTION_PACKAGE_REMOVED);
            f.addAction(Intent.ACTION_PACKAGE_REPLACED);
            f.addAction(Intent.ACTION_PACKAGE_CHANGED);
            f.addDataScheme("package");
            try {
                if (Build.VERSION.SDK_INT >= 33) registerReceiver(packageReceiver, f, Context.RECEIVER_NOT_EXPORTED);
                else registerReceiver(packageReceiver, f);
            } catch (Throwable ignored) { }
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (batteryRegistered && batteryReceiver != null) {
            try { unregisterReceiver(batteryReceiver); } catch (Throwable ignored) { }
            batteryRegistered = false;
        }
        if (packageReceiver != null) {
            try { unregisterReceiver(packageReceiver); } catch (Throwable ignored) { }
            packageReceiver = null;
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        ensureLockService();
        refreshBatteryFromSticky();
        updateStorageViews();
        if (!overlayStack.isEmpty()) {
            View top = overlayStack.get(overlayStack.size() - 1);
            if (top instanceof PermissionSheet) ((PermissionSheet) top).refresh();
        }
        if (appsLoaded) loadAppsAsync(); // refresh after possible installs while paused
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        destroyed = true;
        handler.removeCallbacksAndMessages(null);
        if (homeBlurAnim != null) homeBlurAnim.cancel();
        BackdropLoader.clearCache();
    }

    // =================================================================== apps

    private void loadAppsAsync() {
        Thread t = new Thread(new Runnable() {
            @Override public void run() {
                final List<AppEntry> loaded = AppRepository.load(getApplicationContext());
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (destroyed) return;
                        onAppsLoaded(loaded);
                    }
                });
            }
        }, "glassos-apps");
        t.setPriority(Thread.NORM_PRIORITY - 1);
        t.start();
    }

    private void onAppsLoaded(List<AppEntry> loaded) {
        apps = loaded;
        appMap.clear();
        installedSet.clear();
        List<String> pkgs = new ArrayList<>();
        for (AppEntry e : apps) {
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
        // recent apps: drop uninstalled
        List<String> cleanRecent = new ArrayList<>();
        for (String p : recent) if (installedSet.contains(p)) cleanRecent.add(p);
        if (!cleanRecent.equals(recent)) {
            recent = cleanRecent;
            store.saveRecent(recent);
        }
        rebuildHome();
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
        if (destroyed || homeContent == null) return;
        final LauncherConfig c = shown;
        final int accent = ThemePresets.accent(c.accent);

        // backdrop
        backdrop.setPreset(c.bgPreset);
        backdrop.setPhoto(currentPhoto);
        if (Build.VERSION.SDK_INT >= 31) Ui.setBlur(backdrop, Ui.dpf(this, 0.5f + c.bgBlur * 0.05f));
        ensurePhotoLoaded();

        if (island != null) {
            island.setVisibility(c.showIsland ? View.VISIBLE : View.GONE);
            island.update();
        }

        int savedPager = pagerPage;
        maxPagerHeight = 0;
        activeGlassViews.clear();
        jiggleViews.clear();
        homeContent.removeAllViews();
        clockTime = null;
        clockDate = null;
        batteryRing = null;
        batteryRingText = null;
        batteryCardStatus = null;
        storageFree = null;
        storageDetail = null;
        storageBar = null;

        // permission notice banner
        if (!Settings.canDrawOverlays(this) && !store.isPermBannerDismissed() && store.isLockServiceEnabled()) {
            homeContent.addView(buildPermBanner(accent), new LinearLayout.LayoutParams(-1, -2));
        }

        homeContent.addView(buildTopBar(c, accent), new LinearLayout.LayoutParams(-1, Ui.dp(this, 44f)));

        if (c.showClock) {
            homeContent.addView(buildClock(c, accent), new LinearLayout.LayoutParams(-1, -2));
        }

        buildWidgets(c, accent);

        // pager area (weight 1)
        final FrameLayout pagerArea = new FrameLayout(this);
        pager = new SnapPager(this);
        pagerArea.addView(pager, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout.LayoutParams palp = new LinearLayout.LayoutParams(-1, 0, 1f);
        palp.topMargin = Ui.dp(this, 2f);
        homeContent.addView(pagerArea, palp);

        // dots
        dotsRow = new LinearLayout(this);
        dotsRow.setOrientation(LinearLayout.HORIZONTAL);
        dotsRow.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 16f));
        homeContent.addView(dotsRow, dlp);
        dotPageCount = -1;
        dotSelected = -1;

        // bottom pills
        homeContent.addView(buildBottomPills(c, accent), new LinearLayout.LayoutParams(-1, Ui.dp(this, 42f)));

        // dock
        LinearLayout.LayoutParams dockLp = new LinearLayout.LayoutParams(-1, dockHeight(c));
        dockLp.topMargin = Ui.dp(this, 6f);
        dockLp.bottomMargin = Ui.dp(this, 2f);
        homeContent.addView(buildDock(c, accent), dockLp);

        pager.setListener(new SnapPager.Listener() {
            @Override public void onPageChanged(int page, float position) {
                pagerPage = page;
                updateDots(page);
            }
        });

        buildPages(c, accent, savedPager);

        pagerArea.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                int h = b - t;
                if (h > maxPagerHeight) maxPagerHeight = h;
                int rows = computeRows(maxPagerHeight, c);
                if (rows > 0 && rows != pagerRows) {
                    pagerRows = rows;
                    buildPages(shown, ThemePresets.accent(shown.accent), pagerPage);
                }
            }
        });

        updateClock(true);
        refreshBatteryFromSticky();
    }

    private int computeRows(int heightPx, LauncherConfig c) {
        if (heightPx <= 0) return pagerRows;
        int iconPx = Ui.dp(this, c.iconSizeDp);
        int labelPx = c.showLabels ? Ui.dp(this, 24f) : 0;
        int rowH = iconPx + labelPx + Ui.dp(this, 14f);
        int rows = heightPx / Math.max(1, rowH);
        return LauncherLogic.clamp(rows, 1, 6);
    }

    private int dockHeight(LauncherConfig c) {
        int icon = Ui.dp(this, Math.min(60f, c.iconSizeDp + 4f));
        return Math.max(Ui.dp(this, 76f), icon + Ui.dp(this, 26f));
    }

    private View buildPermBanner(int accent) {
        GlassView gv = new GlassView(this);
        glassify(gv, 4f);
        gv.setPadding(Ui.dp(this, 13f), Ui.dp(this, 9f), Ui.dp(this, 8f), Ui.dp(this, 9f));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = Ui.text(this, "전원을 켤 때 잠금화면을 띄우려면 '다른 앱 위에 표시' 권한이 필요해요", 11.5f, 0xFFFFF3D6, Ui.TF_MED);
        t.setMaxLines(2);
        row.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView allow = Ui.text(this, "바로 허용", 11.5f, 0xFF0B1030, Ui.TF_BOLD);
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
        ((LinearLayout.LayoutParams) lp).bottomMargin = Ui.dp(this, 4f);
        gv.setLayoutParams(lp);
        return gv;
    }

    private View buildTopBar(final LauncherConfig c, int accent) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        // edit pill
        GlassView editPill = new GlassView(this);
        glassify(editPill, 999f);
        editPill.setPadding(Ui.dp(this, 12f), 0, Ui.dp(this, 13f), 0);
        LinearLayout ep = new LinearLayout(this);
        ep.setOrientation(LinearLayout.HORIZONTAL);
        ep.setGravity(Gravity.CENTER_VERTICAL);
        ep.addView(new GlyphView(this, GlyphView.EDIT, 0xFFFFFFFF, 14f));
        TextView editT = Ui.text(this, " 편집", 12.5f, 0xFFFFFFFF, Ui.TF_MED);
        ep.addView(editT);
        editPill.addView(ep, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        editPill.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openEditSheet(); }
        });
        Ui.pressable(editPill, 0.93f);
        row.addView(editPill, new LinearLayout.LayoutParams(-2, Ui.dp(this, 34f)));

        row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));

        // control center pill
        final GlassView ccPill = new GlassView(this);
        glassify(ccPill, 999f);
        ccPill.setPadding(Ui.dp(this, 12f), 0, Ui.dp(this, 13f), 0);
        LinearLayout cp = new LinearLayout(this);
        cp.setOrientation(LinearLayout.HORIZONTAL);
        cp.setGravity(Gravity.CENTER_VERTICAL);
        cp.addView(new GlyphView(this, GlyphView.SLIDERS, 0xFFFFFFFF, 14f));
        cp.addView(Ui.text(this, " 제어 센터", 12.5f, 0xFFFFFFFF, Ui.TF_MED));
        ccPill.addView(cp, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        ccPill.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openControlCenter(); }
        });
        Ui.pressable(ccPill, 0.93f);
        row.addView(ccPill, new LinearLayout.LayoutParams(-2, Ui.dp(this, 34f)));
        return row;
    }

    private View buildClock(final LauncherConfig c, int accent) {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setGravity(Gravity.CENTER_HORIZONTAL);
        int labelColor = 0xE6FFFFFF;

        if (c.clockStyle == 2) {
            // classic glass card
            GlassView card = new GlassView(this);
            glassify(card, 2f);
            card.setPadding(Ui.dp(this, 20f), Ui.dp(this, 14f), Ui.dp(this, 20f), Ui.dp(this, 12f));
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.CENTER_HORIZONTAL);
            clockDate = Ui.text(this, "", 13f, labelColor, Ui.TF_MED);
            clockDate.setLetterSpacing(0.06f);
            col.addView(clockDate);
            clockTime = Ui.text(this, "00:00", 56f, 0xFFFFFFFF, Ui.TF_LIGHT);
            clockTime.setLetterSpacing(0.01f);
            clockTime.setGravity(Gravity.CENTER);
            Ui.softShadow(clockTime, Ui.dpf(this, 12f), 0x55000000);
            col.addView(clockTime);
            View line = new View(this);
            line.setBackground(Ui.roundRect(accent, 0, 0, Ui.dpf(this, 1.5f)));
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(Ui.dp(this, 28f), Ui.dp(this, 2.5f));
            llp.topMargin = Ui.dp(this, 2f);
            llp.bottomMargin = Ui.dp(this, 5f);
            col.addView(line, llp);
            TextView cap = Ui.text(this, "GLASS OS", 9.5f, 0x88FFFFFF, Ui.TF_MED);
            cap.setLetterSpacing(0.34f);
            col.addView(cap);
            card.addView(col, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
            clp.topMargin = Ui.dp(this, 4f);
            wrap.addView(card, clp);
        } else {
            boolean bold = c.clockStyle == 1;
            clockDate = Ui.text(this, "", bold ? 14f : 12.5f, bold ? labelColor : 0xCCFFFFFF, bold ? Ui.TF_MED : Ui.TF_REG);
            clockDate.setLetterSpacing(bold ? 0.02f : 0.08f);
            clockDate.setGravity(Gravity.CENTER);
            Ui.softShadow(clockDate, Ui.dpf(this, 6f), 0x40000000);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-2, -2);
            dlp.topMargin = Ui.dp(this, bold ? 4f : 8f);
            wrap.addView(clockDate, dlp);

            clockTime = Ui.text(this, "00:00", bold ? 66f : 52f, 0xFFFFFFFF, bold ? Ui.TF_BLACK : Ui.TF_LIGHT);
            clockTime.setLetterSpacing(bold ? -0.035f : -0.015f);
            clockTime.setGravity(Gravity.CENTER);
            Ui.softShadow(clockTime, Ui.dpf(this, bold ? 16f : 10f), bold ? 0x59000000 : 0x40000000);
            wrap.addView(clockTime, new LinearLayout.LayoutParams(-2, -2));
        }
        wrap.setClickable(true);
        wrap.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openLockPreview(); }
        });
        Ui.pressable(wrap, 0.97f);
        return wrap;
    }

    private GlassView widgetCard(LauncherConfig c) {
        GlassView gv = new GlassView(this);
        glassify(gv, 2f);
        gv.setPadding(Ui.dp(this, 12f), Ui.dp(this, 10f), Ui.dp(this, 12f), Ui.dp(this, 10f));
        return gv;
    }

    private void buildWidgets(LauncherConfig c, int accent) {
        // ---- row 1: battery + storage ----
        if (c.showBattery || c.showStorage) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 76f));
            rlp.topMargin = Ui.dp(this, 8f);
            if (c.showBattery) {
                row.addView(buildBatteryCard(c, accent), weightedCell(c.showStorage ? Ui.dp(this, 8f) : 0));
            }
            if (c.showStorage) {
                row.addView(buildStorageCard(c, accent), weightedCell(0));
            }
            homeContent.addView(row, rlp);
        }
        // ---- row 2: memo + dday ----
        if (c.showMemo || c.showDday) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 78f));
            rlp.topMargin = Ui.dp(this, 8f);
            if (c.showMemo) row.addView(buildMemoCard(c, accent), weightedCell(c.showDday ? Ui.dp(this, 8f) : 0));
            if (c.showDday) row.addView(buildDdayCard(c, accent), weightedCell(0));
            homeContent.addView(row, rlp);
        }
    }

    private LinearLayout.LayoutParams weightedCell(int rightMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1f);
        lp.rightMargin = rightMargin;
        return lp;
    }

    private View buildBatteryCard(LauncherConfig c, int accent) {
        GlassView card = widgetCard(c);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        FrameLayout ringWrap = new FrameLayout(this);
        batteryRing = new RingView(this);
        ringWrap.addView(batteryRing, new FrameLayout.LayoutParams(-1, -1));
        batteryRingText = Ui.text(this, "100%", 11.5f, 0xFFFFFFFF, Ui.TF_BOLD);
        batteryRingText.setGravity(Gravity.CENTER);
        ringWrap.addView(batteryRingText, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        row.addView(ringWrap, new LinearLayout.LayoutParams(Ui.dp(this, 46f), Ui.dp(this, 46f)));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, -2, 1f);
        clp.leftMargin = Ui.dp(this, 10f);
        TextView title = Ui.text(this, "배터리", 10.5f, 0x99FFFFFF, Ui.TF_MED);
        batteryCardStatus = Ui.text(this, "배터리", 12f, 0xFFFFFFFF, Ui.TF_MED);
        batteryCardStatus.setMaxLines(1);
        col.addView(title);
        col.addView(batteryCardStatus);
        row.addView(col, clp);
        card.addView(row, new FrameLayout.LayoutParams(-1, -2));
        return card;
    }

    private View buildStorageCard(LauncherConfig c, int accent) {
        GlassView card = widgetCard(c);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView title = Ui.text(this, "저장공간", 10.5f, 0x99FFFFFF, Ui.TF_MED);
        col.addView(title);
        storageFree = Ui.text(this, "여유 --", 12.5f, 0xFFFFFFFF, Ui.TF_MED);
        col.addView(storageFree);
        storageBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        storageBar.setMax(100);
        storageBar.setProgressTintList(android.content.res.ColorStateList.valueOf(accent));
        storageBar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0x33FFFFFF));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 6f));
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

    private View buildMemoCard(LauncherConfig c, int accent) {
        final GlassView card = widgetCard(c);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(Ui.text(this, "빠른 메모", 10.5f, 0x99FFFFFF, Ui.TF_MED));
        String memo = c.memo == null ? "" : c.memo.trim();
        TextView mt = Ui.text(this, memo.isEmpty() ? "탭해서 메모를 입력하세요" : memo, 12f,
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

    private View buildDdayCard(LauncherConfig c, int accent) {
        final GlassView card = widgetCard(c);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        String title = (c.ddayTitle == null || c.ddayTitle.trim().isEmpty()) ? "디데이" : c.ddayTitle.trim();
        TextView t = Ui.text(this, title, 10.5f, 0x99FFFFFF, Ui.TF_MED);
        t.setMaxLines(1);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        col.addView(t);
        Calendar now = Calendar.getInstance();
        int days = LauncherLogic.daysUntil(c.ddayDate, now.get(Calendar.YEAR), now.get(Calendar.MONTH) + 1, now.get(Calendar.DAY_OF_MONTH));
        if (days == Integer.MIN_VALUE) {
            TextView empty = Ui.text(this, "날짜 설정", 15f, 0xCCFFFFFF, Ui.TF_MED);
            LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(-1, -2);
            elp.topMargin = Ui.dp(this, 3f);
            col.addView(empty, elp);
        } else {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            TextView big = Ui.text(this, LauncherLogic.formatDday(days), 19f, accent, Ui.TF_BLACK);
            row.addView(big);
            TextView date = Ui.text(this, "  " + c.ddayDate, 10.5f, 0x99FFFFFF, Ui.TF_REG);
            row.addView(date);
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

    private View buildBottomPills(LauncherConfig c, int accent) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
        rlp.topMargin = Ui.dp(this, 2f);

        GlassView search = new GlassView(this);
        glassify(search, 999f);
        search.setPadding(Ui.dp(this, 14f), 0, Ui.dp(this, 14f), 0);
        LinearLayout sr = new LinearLayout(this);
        sr.setOrientation(LinearLayout.HORIZONTAL);
        sr.setGravity(Gravity.CENTER_VERTICAL);
        sr.addView(new GlyphView(this, GlyphView.SEARCH, 0xB3FFFFFF, 16f));
        sr.addView(Ui.text(this, "  앱 검색", 13f, 0xB3FFFFFF, Ui.TF_REG));
        search.addView(sr, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_VERTICAL | Gravity.START));
        search.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openSpotlight(); }
        });
        Ui.pressable(search, 0.97f);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, Ui.dp(this, 38f), 1f);
        slp.rightMargin = Ui.dp(this, 8f);
        row.addView(search, slp);

        GlassView lib = new GlassView(this);
        glassify(lib, 999f);
        lib.setPadding(Ui.dp(this, 13f), 0, Ui.dp(this, 14f), 0);
        LinearLayout lr = new LinearLayout(this);
        lr.setOrientation(LinearLayout.HORIZONTAL);
        lr.setGravity(Gravity.CENTER_VERTICAL);
        lr.addView(new GlyphView(this, GlyphView.APPS, 0xE6FFFFFF, 15f));
        lr.addView(Ui.text(this, "  앱 보관함", 12.5f, 0xE6FFFFFF, Ui.TF_MED));
        lib.addView(lr, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        lib.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { goToLibrary(); }
        });
        Ui.pressable(lib, 0.95f);
        row.addView(lib, new LinearLayout.LayoutParams(-2, Ui.dp(this, 38f)));

        // wrap row with top margin via outer container
        FrameLayout outer = new FrameLayout(this);
        outer.addView(row, new FrameLayout.LayoutParams(-1, Ui.dp(this, 38f), Gravity.CENTER_VERTICAL));
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 42f));
        outer.setLayoutParams(olp);
        return outer;
    }

    private View buildDock(LauncherConfig c, int accent) {
        final GlassView dock = new GlassView(this);
        glassify(dock, 12f);
        dock.setPadding(Ui.dp(this, 8f), Ui.dp(this, 6f), Ui.dp(this, 8f), Ui.dp(this, 6f));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        int iconPx = Ui.dp(this, Math.min(56f, c.iconSizeDp + 2f));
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
                FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(iconPx, iconPx, Gravity.CENTER);
                holder.addView(icon, ilp);
                holder.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { launchFromView(v, dockApp); }
                });
                holder.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override public boolean onLongClick(View v) {
                        Ui.haptic(v, HapticFeedbackConstants.LONG_PRESS);
                        showAppMenu(dockApp);
                        return true;
                    }
                });
                Ui.pressable(holder, 0.9f);
                cell = holder;
            } else {
                cell = new View(this);
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1f);
            row.addView(cell, lp);
        }
        dock.addView(row, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, dockHeight(c));
        dlp.topMargin = Ui.dp(this, 8f);
        dock.setLayoutParams(dlp);
        return dock;
    }

    // =================================================================== pages

    private List<AppEntry> gridApps() {
        List<AppEntry> out = new ArrayList<>();
        if (layoutData == null) return out;
        for (String pkg : layoutData.gridPackages(installedSet)) {
            AppEntry e = appMap.get(pkg);
            if (e != null) out.add(e);
        }
        return out;
    }

    private void buildPages(LauncherConfig c, int accent, int restorePage) {
        if (pager == null) return;
        jiggleViews.clear();
        List<AppEntry> grid = gridApps();
        int perPage = c.columns * Math.max(1, pagerRows);
        List<List<AppEntry>> pages = LauncherLogic.paginate(grid, perPage);
        List<View> pageViews = new ArrayList<>();
        boolean loading = !appsLoaded;

        if (grid.isEmpty()) {
            LinearLayout page = new LinearLayout(this);
            page.setOrientation(LinearLayout.VERTICAL);
            page.setGravity(Gravity.CENTER);
            page.setLongClickable(true);
            page.setOnLongClickListener(new View.OnLongClickListener() {
                @Override public boolean onLongClick(View v) {
                    if (!editMode) openEditSheet();
                    return true;
                }
            });
            TextView hint = Ui.text(this, loading ? "앱을 불러오는 중이에요…"
                    : "홈에 표시할 앱이 없어요.\n오른쪽 끝 앱 보관함에서 모든 앱을 볼 수 있어요.", 13f, 0x99FFFFFF, Ui.TF_REG);
            hint.setGravity(Gravity.CENTER);
            page.addView(hint);
            pageViews.add(page);
        } else {
            for (List<AppEntry> pageApps : pages) {
                pageViews.add(buildHomePage(pageApps, c, accent, loading));
            }
        }

        if (libraryPage == null) libraryPage = new AppLibraryPage(this);
        libraryPage.refresh();
        pageViews.add(libraryPage);

        pager.setPages(pageViews);
        final int targetPage = LauncherLogic.clamp(restorePage, 0, pageViews.size() - 1);
        pager.post(new Runnable() {
            @Override public void run() {
                if (pager != null) pager.goToPage(targetPage, false);
            }
        });
        rebuildDots(pageViews.size());
        updateDots(targetPage);
        if (editMode) startJiggle();
    }

    private View buildHomePage(List<AppEntry> pageApps, LauncherConfig c, int accent, boolean loading) {
        final LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setLongClickable(true);
        page.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                if (!editMode) {
                    Ui.haptic(v, HapticFeedbackConstants.LONG_PRESS);
                    openEditSheet();
                    return true;
                }
                return false;
            }
        });
        page.setPadding(0, Ui.dp(this, 2f), 0, 0);

        int cols = c.columns;
        int rows = Math.max(1, pagerRows);
        int iconPx = Ui.dp(this, c.iconSizeDp);
        float labelSp = c.columns == 5 ? 10f : 11f;
        int index = 0;

        for (int r = 0; r < rows; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            page.addView(row, new LinearLayout.LayoutParams(-1, 0, 1f));
            for (int col = 0; col < cols; col++) {
                View cell;
                if (index < pageApps.size()) {
                    final AppEntry app = pageApps.get(index);
                    cell = buildAppCell(app, iconPx, labelSp, editMode);
                    cell.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            if (editMode) return;
                            launchFromView(v, app);
                        }
                    });
                    cell.setOnLongClickListener(new View.OnLongClickListener() {
                        @Override public boolean onLongClick(View v) {
                            if (editMode) return false;
                            Ui.haptic(v, HapticFeedbackConstants.LONG_PRESS);
                            showAppMenu(app);
                            return true;
                        }
                    });
                    if (editMode) jiggleViews.add(cell);
                } else if (loading && r == 1 && col == 1 && pageApps.isEmpty()) {
                    TextView t = Ui.text(this, "앱 불러오는 중…", 12.5f, 0x88FFFFFF, Ui.TF_REG);
                    t.setGravity(Gravity.CENTER);
                    cell = t;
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

    /** App icon + optional label cell (used by home pages, App Library cards & category sheets). */
    public View buildAppCell(final AppEntry app, int iconPx, float labelSp, boolean withEditBadge) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER);

        FrameLayout iconWrap = new FrameLayout(this);
        SquircleIconView icon = new SquircleIconView(this);
        icon.setIcon(app.icon);
        iconWrap.addView(icon, new FrameLayout.LayoutParams(iconPx, iconPx, Gravity.CENTER));

        if (withEditBadge && editMode) {
            FrameLayout badge = new FrameLayout(this);
            badge.setBackground(Ui.roundRect(0xF20B0B12, Math.max(1, Ui.dp(this, 1f)), 0x66FFFFFF, Ui.dpf(this, 11f)));
            badge.addView(new GlyphView(this, GlyphView.MINUS, 0xFFFFFFFF, 10f), new FrameLayout.LayoutParams(Ui.dp(this, 10f), Ui.dp(this, 10f), Gravity.CENTER));
            FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(Ui.dp(this, 22f), Ui.dp(this, 22f), Gravity.TOP | Gravity.START);
            blp.leftMargin = -Ui.dp(this, 5f);
            blp.topMargin = -Ui.dp(this, 5f);
            badge.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Ui.haptic(v, HapticFeedbackConstants.VIRTUAL_KEY);
                    layoutData.hide(app.packageName);
                    store.saveLayout(layoutData);
                    rebuildHome();
                    showToast("‘" + app.label + "’을(를) 홈에서 숨겼어요 — 앱 보관함에는 그대로 있어요");
                }
            });
            iconWrap.addView(badge, blp);
        }
        cell.addView(iconWrap, new LinearLayout.LayoutParams(iconPx, iconPx));

        if (shown.showLabels) {
            TextView label = Ui.text(this, app.label, labelSp, 0xEBFFFFFF, Ui.TF_MED);
            label.setGravity(Gravity.CENTER);
            label.setMaxLines(1);
            label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            label.setShadowLayer(Ui.dpf(this, 4f), 0, Ui.dpf(this, 1f), 0x66000000);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(-1, -2);
            llp.topMargin = Ui.dp(this, 5f);
            label.setPadding(Ui.dp(this, 2f), 0, Ui.dp(this, 2f), 0);
            cell.addView(label, llp);
        }
        cell.setClickable(true);
        cell.setLongClickable(true);
        return cell;
    }

    private void startJiggle() {
        int i = 0;
        for (View v : jiggleViews) {
            RotateAnimation anim = new RotateAnimation(-1.25f, 1.25f,
                    RotateAnimation.RELATIVE_TO_SELF, 0.5f, RotateAnimation.RELATIVE_TO_SELF, 0.5f);
            anim.setDuration(130);
            anim.setStartOffset((i * 37) % 120);
            anim.setRepeatCount(RotateAnimation.INFINITE);
            anim.setRepeatMode(RotateAnimation.REVERSE);
            v.startAnimation(anim);
            i++;
        }
    }

    // =================================================================== dots

    private void rebuildDots(int count) {
        if (dotsRow == null) return;
        if (dotPageCount == count) return;
        dotPageCount = count;
        dotSelected = -1;
        dotsRow.removeAllViews();
        for (int i = 0; i < count; i++) {
            View dot = new View(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 6f), Ui.dp(this, 6f));
            lp.setMargins(Ui.dp(this, 3f), 0, Ui.dp(this, 3f), 0);
            dotsRow.addView(dot, lp);
        }
        for (int i = 0; i < dotsRow.getChildCount(); i++) {
            final int idx = i;
            dotsRow.getChildAt(i).setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (pager != null) {
                        Ui.haptic(v, HapticFeedbackConstants.CLOCK_TICK);
                        pager.goToPage(idx, true);
                    }
                }
            });
            dotsRow.getChildAt(i).setPadding(Ui.dp(this, 6f), 0, Ui.dp(this, 6f), 0);
        }
    }

    private void updateDots(int selected) {
        if (dotsRow == null || dotsRow.getChildCount() == 0) return;
        int accent = ThemePresets.accent(shown.accent);
        if (selected == dotSelected) return;
        dotSelected = selected;
        for (int i = 0; i < dotsRow.getChildCount(); i++) {
            final View dot = dotsRow.getChildAt(i);
            final boolean sel = i == selected;
            final int fromW = dot.getLayoutParams().width;
            final int toW = Ui.dp(this, sel ? 18f : 6f);
            dot.setBackground(Ui.roundRect(sel ? accent : 0x66FFFFFF, 0, 0, Ui.dpf(this, 3.5f)));
            android.animation.ValueAnimator va = android.animation.ValueAnimator.ofInt(fromW, toW);
            va.setDuration(240);
            va.setInterpolator(new OvershootInterpolator(1.4f));
            va.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(android.animation.ValueAnimator a) {
                    ViewGroup.LayoutParams lp = dot.getLayoutParams();
                    lp.width = (Integer) a.getAnimatedValue();
                    dot.setLayoutParams(lp);
                }
            });
            va.start();
        }
    }

    // =================================================================== clock / battery / storage

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            updateClock(false);
            handler.postDelayed(this, 1000);
        }
    };

    private void updateClock(boolean force) {
        Calendar cal = Calendar.getInstance();
        boolean use24 = DateFormat.is24HourFormat(this);
        String t = LauncherLogic.formatClock(cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), use24);
        String d = LauncherLogic.formatDateKorean(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH));
        if (clockTime != null) {
            if (force || !t.equals(lastClockText)) {
                clockTime.setText(t);
                if (clockDate != null) clockDate.setText(d);
                lastClockText = t;
            }
        }
        if (island != null && island.getVisibility() == View.VISIBLE) {
            String key = d + " " + cal.get(Calendar.HOUR_OF_DAY) + ":" + cal.get(Calendar.MINUTE);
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
                applyBatteryIntent(intent);
            }
        };
        try {
            IntentFilter bf = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(batteryReceiver, bf, Context.RECEIVER_NOT_EXPORTED);
            else registerReceiver(batteryReceiver, bf);
            batteryRegistered = true;
        } catch (Throwable ignored) { }
    }

    private void refreshBatteryFromSticky() {
        try {
            Intent sticky = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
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
        if (batteryRing != null) batteryRing.setProgress(pct, accent);
        if (batteryRingText != null) batteryRingText.setText(pct + "%");
        if (batteryCardStatus != null) batteryCardStatus.setText(LauncherLogic.batteryStatusText(pct, charging, full));
        if (island != null) island.updateBattery(pct, charging, full);
    }

    private void updateStorageViews() {
        if (storageFree == null && storageBar == null) return;
        try {
            StatFs stat = new StatFs(Environment.getDataDirectory().getPath());
            long total = stat.getTotalBytes();
            long free = stat.getAvailableBytes();
            long used = Math.max(0, total - free);
            if (storageFree != null) storageFree.setText("여유 " + LauncherLogic.formatBytes(free));
            if (storageBar != null) storageBar.setProgress(LauncherLogic.storageUsedPercent(total, free));
            if (storageDetail != null) storageDetail.setText(LauncherLogic.formatBytes(used) + " 사용 / " + LauncherLogic.formatBytes(total));
        } catch (Throwable t) {
            if (storageFree != null) storageFree.setText("저장공간 정보를 읽지 못했어요");
        }
    }

    // =================================================================== glass helpers

    /** Styles a GlassView with the currently shown config and links it to the live backdrop. */
    public void glassify(GlassView gv) { glassify(gv, 0); }

    public void glassify(GlassView gv, float extraCornerDp) {
        LauncherConfig c = shown != null ? shown : cfg;
        gv.setGlassFromConfig(c, extraCornerDp);
        gv.copyBackdropFrom(backdrop);
        activeGlassViews.add(gv);
    }

    public LauncherConfig shownConfig() { return shown; }

    public LauncherConfig committedConfig() { return cfg; }

    public LauncherStore store() { return store; }

    public int insetTop() { return insetTop; }

    public int insetBottom() { return insetBottom; }

    public List<AppEntry> allApps() { return apps; }

    public List<String> recentApps() { return recent; }

    // =================================================================== photo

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
        new Thread(new Runnable() {
            @Override public void run() {
                final Bitmap bmp = BackdropLoader.loadBlurred(getApplicationContext(), uri, blur);
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (destroyed || token != photoToken) return;
                        if (bmp == null) {
                            showToast("사진을 불러오지 못했어요");
                            return;
                        }
                        currentPhoto = bmp;
                        loadedPhotoUri = uri;
                        loadedPhotoBlur = blur;
                        backdrop.setPhoto(bmp);
                        for (GlassView gv : activeGlassViews) {
                            try { gv.copyBackdropFrom(backdrop); } catch (Throwable ignored) { }
                        }
                    }
                });
            }
        }, "glassos-photo").start();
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
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (!overlayStack.isEmpty()) {
            View top = overlayStack.get(overlayStack.size() - 1);
            if (top instanceof PermissionSheet) ((PermissionSheet) top).refresh();
        }
        if (requestCode == REQ_PERM) {
            // nothing else; permission state is re-checked on resume
        }
    }

    public void requestRuntimePermission(String permission) {
        try {
            requestPermissions(new String[]{permission}, REQ_PERM);
        } catch (Throwable ignored) { }
    }

    // =================================================================== overlays

    public void pushOverlay(View v) {
        overlayStack.add(v);
        root.addView(v, new FrameLayout.LayoutParams(-1, -1));
        v.setElevation(Ui.dpf(this, 2f));
    }

    public void closeOverlay(final View v) {
        if (!overlayStack.remove(v)) {
            root.removeView(v);
            return;
        }
        if (v == editSheet) {
            // ensures state is consistent even if closed through generic paths
            editSheet = null;
        }
        v.animate().alpha(0f).setDuration(170).setInterpolator(new DecelerateInterpolator(1.6f))
                .withEndAction(new Runnable() {
                    @Override public void run() {
                        try { root.removeView(v); } catch (Throwable ignored) { }
                    }
                }).start();
    }

    public void openSpotlight() {
        if (!overlayStack.isEmpty()) return;
        pushOverlay(new SpotlightOverlay(this));
    }

    public void openControlCenter() {
        if (!overlayStack.isEmpty()) return;
        pushOverlay(new ControlCenterOverlay(this));
    }

    public void openPermissionSheet() {
        pushOverlay(new PermissionSheet(this));
    }

    public void openEditSheet() {
        if (editSheet != null) return;
        editMode = true;
        editSheet = new EditSheetView(this);
        shown = cfg.copy();
        rebuildHome();
        pushOverlay(editSheet);
    }

    public void endEditMode() {
        if (!editMode && editSheet == null) return;
        editMode = false;
        editSheet = null;
        rebuildHome();
    }

    public void applyConfigFromEditor(LauncherConfig c) {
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
        rebuildHome();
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
        if (pager != null) pager.goToLastPage();
    }

    public void animateHomeBlur(float targetPx, long duration) {
        if (Build.VERSION.SDK_INT < 31 || homeContent == null) return;
        if (homeBlurAnim != null) homeBlurAnim.cancel();
        homeBlurAnim = android.animation.ValueAnimator.ofFloat(homeBlurCurrent, targetPx);
        homeBlurAnim.setDuration(duration);
        homeBlurAnim.setInterpolator(new DecelerateInterpolator(1.6f));
        homeBlurAnim.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(android.animation.ValueAnimator a) {
                homeBlurCurrent = (Float) a.getAnimatedValue();
                Ui.setBlur(homeContent, homeBlurCurrent);
            }
        });
        homeBlurAnim.start();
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
        recent.remove(app.packageName);
        recent.add(0, app.packageName);
        while (recent.size() > 8) recent.remove(recent.size() - 1);
        store.saveRecent(recent);
        Intent i = getPackageManager().getLaunchIntentForPackage(app.packageName);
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

    // =================================================================== app menu

    private Set<String> notVisibleSet() {
        Set<String> s = new HashSet<>();
        for (String p : layoutData.homeOrder) {
            if (layoutData.isHidden(p) || layoutData.isInDock(p)) s.add(p);
        }
        return s;
    }

    public void showAppMenu(final AppEntry app) {
        if (layoutData == null) return;
        final String pkg = app.packageName;
        boolean inDock = layoutData.isInDock(pkg);
        boolean hidden = layoutData.isHidden(pkg);
        boolean onHome = layoutData.homeOrder.contains(pkg) && !inDock && !hidden;
        List<ActionSheet.Item> items = new ArrayList<>();
        items.add(new ActionSheet.Item("열기", new Runnable() {
            @Override public void run() { launchApp(app); }
        }));
        items.add(new ActionSheet.Item(inDock ? "독에서 빼기" : "독에 추가 · 교체…",
                inDock ? "원래 홈 자리로 돌아가요" : "독 " + cfg.dockCount + "칸 중 원하는 자리를 골라요", false, new Runnable() {
            @Override public void run() {
                if (layoutData.isInDock(pkg)) {
                    layoutData.clearDockSlot(layoutData.dockSlotOf(pkg));
                    store.saveLayout(layoutData);
                    rebuildHome();
                    showToast("독에서 뺐어요 — 원래 홈 자리로 돌아왔어요");
                } else {
                    showDockSlotChooser(app);
                }
            }
        }));
        items.add(new ActionSheet.Item(hidden ? "홈에 다시 표시" : "홈에서 숨기기",
                hidden ? "원래 자리 그대로 다시 보여요" : "앱 보관함(오른쪽 끝 페이지)에는 계속 남아 있어요", false, new Runnable() {
            @Override public void run() {
                if (layoutData.isHidden(pkg)) {
                    layoutData.unhide(pkg);
                    showToast("‘" + app.label + "’을(를) 원래 자리에 다시 표시했어요");
                } else {
                    layoutData.hide(pkg);
                    showToast("‘" + app.label + "’을(를) 홈에서 숨겼어요 — 앱 보관함에서 찾을 수 있어요");
                }
                store.saveLayout(layoutData);
                rebuildHome();
            }
        }));
        if (onHome) {
            items.add(new ActionSheet.Item("◀ 앞으로 이동", "이전 앱과 자리를 바꿔요", false, new Runnable() {
                @Override public void run() { moveApp(app, -1); }
            }));
            items.add(new ActionSheet.Item("뒤로 이동 ▶", "다음 앱과 자리를 바꿔요", false, new Runnable() {
                @Override public void run() { moveApp(app, 1); }
            }));
            items.add(new ActionSheet.Item("맨 앞으로 (고정)", "첫 페이지 맨 앞으로", false, new Runnable() {
                @Override public void run() { moveAppEdge(app, true); }
            }));
            items.add(new ActionSheet.Item("맨 뒤로", "마지막 홈 페이지 맨 뒤로", false, new Runnable() {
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
        ActionSheet.show(this, app.label, items);
    }

    private void moveApp(AppEntry app, int delta) {
        boolean changed = LauncherLogic.moveVisible(layoutData.homeOrder, app.packageName, delta, notVisibleSet());
        if (changed) {
            store.saveLayout(layoutData);
            rebuildHome();
            Ui.haptic(homeContent, HapticFeedbackConstants.CLOCK_TICK);
        } else {
            showToast("더 이상 이동할 수 없어요");
        }
    }

    private void moveAppEdge(AppEntry app, boolean toFront) {
        boolean changed = LauncherLogic.moveVisibleToEdge(layoutData.homeOrder, app.packageName, toFront, notVisibleSet());
        if (changed) {
            store.saveLayout(layoutData);
            rebuildHome();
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
                    boolean changed = layoutData.setDockSlot(slot, app.packageName);
                    if (changed) {
                        store.saveLayout(layoutData);
                        rebuildHome();
                        showToast("‘" + app.label + "’을(를) 독 " + (slot + 1) + "번 자리에 넣었어요");
                    }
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
        CategorySheet.show(this, title, list);
    }

    // =================================================================== memo / dday dialogs

    private void showMemoDialog() {
        final EditText input = new EditText(this);
        input.setText(cfg.memo == null ? "" : cfg.memo);
        input.setHint("메모를 입력하세요 (예: 수학 숙제 3시까지)");
        input.setHintTextColor(0x88FFFFFF);
        input.setTextColor(0xFFFFFFFF);
        input.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 15f);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setBackground(Ui.roundRect(0x22FFFFFF, Math.max(1, Ui.dp(this, 1f)), 0x44FFFFFF, Ui.dpf(this, 16f)));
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
    }

    private void showDdayDialog() {
        final EditText titleInput = new EditText(this);
        titleInput.setText(cfg.ddayTitle == null ? "" : cfg.ddayTitle);
        titleInput.setHint("문구 (예: 리센느 컴백)");
        titleInput.setHintTextColor(0x88FFFFFF);
        titleInput.setTextColor(0xFFFFFFFF);
        titleInput.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 15f);
        titleInput.setBackground(Ui.roundRect(0x22FFFFFF, Math.max(1, Ui.dp(this, 1f)), 0x44FFFFFF, Ui.dpf(this, 14f)));
        titleInput.setPadding(Ui.dp(this, 14f), Ui.dp(this, 11f), Ui.dp(this, 14f), Ui.dp(this, 11f));

        final String[] dateHolder = new String[]{cfg.ddayDate == null ? "" : cfg.ddayDate};
        final TextView dateBtn = Ui.text(this, dateHolder[0].isEmpty() ? "날짜 선택" : dateHolder[0], 14f, 0xFFFFFFFF, Ui.TF_MED);
        dateBtn.setGravity(Gravity.CENTER);
        dateBtn.setPadding(Ui.dp(this, 14f), Ui.dp(this, 11f), Ui.dp(this, 14f), Ui.dp(this, 11f));
        dateBtn.setBackground(Ui.ripple(Ui.roundRect(0x22FFFFFF, Math.max(1, Ui.dp(this, 1f)), 0x44FFFFFF, Ui.dpf(this, 14f)), 0x33FFFFFF));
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
    }

    private void persistContentChange() {
        cfg.sanitize();
        store.saveConfig(cfg);
        shown = cfg.copy();
        rebuildHome();
    }

    // =================================================================== permissions & lock service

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

    public void setLockServiceEnabled(boolean enabled) {
        store.setLockServiceEnabled(enabled);
        if (enabled) LockScreenService.start(this);
        else LockScreenService.stop(this);
    }

    public TextView pillButton(String text, boolean primary) {
        int accent = ThemePresets.accent(shown != null ? shown.accent : cfg.accent);
        TextView t = Ui.text(this, text, 13f, primary ? 0xFF0B1030 : 0xFFFFFFFF, Ui.TF_BOLD);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dp(this, 12f), Ui.dp(this, 10f), Ui.dp(this, 12f), Ui.dp(this, 10f));
        t.setMaxLines(1);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setBackground(Ui.ripple(Ui.roundRect(primary ? accent : 0x26FFFFFF,
                Math.max(1, Ui.dp(this, 0.8f)), primary ? 0 : 0x3DFFFFFF, Ui.dpf(this, 18f)), 0x33FFFFFF));
        Ui.pressable(t, 0.95f);
        return t;
    }

    // =================================================================== welcome

    private void showWelcome() {
        final FrameLayout ov = new FrameLayout(this);
        View dim = new View(this);
        dim.setBackgroundColor(0xCC05070F);
        dim.setAlpha(0f);
        ov.addView(dim, new FrameLayout.LayoutParams(-1, -1));
        dim.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { closeWelcome(ov); }
        });

        GlassView panel = new GlassView(this);
        glassify(panel, 6f);
        panel.setPadding(Ui.dp(this, 20f), Ui.dp(this, 20f), Ui.dp(this, 20f), Ui.dp(this, 18f));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        panel.addView(col, new FrameLayout.LayoutParams(-1, -2));

        TextView badge = Ui.text(this, "LIQUID GLASS · 100% OFFLINE", 10f, 0x99FFFFFF, Ui.TF_MED);
        badge.setLetterSpacing(0.16f);
        col.addView(badge);
        TextView title = Ui.text(this, "GlassOS 런처", 26f, 0xFFFFFFFF, Ui.TF_BLACK);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-1, -2);
        tlp.topMargin = Ui.dp(this, 4f);
        col.addView(title, tlp);
        TextView desc = Ui.text(this,
                "아이폰 스타일 리퀴드 글래스 홈 화면이에요.\n" +
                        "· 오른쪽 끝 페이지 = 앱 보관함\n" +
                        "· 아래로 스와이프 = 스포트라이트 검색\n" +
                        "· 위로 스와이프 = 앱 보관함 (또는 우상단 제어 센터)\n" +
                        "· 빈 곳 길게 누르기 = 커스텀 UI 편집\n" +
                        "· 전원 버튼으로 화면을 켜면 잠금화면이 자동으로 떠요 (기본 켜짐)",
                13f, 0xCCFFFFFF, Ui.TF_REG);
        desc.setLineSpacing(Ui.dpf(this, 2.2f), 1f);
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
        TextView homeBtn = pillButton("기본 홈 앱으로 설정", false);
        homeBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                openIntentChain(new Intent[]{new Intent(Settings.ACTION_HOME_SETTINGS)});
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
        pushOverlay(ov);
        dim.animate().alpha(1f).setDuration(260).start();
        Ui.springIn(panel, 60, Ui.dpf(this, 30f));
    }

    private void closeWelcome(View ov) {
        store.setWelcomeDone(true);
        closeOverlay(ov);
    }

    // =================================================================== gestures / back

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            gDownX = ev.getX();
            gDownY = ev.getY();
            boolean onLibrary = pager != null && pager.getPageCount() > 0
                    && pager.getCurrentPage() >= pager.getPageCount() - 1;
            gTracking = overlayStack.isEmpty() && !onLibrary;
            gConsumed = false;
        } else if (action == MotionEvent.ACTION_MOVE && gTracking && !gConsumed) {
            float dy = ev.getY() - gDownY;
            float dx = ev.getX() - gDownX;
            if (Math.abs(dy) > touchSlop * 2.2f && Math.abs(dy) > Math.abs(dx) * 1.6f) {
                // cancel whatever child was receiving this gesture, then handle the swipe
                MotionEvent cancel = MotionEvent.obtain(ev);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                super.dispatchTouchEvent(cancel);
                cancel.recycle();
                gConsumed = true;
                gTracking = false;
                Ui.haptic(root, HapticFeedbackConstants.VIRTUAL_KEY);
                if (dy > 0) openSpotlight();
                else goToLibrary();
                return true;
            }
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            gTracking = false;
            gConsumed = false;
        }
        if (gConsumed) return true;
        return super.dispatchTouchEvent(ev);
    }

    @Override
    public void onBackPressed() {
        if (!overlayStack.isEmpty()) {
            View top = overlayStack.get(overlayStack.size() - 1);
            if (top instanceof EditSheetView) {
                ((EditSheetView) top).cancel();
            } else {
                closeOverlay(top);
            }
            return;
        }
        // Home screen: back does nothing (never exits the launcher)
    }
}
