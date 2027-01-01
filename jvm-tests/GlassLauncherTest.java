import com.yejun.glasslauncher.AppLayout;
import com.yejun.glasslauncher.LauncherConfig;
import com.yejun.glasslauncher.LauncherLogic;
import com.yejun.glasslauncher.MiniJson;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Plain-JVM unit tests for GlassOS Launcher pure-Java logic (no android.* needed).
 * Run with jvm-tests/run-tests.sh
 */
public final class GlassLauncherTest {
    private static int checks = 0;
    private static int failures = 0;

    private static void check(boolean cond, String name) {
        checks++;
        if (!cond) {
            failures++;
            System.out.println("  FAIL: " + name);
        }
    }

    private static void eq(Object actual, Object expected, String name) {
        checks++;
        boolean ok = (actual == null) ? expected == null : actual.equals(expected);
        if (!ok) {
            failures++;
            System.out.println("  FAIL: " + name + "  expected=" + expected + " actual=" + actual);
        }
    }

    public static void main(String[] args) {
        testMiniJson();
        testConfig();
        testSearchAndInitials();
        testPagination();
        testDockDefaults();
        testAppLayoutReconcile();
        testDockEditing();
        testMoves();
        testUndoStack();
        testFormatting();
        testDatesAndDday();
        testVisualHelpers();
        testCategories();

        System.out.println();
        System.out.println("GlassOS Launcher — JVM tests: " + (checks - failures) + "/" + checks + " checks passed");
        if (failures > 0) {
            System.out.println("FAILED: " + failures + " checks");
            System.exit(1);
        }
        System.out.println("ALL PASSED");
    }

    // ------------------------------------------------------------------

    static void testMiniJson() {
        System.out.println("[MiniJson]");
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", "리센느 \"컴백\"\n줄바꿈");
        m.put("n", 42);
        m.put("b", true);
        m.put("arr", Arrays.asList("a", "b"));
        String json = MiniJson.stringify(m);
        Map<String, Object> back = MiniJson.asMap(MiniJson.parse(json));
        eq(MiniJson.str(back, "name", ""), "리센느 \"컴백\"\n줄바꿈", "string escapes round-trip");
        eq(MiniJson.integer(back, "n", 0), 42, "int round-trip");
        check(MiniJson.bool(back, "b", false), "bool round-trip");
        eq(MiniJson.stringList(back, "arr"), Arrays.asList("a", "b"), "string list round-trip");
        check(MiniJson.parse("{broken") == null, "malformed json -> null");
        check(MiniJson.parse("") == null, "empty json -> null");
        check(MiniJson.parse(null) == null, "null json -> null");
        eq(MiniJson.integer(back, "missing", 7), 7, "missing int default");
        eq(MiniJson.str(back, "missing", "x"), "x", "missing string default");
        check(MiniJson.bool(back, "missing", true), "missing bool default");
        // unicode escape decoding
        Map<String, Object> u = MiniJson.asMap(MiniJson.parse("{\"k\":\"\\u3139\"}"));
        eq(MiniJson.str(u, "k", ""), "ㄹ", "unicode escape");
        // negative & float numbers
        Map<String, Object> num = MiniJson.asMap(MiniJson.parse("{\"a\":-12,\"b\":1.5}"));
        eq(MiniJson.integer(num, "a", 0), -12, "negative int");
        eq(MiniJson.integer(num, "b", 0), 2, "float rounded to int");
        // nested arrays
        List<Object> outer = (List<Object>) MiniJson.parse("[[1,2],[\"a\"]]");
        eq(outer.size(), 2, "nested array size");
        eq(outer.get(0).toString(), "[1, 2]", "nested array content");
    }

    static void testConfig() {
        System.out.println("[LauncherConfig]");
        LauncherConfig d = LauncherConfig.defaults();
        eq(d.bgPreset, 0, "default bg preset");
        eq(d.columns, 4, "default columns");
        eq(d.dockCount, 4, "default dock count");
        eq(d.clockStyle, 1, "default clock style");
        eq(d.accent, 0, "default accent");
        check(d.showClock && d.showBattery && d.showStorage && d.showMemo && d.showDday, "default widgets on");
        eq(d.ddayTitle, "리센느 컴백", "default dday title");
        eq(d.ddayDate, "", "default dday date empty");
        eq(d.cornerRadiusDp, 26, "default corner radius");
        eq(d.iconSizeDp, 52, "default icon size");

        // round-trip
        LauncherConfig c = d.copy();
        c.bgPreset = 3;
        c.photoUri = "content://media/external/images/1";
        c.bgBlur = 70;
        c.glassOpacity = 33;
        c.borderBrightness = 88;
        c.cornerRadiusDp = 30;
        c.columns = 5;
        c.iconSizeDp = 64;
        c.showLabels = false;
        c.dockCount = 5;
        c.clockStyle = 2;
        c.accent = 4;
        c.showBattery = false;
        c.showMemo = false;
        c.memo = "수학 숙제 하기";
        c.ddayTitle = "수능";
        c.ddayDate = "2027-11-18";
        String json = c.toJson();
        LauncherConfig back = LauncherConfig.fromJson(json);
        check(c.equals(back), "config JSON round-trip equality");
        eq(back.memo, "수학 숙제 하기", "memo preserved");
        eq(back.ddayDate, "2027-11-18", "dday date preserved");
        eq(back.photoUri, "content://media/external/images/1", "photo uri preserved");

        // tolerant parsing
        LauncherConfig none = LauncherConfig.fromJson(null);
        check(none.equals(LauncherConfig.defaults()), "null json -> defaults");
        check(LauncherConfig.fromJson("not json").equals(LauncherConfig.defaults()), "bad json -> defaults");
        LauncherConfig partial = LauncherConfig.fromJson("{\"columns\":5}");
        eq(partial.columns, 5, "partial json reads given field");
        eq(partial.dockCount, 4, "partial json fills defaults");

        // clamps
        LauncherConfig bad = new LauncherConfig();
        bad.bgPreset = 99;
        bad.photoUri = null;
        bad.bgBlur = 500;
        bad.glassOpacity = -20;
        bad.borderBrightness = 130;
        bad.cornerRadiusDp = 2;
        bad.columns = 9;
        bad.iconSizeDp = 999;
        bad.dockCount = 6;
        bad.clockStyle = -3;
        bad.accent = 77;
        bad.memo = null;
        bad.ddayTitle = null;
        bad.ddayDate = "2027-02-30";
        bad.sanitize();
        eq(bad.bgPreset, 4, "bgPreset clamped high");
        eq(bad.photoUri, "", "null photo -> empty");
        eq(bad.bgBlur, 100, "blur clamped high");
        eq(bad.glassOpacity, 0, "opacity clamped low");
        eq(bad.borderBrightness, 100, "border clamped high");
        eq(bad.cornerRadiusDp, 8, "corner clamped low");
        eq(bad.columns, 4, "columns invalid -> 4");
        eq(bad.iconSizeDp, 72, "icon size clamped high");
        eq(bad.dockCount, 4, "dockCount invalid -> 4");
        eq(bad.clockStyle, 0, "clockStyle clamped low");
        eq(bad.accent, 4, "accent clamped high");
        eq(bad.memo, "", "null memo -> empty");
        eq(bad.ddayTitle, "", "null ddayTitle -> empty");
        eq(bad.ddayDate, "", "invalid dday date cleared");
        bad.columns = 5;
        bad.sanitize();
        eq(bad.columns, 5, "columns 5 kept");
        bad.dockCount = 5;
        bad.sanitize();
        eq(bad.dockCount, 5, "dockCount 5 kept");
        bad.iconSizeDp = 30;
        bad.sanitize();
        eq(bad.iconSizeDp, 36, "icon size clamped low");
        bad.cornerRadiusDp = 99;
        bad.sanitize();
        eq(bad.cornerRadiusDp, 36, "corner clamped high");
        bad.bgBlur = -1;
        bad.glassOpacity = 444;
        bad.borderBrightness = -5;
        bad.sanitize();
        eq(bad.bgBlur, 0, "blur clamped low");
        eq(bad.glassOpacity, 100, "opacity clamped high");
        eq(bad.borderBrightness, 0, "border clamped low");

        // restoreDefaultsKeepingContent
        LauncherConfig cur = LauncherConfig.defaults();
        cur.bgPreset = 4;
        cur.columns = 5;
        cur.iconSizeDp = 70;
        cur.accent = 3;
        cur.showBattery = false;
        cur.showIsland = false;
        cur.memo = "메모 유지";
        cur.ddayTitle = "내 디데이";
        cur.ddayDate = "2027-05-09";
        cur.photoUri = "content://x/1";
        LauncherConfig reset = LauncherConfig.restoreDefaultsKeepingContent(cur);
        eq(reset.bgPreset, 0, "reset restores bg");
        eq(reset.columns, 4, "reset restores columns");
        eq(reset.iconSizeDp, 52, "reset restores icon size");
        eq(reset.accent, 0, "reset restores accent");
        check(reset.showBattery, "reset restores widget toggle");
        check(reset.showIsland, "reset restores island toggle");
        eq(reset.memo, "메모 유지", "reset keeps memo");
        eq(reset.ddayTitle, "내 디데이", "reset keeps dday title");
        eq(reset.ddayDate, "2027-05-09", "reset keeps dday date");
        eq(reset.photoUri, "content://x/1", "reset keeps photo uri");
        check(LauncherConfig.restoreDefaultsKeepingContent(null).equals(LauncherConfig.defaults()), "reset null safe");

        // config copy is independent
        LauncherConfig a = LauncherConfig.defaults();
        LauncherConfig b = a.copy();
        b.memo = "different";
        eq(a.memo, "", "copy does not mutate original");
    }

    static void testSearchAndInitials() {
        System.out.println("[search / 초성]");
        eq(LauncherLogic.toInitials("리센느"), "ㄹㅅㄴ", "초성 리센느");
        eq(LauncherLogic.toInitials("카카오톡"), "ㅋㅋㅇㅌ", "초성 카카오톡");
        eq(LauncherLogic.toInitials("YouTube"), "youtube", "latin lower");
        eq(LauncherLogic.toInitials("뉴진스 2027!"), "ㄴㅈㅅ2027", "mixed initials strips symbols");
        eq(LauncherLogic.toInitials(null), "", "null initials");
        eq(LauncherLogic.toInitials("가나다"), "ㄱㄴㄷ", "basic initials");

        check(LauncherLogic.matchesQuery("리센느 팬덤", "리센"), "partial Korean match");
        check(LauncherLogic.matchesQuery("리센느 팬덤", "ㄹㅅㄴ"), "초성 match");
        check(LauncherLogic.matchesQuery("카카오톡", "ㅋㅋ"), "초성 prefix match");
        check(LauncherLogic.matchesQuery("카카오톡", "카카오"), "name contains match");
        check(LauncherLogic.matchesQuery("Chrome", "chr"), "case-insensitive latin");
        check(LauncherLogic.matchesQuery("Chrome", "  "), "blank query matches all");
        check(LauncherLogic.matchesQuery("Chrome", ""), "empty query matches all");
        check(LauncherLogic.matchesQuery("리센느 컴백", "리센느 컴"), "multi token match");
        check(!LauncherLogic.matchesQuery("카카오톡", "리센"), "non match");
        check(!LauncherLogic.matchesQuery("리센느", "ㄱㄴㄷ"), "wrong initials non match");
        check(LauncherLogic.matchesQuery("YouTube", "you"), "latin initials/lower");
        check(!LauncherLogic.matchesQuery("YouTube", "youtube music"), "all tokens must match");
        check(LauncherLogic.matchesQuery("YouTube Music", "youtube music"), "two tokens both match");

        eq(LauncherLogic.normalizeQuery("  리센느   컴백 "), "리센느 컴백", "normalize whitespace");
        eq(LauncherLogic.searchScore("리센느", "리센느"), 0, "exact score 0");
        eq(LauncherLogic.searchScore("리센느 팬덤", "리센"), 1, "prefix score 1");
        eq(LauncherLogic.searchScore("리센느", "ㄹㅅㄴ"), 2, "initials exact score 2");
        eq(LauncherLogic.searchScore("리센느 팬덤", "ㄹㅅㄴ"), 3, "initials prefix score 3");
        eq(LauncherLogic.searchScore("빅 리센느", "리센"), 4, "contains score 4");
        eq(LauncherLogic.searchScore("카카오톡", "리센"), -1, "no match score -1");

        List<String> names = Arrays.asList("카카오톡", "리센느 팬덤", "리센느", "Chrome", "갤러리");
        List<String> res = LauncherLogic.search(names, "리센", s -> s);
        eq(res, Arrays.asList("리센느 팬덤", "리센느"), "search ranked + filtered (stable same score)");
        List<String> res2 = LauncherLogic.search(names, "ㄹㅅㄴ", s -> s);
        eq(res2.get(0), "리센느", "초성 search ranking");
        check(res2.contains("리센느 팬덤"), "초성 search includes prefix");
        List<String> all = LauncherLogic.search(names, "", s -> s);
        eq(all, names, "empty query keeps original order");
        List<String> none = LauncherLogic.search(names, "zzz", s -> s);
        check(none.isEmpty(), "no result");
        check(LauncherLogic.<String>search(null, "a", s -> s).isEmpty(), "null list safe");
    }

    static void testPagination() {
        System.out.println("[pagination]");
        eq(LauncherLogic.pageCount(0, 12), 1, "0 items -> 1 page");
        eq(LauncherLogic.pageCount(12, 12), 1, "12 items 1 page");
        eq(LauncherLogic.pageCount(13, 12), 2, "13 items 2 pages");
        eq(LauncherLogic.pageCount(24, 12), 2, "24 items 2 pages");
        eq(LauncherLogic.pageCount(25, 12), 3, "25 items 3 pages");
        eq(LauncherLogic.pageCount(5, 0), 1, "perPage 0 safe");

        List<List<Integer>> empty = LauncherLogic.paginate(new ArrayList<>(), 12);
        eq(empty.size(), 1, "empty -> one empty page");
        check(empty.get(0).isEmpty(), "empty page has no items");

        List<Integer> items = new ArrayList<>();
        for (int i = 0; i < 25; i++) items.add(i);
        List<List<Integer>> pages = LauncherLogic.paginate(items, 12);
        eq(pages.size(), 3, "25 items -> 3 pages");
        eq(pages.get(0).size(), 12, "page1 size");
        eq(pages.get(1).size(), 12, "page2 size");
        eq(pages.get(2).size(), 1, "page3 size");
        eq(pages.get(0).get(0), 0, "order preserved first");
        eq(pages.get(2).get(0), 24, "order preserved last");
        eq(LauncherLogic.paginate(items, 12).get(1).get(0), 12, "page2 starts at 12");
        // perPage 1
        eq(LauncherLogic.paginate(Arrays.asList(1, 2, 3), 1).size(), 3, "perPage 1");
        // null list
        eq(LauncherLogic.paginate(null, 5).size(), 1, "null list one page");
    }

    static void testDockDefaults() {
        System.out.println("[default dock]");
        List<String> installed = Arrays.asList(
                "com.android.settings", "com.sec.android.app.camera", "com.samsung.android.dialer",
                "com.samsung.android.messaging", "com.sec.android.app.sbrowser", "com.instagram.android");
        List<String> dock = LauncherLogic.defaultDock(installed, 4);
        eq(dock, Arrays.asList("com.samsung.android.dialer", "com.samsung.android.messaging",
                "com.sec.android.app.camera", "com.sec.android.app.sbrowser"), "preferred dock picks");
        List<String> fewer = Arrays.asList("com.instagram.android", "com.android.settings");
        List<String> dock2 = LauncherLogic.defaultDock(fewer, 4);
        eq(dock2.size(), 4, "dock always requested size");
        eq(dock2.get(0), "com.instagram.android", "fallback fills first installed");
        eq(dock2.get(1), "com.android.settings", "fallback fills second installed");
        eq(dock2.get(2), "", "remaining dock slots empty");
        eq(dock2.get(3), "", "remaining dock slots empty 2");
        eq(LauncherLogic.defaultDock(null, 5).size(), 5, "null list -> empty slots");
        List<String> dock5 = LauncherLogic.defaultDock(installed, 5);
        eq(dock5.size(), 5, "dock 5 size");
        eq(dock5.get(4), "com.android.settings", "5th slot filled from remaining installed");
        Set<String> uniq = new HashSet<>(dock5);
        eq(uniq.size(), 5, "no duplicates in default dock");
    }

    static void testAppLayoutReconcile() {
        System.out.println("[AppLayout reconcile — 앱 위치 그대로]");
        List<String> installed = new ArrayList<>(Arrays.asList(
                "app.a", "app.b", "app.c", "app.d", "app.e", "app.f"));
        AppLayout l = AppLayout.createDefault(installed, 4);
        eq(l.homeOrder, installed, "initial home order = installed sorted");
        eq(l.dock, LauncherLogic.defaultDock(installed, 4), "initial dock");
        eq(l.gridPackages(new HashSet<>(installed)).size(), 6 - countNonEmpty(l.dock), "grid hides dock apps");

        // User rearranges: moves app.d to front, puts app.a in dock slot 0, hides app.b
        LauncherLogic.moveVisibleToEdge(l.homeOrder, "app.d", true, notVisible(l, installed));
        l.setDockSlot(0, "app.a");
        l.hide("app.b");
        List<String> orderBefore = new ArrayList<>(l.homeOrder);
        List<String> dockBefore = new ArrayList<>(l.dock);

        // No change in installed packages -> reconcile returns false & changes nothing
        check(!l.reconcile(installed, 4), "reconcile with same packages -> no change");
        eq(l.homeOrder, orderBefore, "order untouched on no-op reconcile");
        eq(l.dock, dockBefore, "dock untouched on no-op reconcile");
        check(l.isHidden("app.b"), "hidden preserved");

        // New app installs -> appended at very end, others untouched
        List<String> installed2 = new ArrayList<>(installed);
        installed2.add("app.g");
        installed2.add("app.h");
        Collections.sort(installed2);
        check(l.reconcile(installed2, 4), "reconcile detects new apps");
        eq(l.homeOrder.subList(0, orderBefore.size()), orderBefore, "existing order unchanged after install");
        eq(l.homeOrder.get(l.homeOrder.size() - 2), "app.g", "new app appended at end (g)");
        eq(l.homeOrder.get(l.homeOrder.size() - 1), "app.h", "new app appended at end (h)");
        eq(l.dock, dockBefore, "dock untouched by new installs");
        check(!l.isInDock("app.g"), "new app not auto-added to dock");
        check(l.isHidden("app.b"), "hidden state kept after install");

        // Uninstall app.f and app.a (dock) -> removed cleanly, dock slot becomes empty at same index
        List<String> installed3 = new ArrayList<>(installed2);
        installed3.remove("app.f");
        installed3.remove("app.a");
        check(l.reconcile(installed3, 4), "reconcile detects uninstall");
        check(!l.homeOrder.contains("app.f"), "uninstalled app.f removed from order");
        check(!l.homeOrder.contains("app.a"), "uninstalled dock app.a removed from order");
        eq(l.dock.get(0), "", "uninstalled dock app slot cleared in place");
        eq(l.dock.get(1), dockBefore.get(1), "other dock slot 1 unchanged");
        eq(l.dock.get(2), dockBefore.get(2), "other dock slot 2 unchanged");
        eq(l.dock.get(3), dockBefore.get(3), "other dock slot 3 unchanged");
        // remaining order for still-installed apps preserved
        List<String> expectedRest = new ArrayList<>();
        for (String p : orderBefore) if (!p.equals("app.a") && !p.equals("app.f")) expectedRest.add(p);
        eq(l.homeOrder.subList(0, expectedRest.size()), expectedRest, "remaining order preserved after uninstall");
        check(l.isHidden("app.b"), "hidden survives unrelated uninstall");

        // Hidden app uninstalled -> hidden entry removed
        List<String> installed4 = new ArrayList<>(installed3);
        installed4.remove("app.b");
        check(l.reconcile(installed4, 4), "reconcile detects hidden app uninstall");
        check(!l.isHidden("app.b"), "hidden entry removed for uninstalled app");

        // Reinstall app.f -> goes to the very end (not restored to old slot)
        List<String> installed5 = new ArrayList<>(installed4);
        Collections.sort(installed5);
        installed5.add("app.f");
        l.reconcile(installed5, 4);
        eq(l.homeOrder.get(l.homeOrder.size() - 1), "app.f", "reinstalled app appended at end");

        // JSON round-trip keeps everything
        AppLayout copy = AppLayout.fromJson(l.toJson());
        check(copy != null, "layout json parses");
        eq(copy.homeOrder, l.homeOrder, "layout json order round-trip");
        eq(copy.dock, l.dock, "layout json dock round-trip");
        eq(new ArrayList<>(copy.hidden), new ArrayList<>(l.hidden), "layout json hidden round-trip");
        eq(copy.dockCount, l.dockCount, "layout json dockCount round-trip");
        check(AppLayout.fromJson(null) == null, "layout null json -> null");
        check(AppLayout.fromJson("garbage") == null, "layout bad json -> null");

        // Grid excludes hidden & dock but preserves order
        AppLayout g = AppLayout.createDefault(Arrays.asList("p1", "p2", "p3", "p4", "p5"), 4);
        g.resizeDock(4);
        g.clearDockSlot(1);
        g.clearDockSlot(2);
        g.clearDockSlot(3);
        g.setDockSlot(0, "p2");
        g.hide("p4");
        List<String> grid = g.gridPackages(new HashSet<>(Arrays.asList("p1", "p2", "p3", "p4", "p5")));
        eq(grid, Arrays.asList("p1", "p3", "p5"), "grid = ordered minus dock & hidden");
        // Reordering with hidden/dock interspersed keeps their slots intact
        AppLayout g2 = AppLayout.createDefault(Arrays.asList("a", "b", "c", "d", "e"), 4);
        g2.resizeDock(4);
        for (int i = 0; i < 4; i++) g2.clearDockSlot(i);
        g2.setDockSlot(0, "b");
        g2.hide("d");
        // order: a b c d e ; visible: a c e
        check(LauncherLogic.moveVisible(g2.homeOrder, "c", -1, notVisible(g2, Arrays.asList("a", "b", "c", "d", "e"))),
                "move c earlier across dock app b");
        eq(g2.homeOrder, Arrays.asList("c", "b", "a", "d", "e"), "hidden/dock slots intact after swap");
        eq(g2.dock.get(0), "b", "dock still holds b");
        check(g2.isHidden("d"), "d still hidden");
        check(!LauncherLogic.moveVisible(g2.homeOrder, "c", -1, notVisible(g2, Arrays.asList("a", "b", "c", "d", "e"))),
                "first visible cannot move earlier");
        check(LauncherLogic.moveVisibleToEdge(g2.homeOrder, "c", false, notVisible(g2, Arrays.asList("a", "b", "c", "d", "e"))),
                "move c to visible back");
        eq(g2.gridPackages(new HashSet<>(Arrays.asList("a", "b", "c", "d", "e"))), Arrays.asList("a", "e", "c"),
                "grid order after edge move");
    }

    static void testDockEditing() {
        System.out.println("[dock editing]");
        List<String> installed = Arrays.asList("a", "b", "c", "d", "e", "f");
        AppLayout l = AppLayout.createDefault(installed, 4);
        l.resizeDock(4);
        for (int i = 0; i < 4; i++) l.clearDockSlot(i);
        check(l.setDockSlot(0, "a"), "set slot 0");
        check(l.setDockSlot(1, "b"), "set slot 1");
        eq(l.dock, Arrays.asList("a", "b", "", ""), "dock after two sets");
        // Moving app already in slot 0 to slot 2 -> old slot becomes previous slot2 content ("")
        check(l.setDockSlot(2, "a"), "move a to slot 2");
        eq(l.dock, Arrays.asList("", "b", "a", ""), "slot swapped to empty");
        // Replacing slot 1 with app already in slot 2 swaps them (no duplicates)
        check(l.setDockSlot(1, "a"), "swap a into slot 1");
        eq(l.dock, Arrays.asList("", "a", "b", ""), "swap keeps both apps");
        eq(new HashSet<>(l.dock).size(), 3, "no duplicate after swap");
        // Replacing occupied slot with new app replaces (old returns to home grid)
        check(l.setDockSlot(1, "c"), "replace slot 1 with c");
        eq(l.dock, Arrays.asList("", "c", "b", ""), "slot 1 replaced");
        check(!l.isInDock("a"), "replaced app back to home grid");
        check(l.gridPackages(new HashSet<>(installed)).contains("a"), "replaced app visible on home again");
        // invalid slot
        check(!l.setDockSlot(9, "d"), "invalid slot rejected");
        check(!l.setDockSlot(0, ""), "empty package rejected");
        check(!l.setDockSlot(1, "c"), "putting in same slot no-op");
        // clear
        check(l.clearDockSlot(1), "clear occupied slot");
        check(!l.clearDockSlot(1), "clear empty slot false");
        eq(l.dock, Arrays.asList("", "", "b", ""), "cleared");
        // resize 4 -> 5 -> 4
        l.setDockSlot(3, "f");
        l.resizeDock(5);
        eq(l.dock.size(), 5, "grow to 5");
        eq(l.dock.get(4), "", "new 5th slot empty");
        eq(l.dock.get(3), "f", "existing slot preserved on grow");
        l.setDockSlot(4, "e");
        l.resizeDock(4);
        eq(l.dock.size(), 4, "shrink to 4");
        eq(l.dock.get(2), "b", "existing slots preserved on shrink");
        check(!l.isInDock("e"), "trailing slot app leaves dock on shrink");
        check(l.gridPackages(new HashSet<>(installed)).contains("e"), "dropped app returns to home grid");
        // hide / unhide keeps position
        l.hide("d");
        check(l.isHidden("d"), "hide");
        check(!l.gridPackages(new HashSet<>(installed)).contains("d"), "hidden not on home grid");
        check(!l.hide("d"), "hide twice returns false");
        check(l.unhide("d"), "unhide");
        check(l.gridPackages(new HashSet<>(installed)).contains("d"), "unhidden back in original order");
        List<String> expected = new ArrayList<>();
        for (String p : l.homeOrder) if (!l.isInDock(p)) expected.add(p);
        eq(l.gridPackages(new HashSet<>(installed)), expected, "unhide restores original slot position");
    }

    static void testMoves() {
        System.out.println("[visible reorder]");
        List<String> order = new ArrayList<>(Arrays.asList("a", "b", "c", "d"));
        Set<String> none = Collections.emptySet();
        check(!LauncherLogic.moveVisible(order, "a", -1, none), "first cannot move earlier");
        check(!LauncherLogic.moveVisible(order, "d", 1, none), "last cannot move later");
        check(!LauncherLogic.moveVisible(order, "zzz", 1, none), "unknown package false");
        check(LauncherLogic.moveVisible(order, "b", 1, none), "b moves later");
        eq(order, Arrays.asList("a", "c", "b", "d"), "b swapped with c");
        check(LauncherLogic.moveVisible(order, "d", -1, none), "d moves earlier");
        eq(order, Arrays.asList("a", "c", "d", "b"), "d swapped with b");
        check(LauncherLogic.moveVisibleToEdge(order, "b", true, none), "b to front");
        eq(order, Arrays.asList("b", "a", "c", "d"), "b at front");
        check(!LauncherLogic.moveVisibleToEdge(order, "b", true, none), "already front no-op");
        check(LauncherLogic.moveVisibleToEdge(order, "b", false, none), "b to back");
        eq(order, Arrays.asList("a", "c", "d", "b"), "b at back");
        check(!LauncherLogic.moveVisibleToEdge(order, "b", false, none), "already back no-op");
        check(LauncherLogic.moveVisibleToEdge(order, "c", true, none), "c to front");
        eq(order, Arrays.asList("c", "a", "d", "b"), "c front, others keep relative order");
        // null args safe
        check(!LauncherLogic.moveVisible(null, "a", 1, none), "null order safe");
        check(!LauncherLogic.moveVisibleToEdge(order, null, true, none), "null pkg safe");
    }

    static void testUndoStack() {
        System.out.println("[UndoStack]");
        LauncherLogic.UndoStack<String> st = new LauncherLogic.UndoStack<>(3);
        check(st.isEmpty(), "new stack empty");
        eq(st.pop(), null, "pop empty -> null");
        st.push("a");
        st.push("b");
        st.push("c");
        st.push("d");
        eq(st.size(), 3, "max size enforced");
        eq(st.peek(), "d", "peek last");
        eq(st.pop(), "d", "pop d");
        eq(st.pop(), "c", "pop c");
        eq(st.pop(), "b", "pop b");
        eq(st.pop(), null, "oldest dropped");
        check(!st.canUndo(), "empty after pops");
        st.push(null);
        eq(st.size(), 0, "null not pushed");
        st.push("x");
        st.push("y");
        eq(st.snapshot(), Arrays.asList("x", "y"), "snapshot order oldest->newest");
        st.clear();
        check(st.isEmpty(), "clear");
        LauncherLogic.UndoStack<Integer> min = new LauncherLogic.UndoStack<>(0);
        check(min.maxSize() >= 1, "max size at least 1");
        min.push(1);
        min.push(2);
        eq(min.size(), 1, "size 1 cap");
        eq(min.pop(), 2, "keeps newest");
    }

    static void testFormatting() {
        System.out.println("[formatting]");
        eq(LauncherLogic.formatBytes(0), "0 B", "0 bytes");
        eq(LauncherLogic.formatBytes(-5), "0 B", "negative bytes");
        eq(LauncherLogic.formatBytes(512), "512 B", "512 bytes");
        eq(LauncherLogic.formatBytes(1023), "1023 B", "1023 bytes");
        eq(LauncherLogic.formatBytes(1024), "1.0 KB", "1 KB");
        eq(LauncherLogic.formatBytes(1536), "1.5 KB", "1.5 KB");
        eq(LauncherLogic.formatBytes(1024L * 1024), "1.0 MB", "1 MB");
        eq(LauncherLogic.formatBytes(12_345_678L), "11.8 MB", "11.8 MB");
        eq(LauncherLogic.formatBytes(1024L * 1024 * 1024), "1.0 GB", "1 GB");
        eq(LauncherLogic.formatBytes(5L * 1024 * 1024 * 1024 / 2), "2.5 GB", "2.5 GB");
        eq(LauncherLogic.formatBytes(1024L * 1024 * 1024 * 1024), "1.0 TB", "1 TB");
        eq(LauncherLogic.formatBytes(1024L * 1024 * 1024 * 1024 * 1024), "1024.0 TB", "cap at TB");

        eq(LauncherLogic.formatClock(14, 5, true), "14:05", "24h");
        eq(LauncherLogic.formatClock(0, 0, true), "00:00", "24h midnight");
        eq(LauncherLogic.formatClock(9, 7, true), "09:07", "24h padding");
        eq(LauncherLogic.formatClock(14, 5, false), "오후 2:05", "12h pm");
        eq(LauncherLogic.formatClock(0, 30, false), "오전 12:30", "12h midnight");
        eq(LauncherLogic.formatClock(12, 0, false), "오후 12:00", "12h noon");
        eq(LauncherLogic.formatClock(9, 5, false), "오전 9:05", "12h am");
        eq(LauncherLogic.formatClock(23, 59, false), "오후 11:59", "12h late");
        eq(LauncherLogic.formatClock(25, 61, true), "01:01", "wraps hour/min");
        eq(LauncherLogic.formatClock(-1, 0, true), "23:00", "negative hour wraps");

        eq(LauncherLogic.batteryStatusText(82, false, false), "배터리 잔량 82%", "battery idle text");
        eq(LauncherLogic.batteryStatusText(82, true, false), "충전 중 · 82%", "battery charging text");
        eq(LauncherLogic.batteryStatusText(100, true, true), "충전 완료", "battery full text");
        eq(LauncherLogic.batteryStatusText(150, false, false), "배터리 잔량 100%", "battery clamps pct");
    }

    static void testDatesAndDday() {
        System.out.println("[dates / D-day]");
        eq(LauncherLogic.formatDateKorean(2027, 1, 1), "1월 1일 금요일", "2027-01-01 Friday");
        eq(LauncherLogic.formatDateKorean(1970, 1, 1), "1월 1일 목요일", "epoch Thursday");
        eq(LauncherLogic.formatDateKorean(2028, 2, 29), "2월 29일 화요일", "leap day");
        eq(LauncherLogic.formatDateKorean(2026, 12, 20), "12월 20일 일요일", "2026-12-20 Sunday");

        eq(LauncherLogic.daysUntil("2027-01-01", 2027, 1, 1), 0, "same day 0");
        eq(LauncherLogic.daysUntil("2027-01-02", 2027, 1, 1), 1, "tomorrow 1");
        eq(LauncherLogic.daysUntil("2026-12-31", 2027, 1, 1), -1, "yesterday -1");
        eq(LauncherLogic.daysUntil("2027-02-01", 2027, 1, 1), 31, "31 days");
        eq(LauncherLogic.daysUntil("2027-03-01", 2027, 1, 1), 59, "non-leap Jan+Feb");
        eq(LauncherLogic.daysUntil("2028-03-01", 2028, 1, 1), 60, "leap Jan+Feb");
        eq(LauncherLogic.daysUntil("2028-02-29", 2028, 2, 28), 1, "leap day tomorrow");
        eq(LauncherLogic.daysUntil("bad", 2027, 1, 1), Integer.MIN_VALUE, "invalid date -> MIN");
        eq(LauncherLogic.daysUntil("", 2027, 1, 1), Integer.MIN_VALUE, "empty date -> MIN");
        eq(LauncherLogic.daysUntil(null, 2027, 1, 1), Integer.MIN_VALUE, "null date -> MIN");

        eq(LauncherLogic.formatDday(0), "D-DAY", "dday zero");
        eq(LauncherLogic.formatDday(12), "D-12", "dday future");
        eq(LauncherLogic.formatDday(-3), "D+3", "dday past");
        eq(LauncherLogic.formatDday(1), "D-1", "dday tomorrow");
        eq(LauncherLogic.formatDday(-1), "D+1", "dday yesterday");

        check(LauncherLogic.isValidDateString("2027-01-01"), "valid date");
        check(LauncherLogic.isValidDateString("2028-02-29"), "valid leap date");
        check(!LauncherLogic.isValidDateString("2027-02-29"), "invalid non-leap date");
        check(!LauncherLogic.isValidDateString("2027-13-01"), "invalid month");
        check(!LauncherLogic.isValidDateString("2027-00-10"), "month 0 invalid");
        check(!LauncherLogic.isValidDateString("2027-01-00"), "day 0 invalid");
        check(!LauncherLogic.isValidDateString("2027-04-31"), "April 31 invalid");
        check(!LauncherLogic.isValidDateString("27-01-01"), "short year invalid");
        check(!LauncherLogic.isValidDateString("2027/01/01"), "wrong separator invalid");
        check(!LauncherLogic.isValidDateString(""), "empty invalid");
        check(!LauncherLogic.isValidDateString(null), "null invalid");
        check(LauncherLogic.isValidDateString(" 2027-01-01 "), "trimmed valid");
        int[] pd = LauncherLogic.parseDate("2027-11-18");
        check(pd != null && pd[0] == 2027 && pd[1] == 11 && pd[2] == 18, "parseDate parts");
        check(LauncherLogic.parseDate("bad") == null, "parseDate bad null");
        eq(LauncherLogic.formatDateYmd(2027, 1, 5), "2027-01-05", "formatDateYmd padding");
        check(LauncherLogic.isLeapYear(2028) && LauncherLogic.isLeapYear(2000) && !LauncherLogic.isLeapYear(2100)
                && !LauncherLogic.isLeapYear(2027), "leap year rule");
        eq(LauncherLogic.daysInMonth(2027, 2), 28, "Feb 2027 days");
        eq(LauncherLogic.daysInMonth(2028, 2), 29, "Feb 2028 days");
        eq(LauncherLogic.daysInMonth(2027, 13), 0, "bad month days 0");
        check(LauncherLogic.epochDay(2027, 1, 1) - LauncherLogic.epochDay(2026, 1, 1) == 365, "year diff non-leap");
        check(LauncherLogic.epochDay(2028, 1, 1) - LauncherLogic.epochDay(2027, 1, 1) == 365, "2027 is not leap");
        check(LauncherLogic.epochDay(2029, 1, 1) - LauncherLogic.epochDay(2028, 1, 1) == 366, "2028 is leap");
    }

    static void testVisualHelpers() {
        System.out.println("[visual helpers]");
        eq(LauncherLogic.clamp(5, 0, 10), 5, "clamp inside");
        eq(LauncherLogic.clamp(-1, 0, 10), 0, "clamp low");
        eq(LauncherLogic.clamp(99, 0, 10), 10, "clamp high");

        eq(LauncherLogic.glassFillAlpha(0), 15, "fill alpha at 0");
        eq(LauncherLogic.glassFillAlpha(100), 71, "fill alpha at 100");
        eq(LauncherLogic.glassFillAlpha(55), 46, "fill alpha at 55");
        check(LauncherLogic.glassFillAlpha(-5) == LauncherLogic.glassFillAlpha(0), "fill alpha low clamp");
        check(LauncherLogic.glassFillAlpha(500) == LauncherLogic.glassFillAlpha(100), "fill alpha high clamp");
        check(LauncherLogic.glassFillAlpha(80) > LauncherLogic.glassFillAlpha(20), "fill alpha monotonic");

        eq(LauncherLogic.glassBorderAlpha(0), 20, "border alpha at 0");
        eq(LauncherLogic.glassBorderAlpha(100), 107, "border alpha at 100");
        check(LauncherLogic.glassBorderAlpha(90) > LauncherLogic.glassBorderAlpha(10), "border alpha monotonic");
        check(LauncherLogic.glassBorderAlpha(999) == LauncherLogic.glassBorderAlpha(100), "border clamp high");

        eq(LauncherLogic.storageUsedPercent(100, 40), 60, "storage used 60%");
        eq(LauncherLogic.storageUsedPercent(100, 100), 0, "storage empty");
        eq(LauncherLogic.storageUsedPercent(100, 0), 100, "storage full");
        eq(LauncherLogic.storageUsedPercent(0, 0), 0, "storage zero total safe");
        eq(LauncherLogic.storageUsedPercent(100, -10), 100, "negative free clamped");

        eq(LauncherLogic.ringSweep(0), 0f, "ring 0");
        eq(LauncherLogic.ringSweep(100), 360f, "ring 100");
        eq(LauncherLogic.ringSweep(50), 180f, "ring 50");
        eq(LauncherLogic.ringSweep(150), 360f, "ring clamp high");
        eq(LauncherLogic.ringSweep(-5), 0f, "ring clamp low");
    }

    static void testCategories() {
        System.out.println("[categories]");
        eq(LauncherLogic.categorize("com.instagram.android", "Instagram"), LauncherLogic.CATEGORY_SNS, "instagram sns");
        eq(LauncherLogic.categorize("com.kakao.talk", "카카오톡"), LauncherLogic.CATEGORY_SNS, "kakao sns");
        eq(LauncherLogic.categorize("com.samsung.android.messaging", "메시지"), LauncherLogic.CATEGORY_SNS, "message sns");
        eq(LauncherLogic.categorize("com.sec.android.app.camera", "카메라"), LauncherLogic.CATEGORY_MEDIA, "camera media");
        eq(LauncherLogic.categorize("com.google.android.youtube", "YouTube"), LauncherLogic.CATEGORY_MEDIA, "youtube media");
        eq(LauncherLogic.categorize("com.sec.android.app.sbrowser", "인터넷"), LauncherLogic.CATEGORY_UTIL, "browser util");
        eq(LauncherLogic.categorize("com.android.settings", "설정"), LauncherLogic.CATEGORY_UTIL, "settings util");
        eq(LauncherLogic.categorize("com.android.calculator2", "계산기"), LauncherLogic.CATEGORY_UTIL, "calculator util");
        eq(LauncherLogic.categorize("com.supercell.clashofclans", "Clash of Clans"), LauncherLogic.CATEGORY_GAME, "game");
        eq(LauncherLogic.categorize("com.example.game", "게임"), LauncherLogic.CATEGORY_GAME, "korean game");
        eq(LauncherLogic.categorize("com.coupang.mobile", "쿠팡"), LauncherLogic.CATEGORY_UTIL, "shopping util bucket");
        eq(LauncherLogic.categorize("com.unknown.zzz", "Zzz"), LauncherLogic.CATEGORY_OTHER, "unknown other");
        eq(LauncherLogic.categorize(null, null), LauncherLogic.CATEGORY_OTHER, "null safe other");
        check(LauncherLogic.appCategories().size() == 5, "5 app categories");
        check(LauncherLogic.appCategories().containsAll(Arrays.asList(
                LauncherLogic.CATEGORY_SNS, LauncherLogic.CATEGORY_MEDIA, LauncherLogic.CATEGORY_UTIL,
                LauncherLogic.CATEGORY_GAME, LauncherLogic.CATEGORY_OTHER)), "categories complete");
        check(!LauncherLogic.appCategories().contains(LauncherLogic.CATEGORY_RECENT), "recent handled separately");
    }

    private static Set<String> notVisible(AppLayout l, List<String> installed) {
        Set<String> s = new HashSet<>();
        for (String p : installed) {
            if (l.isHidden(p) || l.isInDock(p)) s.add(p);
        }
        return s;
    }

    private static int countNonEmpty(List<String> list) {
        int n = 0;
        for (String s : list) if (s != null && !s.isEmpty()) n++;
        return n;
    }
}
