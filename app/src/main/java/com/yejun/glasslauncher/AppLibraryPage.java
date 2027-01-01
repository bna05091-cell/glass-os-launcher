package com.yejun.glasslauncher;

import android.content.Context;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The rightmost page of the home pager: iPhone-style App Library.
 * Shows category glass folder cards (추천/최근 · SNS·소통 · 미디어·엔터 · 유틸리티·도구 · 게임 · 기타)
 * with big icons that launch directly and a small cluster tile / card title that expands the whole
 * category in a glass sheet. A quick search field sits on top. Hidden apps remain listed here.
 */
public final class AppLibraryPage extends FrameLayout {

    private final MainActivity host;
    private EditText search;
    private LinearLayout cards;
    private boolean syncingText = false;
    private String query = "";
    private boolean built = false;

    public AppLibraryPage(MainActivity host) {
        super(host);
        this.host = host;
        build();
    }

    private void build() {
        ScrollView sv = new ScrollView(host);
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sv.setClipToPadding(false);
        sv.setPadding(0, Ui.dp(host, 4f), 0, Ui.dp(host, 18f));

        LinearLayout root = new LinearLayout(host);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(host, 4f), 0, Ui.dp(host, 4f), 0);

        // quick search pill
        GlassView pill = new GlassView(host);
        host.glassify(pill, 999f);
        pill.setPadding(Ui.dp(host, 14f), 0, Ui.dp(host, 12f), 0);
        LinearLayout searchRow = new LinearLayout(host);
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        GlyphView mag = new GlyphView(host, GlyphView.SEARCH, 0xB3FFFFFF, 18f);
        searchRow.addView(mag);
        search = new EditText(host);
        search.setBackground(null);
        search.setHint("앱 보관함 검색");
        search.setHintTextColor(0x88FFFFFF);
        search.setTextColor(0xFFFFFFFF);
        search.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 14.5f);
        search.setTypeface(Ui.TF_REG);
        search.setSingleLine(true);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setPadding(Ui.dp(host, 10f), 0, Ui.dp(host, 6f), 0);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, -1, 1f);
        searchRow.addView(search, slp);
        pill.addView(searchRow, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(-1, Ui.dp(host, 46f));
        plp.bottomMargin = Ui.dp(host, 10f);
        root.addView(pill, plp);

        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) {
                if (syncingText) return;
                query = s == null ? "" : s.toString();
                buildCards();
            }
        });

        cards = new LinearLayout(host);
        cards.setOrientation(LinearLayout.VERTICAL);
        root.addView(cards, new LinearLayout.LayoutParams(-1, -2));

        sv.addView(root, new ScrollView.LayoutParams(-1, -2));
        addView(sv, new LayoutParams(-1, -1));
    }

    /** Re-reads apps/recent from the host and rebuilds the cards. */
    public void refresh() {
        built = true;
        buildCards();
    }

    private void buildCards() {
        if (cards == null) return;
        cards.removeAllViews();
        List<AppEntry> all = host.allApps();
        if (all.isEmpty()) {
            TextView empty = Ui.text(host, "설치된 앱을 불러오는 중이에요…", 14f, 0xAAFFFFFF, Ui.TF_REG);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, Ui.dp(host, 40f), 0, 0);
            cards.addView(empty, new LinearLayout.LayoutParams(-1, -2));
            return;
        }
        String q = LauncherLogic.normalizeQuery(query);
        if (!q.isEmpty()) {
            List<AppEntry> results = LauncherLogic.search(all, query, new java.util.function.Function<AppEntry, String>() {
                @Override public String apply(AppEntry e) { return e.label; }
            });
            cards.addView(buildSearchResultCard(query.trim(), results), new LinearLayout.LayoutParams(-1, -2));
            return;
        }

        // 추천/최근 card from recent apps
        Map<String, AppEntry> map = new HashMap<>();
        for (AppEntry e : all) map.put(e.packageName, e);
        List<AppEntry> recent = new ArrayList<>();
        for (String p : host.recentApps()) {
            AppEntry e = map.get(p);
            if (e != null && !containsPkg(recent, p)) recent.add(e);
        }
        cards.addView(buildCategoryCard(LauncherLogic.CATEGORY_RECENT, recent, true), cardLp());

        for (String cat : LauncherLogic.appCategories()) {
            List<AppEntry> list = new ArrayList<>();
            for (AppEntry e : all) if (cat.equals(e.category)) list.add(e);
            if (!list.isEmpty()) cards.addView(buildCategoryCard(cat, list, false), cardLp());
        }
    }

    private static boolean containsPkg(List<AppEntry> list, String pkg) {
        for (AppEntry e : list) if (e.packageName.equals(pkg)) return true;
        return false;
    }

    private LinearLayout.LayoutParams cardLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = Ui.dp(host, 10f);
        return lp;
    }

    private View buildCategoryCard(final String title, final List<AppEntry> apps, boolean recentCard) {
        GlassView card = new GlassView(host);
        host.glassify(card, 0f);
        card.setPadding(Ui.dp(host, 14f), Ui.dp(host, 12f), Ui.dp(host, 12f), Ui.dp(host, 14f));
        LinearLayout col = new LinearLayout(host);
        col.setOrientation(LinearLayout.VERTICAL);
        card.addView(col, new FrameLayout.LayoutParams(-1, -2));

        // header (tap -> expand whole category)
        LinearLayout header = new LinearLayout(host);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(0, Ui.dp(host, 2f), 0, Ui.dp(host, 6f));
        TextView titleV = Ui.text(host, title, 17f, 0xFFFFFFFF, Ui.TF_BOLD);
        header.addView(titleV);
        TextView countV = Ui.text(host, "  " + apps.size(), 12.5f, 0x80FFFFFF, Ui.TF_MED);
        header.addView(countV, new LinearLayout.LayoutParams(0, -2, 1f));
        GlyphView chev = new GlyphView(host, GlyphView.CHEVRON_RIGHT, 0x80FFFFFF, 15f);
        header.addView(chev);
        header.setClickable(true);
        header.setBackground(Ui.ripple(Ui.roundRect(0, 0, 0, Ui.dp(host, 10f)), 0x22FFFFFF));
        header.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Ui.haptic(v, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                host.openCategorySheet(title, apps);
            }
        });
        col.addView(header, new LinearLayout.LayoutParams(-1, -2));

        if (apps.isEmpty()) {
            TextView hint = Ui.text(host, recentCard ? "최근 실행한 앱이 여기에 모여요. 앱을 열면 자동으로 쌓여요." : "이 카테고리에 앱이 없어요.",
                    12.5f, 0x88FFFFFF, Ui.TF_REG);
            hint.setPadding(0, Ui.dp(host, 6f), 0, Ui.dp(host, 6f));
            col.addView(hint, new LinearLayout.LayoutParams(-1, -2));
            return card;
        }

        LinearLayout row = new LinearLayout(host);
        row.setOrientation(LinearLayout.HORIZONTAL);
        int big = apps.size() <= 4 ? apps.size() : 3;
        int iconPx = Ui.dp(host, 52f);
        for (int i = 0; i < big; i++) {
            final AppEntry app = apps.get(i);
            View cell = host.buildAppCell(app, iconPx, 10.5f, false);
            cell.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { host.launchApp(app); }
            });
            cell.setOnLongClickListener(new View.OnLongClickListener() {
                @Override public boolean onLongClick(View v) { host.showAppMenu(app); return true; }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
            lp.topMargin = Ui.dp(host, 4f);
            row.addView(cell, lp);
        }
        if (apps.size() > big) {
            View bundle = buildBundleTile(title, apps, big, iconPx);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
            lp.topMargin = Ui.dp(host, 4f);
            row.addView(bundle, lp);
        }
        col.addView(row, new LinearLayout.LayoutParams(-1, -2));
        return card;
    }

    /** Small cluster tile (2×2 mini icons) that expands the whole category sheet. */
    private View buildBundleTile(final String title, final List<AppEntry> apps, int startIndex, int sizePx) {
        LinearLayout cell = new LinearLayout(host);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);

        FrameLayout box = new FrameLayout(host);
        box.setBackground(Ui.roundRect(0x26FFFFFF, Math.max(1, Ui.dp(host, 1f)), 0x55FFFFFF, Ui.dpf(host, 14f)));
        LinearLayout grid = new LinearLayout(host);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setGravity(Gravity.CENTER);
        int mini = Math.round(sizePx * 0.40f);
        int gap = Math.max(1, Math.round(sizePx * 0.06f));
        for (int r = 0; r < 2; r++) {
            LinearLayout line = new LinearLayout(host);
            line.setOrientation(LinearLayout.HORIZONTAL);
            line.setGravity(Gravity.CENTER);
            for (int c = 0; c < 2; c++) {
                int idx = startIndex + r * 2 + c;
                View miniIcon;
                if (idx < apps.size() && idx < startIndex + 8) {
                    SquircleIconView iv = new SquircleIconView(host);
                    iv.setIcon(apps.get(idx).icon);
                    host.applyIconStyle(iv);
                    miniIcon = iv;
                } else {
                    miniIcon = new View(host);
                }
                LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(mini, mini);
                mlp.setMargins(gap / 2, gap / 2, gap / 2, gap / 2);
                line.addView(miniIcon, mlp);
            }
            grid.addView(line);
        }
        box.addView(grid, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        cell.addView(box, new LinearLayout.LayoutParams(sizePx, sizePx));

        TextView more = Ui.text(host, "+" + Math.max(0, apps.size() - startIndex), 10.5f, 0xCCFFFFFF, Ui.TF_MED);
        more.setGravity(Gravity.CENTER);
        more.setMaxLines(1);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-1, -2);
        tlp.topMargin = Ui.dp(host, 6f);
        cell.addView(more, tlp);

        cell.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Ui.haptic(v, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                host.openCategorySheet(title, apps);
            }
        });
        Ui.pressable(cell, 0.94f);
        return cell;
    }

    private View buildSearchResultCard(final String rawQuery, List<AppEntry> results) {
        GlassView card = new GlassView(host);
        host.glassify(card, 0f);
        card.setPadding(Ui.dp(host, 14f), Ui.dp(host, 12f), Ui.dp(host, 14f), Ui.dp(host, 14f));
        LinearLayout col = new LinearLayout(host);
        col.setOrientation(LinearLayout.VERTICAL);
        card.addView(col, new FrameLayout.LayoutParams(-1, -2));
        TextView title = Ui.text(host, "‘" + rawQuery + "’ 검색 결과 " + results.size() + "개", 15f, 0xFFFFFFFF, Ui.TF_BOLD);
        col.addView(title, new LinearLayout.LayoutParams(-1, -2));
        if (results.isEmpty()) {
            TextView none = Ui.text(host, "일치하는 앱이 없어요. 초성(예: ㄹㅅㄴ)으로도 찾아볼 수 있어요.", 12.5f, 0x99FFFFFF, Ui.TF_REG);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = Ui.dp(host, 8f);
            col.addView(none, lp);
            return card;
        }
        int cols = 4;
        int iconPx = Ui.dp(host, 50f);
        for (int i = 0; i < results.size(); i += cols) {
            LinearLayout row = new LinearLayout(host);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int c = 0; c < cols; c++) {
                View cell;
                if (i + c < results.size()) {
                    final AppEntry app = results.get(i + c);
                    cell = host.buildAppCell(app, iconPx, 10.5f, false);
                    cell.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) { host.launchApp(app); }
                    });
                    cell.setOnLongClickListener(new View.OnLongClickListener() {
                        @Override public boolean onLongClick(View v) { host.showAppMenu(app); return true; }
                    });
                } else {
                    cell = new View(host);
                }
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
                lp.topMargin = Ui.dp(host, 8f);
                row.addView(cell, lp);
            }
            col.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
        return card;
    }

    /** Focuses the library search field (used by the "앱 보관함" pill). */
    public void focusSearch() {
        if (search != null) {
            search.requestFocus();
            search.postDelayed(new Runnable() {
                @Override public void run() {
                    android.view.inputmethod.InputMethodManager imm =
                            (android.view.inputmethod.InputMethodManager) host.getSystemService(Context.INPUT_METHOD_SERVICE);
                    if (imm != null) imm.showSoftInput(search, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
                }
            }, 260);
        }
    }

    public void clearSearch() {
        if (search != null && search.getText().length() > 0) {
            syncingText = true;
            search.setText("");
            syncingText = false;
            query = "";
            buildCards();
        }
    }
}
