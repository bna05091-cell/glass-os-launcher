package com.yejun.glasslauncher;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/**
 * Pure-Java launcher logic (no android.* imports) — search, pagination, undo stack,
 * formatting, D-day math, category classification and glass alpha curves.
 * 100% covered by plain-JVM unit tests under jvm-tests/.
 */
public final class LauncherLogic {

    private LauncherLogic() { }

    public static final String[] CATEGORIES = {
            "추천/최근", "SNS·소통", "미디어·엔터", "유틸리티·도구", "게임", "기타"
    };
    public static final String CATEGORY_RECENT = "추천/최근";
    public static final String CATEGORY_SNS = "SNS·소통";
    public static final String CATEGORY_MEDIA = "미디어·엔터";
    public static final String CATEGORY_UTIL = "유틸리티·도구";
    public static final String CATEGORY_GAME = "게임";
    public static final String CATEGORY_OTHER = "기타";

    private static final String[] CHOSEONG_19 =
            {"ㄱ", "ㄲ", "ㄴ", "ㄷ", "ㄸ", "ㄹ", "ㅁ", "ㅂ", "ㅃ", "ㅅ",
             "ㅆ", "ㅇ", "ㅈ", "ㅉ", "ㅊ", "ㅋ", "ㅌ", "ㅍ", "ㅎ"};

    private static final char[] HANGUL_INITIALS = {
            'ㄱ', 'ㄲ', 'ㄴ', 'ㄷ', 'ㄸ', 'ㄹ', 'ㅁ', 'ㅂ', 'ㅃ', 'ㅅ',
            'ㅆ', 'ㅇ', 'ㅈ', 'ㅉ', 'ㅊ', 'ㅋ', 'ㅌ', 'ㅍ', 'ㅎ'
    };

    private static final String[] WEEKDAYS_KO = {"일", "월", "화", "수", "목", "금", "토"};

    public static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    // ---------------- search & Korean initials ----------------

    /** Extracts the initial consonants (초성) of Hangul syllables; other letters/digits are lower-cased. */
    public static String toInitials(String text) {
        if (text == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= 0xAC00 && c <= 0xD7A3) {
                int idx = (c - 0xAC00) / 588;
                sb.append(HANGUL_INITIALS[idx]);
            } else if (Character.isLetterOrDigit(c)) {
                sb.append(Character.toLowerCase(c));
            }
        }
        return sb.toString();
    }

    public static String normalizeQuery(String q) {
        if (q == null) return "";
        return q.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    private static boolean tokenMatches(String nameLower, String initials, String token) {
        if (token.isEmpty()) return true;
        if (nameLower.contains(token)) return true;
        if (initials.startsWith(token) || initials.contains(token)) return true;
        // Space-separated initials query such as "ㄹㅅ ㄴ" should match sequentially.
        return false;
    }

    /** True when {@code query} matches the app name directly or by Korean initials (초성). */
    public static boolean matchesQuery(String name, String query) {
        String q = normalizeQuery(query);
        if (q.isEmpty()) return true;
        String nameLower = name == null ? "" : name.toLowerCase(Locale.ROOT);
        String initials = toInitials(name);
        for (String token : q.split(" ")) {
            if (!tokenMatches(nameLower, initials, token)) return false;
        }
        return true;
    }

    /** Ranking score for search ordering; -1 means no match. Lower is better. */
    public static int searchScore(String name, String query) {
        String q = normalizeQuery(query);
        if (q.isEmpty()) return 0;
        if (!matchesQuery(name, query)) return -1;
        String nameLower = name == null ? "" : name.toLowerCase(Locale.ROOT);
        String initials = toInitials(name);
        String compact = q.replace(" ", "");
        if (nameLower.equals(q)) return 0;
        if (nameLower.startsWith(q)) return 1;
        if (initials.equals(compact)) return 2;
        if (initials.startsWith(compact)) return 3;
        if (nameLower.contains(q)) return 4;
        return 5;
    }

    /** Filters and ranks items by name/초성 against query (stable for equal scores). */
    public static <T> List<T> search(List<T> items, String query, Function<T, String> nameOf) {
        List<T> out = new ArrayList<>();
        if (items == null) return out;
        if (normalizeQuery(query).isEmpty()) {
            out.addAll(items);
            return out;
        }
        List<T> scored = new ArrayList<>();
        for (T item : items) {
            if (searchScore(nameOf.apply(item), query) >= 0) scored.add(item);
        }
        // insertion sort by score (stable, small lists)
        for (int i = 1; i < scored.size(); i++) {
            T cur = scored.get(i);
            int curScore = searchScore(nameOf.apply(cur), query);
            int j = i - 1;
            while (j >= 0 && searchScore(nameOf.apply(scored.get(j)), query) > curScore) {
                scored.set(j + 1, scored.get(j));
                j--;
            }
            scored.set(j + 1, cur);
        }
        out.addAll(scored);
        return out;
    }

    // ---------------- pagination ----------------

    public static int pageCount(int itemCount, int perPage) {
        if (perPage <= 0) return 1;
        if (itemCount <= 0) return 1;
        return (itemCount + perPage - 1) / perPage;
    }

    /** Splits items into pages of at most {@code perPage}; an empty list still yields one page. */
    public static <T> List<List<T>> paginate(List<T> items, int perPage) {
        List<List<T>> pages = new ArrayList<>();
        List<T> first = new ArrayList<>();
        pages.add(first);
        if (items == null || items.isEmpty()) return pages;
        if (perPage <= 0) perPage = 1;
        for (T item : items) {
            List<T> cur = pages.get(pages.size() - 1);
            if (cur.size() >= perPage) {
                cur = new ArrayList<>();
                pages.add(cur);
            }
            cur.add(item);
        }
        return pages;
    }

    // ---------------- dock defaults ----------------

    private static final String[][] DOCK_PREFERENCES = {
            {"com.samsung.android.dialer", "com.google.android.dialer", "com.android.dialer", "com.sec.android.app.dialertab"},
            {"com.samsung.android.messaging", "com.google.android.apps.messaging", "com.android.mms", "com.sec.android.app.messaging"},
            {"com.sec.android.app.camera", "com.samsung.android.camera", "com.android.camera2", "com.google.android.GoogleCamera"},
            {"com.sec.android.app.sbrowser", "com.android.chrome", "com.google.android.apps.chrome", "org.mozilla.firefox"}
    };

    /**
     * First-run dock: phone / messages / camera / browser when installed, otherwise the first
     * installed apps in sorted order. Always returns exactly {@code count} entries ("" = empty slot).
     */
    public static List<String> defaultDock(List<String> installedSorted, int count) {
        List<String> dock = new ArrayList<>();
        for (int i = 0; i < count; i++) dock.add("");
        if (installedSorted == null) return dock;
        int slot = 0;
        for (int g = 0; g < DOCK_PREFERENCES.length && slot < count; g++) {
            String pick = null;
            for (String cand : DOCK_PREFERENCES[g]) {
                if (installedSorted.contains(cand) && !dock.contains(cand)) {
                    pick = cand;
                    break;
                }
            }
            if (pick != null) {
                dock.set(slot++, pick);
            }
        }
        for (String p : installedSorted) {
            if (slot >= count) break;
            if (!dock.contains(p)) dock.set(slot++, p);
        }
        return dock;
    }

    // ---------------- formatting ----------------

    /** Binary (1024) byte formatting: "0 B", "512 B", "1.5 KB", "12.3 MB", "1.0 GB". */
    public static String formatBytes(long bytes) {
        if (bytes <= 0) return "0 B";
        if (bytes < 1024) return bytes + " B";
        String[] units = {"KB", "MB", "GB", "TB"};
        double value = bytes / 1024.0;
        int unit = 0;
        while (value >= 1024.0 && unit < units.length - 1) {
            value /= 1024.0;
            unit++;
        }
        return String.format(Locale.US, "%.1f %s", value, units[unit]);
    }

    public static String formatClock(int hour, int minute, boolean use24h) {
        int h = ((hour % 24) + 24) % 24;
        int m = ((minute % 60) + 60) % 60;
        if (use24h) {
            return String.format(Locale.US, "%02d:%02d", h, m);
        }
        String ampm = h < 12 ? "오전" : "오후";
        int h12 = h % 12;
        if (h12 == 0) h12 = 12;
        return String.format(Locale.US, "%s %d:%02d", ampm, h12, m);
    }

    /**
     * iOS-style numeric clock: the big digits only. 24-hour mode → "15:05"; 12-hour mode → "3:05"
     * (AM/PM is shown separately as a small label via {@link #formatAmPm(int)}).
     */
    public static String formatClockNumeric(int hour, int minute, boolean use24h) {
        int h = ((hour % 24) + 24) % 24;
        int m = ((minute % 60) + 60) % 60;
        if (use24h) return String.format(Locale.US, "%02d:%02d", h, m);
        int h12 = h % 12;
        if (h12 == 0) h12 = 12;
        return String.format(Locale.US, "%d:%02d", h12, m);
    }

    /** "오전" / "오후" for a 24-hour value. */
    public static String formatAmPm(int hour) {
        int h = ((hour % 24) + 24) % 24;
        return h < 12 ? "오전" : "오후";
    }

    /**
     * Month calendar grid for the Today View mini calendar: 6 weeks × 7 days (Sunday first),
     * 0 = empty cell, 1..daysInMonth = day of month. Invalid months yield an all-zero grid.
     */
    public static int[] calendarMonthCells(int year, int month) {
        int[] cells = new int[42];
        if (month < 1 || month > 12) return cells;
        int days = daysInMonth(year, month);
        int firstDow = (int) Math.floorMod(epochDay(year, month, 1) + 4, 7); // 0 = Sunday
        for (int d = 1; d <= days; d++) {
            int idx = firstDow + d - 1;
            if (idx < 42) cells[idx] = d;
        }
        return cells;
    }

    public static String formatDateKorean(int year, int month, int day) {
        long epoch = epochDay(year, month, day);
        int dow = (int) Math.floorMod(epoch + 4, 7); // 1970-01-01 was Thursday (4)
        return month + "월 " + day + "일 " + WEEKDAYS_KO[dow] + "요일";
    }

    // ---------------- date / D-day ----------------

    /** Days since 1970-01-01 using Howard Hinnant's civil-from-days algorithm. */
    public static long epochDay(int y, int m, int d) {
        long yy = y;
        long mm = m;
        if (mm <= 2) {
            yy--;
            mm += 12;
        }
        long era = (yy >= 0 ? yy : yy - 399) / 400;
        long yoe = yy - era * 400;
        long doy = (153 * (mm - 3) + 2) / 5 + d - 1;
        long doe = yoe * 365 + yoe / 4 - yoe / 100 + doy;
        return era * 146097 + doe - 719468;
    }

    public static boolean isLeapYear(int y) {
        return (y % 4 == 0 && y % 100 != 0) || (y % 400 == 0);
    }

    public static int daysInMonth(int y, int m) {
        switch (m) {
            case 1: case 3: case 5: case 7: case 8: case 10: case 12: return 31;
            case 4: case 6: case 9: case 11: return 30;
            case 2: return isLeapYear(y) ? 29 : 28;
            default: return 0;
        }
    }

    /** Parses "yyyy-MM-dd" strictly. Returns {y,m,d} or null when invalid. */
    public static int[] parseDate(String s) {
        if (s == null) return null;
        String t = s.trim();
        if (!t.matches("\\d{4}-\\d{2}-\\d{2}")) return null;
        int y = Integer.parseInt(t.substring(0, 4));
        int m = Integer.parseInt(t.substring(5, 7));
        int d = Integer.parseInt(t.substring(8, 10));
        if (y < 1900 || y > 2200) return null;
        if (m < 1 || m > 12) return null;
        if (d < 1 || d > daysInMonth(y, m)) return null;
        return new int[]{y, m, d};
    }

    public static boolean isValidDateString(String s) {
        return parseDate(s) != null;
    }

    public static String formatDateYmd(int y, int m, int d) {
        return String.format(Locale.US, "%04d-%02d-%02d", y, m, d);
    }

    /** Days from today to the target date (positive = future). Integer.MIN_VALUE when invalid. */
    public static int daysUntil(String dateYmd, int todayY, int todayM, int todayD) {
        int[] t = parseDate(dateYmd);
        if (t == null) return Integer.MIN_VALUE;
        long diff = epochDay(t[0], t[1], t[2]) - epochDay(todayY, todayM, todayD);
        if (diff > Integer.MAX_VALUE) return Integer.MAX_VALUE;
        if (diff < Integer.MIN_VALUE + 1) return Integer.MIN_VALUE + 1;
        return (int) diff;
    }

    /** 0 → "D-DAY", future → "D-12", past → "D+3". */
    public static String formatDday(int days) {
        if (days == 0) return "D-DAY";
        if (days > 0) return "D-" + days;
        return "D+" + (-days);
    }

    // ---------------- glass / visuals helpers ----------------

    /**
     * Frosted glass fill alpha (0..255): a restrained Apple-like tint. 0 → 10 (#0A), 55 → 27 (#1B),
     * 100 → 41 (#29). Never opaque plastic.
     */
    public static int glassFillAlpha(int opacity) {
        double t = clamp(opacity, 0, 100) / 100.0;
        return (int) Math.round(255.0 * (0.04 + 0.12 * t));
    }

    /** Hairline glass border alpha (0..255): 0 → 8, 55 → 20, 100 → 31. Barely visible, like iOS. */
    public static int glassBorderAlpha(int brightness) {
        double t = clamp(brightness, 0, 100) / 100.0;
        return (int) Math.round(255.0 * (0.03 + 0.09 * t));
    }

    public static int storageUsedPercent(long total, long free) {
        if (total <= 0) return 0;
        double used = (double) (total - Math.max(0, free)) / (double) total * 100.0;
        return clamp((int) Math.round(used), 0, 100);
    }

    public static float ringSweep(int percent) {
        return clamp(percent, 0, 100) * 360f / 100f;
    }

    public static String batteryStatusText(int percent, boolean charging, boolean full) {
        if (full) return "충전 완료";
        if (charging) return "충전 중 · " + clamp(percent, 0, 100) + "%";
        return "배터리 잔량 " + clamp(percent, 0, 100) + "%";
    }

    // ---------------- page dots (sliding iOS-style window) ----------------

    /**
     * Picks the visible window of page dots. Shows at most {@code maxDots} dots centred on
     * {@code selected}; returns {startIndex, visibleCount}. Never shows more than maxDots.
     */
    public static int[] dotWindow(int total, int selected, int maxDots) {
        int max = Math.max(1, maxDots);
        if (total <= 0) return new int[]{0, 0};
        int count = Math.min(total, max);
        int sel = clamp(selected, 0, total - 1);
        int start = clamp(sel - count / 2, 0, total - count);
        return new int[]{start, count};
    }

    /**
     * iOS-style edge shrink for the sliding dot window: returns 0.55 for the first dot when
     * pages are hidden to the left, 0.55 for the last dot when pages are hidden to the right,
     * 0.75 for the dot next to it, and 1.0 otherwise.
     */
    public static float dotEdgeScale(int total, int start, int visibleCount, int index) {
        if (visibleCount <= 0 || index < 0 || index >= visibleCount) return 1f;
        boolean moreLeft = start > 0;
        boolean moreRight = start + visibleCount < total;
        float s = 1f;
        if (moreLeft) {
            if (index == 0) s = Math.min(s, 0.55f);
            else if (index == 1) s = Math.min(s, 0.78f);
        }
        if (moreRight) {
            if (index == visibleCount - 1) s = Math.min(s, 0.55f);
            else if (index == visibleCount - 2) s = Math.min(s, 0.78f);
        }
        return s;
    }

    // ---------------- app categories ----------------

    private static boolean hasAny(String haystack, String... needles) {
        for (String n : needles) {
            if (haystack.contains(n)) return true;
        }
        return false;
    }

    /**
     * Classifies an installed app into one of the App Library categories using the package name
     * and visible label keywords (works fully offline, no Android APIs).
     */
    public static String categorize(String packageName, String label) {
        String p = packageName == null ? "" : packageName.toLowerCase(Locale.ROOT);
        String l = label == null ? "" : label.toLowerCase(Locale.ROOT);
        String both = p + " " + l;

        if (hasAny(both, "game", "게임", "pubg", "minecraft", "roblox", "brawl", "kartrider", "candy crush",
                "supercell", "riot", "epicgames", "gameloft", "nexon", "ncsoft", "netmarble", "com2us", "kabam")) {
            return CATEGORY_GAME;
        }
        if (hasAny(both, "instagram", "facebook", "twitter", "kakao", "telegram", "discord", "snapchat",
                "tiktok", "weverse", "messaging", "message", "mms", "dialer", "phone", "contacts", "문자",
                "메시지", "카카오톡", "카톡", "전화", "연락처", "sns", "line.android", "bands", "bubble")) {
            return CATEGORY_SNS;
        }
        if (hasAny(both, "camera", "cam", "gallery", "photo", "video", "youtube", "music", "melon", "spotify",
                "netflix", "twitch", "vlive", "sound", "media", "player", "카메라", "갤러리", "포토", "음악",
                "동영상", "플레이", "유튜브", "사진", "리센느", "뮤직", "podcast", "recorder", "tv.")) {
            return CATEGORY_MEDIA;
        }
        if (hasAny(both, "shop", "store", "coupang", "aliexpress", "market", "쇼핑", "쿠팡", "마켓", "배달",
                "baemin", "yogiyo", "toss", "bank", "pay", "card", "은행", "토스", "페이", "kb", "신한",
                "국민", "하나", "우리은행", "농협", "증권", "wallet", "지갑")) {
            return CATEGORY_UTIL;
        }
        if (hasAny(both, "settings", "clock", "calendar", "calculator", "file", "note", "browser", "chrome",
                "sbrowser", "internet", "weather", "map", "navi", "bus", "subway", "alarm", "설정", "계산기",
                "시계", "달력", "파일", "메모", "인터넷", "날씨", "지도", "버스", "지하철", "알람", "티머니",
                "문서", "번역", "키보드", "samsung", "android", "google.android.gms", "tool", "cleaner")) {
            return CATEGORY_UTIL;
        }
        return CATEGORY_OTHER;
    }

    /** Ordered list of app categories used by the App Library (excluding 추천/최근). */
    public static List<String> appCategories() {
        List<String> out = new ArrayList<>();
        out.add(CATEGORY_SNS);
        out.add(CATEGORY_MEDIA);
        out.add(CATEGORY_UTIL);
        out.add(CATEGORY_GAME);
        out.add(CATEGORY_OTHER);
        return out;
    }

    // ---------------- visible reordering (apps keep other entries' slots) ----------------

    /**
     * Swaps {@code pkg} with the neighbouring visible app in {@code order} (delta = -1 earlier,
     * +1 later). Entries in {@code notVisible} (hidden apps / dock apps) keep their exact slots.
     */
    public static boolean moveVisible(List<String> order, String pkg, int delta, java.util.Set<String> notVisible) {
        if (order == null || pkg == null || delta == 0) return false;
        int idx = order.indexOf(pkg);
        if (idx < 0) return false;
        int step = delta > 0 ? 1 : -1;
        int j = idx + step;
        while (j >= 0 && j < order.size()) {
            String other = order.get(j);
            if (notVisible == null || !notVisible.contains(other)) {
                order.set(idx, other);
                order.set(j, pkg);
                return true;
            }
            j += step;
        }
        return false;
    }

    /** Moves {@code pkg} to the front/back of the visible run without disturbing other slots. */
    public static boolean moveVisibleToEdge(List<String> order, String pkg, boolean toFront, java.util.Set<String> notVisible) {
        if (order == null || pkg == null) return false;
        int idx = order.indexOf(pkg);
        if (idx < 0) return false;
        int firstVisible = -1, lastVisible = -1;
        for (int i = 0; i < order.size(); i++) {
            String p = order.get(i);
            if (notVisible != null && notVisible.contains(p)) continue;
            if (firstVisible < 0) firstVisible = i;
            lastVisible = i;
        }
        if (firstVisible < 0) return false;
        if (toFront && idx == firstVisible) return false;
        if (!toFront && idx == lastVisible) return false;
        order.remove(idx);
        if (toFront) {
            order.add(firstVisible, pkg);
        } else {
            // recompute last visible index after removal
            int last = -1;
            for (int i = 0; i < order.size(); i++) {
                String p = order.get(i);
                if (notVisible != null && notVisible.contains(p)) continue;
                last = i;
            }
            order.add(last + 1, pkg);
        }
        return true;
    }

    /**
     * Drops nulls and duplicate instances (first-seen order kept, identity via equals).
     * Used by SnapPager.setPages so one View is never attached to a strip twice.
     */
    public static <T> List<T> uniqueNonNull(List<T> items) {
        List<T> out = new ArrayList<>();
        if (items == null) return out;
        for (T item : items) {
            if (item == null) continue;
            if (out.contains(item)) continue;
            out.add(item);
        }
        return out;
    }

    // ---------------- v1.1.5 permission start gate ----------------

    /** Permission gate slot: still missing. */
    public static final int GATE_MISSING = 0;
    /** Permission gate slot: granted by the user / system. */
    public static final int GATE_GRANTED = 1;
    /** Permission gate slot: this device has no such capability (camera-less tablet, no Bluetooth…) → auto-passed. */
    public static final int GATE_NOT_APPLICABLE = 2;

    /** State of one gate slot from its raw checks. Granted always wins; otherwise N/A when the capability is absent. */
    public static int gateSlotState(boolean granted, boolean applicable) {
        if (granted) return GATE_GRANTED;
        return applicable ? GATE_MISSING : GATE_NOT_APPLICABLE;
    }

    /** A slot counts as passed when it is granted, or when the device simply does not have that capability. */
    public static boolean gateSlotPassed(int state) {
        return state == GATE_GRANTED || state == GATE_NOT_APPLICABLE;
    }

    /** Number of slots that count as passed (granted + not applicable). */
    public static int gatePassedCount(int[] states) {
        if (states == null) return 0;
        int n = 0;
        for (int s : states) if (gateSlotPassed(s)) n++;
        return n;
    }

    /** Number of slots still missing (how many permissions the user still has to allow). */
    public static int gateRemainingCount(int[] states) {
        if (states == null) return 0;
        int n = 0;
        for (int s : states) if (!gateSlotPassed(s)) n++;
        return n;
    }

    /** The start gate opens only when every slot is passed — and only when there is at least one slot. */
    public static boolean gateAllPassed(int[] states) {
        if (states == null || states.length == 0) return false;
        for (int s : states) if (!gateSlotPassed(s)) return false;
        return true;
    }

    /** 0..100 progress for the gate bar (rounded, clamped). */
    public static int gatePercent(int passed, int total) {
        if (total <= 0) return 0;
        return clamp((int) Math.round(passed * 100.0 / total), 0, 100);
    }

    /** Big counter on the gate card: "N / 13". */
    public static String gateProgressShort(int passed, int total) {
        if (total <= 0) return "0 / 0";
        int p = clamp(passed, 0, total);
        return p + " / " + total;
    }

    /** Small label next to the counter. */
    public static String gateProgressLabel(int passed, int total) {
        if (total > 0 && passed >= total) return "모든 권한 허용됨";
        return "허용됨";
    }

    /** Hint line under the bar. */
    public static String gateHintText(int passed, int total) {
        if (total > 0 && passed >= total) return "모든 권한이 허용됐어요! 아래 [GlassOS 시작하기]를 눌러 주세요";
        int remaining = Math.max(0, total - clamp(passed, 0, Math.max(0, total)));
        return "아직 " + remaining + "개 권한이 남아 있어요 · 카드의 [허용하러 가기]를 눌러 주세요";
    }

    /**
     * True when the OS will no longer show a runtime permission dialog for this app:
     * we asked before, it is still denied, and the system says no rationale may be shown
     * ("don't ask again" / two denials on Android 11+). The card then goes straight to App info.
     */
    public static boolean isPermanentlyDenied(boolean granted, boolean askedBefore, boolean shouldShowRationale) {
        return !granted && askedBefore && !shouldShowRationale;
    }

    // ---------------- v1.1.6 self uninstall -------------

    /** The one-line offline guarantee shown in the permission gate, the editor and the README. */
    public static final String OFFLINE_GUARANTEE = "100% 오프라인 작동 (데이터/와이파이 없이 실행)";

    /**
     * Package URI for Android's own uninstall dialog: "package:<pkg>".
     * Returns "" for a null / blank package name so the caller never builds "package:null".
     */
    public static String uninstallPackageUri(String packageName) {
        if (packageName == null) return "";
        String pkg = packageName.trim();
        return pkg.isEmpty() ? "" : "package:" + pkg;
    }

    /**
     * After the user picked [기본 홈 바꾸기] in the self-uninstall flow, the deferred delete
     * confirmation continues only once the default home app has actually changed away from
     * GlassOS (defaultHomeHeld == false).
     */
    public static boolean uninstallResumeAfterHomeChange(boolean pendingAfterHomeChange, boolean defaultHomeHeld) {
        return pendingAfterHomeChange && !defaultHomeHeld;
    }

    /**
     * Message of the self-uninstall confirmation dialog. When GlassOS is the current default
     * HOME app the message warns that switching to another launcher (One UI Home 등) first is
     * safer; otherwise it is the plain "really delete?" confirmation.
     */
    public static String uninstallDialogMessage(boolean defaultHomeHeld) {
        if (defaultHomeHeld) {
            return "지금 GlassOS가 기본 홈 앱으로 설정되어 있어요.\n"
                    + "기본 홈 앱을 다른 런처(One UI 홈 등)로 바꾼 뒤 삭제하면 안전해요.\n\n"
                    + "· [기본 홈 바꾸기] — 다른 런처를 고른 뒤 GlassOS를 다시 열면 삭제를 이어서 해요\n"
                    + "· [바로 삭제] — 그냥 지우면 홈 버튼을 누를 때 시스템이 새 런처를 물어봐요";
        }
        return "GlassOS 런처를 삭제할까요?\n"
                + "홈 화면 배치 · 폴더 · 잠금화면 설정이 모두 사라져요. (사진 · 연락처 등 다른 데이터는 그대로예요)\n\n"
                + "삭제를 누르면 Android 확인 창이 한 번 더 뜹니다.";
    }

    // ---------------- edit undo stack ----------------

    /** Bounded LIFO undo history used by the custom UI editor. */
    public static final class UndoStack<T> {
        private final int maxSize;
        private final ArrayDeque<T> stack = new ArrayDeque<>();

        public UndoStack(int maxSize) {
            this.maxSize = Math.max(1, maxSize);
        }

        public void push(T state) {
            if (state == null) return;
            stack.addLast(state);
            while (stack.size() > maxSize) stack.removeFirst();
        }

        public T pop() {
            return stack.isEmpty() ? null : stack.removeLast();
        }

        public T peek() {
            return stack.isEmpty() ? null : stack.peekLast();
        }

        public boolean canUndo() { return !stack.isEmpty(); }

        public boolean isEmpty() { return stack.isEmpty(); }

        public int size() { return stack.size(); }

        public void clear() { stack.clear(); }

        public int maxSize() { return maxSize; }

        public List<T> snapshot() { return new ArrayList<>(stack); }
    }
}
