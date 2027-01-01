package com.yejun.glasslauncher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

import java.util.Calendar;

/**
 * Smart-widget style dark calendar: month title, weekday letters and the month grid with today
 * highlighted in an Apple-red filled circle (like the reference Smart Widget screenshot).
 */
public final class CalendarWidgetView extends View {

    private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint titlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dayPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint todayBg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint todayText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final String[] WEEK = {"일", "월", "화", "수", "목", "금", "토"};

    public CalendarWidgetView(Context c) {
        super(c);
        bg.setColor(0xF21C1C1E);
        border.setStyle(Paint.Style.STROKE);
        border.setColor(0x26FFFFFF);
        border.setStrokeWidth(Math.max(1f, c.getResources().getDisplayMetrics().density * 0.5f));
        titlePaint.setColor(0xFFFFFFFF);
        titlePaint.setTypeface(Ui.TF_BOLD);
        titlePaint.setTextAlign(Paint.Align.LEFT);
        labelPaint.setTypeface(Ui.TF_MED);
        labelPaint.setTextAlign(Paint.Align.CENTER);
        dayPaint.setColor(0xE6FFFFFF);
        dayPaint.setTypeface(Ui.TF_REG);
        dayPaint.setTextAlign(Paint.Align.CENTER);
        todayBg.setColor(0xFFFF3B30);
        todayText.setColor(0xFFFFFFFF);
        todayText.setTypeface(Ui.TF_BOLD);
        todayText.setTextAlign(Paint.Align.CENTER);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        float d = getResources().getDisplayMetrics().density;
        float radius = 22f * d;
        rect.set(0, 0, w, h);
        canvas.drawRoundRect(rect, radius, radius, bg);
        canvas.drawRoundRect(rect, radius, radius, border);

        Calendar now = Calendar.getInstance();
        int year = now.get(Calendar.YEAR);
        int month = now.get(Calendar.MONTH) + 1;
        int today = now.get(Calendar.DAY_OF_MONTH);

        float pad = 12f * d;
        float titleSize = Math.min(w * 0.085f, 16f * d);
        titlePaint.setTextSize(titleSize);
        float titleBaseline = pad + titleSize;
        canvas.drawText(month + "월", pad, titleBaseline, titlePaint);
        // today pill at top right ("오늘 1일")
        String mini = (month) + "/" + today;
        labelPaint.setTextSize(Math.min(w * 0.055f, 10.5f * d));
        labelPaint.setColor(0x99FFFFFF);
        labelPaint.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText(mini, w - pad, titleBaseline - titleSize * 0.12f, labelPaint);
        labelPaint.setTextAlign(Paint.Align.CENTER);

        float headerTop = titleBaseline + 8f * d;
        float colW = (w - pad * 2f) / 7f;
        float labelSize = Math.min(colW * 0.52f, 10f * d);
        labelPaint.setTextSize(labelSize);
        for (int c = 0; c < 7; c++) {
            labelPaint.setColor(c == 0 ? 0xCCFF6961 : (c == 6 ? 0xCC64A8FF : 0x8CFFFFFF));
            float cx = pad + colW * (c + 0.5f);
            canvas.drawText(WEEK[c], cx, headerTop + labelSize, labelPaint);
        }

        float gridTop = headerTop + labelSize + 5f * d;
        float rowH = (h - gridTop - pad) / 6f;
        int[] cells = LauncherLogic.calendarMonthCells(year, month);
        float daySize = Math.min(rowH * 0.46f, colW * 0.56f);
        dayPaint.setTextSize(daySize);
        todayText.setTextSize(daySize);
        for (int r = 0; r < 6; r++) {
            for (int c = 0; c < 7; c++) {
                int day = cells[r * 7 + c];
                if (day <= 0) continue;
                float cx = pad + colW * (c + 0.5f);
                float cy = gridTop + rowH * (r + 0.5f);
                if (day == today) {
                    canvas.drawCircle(cx, cy, Math.min(colW, rowH) * 0.42f, todayBg);
                    canvas.drawText(String.valueOf(day), cx, cy + daySize * 0.36f, todayText);
                } else {
                    dayPaint.setColor(c == 0 ? 0xCCFF9A92 : (c == 6 ? 0xCC8FC2FF : 0xD9FFFFFF));
                    canvas.drawText(String.valueOf(day), cx, cy + daySize * 0.36f, dayPaint);
                }
            }
        }
    }
}
