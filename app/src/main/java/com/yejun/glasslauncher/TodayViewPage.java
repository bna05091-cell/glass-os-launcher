package com.yejun.glasslauncher;

import android.graphics.Typeface;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * The leftmost iOS "Today View" page: Spotlight search bar, big clock/date glass card, battery &
 * storage ring cards, this month's mini calendar, quick memo, D-day and a recent/frequent apps card.
 * Everything is a calm frozen-glass card on the same wallpaper as the home pages.
 */
public final class TodayViewPage extends ScrollView {

    private final MainActivity host;
    private final LauncherConfig cfg;
    private final int accent;

    private TextView clockTime;
    private TextView clockAmPm;
    private TextView clockDate;
    private RingView batteryRing;
    private TextView batteryRingText;
    private TextView batterySub;
    private RingView storageRing;
    private TextView storageRingText;
    private TextView storageSub;

    private String lastClock = "";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            try { updateClock(); } catch (Throwable ignored) { }
            handler.postDelayed(this, 1000);
        }
    };

    public TodayViewPage(MainActivity host) {
        super(host);
        this.host = host;
        this.cfg = host.shownConfig() != null ? host.shownConfig() : LauncherConfig.defaults();
        this.accent = ThemePresets.accent(cfg.accent);
        setVerticalScrollBarEnabled(false);
        setOverScrollMode(View.OVER_SCROLL_NEVER);
        setClipToPadding(false);
        setFillViewport(false);
        build();
        updateClock();
    }

    private int dp(float v) { return Ui.dp(host, v); }

    private void build() {
        LinearLayout col = new LinearLayout(host);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(2), dp(4), dp(2), dp(22));

        // ---- Spotlight search bar ----
        GlassView search = new GlassView(host);
        host.glassify(search, 999f);
        search.setPadding(dp(14), 0, dp(14), 0);
        LinearLayout sr = new LinearLayout(host);
        sr.setOrientation(LinearLayout.HORIZONTAL);
        sr.setGravity(Gravity.CENTER_VERTICAL);
        sr.addView(new GlyphView(host, GlyphView.SEARCH, 0xB3FFFFFF, 15f));
        TextView sh = Ui.text(host, " 검색", 13.5f, 0x99FFFFFF, Ui.TF_REG);
        sr.addView(sh);
        search.addView(sr, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_VERTICAL | Gravity.START));
        search.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { host.openSpotlight(); }
        });
        Ui.pressable(search, 0.97f);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, dp(38));
        slp.bottomMargin = dp(12);
        col.addView(search, slp);

        // ---- big clock / date card ----
        GlassView clockCard = card(/* radius extra */ 2f);
        clockCard.setPadding(dp(18), dp(16), dp(18), dp(16));
        LinearLayout ccol = new LinearLayout(host);
        ccol.setOrientation(LinearLayout.VERTICAL);
        clockDate = Ui.text(host, "", 13f, 0xCCFFFFFF, Ui.TF_MED);
        clockDate.setLetterSpacing(0.02f);
        ccol.addView(clockDate);
        LinearLayout timeRow = new LinearLayout(host);
        timeRow.setOrientation(LinearLayout.HORIZONTAL);
        timeRow.setGravity(Gravity.BOTTOM);
        clockTime = Ui.text(host, "0:00", 54f, 0xFFFFFFFF, Ui.TF_LIGHT);
        clockTime.setLetterSpacing(-0.02f);
        timeRow.addView(clockTime);
        clockAmPm = Ui.text(host, "", 14f, 0x99FFFFFF, Ui.TF_MED);
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(-2, -2);
        al.leftMargin = dp(6);
        al.bottomMargin = dp(9);
        timeRow.addView(clockAmPm, al);
        ccol.addView(timeRow);
        clockCard.addView(ccol, new FrameLayout.LayoutParams(-1, -2));
        clockCard.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { host.openLockPreview(); }
        });
        Ui.pressable(clockCard, 0.98f);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
        clp.bottomMargin = dp(10);
        col.addView(clockCard, clp);

        // ---- battery & storage rings ----
        LinearLayout rings = new LinearLayout(host);
        rings.setOrientation(LinearLayout.HORIZONTAL);
        rings.addView(buildBatteryCard(), weighted(dp(5)));
        rings.addView(buildStorageCard(), weighted(0));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, dp(92));
        rlp.bottomMargin = dp(10);
        col.addView(rings, rlp);

        // ---- mini calendar ----
        col.addView(buildCalendarCard(), bottomLp(dp(10)));

        // ---- next calendar event (READ_CALENDAR, optional) ----
        col.addView(buildScheduleCard(), bottomLp(dp(10)));

        // ---- analog clock widget + quick memo + D-day ----
        LinearLayout notes = new LinearLayout(host);
        notes.setOrientation(LinearLayout.HORIZONTAL);
        int clockSize = Math.round((host.getResources().getDisplayMetrics().widthPixels - Ui.dp(host, 28f) - Ui.dp(host, 10f) - Ui.dp(host, 28f)) * 0.5f);
        int cw = Math.max(Ui.dp(host, 128f), clockSize - Ui.dp(host, 10f));
        GlassView clockWidget = card(2f);
        AnalogClockView analog = new AnalogClockView(host);
        int inner = cw - Ui.dp(host, 24f);
        clockWidget.addView(analog, new FrameLayout.LayoutParams(inner, inner, Gravity.CENTER));
        LinearLayout.LayoutParams clpw = new LinearLayout.LayoutParams(cw, cw);
        clpw.rightMargin = dp(10);
        notes.addView(clockWidget, clpw);

        LinearLayout rightCol = new LinearLayout(host);
        rightCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams topLp = new LinearLayout.LayoutParams(-1, 0, 1f);
        topLp.bottomMargin = dp(8);
        rightCol.addView(buildMemoCard(), topLp);
        rightCol.addView(buildDdayCard(), new LinearLayout.LayoutParams(-1, 0, 1f));
        notes.addView(rightCol, new LinearLayout.LayoutParams(0, cw, 1f));
        col.addView(notes, bottomLp(dp(10)));

        // ---- recent / frequent apps ----
        col.addView(buildRecentCard(), bottomLp(dp(4)));

        addView(col, new LayoutParams(-1, -2));
    }

    private LinearLayout.LayoutParams weighted(int rightMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1f);
        lp.rightMargin = rightMargin;
        return lp;
    }

    private LinearLayout.LayoutParams bottomLp(int bottom) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = bottom;
        return lp;
    }

    private GlassView card(float extraRadiusDp) {
        GlassView gv = new GlassView(host);
        host.glassify(gv, extraRadiusDp);
        return gv;
    }

    private View buildBatteryCard() {
        GlassView card = card(2f);
        LinearLayout row = new LinearLayout(host);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(10), dp(12), dp(10));

        FrameLayout ringWrap = new FrameLayout(host);
        batteryRing = new RingView(host);
        ringWrap.addView(batteryRing, new FrameLayout.LayoutParams(-1, -1));
        batteryRingText = Ui.text(host, "—", 11.5f, 0xFFFFFFFF, Ui.TF_BOLD);
        batteryRingText.setGravity(Gravity.CENTER);
        ringWrap.addView(batteryRingText, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        row.addView(ringWrap, new LinearLayout.LayoutParams(dp(48), dp(48)));

        LinearLayout textCol = new LinearLayout(host);
        textCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tclp = new LinearLayout.LayoutParams(0, -2, 1f);
        tclp.leftMargin = dp(10);
        textCol.addView(Ui.text(host, "배터리", 10.5f, 0x99FFFFFF, Ui.TF_MED));
        batterySub = Ui.text(host, "배터리 --%", 12.5f, 0xFFFFFFFF, Ui.TF_MED);
        batterySub.setMaxLines(1);
        textCol.addView(batterySub);
        row.addView(textCol, tclp);
        card.addView(row, new FrameLayout.LayoutParams(-1, -2));

        applyBatterySticky();
        return card;
    }

    private View buildStorageCard() {
        GlassView card = card(2f);
        LinearLayout row = new LinearLayout(host);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(10), dp(12), dp(10));

        FrameLayout ringWrap = new FrameLayout(host);
        storageRing = new RingView(host);
        ringWrap.addView(storageRing, new FrameLayout.LayoutParams(-1, -1));
        storageRingText = Ui.text(host, "—", 11.5f, 0xFFFFFFFF, Ui.TF_BOLD);
        storageRingText.setGravity(Gravity.CENTER);
        ringWrap.addView(storageRingText, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        row.addView(ringWrap, new LinearLayout.LayoutParams(dp(48), dp(48)));

        LinearLayout textCol = new LinearLayout(host);
        textCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tclp = new LinearLayout.LayoutParams(0, -2, 1f);
        tclp.leftMargin = dp(10);
        textCol.addView(Ui.text(host, "저장공간", 10.5f, 0x99FFFFFF, Ui.TF_MED));
        storageSub = Ui.text(host, "여유 --", 12.5f, 0xFFFFFFFF, Ui.TF_MED);
        storageSub.setMaxLines(1);
        textCol.addView(storageSub);
        row.addView(textCol, tclp);
        card.addView(row, new FrameLayout.LayoutParams(-1, -2));

        updateStorage();
        return card;
    }

    private void updateStorage() {
        try {
            StatFs stat = new StatFs(Environment.getDataDirectory().getPath());
            long total = stat.getTotalBytes();
            long free = stat.getAvailableBytes();
            int used = LauncherLogic.storageUsedPercent(total, free);
            if (storageRing != null) storageRing.setProgress(used, accent);
            if (storageRingText != null) storageRingText.setText(used + "%");
            if (storageSub != null) storageSub.setText("여유 " + LauncherLogic.formatBytes(free));
        } catch (Throwable t) {
            if (storageSub != null) storageSub.setText("저장공간 정보 없음");
        }
    }

    private View buildCalendarCard() {
        GlassView card = card(2f);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout col = new LinearLayout(host);
        col.setOrientation(LinearLayout.VERTICAL);

        Calendar now = Calendar.getInstance();
        int year = now.get(Calendar.YEAR);
        int month = now.get(Calendar.MONTH) + 1;
        int today = now.get(Calendar.DAY_OF_MONTH);

        TextView title = Ui.text(host, year + "년 " + month + "월", 15f, 0xFFFFFFFF, Ui.TF_BOLD);
        col.addView(title, new LinearLayout.LayoutParams(-1, -2));

        String[] days = {"일", "월", "화", "수", "목", "금", "토"};
        LinearLayout dow = new LinearLayout(host);
        dow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, -2);
        dlp.topMargin = dp(8);
        dlp.bottomMargin = dp(2);
        for (int i = 0; i < 7; i++) {
            TextView d = Ui.text(host, days[i], 10.5f, i == 0 ? 0xCCFF6961 : (i == 6 ? 0xCC64A8FF : 0x8CFFFFFF), Ui.TF_MED);
            d.setGravity(Gravity.CENTER);
            dow.addView(d, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        col.addView(dow, dlp);

        int[] cells = LauncherLogic.calendarMonthCells(year, month);
        for (int r = 0; r < 6; r++) {
            LinearLayout row = new LinearLayout(host);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int c = 0; c < 7; c++) {
                int day = cells[r * 7 + c];
                FrameLayout cell = new FrameLayout(host);
                if (day > 0) {
                    TextView t = Ui.text(host, String.valueOf(day), 12.5f,
                            day == today ? 0xFF0B1030 : 0xE6FFFFFF,
                            day == today ? Ui.TF_BOLD : Ui.TF_REG);
                    t.setGravity(Gravity.CENTER);
                    if (day == today) {
                        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER);
                        t.setBackground(Ui.oval(accent, 0, 0));
                        cell.addView(t, tlp);
                    } else {
                        cell.addView(t, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
                    }
                }
                row.addView(cell, new LinearLayout.LayoutParams(0, dp(30), 1f));
            }
            col.addView(row, new LinearLayout.LayoutParams(-1, dp(30)));
        }
        card.addView(col, new FrameLayout.LayoutParams(-1, -2));
        return card;
    }

    private View buildScheduleCard() {
        GlassView card = card(2f);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout col = new LinearLayout(host);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(Ui.text(host, "다음 일정", 10.5f, 0x99FFFFFF, Ui.TF_MED));
        TextView tv = Ui.text(host, "일정을 불러오는 중…", 13f, 0xCCFFFFFF, Ui.TF_MED);
        tv.setMaxLines(2);
        tv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(3);
        col.addView(tv, lp);
        card.addView(col, new FrameLayout.LayoutParams(-1, -2));
        String text = queryNextEvent();
        tv.setText(text);
        card.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    if (host.checkSelfPermission(android.Manifest.permission.READ_CALENDAR) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                        host.requestRuntimePermission(android.Manifest.permission.READ_CALENDAR);
                    } else {
                        java.util.Calendar c = java.util.Calendar.getInstance();
                        android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_VIEW);
                        i.setData(android.net.Uri.parse("content://com.android.calendar/time/" + c.getTimeInMillis()));
                        i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                        host.openIntentChain(new android.content.Intent[]{i, new android.content.Intent(android.content.Intent.ACTION_VIEW).setData(android.net.Uri.parse("content://com.android.calendar/time/"))});
                    }
                } catch (Throwable ignored) { }
            }
        });
        Ui.pressable(card, 0.97f);
        return card;
    }

    private String queryNextEvent() {
        try {
            if (host.checkSelfPermission(android.Manifest.permission.READ_CALENDAR) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                return "탭해서 캘린더 권한을 허용하면 다음 일정이 보여요";
            }
            long now = System.currentTimeMillis();
            android.net.Uri uri = android.provider.CalendarContract.Events.CONTENT_URI;
            String[] proj = new String[]{android.provider.CalendarContract.Events.TITLE, android.provider.CalendarContract.Events.DTSTART};
            String sel = android.provider.CalendarContract.Events.DTSTART + " >= ? AND " + android.provider.CalendarContract.Events.DELETED + " = 0";
            try (android.database.Cursor cur = host.getContentResolver().query(uri, proj, sel, new String[]{String.valueOf(now)}, android.provider.CalendarContract.Events.DTSTART + " ASC LIMIT 1")) {
                if (cur != null && cur.moveToFirst()) {
                    String title = cur.getString(0);
                    long start = cur.getLong(1);
                    java.util.Calendar c = java.util.Calendar.getInstance();
                    c.setTimeInMillis(start);
                    int days = LauncherLogic.daysUntil(LauncherLogic.formatDateYmd(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH)),
                            java.util.Calendar.getInstance().get(Calendar.YEAR), java.util.Calendar.getInstance().get(Calendar.MONTH) + 1, java.util.Calendar.getInstance().get(Calendar.DAY_OF_MONTH));
                    String when = days == 0 ? "오늘 " : (days == 1 ? "내일 " : (c.get(Calendar.MONTH) + 1) + "월 " + c.get(Calendar.DAY_OF_MONTH) + "일 ");
                    String time = android.text.format.DateFormat.is24HourFormat(host)
                            ? LauncherLogic.formatClockNumeric(c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), true)
                            : LauncherLogic.formatClockNumeric(c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), false);
                    return "‘" + (title == null ? "일정" : title) + "’ · " + when + time;
                }
            }
        } catch (Throwable ignored) { }
        return "예정된 일정이 없어요";
    }

    private View buildMemoCard() {
        final GlassView card = card(2f);
        card.setPadding(dp(13), dp(11), dp(13), dp(11));
        LinearLayout col = new LinearLayout(host);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(Ui.text(host, "빠른 메모", 10.5f, 0x99FFFFFF, Ui.TF_MED));
        String memo = cfg.memo == null ? "" : cfg.memo.trim();
        TextView mt = Ui.text(host, memo.isEmpty() ? "탭해서 메모 입력" : memo, 12.5f,
                memo.isEmpty() ? 0x66FFFFFF : 0xE6FFFFFF, memo.isEmpty() ? Ui.TF_REG : Ui.TF_MED);
        mt.setMaxLines(2);
        mt.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(-1, -2);
        mlp.topMargin = dp(3);
        col.addView(mt, mlp);
        card.addView(col, new FrameLayout.LayoutParams(-1, -2));
        card.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { host.showMemoDialog(); }
        });
        Ui.pressable(card, 0.97f);
        return card;
    }

    private View buildDdayCard() {
        final GlassView card = card(2f);
        card.setPadding(dp(13), dp(11), dp(13), dp(11));
        LinearLayout col = new LinearLayout(host);
        col.setOrientation(LinearLayout.VERTICAL);
        String title = (cfg.ddayTitle == null || cfg.ddayTitle.trim().isEmpty()) ? "디데이" : cfg.ddayTitle.trim();
        TextView t = Ui.text(host, title, 10.5f, 0x99FFFFFF, Ui.TF_MED);
        t.setMaxLines(1);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        col.addView(t);
        Calendar now = Calendar.getInstance();
        int days = LauncherLogic.daysUntil(cfg.ddayDate, now.get(Calendar.YEAR), now.get(Calendar.MONTH) + 1, now.get(Calendar.DAY_OF_MONTH));
        if (days == Integer.MIN_VALUE) {
            TextView empty = Ui.text(host, "날짜 설정", 14f, 0xCCFFFFFF, Ui.TF_MED);
            LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(-1, -2);
            elp.topMargin = dp(4);
            col.addView(empty, elp);
        } else {
            LinearLayout row = new LinearLayout(host);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(Ui.text(host, LauncherLogic.formatDday(days), 19f, accent, Ui.TF_BOLD));
            TextView date = Ui.text(host, "  " + cfg.ddayDate, 10.5f, 0x99FFFFFF, Ui.TF_REG);
            row.addView(date);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
            rlp.topMargin = dp(2);
            col.addView(row, rlp);
        }
        card.addView(col, new FrameLayout.LayoutParams(-1, -2));
        card.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { host.showDdayDialog(); }
        });
        Ui.pressable(card, 0.97f);
        return card;
    }

    private View buildRecentCard() {
        GlassView card = card(2f);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout col = new LinearLayout(host);

        List<AppEntry> picks = new ArrayList<>();
        List<AppEntry> all = host.allApps();
        List<String> recent = host.recentApps();
        if (recent != null && all != null) {
            for (String p : recent) {
                if (picks.size() >= 4) break;
                for (AppEntry e : all) {
                    if (e.packageName.equals(p) && !picks.contains(e)) { picks.add(e); break; }
                }
            }
        }
        boolean usingRecent = !picks.isEmpty();
        if (!usingRecent && all != null) {
            for (AppEntry e : all) {
                if (picks.size() >= 4) break;
                picks.add(e);
            }
        }
        col.addView(Ui.text(host, usingRecent ? "최근 앱" : "추천 앱", 10.5f, 0x99FFFFFF, Ui.TF_MED));

        if (picks.isEmpty()) {
            TextView hint = Ui.text(host, "앱을 불러오면 여기에 자주 쓰는 앱이 모여요", 12.5f, 0x88FFFFFF, Ui.TF_REG);
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-1, -2);
            hlp.topMargin = dp(6);
            col.addView(hint, hlp);
        } else {
            LinearLayout row = new LinearLayout(host);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
            rlp.topMargin = dp(8);
            for (AppEntry app : picks) {
                View cell = host.buildAppCell(app, dp(52), 10.5f, false);
                final AppEntry target = app;
                cell.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { host.launchApp(target); }
                });
                cell.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override public boolean onLongClick(View v) { host.showAppMenu(target); return true; }
                });
                row.addView(cell, new LinearLayout.LayoutParams(0, -2, 1f));
            }
            col.addView(row, rlp);
        }
        card.addView(col, new FrameLayout.LayoutParams(-1, -2));
        return card;
    }

    // ---------------------------------------------------------------- live updates

    private void updateClock() {
        Calendar cal = Calendar.getInstance();
        boolean use24 = DateFormat.is24HourFormat(host);
        String t = LauncherLogic.formatClockNumeric(cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), use24);
        if (!t.equals(lastClock)) {
            lastClock = t;
            if (clockTime != null) clockTime.setText(t);
            if (clockAmPm != null) clockAmPm.setText(use24 ? "" : LauncherLogic.formatAmPm(cal.get(Calendar.HOUR_OF_DAY)));
            if (clockDate != null) {
                clockDate.setText(LauncherLogic.formatDateKorean(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH)));
            }
        }
    }

    private void applyBatterySticky() {
        try {
            android.content.Intent sticky = Ui.stickyBattery(host);
            if (sticky == null) return;
            int level = sticky.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1);
            int scale = sticky.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100);
            int status = sticky.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1);
            if (level < 0 || scale <= 0) return;
            int pct = Math.round(level * 100f / scale);
            updateBattery(pct, status == android.os.BatteryManager.BATTERY_STATUS_CHARGING,
                    status == android.os.BatteryManager.BATTERY_STATUS_FULL);
        } catch (Throwable ignored) { }
    }

    public void updateBattery(int pct, boolean charging, boolean full) {
        try {
            if (batteryRing != null) batteryRing.setProgress(pct, accent);
            if (batteryRingText != null) batteryRingText.setText(pct + "%");
            if (batterySub != null) batterySub.setText(LauncherLogic.batteryStatusText(pct, charging, full));
        } catch (Throwable ignored) { }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        handler.removeCallbacks(ticker);
        handler.postDelayed(ticker, 1000);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        handler.removeCallbacks(ticker);
    }
}
