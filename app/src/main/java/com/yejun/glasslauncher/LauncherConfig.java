package com.yejun.glasslauncher;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Pure-Java configuration model of the GlassOS launcher UI.
 *
 * Everything the user can tune in the custom UI editor lives here: background theme,
 * glass effect, layout, clock style, accent colour, icon style, AssistiveTouch and widget
 * visibility. App positions/dock/hidden/folder state deliberately live in {@link AppLayout}
 * instead so that changing (or cancelling) any of these UI settings can never disturb app
 * placement.
 */
public final class LauncherConfig {

    public static final int BG_PRESET_COUNT = 10;
    public static final int ACCENT_COUNT = 5;
    public static final int CLOCK_STYLE_COUNT = 3;
    public static final int ICON_STYLE_COUNT = 4;
    public static final String[] ICON_STYLE_IDS = {"default", "dark", "tinted", "clear"};
    public static final String[] ICON_STYLE_NAMES = {"기본", "다크", "틴트", "클리어"};

    // ---- background ----
    public int bgPreset;          // 0..9 wallpaper preset
    public String photoUri;       // "" = none, otherwise SAF content:// uri
    public int bgBlur;            // 0..100 background blur strength

    // ---- glass effect ----
    public int glassOpacity;      // 0..100 glass fill opacity
    public int borderBrightness;  // 0..100 glass border brightness
    public int cornerRadiusDp;    // 8..36 corner radius in dp

    // ---- layout ----
    public int columns;           // 4 or 5
    public int iconSizeDp;        // 36..72
    public boolean showLabels;    // app name labels under icons
    public int dockCount;         // 4 or 5

    // ---- clock & accent ----
    public int clockStyle;        // 0 thin light, 1 regular, 2 classic glass card
    public int accent;            // 0..4 accent colour index
    public int iconStyle;         // 0 default squircle, 1 dark glass, 2 tinted liquid glass

    // ---- touch & hands ----
    public boolean assistiveTouch; // iOS style floating glass button (default off)

    // ---- home top square widgets ----
    public boolean homeTopWidgets;  // two 2-column square widgets above the grid (default on)
    public int homeClockWidget;     // right square widget: 0 dark calendar, 1 analog clock

    // ---- widgets ----
    public boolean showClock;
    public boolean showBattery;
    public boolean showStorage;
    public boolean showMemo;
    public boolean showDday;
    public boolean showIsland;     // iOS Dynamic Island style pill (off by default)

    // ---- widget content ----
    public String memo;           // quick memo text
    public String ddayTitle;      // D-day caption
    public String ddayDate;       // "yyyy-MM-dd" or ""

    public LauncherConfig() { }

    public static LauncherConfig defaults() {
        LauncherConfig c = new LauncherConfig();
        c.bgPreset = 0;
        c.photoUri = "";
        c.bgBlur = 35;
        c.glassOpacity = 55;
        c.borderBrightness = 55;
        c.cornerRadiusDp = 24;
        c.columns = 4;
        c.iconSizeDp = 60;
        c.showLabels = true;
        c.dockCount = 4;
        c.clockStyle = 0;
        c.accent = 0;
        c.iconStyle = 0;
        c.assistiveTouch = false;
        c.homeTopWidgets = true;
        c.homeClockWidget = 0;
        // v1.1.0: big widget cards live in Today View; home keeps an iOS-clean icon grid.
        c.showClock = false;
        // v1.1.0: the big widget cards live in the left Today View page — the home grid stays
        // a clean, full iOS icon grid by default. They can still be turned on here.
        c.showBattery = false;
        c.showStorage = false;
        c.showMemo = false;
        c.showDday = false;
        c.showIsland = false;
        c.memo = "";
        c.ddayTitle = "리센느 컴백";
        c.ddayDate = "";
        return c;
    }

    public LauncherConfig copy() {
        LauncherConfig c = new LauncherConfig();
        c.bgPreset = bgPreset;
        c.photoUri = photoUri;
        c.bgBlur = bgBlur;
        c.glassOpacity = glassOpacity;
        c.borderBrightness = borderBrightness;
        c.cornerRadiusDp = cornerRadiusDp;
        c.columns = columns;
        c.iconSizeDp = iconSizeDp;
        c.showLabels = showLabels;
        c.dockCount = dockCount;
        c.clockStyle = clockStyle;
        c.accent = accent;
        c.iconStyle = iconStyle;
        c.assistiveTouch = assistiveTouch;
        c.homeTopWidgets = homeTopWidgets;
        c.homeClockWidget = homeClockWidget;
        c.showClock = showClock;
        c.showBattery = showBattery;
        c.showStorage = showStorage;
        c.showMemo = showMemo;
        c.showDday = showDday;
        c.showIsland = showIsland;
        c.memo = memo;
        c.ddayTitle = ddayTitle;
        c.ddayDate = ddayDate;
        return c;
    }

    /** Forces every field into its valid range and normalises null strings / invalid dates. */
    public LauncherConfig sanitize() {
        bgPreset = LauncherLogic.clamp(bgPreset, 0, BG_PRESET_COUNT - 1);
        photoUri = photoUri == null ? "" : photoUri.trim();
        bgBlur = LauncherLogic.clamp(bgBlur, 0, 100);
        glassOpacity = LauncherLogic.clamp(glassOpacity, 0, 100);
        borderBrightness = LauncherLogic.clamp(borderBrightness, 0, 100);
        cornerRadiusDp = LauncherLogic.clamp(cornerRadiusDp, 8, 36);
        columns = (columns == 5) ? 5 : 4;
        iconSizeDp = LauncherLogic.clamp(iconSizeDp, 36, 72);
        dockCount = (dockCount == 5) ? 5 : 4;
        clockStyle = LauncherLogic.clamp(clockStyle, 0, CLOCK_STYLE_COUNT - 1);
        accent = LauncherLogic.clamp(accent, 0, ACCENT_COUNT - 1);
        iconStyle = LauncherLogic.clamp(iconStyle, 0, ICON_STYLE_COUNT - 1);
        homeClockWidget = homeClockWidget == 1 ? 1 : 0;
        memo = memo == null ? "" : memo;
        ddayTitle = ddayTitle == null ? "" : ddayTitle;
        ddayDate = ddayDate == null ? "" : ddayDate.trim();
        if (!ddayDate.isEmpty() && !LauncherLogic.isValidDateString(ddayDate)) {
            ddayDate = "";
        }
        return this;
    }

    /** "default" / "dark" / "tinted" for JSON. */
    public static String iconStyleId(int style) {
        int i = LauncherLogic.clamp(style, 0, ICON_STYLE_COUNT - 1);
        return ICON_STYLE_IDS[i];
    }

    /** Parses an icon style from its id, name or number; unknown → 0 (default). */
    public static int parseIconStyle(Object raw) {
        if (raw == null) return 0;
        if (raw instanceof Number) return LauncherLogic.clamp((int) Math.round(((Number) raw).doubleValue()), 0, ICON_STYLE_COUNT - 1);
        String s = String.valueOf(raw).trim().toLowerCase(java.util.Locale.ROOT);
        for (int i = 0; i < ICON_STYLE_IDS.length; i++) {
            if (ICON_STYLE_IDS[i].equals(s)) return i;
        }
        try { return LauncherLogic.clamp(Integer.parseInt(s), 0, ICON_STYLE_COUNT - 1); } catch (Exception ignored) { }
        return 0;
    }

    /**
     * "초기값 복원" — resets every UI option to defaults but keeps the user's own content
     * (quick memo, D-day text/date, gallery photo) untouched.
     */
    public static LauncherConfig restoreDefaultsKeepingContent(LauncherConfig current) {
        LauncherConfig d = defaults();
        if (current != null) {
            d.memo = current.memo == null ? "" : current.memo;
            d.ddayTitle = current.ddayTitle == null ? "" : current.ddayTitle;
            d.ddayDate = current.ddayDate == null ? "" : current.ddayDate;
            d.photoUri = current.photoUri == null ? "" : current.photoUri;
            d.sanitize();
        }
        return d;
    }

    public String toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("bgPreset", bgPreset);
        m.put("photoUri", photoUri);
        m.put("bgBlur", bgBlur);
        m.put("glassOpacity", glassOpacity);
        m.put("borderBrightness", borderBrightness);
        m.put("cornerRadiusDp", cornerRadiusDp);
        m.put("columns", columns);
        m.put("iconSizeDp", iconSizeDp);
        m.put("showLabels", showLabels);
        m.put("dockCount", dockCount);
        m.put("clockStyle", clockStyle);
        m.put("accent", accent);
        m.put("iconStyle", iconStyleId(iconStyle));
        m.put("assistiveTouch", assistiveTouch);
        m.put("homeTopWidgets", homeTopWidgets);
        m.put("homeClockWidget", homeClockWidget);
        m.put("showClock", showClock);
        m.put("showBattery", showBattery);
        m.put("showStorage", showStorage);
        m.put("showMemo", showMemo);
        m.put("showDday", showDday);
        m.put("showIsland", showIsland);
        m.put("memo", memo);
        m.put("ddayTitle", ddayTitle);
        m.put("ddayDate", ddayDate);
        return MiniJson.stringify(m);
    }

    /** Parses JSON produced by {@link #toJson()}. Missing/invalid fields fall back to defaults. */
    public static LauncherConfig fromJson(String json) {
        LauncherConfig c = defaults();
        Map<String, Object> m = MiniJson.asMap(MiniJson.parse(json));
        if (m == null) return c;
        c.bgPreset = MiniJson.integer(m, "bgPreset", c.bgPreset);
        c.photoUri = MiniJson.str(m, "photoUri", c.photoUri);
        c.bgBlur = MiniJson.integer(m, "bgBlur", c.bgBlur);
        c.glassOpacity = MiniJson.integer(m, "glassOpacity", c.glassOpacity);
        c.borderBrightness = MiniJson.integer(m, "borderBrightness", c.borderBrightness);
        c.cornerRadiusDp = MiniJson.integer(m, "cornerRadiusDp", c.cornerRadiusDp);
        c.columns = MiniJson.integer(m, "columns", c.columns);
        c.iconSizeDp = MiniJson.integer(m, "iconSizeDp", c.iconSizeDp);
        c.showLabels = MiniJson.bool(m, "showLabels", c.showLabels);
        c.dockCount = MiniJson.integer(m, "dockCount", c.dockCount);
        c.clockStyle = MiniJson.integer(m, "clockStyle", c.clockStyle);
        c.accent = MiniJson.integer(m, "accent", c.accent);
        c.iconStyle = parseIconStyle(m.get("iconStyle"));
        c.assistiveTouch = MiniJson.bool(m, "assistiveTouch", c.assistiveTouch);
        c.homeTopWidgets = MiniJson.bool(m, "homeTopWidgets", c.homeTopWidgets);
        c.homeClockWidget = MiniJson.integer(m, "homeClockWidget", c.homeClockWidget);
        c.showClock = MiniJson.bool(m, "showClock", c.showClock);
        c.showBattery = MiniJson.bool(m, "showBattery", c.showBattery);
        c.showStorage = MiniJson.bool(m, "showStorage", c.showStorage);
        c.showMemo = MiniJson.bool(m, "showMemo", c.showMemo);
        c.showDday = MiniJson.bool(m, "showDday", c.showDday);
        c.showIsland = MiniJson.bool(m, "showIsland", c.showIsland);
        c.memo = MiniJson.str(m, "memo", c.memo);
        c.ddayTitle = MiniJson.str(m, "ddayTitle", c.ddayTitle);
        c.ddayDate = MiniJson.str(m, "ddayDate", c.ddayDate);
        return c.sanitize();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof LauncherConfig)) return false;
        LauncherConfig c = (LauncherConfig) o;
        return bgPreset == c.bgPreset
                && eq(photoUri, c.photoUri)
                && bgBlur == c.bgBlur
                && glassOpacity == c.glassOpacity
                && borderBrightness == c.borderBrightness
                && cornerRadiusDp == c.cornerRadiusDp
                && columns == c.columns
                && iconSizeDp == c.iconSizeDp
                && showLabels == c.showLabels
                && dockCount == c.dockCount
                && clockStyle == c.clockStyle
                && accent == c.accent
                && iconStyle == c.iconStyle
                && assistiveTouch == c.assistiveTouch
                && homeTopWidgets == c.homeTopWidgets
                && homeClockWidget == c.homeClockWidget
                && showClock == c.showClock
                && showBattery == c.showBattery
                && showStorage == c.showStorage
                && showMemo == c.showMemo
                && showDday == c.showDday
                && showIsland == c.showIsland
                && eq(memo, c.memo)
                && eq(ddayTitle, c.ddayTitle)
                && eq(ddayDate, c.ddayDate);
    }

    private static boolean eq(String a, String b) {
        return a == null ? b == null : a.equals(b);
    }

    @Override
    public int hashCode() {
        int h = bgPreset;
        h = h * 31 + (photoUri == null ? 0 : photoUri.hashCode());
        h = h * 31 + glassOpacity;
        h = h * 31 + cornerRadiusDp;
        h = h * 31 + columns;
        h = h * 31 + iconSizeDp;
        h = h * 31 + dockCount;
        h = h * 31 + clockStyle;
        h = h * 31 + accent;
        h = h * 31 + iconStyle;
        h = h * 31 + (assistiveTouch ? 1 : 0);
        return h;
    }
}
