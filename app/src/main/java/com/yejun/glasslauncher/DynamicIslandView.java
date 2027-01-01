package com.yejun.glasslauncher;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.animation.OvershootInterpolator;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Calendar;

/**
 * iOS Dynamic Island style pill (always in-flow so it can never overlap the toolbar):
 * - compact: black glass capsule with date + battery percentage
 * - charging: green bolt + "충전 중" + animated green battery ring with percentage
 * - tap: springs open into a panel with a battery ring, music controls (prev / play-pause / next)
 *   and quick actions (Spotlight search, Control Center, edit)
 */
public final class DynamicIslandView extends FrameLayout {

    private final MainActivity host;
    private final LinearLayout compactRow;
    private final TextView dateText;
    private final TextView batteryText;
    private final GlyphView batteryGlyph;
    private final View ringHolder;
    private final RingView chargeRing;
    private final TextView chargeText;
    private final TextView chargeSub;

    // compact now-playing row
    private LinearLayout mediaRow;
    private ImageView mediaArt;
    private TextView mediaArtFallback;
    private TextView mediaTitle;
    private final View[] waveBars = new View[4];
    private boolean mediaPlaying = false;
    private boolean mediaWaveOn = false;
    private int waveTick = 0;
    private final Handler waveHandler = new Handler(Looper.getMainLooper());
    private final Runnable waveRun;

    // expanded panel now-playing refs
    private TextView expMediaTitle, expMediaArtist;
    private ImageView expMediaArt;
    private TextView expMediaArtFallback;
    private GlyphView expMediaPlayGlyph;

    private boolean charging = false;
    private int pct = 100;

    public DynamicIslandView(MainActivity host) {
        super(host);
        this.host = host;
        setBackground(Ui.roundRect(0xF5070709, Math.max(1, Ui.dp(host, 0.5f)), 0x33FFFFFF, Ui.dpf(host, 16f)));
        setPadding(Ui.dp(host, 12f), 0, Ui.dp(host, 12f), 0);
        setClipToOutline(false);

        // ---- compact row ----
        compactRow = new LinearLayout(host);
        compactRow.setOrientation(LinearLayout.HORIZONTAL);
        compactRow.setGravity(Gravity.CENTER_VERTICAL);
        dateText = Ui.text(host, "", 11.5f, 0xFFFFFFFF, Ui.TF_MED);
        compactRow.addView(dateText, new LinearLayout.LayoutParams(0, -2, 1f));
        batteryGlyph = new GlyphView(host, GlyphView.BATTERY, 0xFFFFFFFF, 14f);
        compactRow.addView(batteryGlyph);
        batteryText = Ui.text(host, "--%", 11.5f, 0xE6FFFFFF, Ui.TF_MED);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-2, -2);
        blp.leftMargin = Ui.dp(host, 4f);
        compactRow.addView(batteryText, blp);
        addView(compactRow, new LayoutParams(-1, -1));

        // ---- charging content (shown instead of the compact row) ----
        LinearLayout chargeRow = new LinearLayout(host);
        chargeRow.setOrientation(LinearLayout.HORIZONTAL);
        chargeRow.setGravity(Gravity.CENTER_VERTICAL);
        GlyphView bolt = new GlyphView(host, GlyphView.BOLT, Ui.SYSTEM_GREEN, 13f);
        chargeRow.addView(bolt);
        LinearLayout chargeCols = new LinearLayout(host);
        chargeCols.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams cclp = new LinearLayout.LayoutParams(0, -2, 1f);
        cclp.leftMargin = Ui.dp(host, 6f);
        chargeText = Ui.text(host, "충전 중", 11.5f, 0xFFFFFFFF, Ui.TF_MED);
        chargeSub = Ui.text(host, "배터리 충전 중", 9.5f, 0x99FFFFFF, Ui.TF_REG);
        chargeCols.addView(chargeText);
        chargeCols.addView(chargeSub);
        chargeRow.addView(chargeCols, cclp);

        FrameLayout ringWrap = new FrameLayout(host);
        chargeRing = new RingView(host);
        ringWrap.addView(chargeRing, new FrameLayout.LayoutParams(-1, -1));
        chargeText.setTag(ringWrap);
        TextView ringLabel = Ui.text(host, "100", 8.5f, 0xFFFFFFFF, Ui.TF_BOLD);
        ringLabel.setGravity(Gravity.CENTER);
        ringLabel.setTag("ringLabel");
        ringWrap.addView(ringLabel, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        chargeRow.addView(ringWrap, new LinearLayout.LayoutParams(Ui.dp(host, 26f), Ui.dp(host, 26f)));
        ringHolder = ringWrap;

        chargeRow.setVisibility(View.GONE);
        addView(chargeRow, new LayoutParams(-1, -1));
        chargeRow.setTag("chargeRow");

        // ---- now-playing compact row (thumbnail + animated colour waveform + title) ----
        mediaRow = new LinearLayout(host);
        mediaRow.setOrientation(LinearLayout.HORIZONTAL);
        mediaRow.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout artWrap = new FrameLayout(host);
        artWrap.setBackground(Ui.roundRect(0x2EFFFFFF, 0, 0, Ui.dpf(host, 6f)));
        artWrap.setClipToOutline(true);
        mediaArt = new ImageView(host);
        mediaArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        artWrap.addView(mediaArt, new LayoutParams(-1, -1));
        mediaArtFallback = Ui.text(host, "♪", 11f, 0xE6FFFFFF, Ui.TF_BOLD);
        mediaArtFallback.setGravity(Gravity.CENTER);
        artWrap.addView(mediaArtFallback, new LayoutParams(-1, -1));
        mediaRow.addView(artWrap, new LinearLayout.LayoutParams(Ui.dp(host, 22f), Ui.dp(host, 22f)));

        LinearLayout wave = new LinearLayout(host);
        wave.setOrientation(LinearLayout.HORIZONTAL);
        wave.setGravity(Gravity.CENTER_VERTICAL);
        wave.setPadding(Ui.dp(host, 5f), 0, Ui.dp(host, 5f), 0);
        int mAccent = ThemePresets.accent(host.shownConfig() != null ? host.shownConfig().accent : 0);
        for (int i = 0; i < waveBars.length; i++) {
            View bar = new View(host);
            bar.setBackground(Ui.roundRect(mAccent, 0, 0, Ui.dpf(host, 1.5f)));
            LinearLayout.LayoutParams wblp = new LinearLayout.LayoutParams(Ui.dp(host, 3f), Ui.dp(host, 5f));
            wblp.leftMargin = i == 0 ? 0 : Ui.dp(host, 2f);
            wave.addView(bar, wblp);
            waveBars[i] = bar;
        }
        mediaRow.addView(wave, new LinearLayout.LayoutParams(-2, -1));
        mediaTitle = Ui.text(host, "", 11.5f, 0xFFFFFFFF, Ui.TF_MED);
        mediaTitle.setSingleLine(true);
        mediaTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams mtlp = new LinearLayout.LayoutParams(0, -2, 1f);
        mtlp.leftMargin = Ui.dp(host, 3f);
        mediaRow.addView(mediaTitle, mtlp);
        mediaRow.setVisibility(View.GONE);
        addView(mediaRow, new LayoutParams(-1, -1));
        mediaRow.setTag("mediaRow");

        setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Ui.haptic(v, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                expand();
            }
        });
        Ui.pressable(this, 0.95f);
        waveRun = new Runnable() {
            @Override public void run() {
                if (!mediaWaveOn) return;
                waveTick++;
                for (int i = 0; i < waveBars.length; i++) {
                    View v = waveBars[i];
                    if (v == null) continue;
                    try {
                        float phase = waveTick * 0.85f + i * 1.35f;
                        float hDp = mediaPlaying ? (5f + 11f * Math.abs((float) Math.sin(phase))) : 4f;
                        ViewGroup.LayoutParams lp = v.getLayoutParams();
                        lp.height = Ui.dp(host, hDp);
                        v.setLayoutParams(lp);
                    } catch (Throwable ignored) { }
                }
                waveHandler.postDelayed(this, 90);
            }
        };
        update();
    }

    public void update() {
        try {
            Calendar c = Calendar.getInstance();
            dateText.setText((c.get(Calendar.MONTH) + 1) + "월 " + c.get(Calendar.DAY_OF_MONTH) + "일");
        } catch (Throwable ignored) { }
    }

    @Override
    protected void onDetachedFromWindow() {
        stopWave();
        super.onDetachedFromWindow();
    }

    /** Polls the active media session and updates the compact row + expanded panel. */
    public void updateMediaState() {
        try {
            MediaMonitor.Snapshot s = MediaMonitor.current(host);
            boolean has = s != null && s.hasText();
            if (has) {
                mediaTitle.setText(s.title);
                mediaPlaying = s.playing;
                if (mediaArt != null) {
                    if (s.art != null) {
                        mediaArt.setImageBitmap(s.art);
                        mediaArt.setVisibility(View.VISIBLE);
                        if (mediaArtFallback != null) mediaArtFallback.setVisibility(View.GONE);
                    } else {
                        mediaArt.setImageDrawable(null);
                        mediaArt.setVisibility(View.GONE);
                        if (mediaArtFallback != null) mediaArtFallback.setVisibility(View.VISIBLE);
                    }
                }
            } else {
                mediaTitle.setText("");
                mediaPlaying = false;
            }
            applyIslandMode();
            refreshExpandedMedia(s);
        } catch (Throwable ignored) { }
    }

    private void applyIslandMode() {
        try {
            View chargeRow = findViewWithTag("chargeRow");
            boolean hasMedia = mediaTitle != null && mediaTitle.getText() != null && mediaTitle.getText().length() > 0;
            boolean showMedia = hasMedia && !charging;
            if (mediaRow != null) mediaRow.setVisibility(showMedia ? View.VISIBLE : View.GONE);
            if (chargeRow != null) chargeRow.setVisibility(charging ? View.VISIBLE : View.GONE);
            if (compactRow != null) compactRow.setVisibility(!charging && !showMedia ? View.VISIBLE : View.GONE);
            if (showMedia) startWave(); else stopWave();
        } catch (Throwable ignored) { }
    }

    private void startWave() {
        if (mediaWaveOn) return;
        mediaWaveOn = true;
        waveHandler.post(waveRun);
    }

    private void stopWave() {
        mediaWaveOn = false;
        try { waveHandler.removeCallbacks(waveRun); } catch (Throwable ignored) { }
    }

    private void refreshExpandedMedia(MediaMonitor.Snapshot s) {
        try {
            if (expMediaTitle == null || !expMediaTitle.isAttachedToWindow()) return;
            boolean has = s != null && s.hasText();
            expMediaTitle.setText(has ? s.title : "재생 중인 음악 없음");
            expMediaArtist.setText(has ? (s.artist.isEmpty() ? "미디어 세션 연결됨" : s.artist) : "음악 앱에서 재생을 시작해 보세요");
            if (expMediaPlayGlyph != null) expMediaPlayGlyph.setGlyph(has && s.playing ? GlyphView.PAUSE : GlyphView.PLAY);
            if (expMediaArt != null) {
                if (has && s.art != null) {
                    expMediaArt.setImageBitmap(s.art);
                    expMediaArt.setVisibility(View.VISIBLE);
                    if (expMediaArtFallback != null) expMediaArtFallback.setVisibility(View.GONE);
                } else {
                    expMediaArt.setImageDrawable(null);
                    expMediaArt.setVisibility(View.GONE);
                    if (expMediaArtFallback != null) expMediaArtFallback.setVisibility(View.VISIBLE);
                }
            }
        } catch (Throwable ignored) { }
    }

    public void updateBattery(int pct, boolean charging, boolean full) {
        try {
            this.pct = Math.max(0, Math.min(100, pct));
            this.charging = charging || full;
            batteryText.setText(this.pct + "%");
            batteryGlyph.setColor(Ui.SYSTEM_GREEN);
            chargeRing.setProgress(this.pct, Ui.SYSTEM_GREEN);
            chargeText.setText(full ? "충전 완료" : "충전 중");
            chargeSub.setText(this.pct + "% · 배터리");
            ViewGroup ringWrap = (ViewGroup) chargeText.getTag();
            if (ringWrap != null && ringWrap.getChildCount() > 1) {
                View lbl = ringWrap.getChildAt(1);
                if (lbl instanceof TextView) ((TextView) lbl).setText(String.valueOf(this.pct));
            }
            View chargeRow = findViewWithTag("chargeRow");
            if (chargeRow != null) chargeRow.setVisibility(this.charging ? View.VISIBLE : View.GONE);
            applyIslandMode();
        } catch (Throwable ignored) { }
    }

    private void expand() {
        try {
            // v1.1.4: a fast double-tap used to push two identical panels on the overlay stack.
            if (host.hasOverlay()) return;
            final FrameLayout ov = new FrameLayout(host);
            View dim = new View(host);
            dim.setBackgroundColor(0x66000000);
            dim.setAlpha(0f);
            ov.addView(dim, new LayoutParams(-1, -1));
            dim.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { host.closeOverlay(ov); }
            });

            GlassView panel = new GlassView(host);
            host.glassify(panel, 8f);
            panel.setPadding(Ui.dp(host, 18f), Ui.dp(host, 16f), Ui.dp(host, 18f), Ui.dp(host, 16f));
            LinearLayout col = new LinearLayout(host);
            col.setOrientation(LinearLayout.VERTICAL);
            panel.addView(col, new LayoutParams(-1, -2));

            // top: battery ring + percentage + date
            LinearLayout topRow = new LinearLayout(host);
            topRow.setOrientation(LinearLayout.HORIZONTAL);
            topRow.setGravity(Gravity.CENTER_VERTICAL);
            FrameLayout ringWrap = new FrameLayout(host);
            RingView ring = new RingView(host);
            ringWrap.addView(ring, new FrameLayout.LayoutParams(-1, -1));
            TextView ringPct = Ui.text(host, pct + "%", 12.5f, 0xFFFFFFFF, Ui.TF_BOLD);
            ringPct.setGravity(Gravity.CENTER);
            ringWrap.addView(ringPct, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
            ring.setProgress(pct, charging ? Ui.SYSTEM_GREEN : ThemePresets.accent(host.shownConfig().accent));
            topRow.addView(ringWrap, new LinearLayout.LayoutParams(Ui.dp(host, 58f), Ui.dp(host, 58f)));
            LinearLayout texts = new LinearLayout(host);
            texts.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, -2, 1f);
            tlp.leftMargin = Ui.dp(host, 12f);
            Calendar c = Calendar.getInstance();
            TextView d = Ui.text(host, LauncherLogic.formatDateKorean(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH)), 12.5f, 0xCCFFFFFF, Ui.TF_MED);
            TextView st = Ui.text(host, charging ? (pct >= 100 ? "충전 완료" : "충전 중") : "배터리 " + pct + "%", 15f, 0xFFFFFFFF, Ui.TF_MED);
            texts.addView(d);
            texts.addView(st);
            topRow.addView(texts, tlp);
            col.addView(topRow, new LinearLayout.LayoutParams(-1, -2));

            // now-playing card: album art + title/artist + real media session controls
            LinearLayout mediaCard = new LinearLayout(host);
            mediaCard.setOrientation(LinearLayout.VERTICAL);
            mediaCard.setBackground(Ui.roundRect(0x1FFFFFFF, Math.max(1, Ui.dp(host, 0.5f)), UIKit_Hairline(), Ui.dpf(host, 18f)));
            mediaCard.setPadding(Ui.dp(host, 12f), Ui.dp(host, 10f), Ui.dp(host, 12f), Ui.dp(host, 10f));
            LinearLayout mTop = new LinearLayout(host);
            mTop.setOrientation(LinearLayout.HORIZONTAL);
            mTop.setGravity(Gravity.CENTER_VERTICAL);
            FrameLayout expArtWrap = new FrameLayout(host);
            expArtWrap.setBackground(Ui.roundRect(0x2EFFFFFF, 0, 0, Ui.dpf(host, 12f)));
            expArtWrap.setClipToOutline(true);
            expMediaArt = new ImageView(host);
            expMediaArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
            expArtWrap.addView(expMediaArt, new LayoutParams(-1, -1));
            expMediaArtFallback = Ui.text(host, "♪", 20f, 0xE6FFFFFF, Ui.TF_BOLD);
            expMediaArtFallback.setGravity(Gravity.CENTER);
            expArtWrap.addView(expMediaArtFallback, new LayoutParams(-1, -1));
            mTop.addView(expArtWrap, new LinearLayout.LayoutParams(Ui.dp(host, 46f), Ui.dp(host, 46f)));
            LinearLayout mTexts = new LinearLayout(host);
            mTexts.setOrientation(LinearLayout.VERTICAL);
            expMediaTitle = Ui.text(host, "재생 중인 음악 없음", 13.5f, 0xFFFFFFFF, Ui.TF_MED);
            expMediaTitle.setSingleLine(true);
            expMediaTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
            expMediaArtist = Ui.text(host, "음악 앱에서 재생을 시작해 보세요", 11f, 0x99FFFFFF, Ui.TF_REG);
            expMediaArtist.setSingleLine(true);
            expMediaArtist.setEllipsize(android.text.TextUtils.TruncateAt.END);
            mTexts.addView(expMediaTitle);
            mTexts.addView(expMediaArtist);
            LinearLayout.LayoutParams mtlp = new LinearLayout.LayoutParams(0, -2, 1f);
            mtlp.leftMargin = Ui.dp(host, 10f);
            mTop.addView(mTexts, mtlp);
            mediaCard.addView(mTop, new LinearLayout.LayoutParams(-1, -2));

            LinearLayout controls = new LinearLayout(host);
            controls.setOrientation(LinearLayout.HORIZONTAL);
            controls.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
            clp.topMargin = Ui.dp(host, 8f);
            controls.addView(mediaBtn(GlyphView.PREVIOUS, new Runnable() {
                @Override public void run() { MediaMonitor.control(host, 0); }
            }), new LinearLayout.LayoutParams(Ui.dp(host, 40f), Ui.dp(host, 34f)));
            FrameLayout playBtn = new FrameLayout(host);
            playBtn.setBackground(Ui.ripple(Ui.oval(0x33FFFFFF, Math.max(1, Ui.dp(host, 0.5f)), UIKit_Hairline()), 0x33FFFFFF));
            expMediaPlayGlyph = new GlyphView(host, GlyphView.PLAY, 0xFFFFFFFF, 19f);
            playBtn.addView(expMediaPlayGlyph, new LayoutParams(Ui.dp(host, 19f), Ui.dp(host, 19f), Gravity.CENTER));
            playBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Ui.haptic(v, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                    MediaMonitor.control(host, 1);
                    refreshExpandedMedia(MediaMonitor.current(host));
                }
            });
            Ui.pressable(playBtn, 0.9f);
            LinearLayout.LayoutParams plpp = new LinearLayout.LayoutParams(Ui.dp(host, 40f), Ui.dp(host, 34f));
            plpp.leftMargin = Ui.dp(host, 12f);
            plpp.rightMargin = Ui.dp(host, 12f);
            controls.addView(playBtn, plpp);
            controls.addView(mediaBtn(GlyphView.NEXT, new Runnable() {
                @Override public void run() { MediaMonitor.control(host, 2); }
            }), new LinearLayout.LayoutParams(Ui.dp(host, 40f), Ui.dp(host, 34f)));
            mediaCard.addView(controls, clp);
            LinearLayout.LayoutParams mclp = new LinearLayout.LayoutParams(-1, -2);
            mclp.topMargin = Ui.dp(host, 12f);
            col.addView(mediaCard, mclp);
            refreshExpandedMedia(MediaMonitor.current(host));

            // quick actions: search / control center / edit
            LinearLayout row = new LinearLayout(host);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
            rlp.topMargin = Ui.dp(host, 4f);
            row.addView(islandButton("검색", GlyphView.SEARCH, new Runnable() {
                @Override public void run() {
                    host.closeOverlay(ov);
                    host.postDelayed(new Runnable() { @Override public void run() { host.openSpotlight(); } }, 150);
                }
            }), weighted(8));
            row.addView(islandButton("제어 센터", GlyphView.SLIDERS, new Runnable() {
                @Override public void run() {
                    host.closeOverlay(ov);
                    host.postDelayed(new Runnable() { @Override public void run() { host.openControlCenter(); } }, 150);
                }
            }), weighted(8));
            row.addView(islandButton("편집", GlyphView.EDIT, new Runnable() {
                @Override public void run() {
                    host.closeOverlay(ov);
                    host.postDelayed(new Runnable() { @Override public void run() { host.openEditSheet(); } }, 150);
                }
            }), weighted(0));
            col.addView(row, rlp);

            int width = Math.min(Ui.dp(host, 330f), host.getResources().getDisplayMetrics().widthPixels - Ui.dp(host, 28f));
            FrameLayout.LayoutParams lp = new LayoutParams(width, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            lp.topMargin = host.insetTop() + Ui.dp(host, 8f);
            ov.addView(panel, lp);
            host.pushOverlay(ov);
            dim.animate().alpha(1f).setDuration(200).start();
            panel.setPivotX(width / 2f);
            panel.setPivotY(0f);
            panel.setScaleX(0.42f);
            panel.setScaleY(0.22f);
            panel.setAlpha(0.2f);
            panel.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(520)
                    .setInterpolator(new OvershootInterpolator(0.95f)).withLayer().start();
            Ui.withHardwareLayer(panel, 580);
        } catch (Throwable t) {
            CrashReporter.record(host, "island.expand", t);
        }
    }

    private void sendMediaKey(int keyCode) {
        try {
            android.media.AudioManager am = (android.media.AudioManager) host.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return;
            am.dispatchMediaKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, keyCode));
            am.dispatchMediaKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, keyCode));
        } catch (Throwable ignored) { }
    }

    private View mediaBtn(int glyph, final Runnable action) {
        FrameLayout holder = new FrameLayout(host);
        holder.setBackground(Ui.ripple(Ui.oval(0x22FFFFFF, Math.max(1, Ui.dp(host, 0.5f)), UIKit_Hairline()), 0x33FFFFFF));
        holder.addView(new GlyphView(host, glyph, 0xFFFFFFFF, 16f), new LayoutParams(Ui.dp(host, 16f), Ui.dp(host, 16f), Gravity.CENTER));
        holder.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Ui.haptic(v, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                action.run();
            }
        });
        Ui.pressable(holder, 0.9f);
        return holder;
    }

    private static int UIKit_Hairline() { return 0x26FFFFFF; }

    private LinearLayout.LayoutParams weighted(int rightMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
        lp.rightMargin = Ui.dp(host, rightMargin);
        return lp;
    }

    private View islandButton(String label, int glyph, final Runnable action) {
        LinearLayout cell = new LinearLayout(host);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER);
        cell.setBackground(Ui.ripple(Ui.roundRect(0x1FFFFFFF, Math.max(1, Ui.dp(host, 0.5f)), UIKit_Hairline(), Ui.dpf(host, 16f)), 0x33FFFFFF));
        cell.setPadding(Ui.dp(host, 8f), Ui.dp(host, 10f), Ui.dp(host, 8f), Ui.dp(host, 9f));
        cell.addView(new GlyphView(host, glyph, 0xFFFFFFFF, 19f));
        TextView t = Ui.text(host, label, 10.5f, 0xE6FFFFFF, Ui.TF_MED);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.topMargin = Ui.dp(host, 5f);
        cell.addView(t, lp);
        cell.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Ui.haptic(v, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                action.run();
            }
        });
        Ui.pressable(cell, 0.93f);
        return cell;
    }
}
