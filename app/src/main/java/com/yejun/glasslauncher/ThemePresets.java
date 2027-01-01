package com.yejun.glasslauncher;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;

/** Colour presets for the liquid-glass backdrop and the accent ("포인트 컬러"). */
public final class ThemePresets {
    private ThemePresets() { }

    public static final String[] BG_NAMES = {"딥 네이비", "오로라", "선셋", "미드나잇", "글레이셔"};
    public static final String[] ACCENT_NAMES = {"라벤더", "스카이", "민트", "핑크", "앰버"};

    // Vertical / diagonal gradient stops per preset (top → bottom-left → bottom-right ...)
    public static final int[][] BG_COLORS = {
            {0xFF060A1C, 0xFF0D1D44, 0xFF0C3566, 0xFF091226}, // 딥 네이비
            {0xFF060B1C, 0xFF1A2A70, 0xFF4B2A8C, 0xFF0E8F9C}, // 오로라
            {0xFF200E32, 0xFF6E1B58, 0xFFD95757, 0xFFF5A65B}, // 선셋
            {0xFF03050B, 0xFF0F172A, 0xFF1E293B, 0xFF0A1120}, // 미드나잇
            {0xFF031926, 0xFF0A445E, 0xFF1E9E9A, 0xFF7FD8EE}, // 글레이셔
    };

    public static final float[][] BG_STOPS = {
            {0f, 0.38f, 0.72f, 1f},
            {0f, 0.35f, 0.68f, 1f},
            {0f, 0.30f, 0.62f, 1f},
            {0f, 0.42f, 0.75f, 1f},
            {0f, 0.36f, 0.70f, 1f},
    };

    // Aurora glows: {cx permille, cy permille, radius permille of width, ARGB}
    public static final int[][][] GLOWS = {
            {{180, 120, 760, 0x665A78FF}, {920, 300, 620, 0x4A33C7E8}, {420, 880, 700, 0x3D2C5CC7}},
            {{120, 150, 780, 0x70745CFF}, {960, 260, 600, 0x555CE1F5}, {520, 920, 720, 0x4D2EC4B6}},
            {{180, 180, 700, 0x66FF7A9C}, {940, 380, 640, 0x55FFB86B}, {420, 980, 760, 0x4D6D2A8C}},
            {{200, 140, 720, 0x404C63B8}, {940, 380, 600, 0x3D64748B}, {480, 960, 700, 0x3326365A}},
            {{160, 140, 760, 0x6652C7E0}, {960, 400, 620, 0x4D9BE8FF}, {430, 980, 700, 0x4D1E9E9A}},
    };

    public static final int[] ACCENTS = {0xFFB7A6FF, 0xFF64D2FF, 0xFF63E6BE, 0xFFFF8FAB, 0xFFFFD166};

    public static int accent(int index) {
        int i = LauncherLogic.clamp(index, 0, ACCENTS.length - 1);
        return ACCENTS[i];
    }

    public static int accentWithAlpha(int index, int alpha) {
        return (accent(index) & 0x00FFFFFF) | ((LauncherLogic.clamp(alpha, 0, 255)) << 24);
    }

    /** Small gradient swatch used in the theme picker. */
    public static GradientDrawable swatch(Context c, int preset, float radiusPx) {
        int p = LauncherLogic.clamp(preset, 0, BG_COLORS.length - 1);
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR, BG_COLORS[p]);
        d.setCornerRadius(radiusPx);
        return d;
    }
}
