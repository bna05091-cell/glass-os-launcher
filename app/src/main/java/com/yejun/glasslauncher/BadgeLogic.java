package com.yejun.glasslauncher;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure-Java notification-badge math shared by the NotificationListenerService and the UI:
 * iOS style formatting (1..99, then "99+") and per-package tallying / folder summation.
 */
public final class BadgeLogic {
    private BadgeLogic() { }

    /** 0 or less → "" (no badge), 1..99 → "n", 100+ → "99+". */
    public static String formatBadge(int count) {
        if (count <= 0) return "";
        if (count > 99) return "99+";
        return String.valueOf(count);
    }

    /** Sums the badge counts of a set of packages (folder badge = sum of its apps). */
    public static int sum(Collection<String> packages, Map<String, Integer> counts) {
        if (packages == null || counts == null) return 0;
        int total = 0;
        for (String p : packages) {
            if (p == null) continue;
            Integer c = counts.get(p);
            if (c != null && c > 0) total += c;
        }
        return total;
    }

    public static int sum(Collection<String> packages, java.util.function.Function<String, Integer> countOf) {
        if (packages == null || countOf == null) return 0;
        int total = 0;
        for (String p : packages) {
            if (p == null) continue;
            Integer c = countOf.apply(p);
            if (c != null && c > 0) total += c;
        }
        return total;
    }

    /** Format for a folder: sum of its apps' badges → "" / "n" / "99+". */
    public static String folderBadge(Collection<String> packages, Map<String, Integer> counts) {
        return formatBadge(sum(packages, counts));
    }

    /**
     * Tallies active notifications per package. Entries flagged {@code excluded} (group summaries,
     * ongoing notifications) and the launcher's own package are skipped.
     *
     * @param packageNames one entry per active notification (may contain nulls)
     * @param excluded     parallel list; true = skip this notification (may be null)
     * @param ownPackage   the launcher package (never badges itself)
     */
    public static Map<String, Integer> tallyBadges(List<String> packageNames, List<Boolean> excluded, String ownPackage) {
        Map<String, Integer> out = new LinkedHashMap<>();
        if (packageNames == null) return out;
        for (int i = 0; i < packageNames.size(); i++) {
            String p = packageNames.get(i);
            if (p == null || p.isEmpty()) continue;
            if (ownPackage != null && ownPackage.equals(p)) continue;
            if (excluded != null && i < excluded.size() && Boolean.TRUE.equals(excluded.get(i))) continue;
            Integer cur = out.get(p);
            out.put(p, cur == null ? 1 : cur + 1);
        }
        return out;
    }

    /** Convenience list wrapper used by the listener service. */
    public static List<String> listOf(String... items) {
        List<String> l = new ArrayList<>();
        if (items != null) for (String s : items) l.add(s);
        return l;
    }
}
