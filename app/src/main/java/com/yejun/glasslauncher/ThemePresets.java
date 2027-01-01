package com.yejun.glasslauncher;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;

/**
 * Refined, low-saturation Apple-style wallpaper presets and accent (point) colours.
 *
 * Each preset has a full-resolution rendered wallpaper bitmap in {@code res/drawable-nodpi}
 * ({@link #WALLPAPER_RES}); {@link #BG_COLORS}/{@link #GLOWS} are the matching gradient fallback
 * used before the bitmap is decoded, for swatches, and for lock-screen glass slices.
 */
public final class ThemePresets {
    private ThemePresets() { }

    public static final String[] BG_NAMES = {
            "티타늄 블랙", "딥 오션 블루", "오로라 미드나잇", "선셋 코랄", "글레이셔 실버",
            "라벤더 포그", "에메랄드 글래스", "로즈 앰버", "미드나잇 슬레이트", "코스믹 바이올렛"
    };

    public static final String[] ACCENT_NAMES = {"블루", "그린", "인디고", "핑크", "앰버"};

    /** Rendered 1080×2400 wallpapers (drawable-nodpi). */
    public static final int[] WALLPAPER_RES = {
            R.drawable.wallpaper_titanium_black,
            R.drawable.wallpaper_deep_ocean_blue,
            R.drawable.wallpaper_aurora_midnight,
            R.drawable.wallpaper_sunset_coral,
            R.drawable.wallpaper_glacier_silver,
            R.drawable.wallpaper_lavender_fog,
            R.drawable.wallpaper_emerald_glass,
            R.drawable.wallpaper_rose_amber,
            R.drawable.wallpaper_midnight_slate,
            R.drawable.wallpaper_cosmic_violet,
    };

    // Fallback gradient stops per preset (top → bottom-left → bottom-right ...) matching the art.
    public static final int[][] BG_COLORS = {
            {0xFF05060A, 0xFF10131A, 0xFF1B202B, 0xFF07090E}, // 티타늄 블랙
            {0xFF020A18, 0xFF082447, 0xFF0B3C63, 0xFF031427}, // 딥 오션 블루
            {0xFF05061C, 0xFF121245, 0xFF2B1D63, 0xFF0A1C3A}, // 오로라 미드나잇
            {0xFF1B0E1E, 0xFF4E1E3E, 0xFFB0503F, 0xFFE39A5C}, // 선셋 코랄
            {0xFF091019, 0xFF203544, 0xFF4C6373, 0xFFB6C6D2}, // 글레이셔 실버
            {0xFF100E1C, 0xFF2A2444, 0xFF5B4E86, 0xFFB9A7D9}, // 라벤더 포그
            {0xFF02110E, 0xFF0A2B25, 0xFF11473C, 0xFF0A2E2A}, // 에메랄드 글래스
            {0xFF1B0D12, 0xFF3E1B2A, 0xFF7C3A44, 0xFFD98A5C}, // 로즈 앰버
            {0xFF07090D, 0xFF141A24, 0xFF232C3A, 0xFF0B0F16}, // 미드나잇 슬레이트
            {0xFF07031A, 0xFF1A1150, 0xFF3B1E7A, 0xFF0E0A2E}, // 코스믹 바이올렛
    };

    public static final float[][] BG_STOPS = {
            {0f, 0.38f, 0.72f, 1f},
            {0f, 0.36f, 0.68f, 1f},
            {0f, 0.34f, 0.66f, 1f},
            {0f, 0.32f, 0.62f, 1f},
            {0f, 0.40f, 0.74f, 1f},
            {0f, 0.38f, 0.70f, 1f},
            {0f, 0.36f, 0.68f, 1f},
            {0f, 0.30f, 0.64f, 1f},
            {0f, 0.42f, 0.75f, 1f},
            {0f, 0.35f, 0.68f, 1f},
    };

    // Soft radial light bloom: {cx, cy, radius permille of max(w,h), ARGB}
    public static final int[][][] GLOWS = {
            {{220, 140, 820, 0x2E8FA3C8}, {880, 360, 700, 0x26707D96}, {440, 960, 760, 0x1F111722}},
            {{180, 160, 860, 0x44406FB5}, {960, 420, 720, 0x3D1D7A94}, {460, 980, 800, 0x33061428}},
            {{140, 180, 900, 0x4D5B4BC4}, {960, 260, 720, 0x3D2C9A9E}, {520, 960, 820, 0x4D2A1A6B}},
            {{160, 220, 840, 0x4DE0785E}, {940, 420, 760, 0x40F2B36A}, {420, 1000, 820, 0x3D3A1230}},
            {{200, 120, 860, 0x3D9FC3DC}, {980, 520, 720, 0x33D9E6F0}, {420, 1020, 800, 0x4090A8BB}},
            {{180, 180, 860, 0x446F5BAA}, {940, 320, 720, 0x3DB49BD9}, {460, 980, 820, 0x4D3A2E63}},
            {{160, 200, 860, 0x4034A07F}, {960, 420, 700, 0x3D0F6A5C}, {440, 1000, 820, 0x4D06312A}},
            {{180, 180, 840, 0x4DC25B72}, {940, 380, 760, 0x40E79A62}, {440, 1000, 800, 0x3D4A1B2A}},
            {{220, 160, 860, 0x3D536B8A}, {940, 420, 700, 0x333A4A5E}, {460, 1000, 800, 0x33161C26}},
            {{160, 200, 900, 0x4D5A3FC4}, {960, 300, 740, 0x3D2D63B8}, {460, 1000, 820, 0x4D24115A}},
    };

    // iOS system colours, softened for a luxurious dark-glass interface.
    public static final int[] ACCENTS = {0xFF0A84FF, 0xFF30D158, 0xFF5E5CE6, 0xFFFF375F, 0xFFFF9F0A};

    public static int accent(int index) {
        int i = LauncherLogic.clamp(index, 0, ACCENTS.length - 1);
        return ACCENTS[i];
    }

    public static int accentWithAlpha(int index, int alpha) {
        return (accent(index) & 0x00FFFFFF) | ((LauncherLogic.clamp(alpha, 0, 255)) << 24);
    }

    public static int wallpaperRes(int preset) {
        return WALLPAPER_RES[LauncherLogic.clamp(preset, 0, WALLPAPER_RES.length - 1)];
    }

    /** Small gradient swatch used in the theme picker fallback. */
    public static GradientDrawable swatch(Context c, int preset, float radiusPx) {
        int p = LauncherLogic.clamp(preset, 0, BG_COLORS.length - 1);
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR, BG_COLORS[p]);
        d.setCornerRadius(radiusPx);
        return d;
    }
}
