package com.yejun.glasslauncher;

import android.content.Context;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** iOS Spotlight: pull down on the home screen → frosted search panel over a blurred home. */
public final class SpotlightOverlay extends FrameLayout {

    private final MainActivity host;
    private final EditText input;
    private final LinearLayout list;
    private final ScrollView scroll;
    private final int maxListHeight;

    public SpotlightOverlay(MainActivity host) {
        super(host);
        this.host = host;
        this.maxListHeight = (int) (host.getResources().getDisplayMetrics().heightPixels * 0.55f);

        View dim = new View(host);
        dim.setBackgroundColor(0x99000000);
        dim.setAlpha(0f);
        addView(dim, new LayoutParams(-1, -1));
        dim.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { close(); }
        });

        LinearLayout col = new LinearLayout(host);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(host, 12f), 0, Ui.dp(host, 12f), 0);

        // search pill
        GlassView bar = new GlassView(host);
        host.glassify(bar, 999f);
        bar.setPadding(Ui.dp(host, 15f), 0, Ui.dp(host, 8f), 0);
        LinearLayout row = new LinearLayout(host);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(new GlyphView(host, GlyphView.SEARCH, 0xCCFFFFFF, 19f));
        input = new EditText(host);
        input.setBackground(null);
        input.setHint("검색 · 초성 ㄹㅅㄴ");
        input.setHintTextColor(0x88FFFFFF);
        input.setTextColor(0xFFFFFFFF);
        input.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 16f);
        input.setTypeface(Ui.TF_REG);
        input.setSingleLine(true);
        input.setPadding(Ui.dp(host, 10f), 0, Ui.dp(host, 6f), 0);
        row.addView(input, new LinearLayout.LayoutParams(0, -1, 1f));
        TextView cancel = Ui.text(host, "취소", 14f, 0xCCFFFFFF, Ui.TF_MED);
        cancel.setPadding(Ui.dp(host, 10f), Ui.dp(host, 8f), Ui.dp(host, 10f), Ui.dp(host, 8f));
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { close(); }
        });
        row.addView(cancel);
        bar.addView(row, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, Ui.dp(host, 52f));
        blp.topMargin = Ui.dp(host, 10f);
        col.addView(bar, blp);

        // results glass panel
        GlassView resultsPanel = new GlassView(host);
        host.glassify(resultsPanel, 0f);
        resultsPanel.setPadding(Ui.dp(host, 6f), Ui.dp(host, 6f), Ui.dp(host, 6f), Ui.dp(host, 6f));
        scroll = new ScrollView(host);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        list = new LinearLayout(host);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list, new ScrollView.LayoutParams(-1, -2));
        resultsPanel.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, maxListHeight);
        rlp.topMargin = Ui.dp(host, 8f);
        col.addView(resultsPanel, rlp);

        addView(col, new LayoutParams(-1, -2, Gravity.TOP));
        ((LayoutParams) col.getLayoutParams()).topMargin = host.insetTop() + Ui.dp(host, 8f);

        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) { rebuild(s == null ? "" : s.toString()); }
        });
        rebuild("");

        // entrance
        dim.animate().alpha(1f).setDuration(240).start();
        col.setAlpha(0f);
        col.setTranslationY(-Ui.dpf(host, 46f));
        col.setScaleY(0.92f);
        col.animate().alpha(1f).translationY(0f).scaleY(1f).setDuration(420)
                .setInterpolator(new OvershootInterpolator(1.1f)).start();
        host.animateHomeBlur(Ui.dpf(host, 16f), 280);
        input.postDelayed(new Runnable() {
            @Override public void run() {
                input.requestFocus();
                InputMethodManager imm = (InputMethodManager) host.getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) imm.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
            }
        }, 140);
    }

    /** v1.1.4: hides the soft keyboard (safe to call from close(), closeThenLaunch() or BACK). */
    public void hideKeyboard() {
        try {
            InputMethodManager imm = (InputMethodManager) host.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null && input != null) imm.hideSoftInputFromWindow(input.getWindowToken(), 0);
        } catch (Throwable ignored) { }
    }

    public void close() {
        hideKeyboard();
        host.animateHomeBlur(0f, 220);
        host.closeOverlay(this);
        host.clearHomeBlurIfNoOverlays();
    }

    private void rebuild(String query) {
        if (list == null) return;
        list.removeAllViews();
        List<AppEntry> all = host.allApps();
        String q = LauncherLogic.normalizeQuery(query);
        if (q.isEmpty()) {
            // 최근 실행 apps first, then every app
            Map<String, AppEntry> map = new HashMap<>();
            for (AppEntry e : all) map.put(e.packageName, e);
            List<AppEntry> recent = new ArrayList<>();
            for (String p : host.recentApps()) {
                AppEntry e = map.get(p);
                if (e != null) recent.add(e);
            }
            if (!recent.isEmpty()) {
                addHeader("최근 실행");
                for (AppEntry e : recent) addRow(e);
                addHeader("모든 앱");
            }
            for (AppEntry e : all) {
                boolean dup = false;
                for (AppEntry r : recent) if (r.packageName.equals(e.packageName)) { dup = true; break; }
                if (!dup) addRow(e);
            }
            if (all.isEmpty()) addEmpty("설치된 앱을 불러오는 중이에요…");
            return;
        }
        List<AppEntry> results = LauncherLogic.search(all, query, new java.util.function.Function<AppEntry, String>() {
            @Override public String apply(AppEntry e) { return e.label; }
        });
        if (results.isEmpty()) {
            addEmpty("‘" + query.trim() + "’에 해당하는 앱이 없어요");
            return;
        }
        addHeader("검색 결과 " + results.size() + "개");
        for (AppEntry e : results) addRow(e);
    }

    private void addHeader(String text) {
        TextView h = Ui.text(host, text, 11.5f, 0x99FFFFFF, Ui.TF_MED);
        h.setLetterSpacing(0.06f);
        h.setPadding(Ui.dp(host, 12f), Ui.dp(host, 12f), Ui.dp(host, 12f), Ui.dp(host, 6f));
        list.addView(h, new LinearLayout.LayoutParams(-1, -2));
    }

    private void addEmpty(String text) {
        TextView t = Ui.text(host, text, 13f, 0x99FFFFFF, Ui.TF_REG);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, Ui.dp(host, 26f), 0, Ui.dp(host, 26f));
        list.addView(t, new LinearLayout.LayoutParams(-1, -2));
    }

    private void addRow(final AppEntry app) {
        LinearLayout row = new LinearLayout(host);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(host, 10f), 0, Ui.dp(host, 10f), 0);
        row.setMinimumHeight(Ui.dp(host, 52f));
        row.setBackground(Ui.ripple(Ui.roundRect(0, 0, 0, Ui.dp(host, 14f)), 0x2EFFFFFF));
        SquircleIconView icon = new SquircleIconView(host);
        icon.setIcon(app.icon);
        host.applyIconStyle(icon);
        row.addView(icon, new LinearLayout.LayoutParams(Ui.dp(host, 36f), Ui.dp(host, 36f)));
        TextView label = Ui.text(host, app.label, 15.5f, 0xFFFFFFFF, Ui.TF_REG);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(0, -2, 1f);
        llp.leftMargin = Ui.dp(host, 12f);
        row.addView(label, llp);
        row.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Ui.haptic(v, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                closeThenLaunch(app);
            }
        });
        Ui.pressable(row, 0.97f);
        list.addView(row, new LinearLayout.LayoutParams(-1, -2));
    }

    private void closeThenLaunch(AppEntry app) {
        hideKeyboard();
        host.animateHomeBlur(0f, 200);
        host.closeOverlay(this);
        host.clearHomeBlurIfNoOverlays();
        host.postDelayed(new Runnable() {
            @Override public void run() { }
        }, 0);
        host.launchAppAfterClose(app);
    }
}
