import com.yejun.glasslauncher.AppLayout;
import com.yejun.glasslauncher.AppFolder;
import com.yejun.glasslauncher.BadgeLogic;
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
        testFolders();
        testBadgeLogic();
        testCalendarAndClock();
        testIconStyleAndNewConfig();
        testDotsAndPermissionHelpers();
        testPermissionGateLogic();
        testSelfUninstallLogic();
        testUniquePageList();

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
        eq(d.clockStyle, 0, "default clock style");
        eq(d.accent, 0, "default accent");
        check(!d.showClock && !d.showBattery && !d.showStorage && !d.showMemo && !d.showDday, "home widget cards off by default (they live in Today View)");
        check(d.homeTopWidgets, "home top square widgets on by default");
        eq(d.homeClockWidget, 0, "default right widget is the dark calendar");
        eq(d.iconStyle, 0, "default icon style");
        check(!d.assistiveTouch, "assistive touch off by default");
        eq(d.ddayTitle, "리센느 컴백", "default dday title");
        eq(d.ddayDate, "", "default dday date empty");
        eq(d.cornerRadiusDp, 24, "default corner radius");
        eq(d.iconSizeDp, 60, "default icon size");
        eq(d.clockStyle, 0, "default clock style is the thin iOS one");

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
        c.iconStyle = 2;
        c.assistiveTouch = true;
        c.homeTopWidgets = false;
        c.homeClockWidget = 1;
        String json = c.toJson();
        LauncherConfig back = LauncherConfig.fromJson(json);
        check(c.equals(back), "config JSON round-trip equality");
        eq(back.memo, "수학 숙제 하기", "memo preserved");
        eq(back.ddayDate, "2027-11-18", "dday date preserved");
        eq(back.photoUri, "content://media/external/images/1", "photo uri preserved");
        eq(back.iconStyle, 2, "icon style preserved");
        check(back.assistiveTouch, "assistive touch preserved");
        check(!back.homeTopWidgets, "homeTopWidgets preserved");
        eq(back.homeClockWidget, 1, "homeClockWidget preserved");
        check(json.contains("\"iconStyle\":\"tinted\""), "iconStyle serialized as string id");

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
        eq(bad.bgPreset, 9, "bgPreset clamped high (10 presets)");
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
        eq(reset.iconSizeDp, 60, "reset restores icon size");
        eq(reset.accent, 0, "reset restores accent");
        check(!reset.showBattery, "reset restores widget toggle (off by default)");
        check(!reset.showIsland, "reset restores island toggle (off by default)");
        check(reset.homeTopWidgets, "reset restores home top widgets on");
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

        eq(LauncherLogic.glassFillAlpha(0), 10, "fill alpha at 0");
        eq(LauncherLogic.glassFillAlpha(100), 41, "fill alpha at 100");
        eq(LauncherLogic.glassFillAlpha(55), 27, "fill alpha at 55");
        check(LauncherLogic.glassFillAlpha(-5) == LauncherLogic.glassFillAlpha(0), "fill alpha low clamp");
        check(LauncherLogic.glassFillAlpha(500) == LauncherLogic.glassFillAlpha(100), "fill alpha high clamp");
        check(LauncherLogic.glassFillAlpha(80) > LauncherLogic.glassFillAlpha(20), "fill alpha monotonic");

        eq(LauncherLogic.glassBorderAlpha(0), 8, "border alpha at 0");
        eq(LauncherLogic.glassBorderAlpha(100), 31, "border alpha at 100");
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



    static void testFolders() {
        System.out.println("[AppLayout folders]");
        List<String> installed = new ArrayList<>(Arrays.asList("p1", "p2", "p3", "p4", "p5", "p6"));
        AppLayout l = AppLayout.createDefault(installed, 4);
        l.resizeDock(4);
        for (int i = 0; i < 4; i++) l.clearDockSlot(i);
        // create a folder from p2 -> takes p2's slot (index 1), p2 leaves the grid
        String id = l.createFolderWith("p2", "소셜");
        check(id != null, "create folder returns id");
        check(AppLayout.isFolderToken(l.homeOrder.get(1)), "folder token occupies p2's original slot");
        eq(AppLayout.folderIdFromToken(l.homeOrder.get(1)), id, "token carries folder id");
        eq(l.findFolder(id).name, "소셜", "folder name set");
        check(!l.homeOrder.contains("p2"), "packed app removed from home order");
        check(!l.gridPackages(new HashSet<>(installed)).contains("p2"), "packed app hidden from gridPackages");
        eq(l.gridEntries(new HashSet<>(installed)).get(1), AppLayout.folderToken(id), "gridEntries exposes folder token in place");

        // add p4 to the same folder -> appended, removed from home order, no duplicates
        check(l.addToFolder(id, "p4"), "add p4 to folder");
        check(!l.addToFolder(id, "p4"), "duplicate add rejected");
        eq(l.findFolder(id).size(), 2, "folder holds 2 apps");
        check(!l.homeOrder.contains("p4"), "p4 removed from home order");
        eq(l.homeOrder.size(), 5, "home order keeps 5 entries (4 apps + 1 folder token)");

        // another folder cannot swallow p4 again (single-folder invariant)
        String id2 = l.createFolderWith("p6", "게임");
        check(l.addToFolder(id2, "p4"), "move p4 to second folder");
        eq(l.findFolder(id).size(), 1, "p4 removed from first folder");
        eq(l.findFolder(id2).size(), 2, "second folder has p4 + p6");

        // rename
        check(l.renameFolder(id, "  친구들  "), "rename folder trims");
        eq(l.findFolder(id).name, "친구들", "renamed");
        check(!l.renameFolder(id, "   "), "blank name rejected");
        check(!l.renameFolder("nope", "x"), "unknown folder rejected");

        // remove from folder -> returns next to its folder; folder emptied disappears
        int tokenIdx = l.homeOrder.indexOf(AppLayout.folderToken(id2));
        check(l.removeFromFolder(id2, "p4"), "remove p4 from folder 2");
        eq(l.homeOrder.get(tokenIdx + 1), "p4", "p4 placed right after its folder");
        check(!l.removeFromFolder(id2, "p4"), "removing again false");
        check(l.removeFromFolder(id2, "p6"), "remove last app");
        check(l.findFolder(id2) == null, "empty folder removed");
        check(!l.homeOrder.contains(AppLayout.folderToken(id2)), "empty folder token removed");
        check(l.homeOrder.contains("p6"), "last app restored to home");

        // dissolve -> all apps return at the folder slot
        l.addToFolder(id, "p1");
        check(l.dissolveFolder(id), "dissolve folder");
        check(l.findFolder(id) == null, "dissolved folder gone");
        check(l.homeOrder.contains("p1") && l.homeOrder.contains("p2") && l.homeOrder.contains("p4"), "folder apps back on grid");

        // ---- migration from v1.0.0 JSON (no folders key) ----
        AppLayout legacy = AppLayout.fromJson("{\"dockCount\":4,\"homeOrder\":[\"a\",\"b\",\"c\"],\"dock\":[\"c\",\"\",\"\",\"\"],\"hidden\":[\"a\"]}");
        check(legacy != null, "legacy json parses");
        check(legacy.folders.isEmpty(), "legacy json yields no folders");
        eq(legacy.homeOrder, Arrays.asList("a", "b", "c"), "legacy order preserved");
        check(legacy.isHidden("a") && legacy.isInDock("c"), "legacy dock/hidden preserved");

        // ---- folders JSON round-trip ----
        AppLayout rt = AppLayout.createDefault(new ArrayList<>(Arrays.asList("a", "b", "c", "d")), 4);
        for (int i = 0; i < 4; i++) rt.clearDockSlot(i);
        String fid = rt.createFolderWith("b", "묶음");
        rt.addToFolder(fid, "d");
        AppLayout back = AppLayout.fromJson(rt.toJson());
        check(back != null, "folder layout json parses");
        eq(back.homeOrder, rt.homeOrder, "folder token order round-trip");
        check(back.findFolder(fid) != null, "folder restored");
        eq(back.findFolder(fid).packages, Arrays.asList("b", "d"), "folder packages round-trip");
        eq(back.findFolder(fid).name, "묶음", "folder name round-trip");

        // ---- reconcile: uninstall cleans folder; emptied folder removed; existing slots intact ----
        List<String> inst2 = new ArrayList<>(Arrays.asList("a", "b", "c", "d", "e"));
        check(back.reconcile(inst2, 4), "reconcile with new app e");
        eq(back.homeOrder.get(back.homeOrder.size() - 1), "e", "new app appended at end next to folder");
        List<String> before = new ArrayList<>(back.homeOrder);
        check(!back.reconcile(inst2, 4), "no-op reconcile keeps folder state");
        eq(back.homeOrder, before, "order untouched on no-op");
        List<String> inst3 = new ArrayList<>(Arrays.asList("a", "c", "d", "e"));
        check(back.reconcile(inst3, 4), "uninstall b detected");
        check(back.findFolder(fid) != null && back.findFolder(fid).packages.equals(Arrays.asList("d")), "b removed from folder");
        List<String> inst4 = new ArrayList<>(Arrays.asList("a", "c", "e"));
        check(back.reconcile(inst4, 4), "uninstall d detected");
        check(back.findFolder(fid) == null, "emptied folder deleted by reconcile");
        check(!back.homeOrder.contains(AppLayout.folderToken(fid)), "empty folder token removed by reconcile");
        eq(back.homeOrder.subList(0, 3), Arrays.asList("a", "c", "e"), "remaining apps keep their relative positions");

        // dock app moved into a folder leaves the dock
        AppLayout dockTest = AppLayout.createDefault(new ArrayList<>(Arrays.asList("a", "b", "c")), 4);
        dockTest.setDockSlot(0, "a");
        String f2 = dockTest.createFolderWith("a", "독앱");
        eq(dockTest.dock.get(0), "", "docked app leaves dock when put in a folder");
        check(dockTest.isInFolder("a"), "a now in folder");
        check(dockTest.addToFolder(f2, "b"), "add b");
        check(dockTest.setDockSlot(1, "b"), "dock b again");
        check(!dockTest.isInFolder("b"), "b detaches from folder when docked");
        check(dockTest.findFolder(f2) != null && dockTest.findFolder(f2).contains("a"), "folder keeps a");
    }

    static void testBadgeLogic() {
        System.out.println("[BadgeLogic]");
        eq(BadgeLogic.formatBadge(0), "", "0 -> empty");
        eq(BadgeLogic.formatBadge(-3), "", "negative -> empty");
        eq(BadgeLogic.formatBadge(1), "1", "1 -> 1");
        eq(BadgeLogic.formatBadge(99), "99", "99 -> 99");
        eq(BadgeLogic.formatBadge(100), "99+", "100 -> 99+");
        eq(BadgeLogic.formatBadge(4200), "99+", "4200 -> 99+");

        Map<String, Integer> counts = new LinkedHashMap<>();
        counts.put("com.kakao.talk", 3);
        counts.put("com.instagram.android", 120);
        counts.put("com.samsung.android.messaging", 4);
        eq(BadgeLogic.sum(Arrays.asList("com.kakao.talk", "com.instagram.android", "missing"), counts), 123, "folder sum");
        eq(BadgeLogic.folderBadge(Arrays.asList("com.kakao.talk", "com.samsung.android.messaging"), counts), "7", "folder badge formatted");
        eq(BadgeLogic.folderBadge(Arrays.asList("com.instagram.android"), counts), "99+", "folder badge clamps to 99+");
        eq(BadgeLogic.sum(null, counts), 0, "null packages safe");
        eq(BadgeLogic.sum(Arrays.asList("x"), (Map<String, Integer>) null), 0, "null counts safe");
        eq(BadgeLogic.sum(Arrays.asList("a", "b"), p -> 2), 4, "function sum");

        List<String> names = Arrays.asList("com.kakao.talk", "com.kakao.talk", "com.instagram.android",
                "com.instagram.android", "com.yejun.glasslauncher", null, "com.samsung.android.messaging");
        List<Boolean> excluded = Arrays.asList(false, true, false, false, false, false, true);
        Map<String, Integer> tally = BadgeLogic.tallyBadges(names, excluded, "com.yejun.glasslauncher");
        eq(tally.get("com.kakao.talk"), 1, "group summary excluded");
        eq(tally.get("com.instagram.android"), 2, "active notifications counted");
        check(!tally.containsKey("com.yejun.glasslauncher"), "own package never badged");
        check(!tally.containsKey("com.samsung.android.messaging"), "excluded ongoing skipped");
        check(!tally.containsKey(null), "null package skipped");
        check(BadgeLogic.tallyBadges(null, null, "x").isEmpty(), "null list safe");
    }

    static void testCalendarAndClock() {
        System.out.println("[calendar / numeric clock]");
        int[] jan2027 = LauncherLogic.calendarMonthCells(2027, 1);
        eq(jan2027.length, 42, "6 weeks x 7 days");
        eq(jan2027[0], 0, "Jan 2027 starts on Friday -> 5 leading blanks");
        eq(jan2027[5], 1, "day 1 lands on Friday (index 5)");
        eq(jan2027[6], 2, "day 2 lands on Saturday");
        eq(jan2027[5 + 30], 31, "day 31 at index 35");
        eq(jan2027[36], 0, "trailing cells empty");
        int[] feb2028 = LauncherLogic.calendarMonthCells(2028, 2);
        int count = 0;
        for (int v : feb2028) if (v > 0) count++;
        eq(count, 29, "leap February has 29 days");
        eq(feb2028[2], 1, "2028-02-01 is Tuesday (index 2)");
        int[] bad = LauncherLogic.calendarMonthCells(2027, 13);
        boolean allZero = true;
        for (int v : bad) if (v != 0) allZero = false;
        check(allZero, "invalid month -> empty grid");
        int[] dec2026 = LauncherLogic.calendarMonthCells(2026, 12);
        eq(dec2026[0], 0, "2026-12-01 is Tuesday");
        eq(dec2026[2], 1, "Dec 2026 day 1 on Tuesday");

        eq(LauncherLogic.formatClockNumeric(15, 5, true), "15:05", "24h numeric");
        eq(LauncherLogic.formatClockNumeric(15, 5, false), "3:05", "12h numeric without 오후");
        eq(LauncherLogic.formatClockNumeric(0, 30, false), "12:30", "midnight 12h");
        eq(LauncherLogic.formatClockNumeric(12, 0, false), "12:00", "noon 12h");
        eq(LauncherLogic.formatClockNumeric(9, 7, true), "09:07", "24h padding");
        eq(LauncherLogic.formatAmPm(0), "오전", "am");
        eq(LauncherLogic.formatAmPm(11), "오전", "11am");
        eq(LauncherLogic.formatAmPm(12), "오후", "noon pm");
        eq(LauncherLogic.formatAmPm(23), "오후", "11pm");
    }

    static void testIconStyleAndNewConfig() {
        System.out.println("[iconStyle / clear / config extras]");
        eq(LauncherConfig.ICON_STYLE_COUNT, 4, "4 icon styles (default/dark/tinted/clear)");
        eq(LauncherConfig.iconStyleId(0), "default", "id 0");
        eq(LauncherConfig.iconStyleId(1), "dark", "id 1");
        eq(LauncherConfig.iconStyleId(2), "tinted", "id 2");
        eq(LauncherConfig.iconStyleId(3), "clear", "id 3");
        eq(LauncherConfig.iconStyleId(99), "clear", "id clamps high");
        eq(LauncherConfig.parseIconStyle("dark"), 1, "parse dark");
        eq(LauncherConfig.parseIconStyle("TINTED"), 2, "parse case-insensitive");
        eq(LauncherConfig.parseIconStyle("clear"), 3, "parse clear");
        eq(LauncherConfig.parseIconStyle("unknown"), 0, "unknown -> default");
        eq(LauncherConfig.parseIconStyle(2L), 2, "parse number");
        eq(LauncherConfig.parseIconStyle(null), 0, "null -> default");
        eq(LauncherConfig.parseIconStyle("9"), 3, "numeric string clamps");

        LauncherConfig c = LauncherConfig.defaults();
        c.iconStyle = 99;
        c.homeClockWidget = 7;
        c.sanitize();
        eq(c.iconStyle, 3, "iconStyle clamped high");
        eq(c.homeClockWidget, 0, "homeClockWidget invalid -> calendar");
        c.iconStyle = -2;
        c.sanitize();
        eq(c.iconStyle, 0, "iconStyle clamped low");
        LauncherConfig legacy = LauncherConfig.fromJson("{\"bgPreset\":1,\"columns\":4}");
        eq(legacy.iconStyle, 0, "legacy config missing iconStyle -> default");
        check(!legacy.assistiveTouch, "legacy config assistiveTouch -> false");
        check(legacy.homeTopWidgets, "legacy config homeTopWidgets -> default true");
    }

    static void testDotsAndPermissionHelpers() {
        System.out.println("[dots / sliding window]");
        // few pages: all dots visible, never more than max
        int[] w = LauncherLogic.dotWindow(3, 1, 7);
        eq(w[0], 0, "3 dots start 0");
        eq(w[1], 3, "3 dots visible");
        // 13 pages → only 7 dots, window centred on selection
        w = LauncherLogic.dotWindow(13, 6, 7);
        eq(w[1], 7, "13 dots capped to 7");
        eq(w[0], 3, "centred window start for selected=6");
        w = LauncherLogic.dotWindow(13, 0, 7);
        eq(w[0], 0, "start clamps low");
        eq(w[1], 7, "7 dots");
        w = LauncherLogic.dotWindow(13, 12, 7);
        eq(w[0], 6, "end clamps high");
        eq(w[1], 7, "7 dots at end");
        eq(LauncherLogic.dotWindow(0, 0, 7)[1], 0, "empty total → 0 dots");
        eq(LauncherLogic.dotWindow(5, 99, 7)[1], 5, "selection clamps");
        // edge shrinking hints hidden pages
        check(LauncherLogic.dotEdgeScale(13, 0, 7, 0) == 1f, "no shrink when no hidden left");
        check(LauncherLogic.dotEdgeScale(13, 3, 7, 0) < 1f, "left edge shrinks when pages hidden left");
        check(LauncherLogic.dotEdgeScale(13, 3, 7, 6) < 1f, "right edge shrinks when pages hidden right");
        check(LauncherLogic.dotEdgeScale(13, 3, 7, 3) == 1f, "centre dot full size");
        check(LauncherLogic.dotEdgeScale(5, 0, 5, 0) == 1f, "all visible → no shrink");
    }

    static void testPermissionGateLogic() {
        System.out.println("[permission start gate]");
        // slot state: granted wins; absent hardware → not applicable (auto-pass)
        eq(LauncherLogic.gateSlotState(true, true), LauncherLogic.GATE_GRANTED, "granted & applicable → GRANTED");
        eq(LauncherLogic.gateSlotState(true, false), LauncherLogic.GATE_GRANTED, "granted & no hardware → GRANTED");
        eq(LauncherLogic.gateSlotState(false, true), LauncherLogic.GATE_MISSING, "denied & applicable → MISSING");
        eq(LauncherLogic.gateSlotState(false, false), LauncherLogic.GATE_NOT_APPLICABLE, "denied & no hardware → N/A");
        check(LauncherLogic.gateSlotPassed(LauncherLogic.GATE_GRANTED), "GRANTED passes");
        check(LauncherLogic.gateSlotPassed(LauncherLogic.GATE_NOT_APPLICABLE), "N/A passes");
        check(!LauncherLogic.gateSlotPassed(LauncherLogic.GATE_MISSING), "MISSING does not pass");

        // A 13-slot device: 10 granted, 1 N/A (no camera), 2 missing
        int[] partial = new int[13];
        for (int i = 0; i < 10; i++) partial[i] = LauncherLogic.GATE_GRANTED;
        partial[10] = LauncherLogic.GATE_NOT_APPLICABLE;
        partial[11] = LauncherLogic.GATE_MISSING;
        partial[12] = LauncherLogic.GATE_MISSING;
        eq(LauncherLogic.gatePassedCount(partial), 11, "granted + N/A counted as passed");
        eq(LauncherLogic.gateRemainingCount(partial), 2, "two slots remaining");
        check(!LauncherLogic.gateAllPassed(partial), "gate stays closed while 2 are missing");
        eq(LauncherLogic.gatePercent(11, 13), 85, "11/13 → 85%");
        eq(LauncherLogic.gateProgressShort(11, 13), "11 / 13", "counter text");
        eq(LauncherLogic.gateProgressLabel(11, 13), "허용됨", "label while incomplete");
        eq(LauncherLogic.gateHintText(11, 13), "아직 2개 권한이 남아 있어요 · 카드의 [허용하러 가기]를 눌러 주세요", "hint while incomplete");

        // Completing the last two (one granted, one N/A) opens the gate
        partial[11] = LauncherLogic.GATE_GRANTED;
        partial[12] = LauncherLogic.GATE_NOT_APPLICABLE;
        check(LauncherLogic.gateAllPassed(partial), "all passed → gate opens");
        eq(LauncherLogic.gatePassedCount(partial), 13, "13/13 passed");
        eq(LauncherLogic.gateRemainingCount(partial), 0, "nothing remaining");
        eq(LauncherLogic.gatePercent(13, 13), 100, "100%");
        eq(LauncherLogic.gateProgressShort(13, 13), "13 / 13", "counter full");
        eq(LauncherLogic.gateProgressLabel(13, 13), "모든 권한 허용됨", "label when complete");
        eq(LauncherLogic.gateHintText(13, 13), "모든 권한이 허용됐어요! 아래 [GlassOS 시작하기]를 눌러 주세요", "hint when complete");

        // Edge cases
        check(!LauncherLogic.gateAllPassed(new int[0]), "empty slot list never opens the gate");
        check(!LauncherLogic.gateAllPassed(null), "null slot list never opens the gate");
        eq(LauncherLogic.gatePassedCount(null), 0, "null states → 0 passed");
        eq(LauncherLogic.gateRemainingCount(null), 0, "null states → 0 remaining");
        eq(LauncherLogic.gatePercent(0, 13), 0, "0/13 → 0%");
        eq(LauncherLogic.gatePercent(1, 13), 8, "1/13 rounds to 8%");
        eq(LauncherLogic.gatePercent(0, 0), 0, "no slots → 0%");
        eq(LauncherLogic.gatePercent(20, 13), 100, "percent clamps high");
        eq(LauncherLogic.gatePercent(-3, 13), 0, "percent clamps low");
        eq(LauncherLogic.gateProgressShort(20, 13), "13 / 13", "short counter clamps passed");
        eq(LauncherLogic.gateProgressShort(0, 0), "0 / 0", "short counter with no slots");
        eq(LauncherLogic.gateHintText(13, 13), LauncherLogic.gateHintText(20, 13), "hint clamps passed");

        // permanently denied runtime permission helper
        check(LauncherLogic.isPermanentlyDenied(false, true, false), "asked + no rationale + denied → permanent");
        check(!LauncherLogic.isPermanentlyDenied(false, true, true), "rationale still shows → ask again");
        check(!LauncherLogic.isPermanentlyDenied(false, false, false), "first ask → show dialog");
        check(!LauncherLogic.isPermanentlyDenied(true, true, false), "already granted → not permanent");
    }

    static void testSelfUninstallLogic() {
        System.out.println("[v1.1.6 self uninstall / offline guarantee]");
        // package uri for ACTION_DELETE
        eq(LauncherLogic.uninstallPackageUri("com.yejun.glasslauncher"), "package:com.yejun.glasslauncher", "self package uri");
        eq(LauncherLogic.uninstallPackageUri("  com.yejun.glasslauncher  "), "package:com.yejun.glasslauncher", "package uri trims");
        eq(LauncherLogic.uninstallPackageUri(null), "", "null package -> empty uri");
        eq(LauncherLogic.uninstallPackageUri(""), "", "blank package -> empty uri");
        eq(LauncherLogic.uninstallPackageUri("   "), "", "whitespace package -> empty uri");

        // deferred delete after [기본 홈 바꾸기] continues only when the default home really changed
        check(LauncherLogic.uninstallResumeAfterHomeChange(true, false), "pending + home changed -> continue delete");
        check(!LauncherLogic.uninstallResumeAfterHomeChange(true, true), "pending + still default home -> wait");
        check(!LauncherLogic.uninstallResumeAfterHomeChange(false, false), "not pending -> nothing");
        check(!LauncherLogic.uninstallResumeAfterHomeChange(false, true), "not pending, default home -> nothing");

        // dialog message: default-home warning vs plain confirmation
        String warn = LauncherLogic.uninstallDialogMessage(true);
        check(warn != null && warn.contains("기본 홈 앱"), "default-home dialog mentions the default home app");
        check(warn.contains("다른 런처"), "default-home dialog suggests another launcher");
        check(warn.contains("기본 홈 바꾸기") && warn.contains("바로 삭제"), "default-home dialog names both choices");
        check(warn.contains("안전"), "default-home dialog explains it is safer");
        String plain = LauncherLogic.uninstallDialogMessage(false);
        check(plain != null && plain.contains("삭제"), "plain dialog asks to delete");
        check(!plain.contains("기본 홈 바꾸기"), "plain dialog has no home-change choice");
        check(!warn.equals(plain), "two different dialog messages");

        // one-line offline guarantee shown in gate / editor / README
        eq(LauncherLogic.OFFLINE_GUARANTEE, "100% 오프라인 작동 (데이터/와이파이 없이 실행)", "offline guarantee line");
        check(LauncherLogic.OFFLINE_GUARANTEE.contains("100% 오프라인"), "offline line says 100% offline");
        check(LauncherLogic.OFFLINE_GUARANTEE.contains("와이파이"), "offline line mentions Wi-Fi");
    }

    static void testUniquePageList() {
        System.out.println("[SnapPager page list sanitising]");
        Object a = new Object();
        Object b = new Object();
        List<Object> cleaned = LauncherLogic.uniqueNonNull(Arrays.asList(a, null, b, a, null, b));
        eq(cleaned.size(), 2, "nulls and duplicate instances removed");
        check(cleaned.get(0) == a && cleaned.get(1) == b, "first-seen order preserved");
        eq(LauncherLogic.uniqueNonNull(null).size(), 0, "null list -> empty");
        eq(LauncherLogic.uniqueNonNull(Collections.emptyList()).size(), 0, "empty list -> empty");
        List<Object> single = LauncherLogic.uniqueNonNull(Collections.singletonList(a));
        eq(single.size(), 1, "single page kept");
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
