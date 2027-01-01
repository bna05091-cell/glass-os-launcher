package com.yejun.glasslauncher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** Crisp programmatic line icons (24×24 viewport), no bitmap assets needed. */
public final class GlyphView extends View {

    public static final int SEARCH = 1;
    public static final int EDIT = 2;
    public static final int SLIDERS = 3;
    public static final int APPS = 4;
    public static final int CLOSE = 5;
    public static final int WIFI = 6;
    public static final int BLUETOOTH = 7;
    public static final int FLASHLIGHT = 8;
    public static final int AIRPLANE = 9;
    public static final int ROTATE = 10;
    public static final int MOON = 11;
    public static final int SETTINGS = 12;
    public static final int HOME = 13;
    public static final int SUN = 14;
    public static final int VOLUME = 15;
    public static final int CHEVRON_RIGHT = 16;
    public static final int MINUS = 17;
    public static final int CAMERA = 18;
    public static final int LOCK = 19;
    public static final int BATTERY = 20;
    public static final int STORAGE = 21;
    public static final int MEMO = 22;
    public static final int DDAY = 23;
    public static final int CELLULAR = 24;
    public static final int PLAY = 25;
    public static final int PAUSE = 26;
    public static final int NEXT = 27;
    public static final int PREVIOUS = 28;
    public static final int TIMER = 29;
    public static final int CALCULATOR = 30;
    public static final int TODAY = 31;
    public static final int LIBRARY = 32;
    public static final int CALENDAR = 33;
    public static final int CHECK = 34;
    public static final int FOLDER = 35;
    public static final int PLUS = 36;
    public static final int CHEVRON_LEFT = 37;
    public static final int BOLT = 38;
    public static final int WEATHER = 39;
    public static final int ALARM = 40;
    public static final int TRASH = 41;
    public static final int EYE_OFF = 42;
    public static final int INFO = 43;
    public static final int BELL = 44;

    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();
    private int type;
    private int color = 0xFFFFFFFF;

    public GlyphView(Context c) {
        super(c);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        fill.setStyle(Paint.Style.FILL);
        setColor(color);
    }

    public GlyphView(Context c, int type, int color, float sizeDp) {
        this(c);
        this.type = type;
        setColor(color);
        int s = Ui.dp(c, sizeDp);
        setLayoutParams(new android.view.ViewGroup.LayoutParams(s, s));
    }

    public void setGlyph(int type) { this.type = type; invalidate(); }

    public void setColor(int color) {
        this.color = color;
        stroke.setColor(color);
        fill.setColor(color);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        float size = Math.min(w, h);
        float u = size / 24f;
        float sw = Math.max(1.2f * u, size * 0.075f);
        stroke.setStrokeWidth(sw);
        canvas.save();
        canvas.translate((w - size) / 2f, (h - size) / 2f);
        canvas.scale(u, u);
        drawGlyph(canvas, type);
        canvas.restore();
    }

    private void drawGlyph(Canvas c, int t) {
        switch (t) {
            case SEARCH:
                c.drawCircle(10.5f, 10.5f, 6.2f, stroke);
                c.drawLine(15.2f, 15.2f, 20.5f, 20.5f, stroke);
                break;
            case EDIT:
                path.reset();
                path.moveTo(4.2f, 19.8f);
                path.lineTo(5.4f, 15.4f);
                path.lineTo(16.0f, 4.8f);
                path.lineTo(19.2f, 8.0f);
                path.lineTo(8.6f, 18.6f);
                path.close();
                c.drawPath(path, stroke);
                c.drawLine(14.0f, 6.8f, 17.2f, 10.0f, stroke);
                break;
            case SLIDERS:
                c.drawLine(3f, 7f, 21f, 7f, stroke);
                c.drawLine(3f, 12f, 21f, 12f, stroke);
                c.drawLine(3f, 17f, 21f, 17f, stroke);
                c.drawCircle(8f, 7f, 2.1f, fill);
                c.drawCircle(16f, 12f, 2.1f, fill);
                c.drawCircle(11f, 17f, 2.1f, fill);
                break;
            case APPS:
                c.drawRoundRect(new RectF(3.5f, 3.5f, 10.3f, 10.3f), 2.4f, 2.4f, stroke);
                c.drawRoundRect(new RectF(13.7f, 3.5f, 20.5f, 10.3f), 2.4f, 2.4f, stroke);
                c.drawRoundRect(new RectF(3.5f, 13.7f, 10.3f, 20.5f), 2.4f, 2.4f, stroke);
                c.drawRoundRect(new RectF(13.7f, 13.7f, 20.5f, 20.5f), 2.4f, 2.4f, stroke);
                break;
            case CLOSE:
                c.drawLine(5.5f, 5.5f, 18.5f, 18.5f, stroke);
                c.drawLine(18.5f, 5.5f, 5.5f, 18.5f, stroke);
                break;
            case WIFI:
                c.drawCircle(12f, 18.2f, 1.5f, fill);
                rect.set(12f - 3.6f, 18.4f - 3.6f, 12f + 3.6f, 18.4f + 3.6f);
                c.drawArc(rect, 225f, 90f, false, stroke);
                rect.set(12f - 7.2f, 18.4f - 7.2f, 12f + 7.2f, 18.4f + 7.2f);
                c.drawArc(rect, 225f, 90f, false, stroke);
                rect.set(12f - 10.8f, 18.4f - 10.8f, 12f + 10.8f, 18.4f + 10.8f);
                c.drawArc(rect, 225f, 90f, false, stroke);
                break;
            case BLUETOOTH:
                path.reset();
                path.moveTo(7f, 7.4f);
                path.lineTo(17f, 16.6f);
                path.lineTo(12f, 21f);
                path.lineTo(12f, 3f);
                path.lineTo(17f, 7.4f);
                path.lineTo(7f, 16.6f);
                c.drawPath(path, stroke);
                break;
            case FLASHLIGHT:
                path.reset();
                path.moveTo(8f, 3.2f);
                path.lineTo(16f, 3.2f);
                path.lineTo(13.8f, 9.6f);
                path.lineTo(13.8f, 20.6f);
                path.lineTo(10.2f, 20.6f);
                path.lineTo(10.2f, 9.6f);
                path.close();
                c.drawPath(path, stroke);
                c.drawLine(9.4f, 7.2f, 14.6f, 7.2f, stroke);
                break;
            case AIRPLANE:
                path.reset();
                path.moveTo(12f, 2.6f);
                path.lineTo(13.6f, 9.4f);
                path.lineTo(21f, 12.8f);
                path.lineTo(21f, 15f);
                path.lineTo(13.6f, 13.5f);
                path.lineTo(13.2f, 18.4f);
                path.lineTo(15.8f, 20.4f);
                path.lineTo(15.8f, 21.6f);
                path.lineTo(12f, 20.5f);
                path.lineTo(8.2f, 21.6f);
                path.lineTo(8.2f, 20.4f);
                path.lineTo(10.8f, 18.4f);
                path.lineTo(10.4f, 13.5f);
                path.lineTo(3f, 15f);
                path.lineTo(3f, 12.8f);
                path.lineTo(10.4f, 9.4f);
                path.close();
                c.drawPath(path, fill);
                break;
            case ROTATE:
                rect.set(5f, 5f, 19f, 19f);
                c.drawArc(rect, 40f, 280f, false, stroke);
                c.drawLine(4.2f, 12.4f, 6.4f, 8.2f, stroke);
                c.drawLine(6.4f, 8.2f, 10.4f, 9.4f, stroke);
                break;
            case MOON:
                path.reset();
                path.addCircle(12f, 12f, 8f, Path.Direction.CW);
                Path cut = new Path();
                cut.addCircle(15.4f, 9.2f, 6.8f, Path.Direction.CW);
                path.op(cut, Path.Op.DIFFERENCE);
                c.drawPath(path, fill);
                break;
            case SETTINGS:
                c.drawCircle(12f, 12f, 2.6f, stroke);
                c.drawCircle(12f, 12f, 6.2f, stroke);
                for (int i = 0; i < 8; i++) {
                    double a = Math.toRadians(i * 45.0);
                    float x1 = (float) (12 + Math.cos(a) * 6.2), y1 = (float) (12 + Math.sin(a) * 6.2);
                    float x2 = (float) (12 + Math.cos(a) * 9.2), y2 = (float) (12 + Math.sin(a) * 9.2);
                    c.drawLine(x1, y1, x2, y2, stroke);
                }
                break;
            case HOME:
                path.reset();
                path.moveTo(3f, 11.4f);
                path.lineTo(12f, 3.2f);
                path.lineTo(21f, 11.4f);
                c.drawPath(path, stroke);
                path.reset();
                path.moveTo(5.8f, 10f);
                path.lineTo(5.8f, 20.4f);
                path.lineTo(18.2f, 20.4f);
                path.lineTo(18.2f, 10f);
                c.drawPath(path, stroke);
                break;
            case SUN:
                c.drawCircle(12f, 12f, 4.2f, stroke);
                for (int i = 0; i < 8; i++) {
                    double a = Math.toRadians(i * 45.0);
                    c.drawLine((float) (12 + Math.cos(a) * 6.6), (float) (12 + Math.sin(a) * 6.6),
                            (float) (12 + Math.cos(a) * 9.4), (float) (12 + Math.sin(a) * 9.4), stroke);
                }
                break;
            case VOLUME:
                path.reset();
                path.moveTo(3f, 9.2f);
                path.lineTo(7f, 9.2f);
                path.lineTo(12f, 5f);
                path.lineTo(12f, 19f);
                path.lineTo(7f, 14.8f);
                path.lineTo(3f, 14.8f);
                path.close();
                c.drawPath(path, fill);
                rect.set(15f - 5f, 12f - 5f, 15f + 5f, 12f + 5f);
                c.drawArc(rect, -45f, 90f, false, stroke);
                rect.set(15f - 8.4f, 12f - 8.4f, 15f + 8.4f, 12f + 8.4f);
                c.drawArc(rect, -45f, 90f, false, stroke);
                break;
            case CHEVRON_RIGHT:
                path.reset();
                path.moveTo(9f, 4.5f);
                path.lineTo(16.5f, 12f);
                path.lineTo(9f, 19.5f);
                c.drawPath(path, stroke);
                break;
            case MINUS:
                stroke.setStrokeWidth(stroke.getStrokeWidth() * 1.25f);
                c.drawLine(5f, 12f, 19f, 12f, stroke);
                break;
            case CAMERA:
                c.drawRoundRect(new RectF(3f, 7f, 21f, 19.4f), 3.6f, 3.6f, stroke);
                c.drawCircle(12f, 13.2f, 3.6f, stroke);
                path.reset();
                path.moveTo(8.4f, 7f);
                path.lineTo(9.8f, 4.8f);
                path.lineTo(14.2f, 4.8f);
                path.lineTo(15.6f, 7f);
                c.drawPath(path, stroke);
                break;
            case LOCK:
                c.drawRoundRect(new RectF(5f, 11f, 19f, 20.4f), 3.2f, 3.2f, stroke);
                rect.set(8f, 3.4f, 16f, 12.4f);
                c.drawArc(rect, 180f, 180f, false, stroke);
                c.drawLine(8f, 8.4f, 8f, 11f, stroke);
                c.drawLine(16f, 8.4f, 16f, 11f, stroke);
                break;
            case BATTERY:
                c.drawRoundRect(new RectF(2.6f, 7.4f, 19.4f, 16.6f), 3f, 3f, stroke);
                c.drawLine(21.4f, 10.4f, 21.4f, 13.6f, stroke);
                c.drawRoundRect(new RectF(5f, 9.4f, 14f, 14.6f), 1.4f, 1.4f, fill);
                break;
            case STORAGE:
                c.drawRoundRect(new RectF(3f, 4.4f, 21f, 9.4f), 2.2f, 2.2f, stroke);
                c.drawRoundRect(new RectF(3f, 11.2f, 21f, 16.2f), 2.2f, 2.2f, stroke);
                c.drawCircle(6.6f, 6.9f, 1.1f, fill);
                c.drawCircle(6.6f, 13.7f, 1.1f, fill);
                c.drawLine(11f, 6.9f, 18f, 6.9f, stroke);
                c.drawLine(11f, 13.7f, 18f, 13.7f, stroke);
                break;
            case MEMO:
                c.drawRoundRect(new RectF(4.4f, 3.2f, 19.6f, 20.8f), 3f, 3f, stroke);
                c.drawLine(8f, 8.4f, 16f, 8.4f, stroke);
                c.drawLine(8f, 12.4f, 16f, 12.4f, stroke);
                c.drawLine(8f, 16.4f, 13f, 16.4f, stroke);
                break;
            case DDAY:
                c.drawRoundRect(new RectF(3.4f, 5f, 20.6f, 20.6f), 3.4f, 3.4f, stroke);
                c.drawLine(3.4f, 9.8f, 20.6f, 9.8f, stroke);
                c.drawLine(8f, 3f, 8f, 6.6f, stroke);
                c.drawLine(16f, 3f, 16f, 6.6f, stroke);
                c.drawCircle(12f, 15.2f, 1.5f, fill);
                break;
            case CELLULAR:
                c.drawRoundRect(new RectF(4f, 14f, 7.2f, 20f), 1.2f, 1.2f, fill);
                c.drawRoundRect(new RectF(9.2f, 10.5f, 12.4f, 20f), 1.2f, 1.2f, fill);
                c.drawRoundRect(new RectF(14.4f, 7f, 17.6f, 20f), 1.2f, 1.2f, fill);
                c.drawRoundRect(new RectF(19.6f, 3.5f, 22.8f, 20f), 1.2f, 1.2f, fill);
                break;
            case PLAY:
                path.reset();
                path.moveTo(7.5f, 4.5f);
                path.lineTo(19.5f, 12f);
                path.lineTo(7.5f, 19.5f);
                path.close();
                c.drawPath(path, fill);
                break;
            case PAUSE:
                c.drawRoundRect(new RectF(6.5f, 4.5f, 10.2f, 19.5f), 1.2f, 1.2f, fill);
                c.drawRoundRect(new RectF(13.8f, 4.5f, 17.5f, 19.5f), 1.2f, 1.2f, fill);
                break;
            case NEXT:
                path.reset();
                path.moveTo(5.5f, 5.5f);
                path.lineTo(14f, 12f);
                path.lineTo(5.5f, 18.5f);
                path.close();
                c.drawPath(path, fill);
                path.reset();
                path.moveTo(13.5f, 5.5f);
                path.lineTo(22f, 12f);
                path.lineTo(13.5f, 18.5f);
                path.close();
                c.drawPath(path, fill);
                break;
            case PREVIOUS:
                path.reset();
                path.moveTo(18.5f, 5.5f);
                path.lineTo(10f, 12f);
                path.lineTo(18.5f, 18.5f);
                path.close();
                c.drawPath(path, fill);
                path.reset();
                path.moveTo(10.5f, 5.5f);
                path.lineTo(2f, 12f);
                path.lineTo(10.5f, 18.5f);
                path.close();
                c.drawPath(path, fill);
                break;
            case TIMER:
                c.drawCircle(12f, 13.6f, 7.4f, stroke);
                c.drawLine(12f, 13.6f, 12f, 9.2f, stroke);
                c.drawLine(12f, 13.6f, 15f, 15.4f, stroke);
                c.drawLine(9.4f, 3.6f, 14.6f, 3.6f, stroke);
                c.drawLine(12f, 3.6f, 12f, 6.2f, stroke);
                break;
            case CALCULATOR:
                c.drawRoundRect(new RectF(5f, 2.8f, 19f, 21.2f), 3.4f, 3.4f, stroke);
                c.drawRoundRect(new RectF(8f, 5.6f, 16f, 9.4f), 1.2f, 1.2f, fill);
                c.drawCircle(9f, 13.2f, 1.25f, fill);
                c.drawCircle(12f, 13.2f, 1.25f, fill);
                c.drawCircle(15f, 13.2f, 1.25f, fill);
                c.drawCircle(9f, 17.4f, 1.25f, fill);
                c.drawCircle(12f, 17.4f, 1.25f, fill);
                c.drawCircle(15f, 17.4f, 1.25f, fill);
                break;
            case TODAY:
                // widget grid glyph: one large tile + two small (Today View indicator)
                c.drawRoundRect(new RectF(3.5f, 3.5f, 12.2f, 20.5f), 3.0f, 3.0f, stroke);
                c.drawRoundRect(new RectF(14.5f, 3.5f, 20.5f, 10.5f), 2.4f, 2.4f, stroke);
                c.drawRoundRect(new RectF(14.5f, 12.8f, 20.5f, 20.5f), 2.4f, 2.4f, stroke);
                break;
            case LIBRARY:
                c.drawRoundRect(new RectF(3.5f, 3.5f, 10.2f, 10.2f), 2.4f, 2.4f, fill);
                c.drawRoundRect(new RectF(13.8f, 3.5f, 20.5f, 10.2f), 2.4f, 2.4f, fill);
                c.drawRoundRect(new RectF(3.5f, 13.8f, 10.2f, 20.5f), 2.4f, 2.4f, fill);
                c.drawRoundRect(new RectF(13.8f, 13.8f, 20.5f, 20.5f), 2.4f, 2.4f, fill);
                break;
            case CALENDAR:
                c.drawRoundRect(new RectF(3.4f, 5f, 20.6f, 20.6f), 3.4f, 3.4f, stroke);
                c.drawLine(3.4f, 9.8f, 20.6f, 9.8f, stroke);
                c.drawLine(8f, 3f, 8f, 6.6f, stroke);
                c.drawLine(16f, 3f, 16f, 6.6f, stroke);
                break;
            case CHECK:
                path.reset();
                path.moveTo(5f, 12.5f);
                path.lineTo(10f, 17.5f);
                path.lineTo(19.5f, 7f);
                c.drawPath(path, stroke);
                break;
            case FOLDER:
                path.reset();
                path.moveTo(3.2f, 7.2f);
                path.lineTo(9.4f, 7.2f);
                path.lineTo(11.4f, 9.4f);
                path.lineTo(20.8f, 9.4f);
                path.lineTo(20.8f, 19.2f);
                path.lineTo(3.2f, 19.2f);
                path.close();
                c.drawPath(path, stroke);
                break;
            case PLUS:
                c.drawLine(12f, 5f, 12f, 19f, stroke);
                c.drawLine(5f, 12f, 19f, 12f, stroke);
                break;
            case CHEVRON_LEFT:
                path.reset();
                path.moveTo(15f, 4.5f);
                path.lineTo(7.5f, 12f);
                path.lineTo(15f, 19.5f);
                c.drawPath(path, stroke);
                break;
            case BOLT:
                path.reset();
                path.moveTo(13.2f, 2.6f);
                path.lineTo(5.4f, 13.4f);
                path.lineTo(11.2f, 13.4f);
                path.lineTo(10.2f, 21.4f);
                path.lineTo(18.6f, 10.2f);
                path.lineTo(12.6f, 10.2f);
                path.close();
                c.drawPath(path, fill);
                break;
            case WEATHER:
                c.drawCircle(9f, 9f, 3.6f, stroke);
                for (int i = 0; i < 8; i++) {
                    double a = Math.toRadians(i * 45.0);
                    c.drawLine((float) (9 + Math.cos(a) * 5.4), (float) (9 + Math.sin(a) * 5.4),
                            (float) (9 + Math.cos(a) * 7.2), (float) (9 + Math.sin(a) * 7.2), stroke);
                }
                path.reset();
                path.addRoundRect(new RectF(9f, 13.4f, 21f, 19.6f), 3.1f, 3.1f, Path.Direction.CW);
                c.drawPath(path, fill);
                break;
            case ALARM:
                c.drawCircle(12f, 13f, 7f, stroke);
                c.drawLine(12f, 13f, 12f, 9f, stroke);
                c.drawLine(12f, 13f, 14.6f, 14.8f, stroke);
                c.drawLine(4.4f, 5.2f, 8f, 3f, stroke);
                c.drawLine(19.6f, 5.2f, 16f, 3f, stroke);
                break;
            case TRASH:
                c.drawLine(4.5f, 7f, 19.5f, 7f, stroke);
                path.reset();
                path.moveTo(9.4f, 7f);
                path.lineTo(9.4f, 5.2f);
                path.lineTo(14.6f, 5.2f);
                path.lineTo(14.6f, 7f);
                c.drawPath(path, stroke);
                path.reset();
                path.moveTo(6.4f, 7.2f);
                path.lineTo(7.3f, 19.4f);
                path.lineTo(16.7f, 19.4f);
                path.lineTo(17.6f, 7.2f);
                c.drawPath(path, stroke);
                c.drawLine(10.2f, 10.4f, 10.2f, 17f, stroke);
                c.drawLine(13.8f, 10.4f, 13.8f, 17f, stroke);
                break;
            case EYE_OFF:
                path.reset();
                path.moveTo(2.6f, 12f);
                path.cubicTo(5.6f, 7.4f, 8.8f, 5.6f, 12f, 5.6f);
                path.cubicTo(15.2f, 5.6f, 18.4f, 7.4f, 21.4f, 12f);
                path.cubicTo(18.4f, 16.6f, 15.2f, 18.4f, 12f, 18.4f);
                path.cubicTo(8.8f, 18.4f, 5.6f, 16.6f, 2.6f, 12f);
                c.drawPath(path, stroke);
                c.drawCircle(12f, 12f, 2.6f, stroke);
                c.drawLine(4.4f, 4.4f, 19.6f, 19.6f, stroke);
                break;
            case INFO:
                c.drawCircle(12f, 12f, 8.6f, stroke);
                c.drawCircle(12f, 8.1f, 1.25f, fill);
                c.drawLine(12f, 11.2f, 12f, 16.8f, stroke);
                break;
            case BELL:
                // Notification bell: domed body + flared rim + clapper (was wrongly a crescent moon).
                path.reset();
                path.moveTo(5.4f, 17.4f);
                path.lineTo(7.3f, 15.5f);
                path.lineTo(7.3f, 11.4f);
                path.cubicTo(7.3f, 8.3f, 9.4f, 6.2f, 12f, 6.2f);
                path.cubicTo(14.6f, 6.2f, 16.7f, 8.3f, 16.7f, 11.4f);
                path.lineTo(16.7f, 15.5f);
                path.lineTo(18.6f, 17.4f);
                path.close();
                c.drawPath(path, stroke);
                c.drawLine(12f, 6.2f, 12f, 3.6f, stroke);
                rect.set(10.3f, 15.8f, 13.7f, 19.2f);
                c.drawArc(rect, 0f, 180f, false, stroke);
                break;
            default:
                c.drawCircle(12f, 12f, 6f, stroke);
        }
    }
}
