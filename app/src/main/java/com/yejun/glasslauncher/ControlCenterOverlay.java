package com.yejun.glasslauncher;

import android.Manifest;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.net.Uri;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** iOS-style Control Center: glass tiles, tall capsule sliders, lock-screen & permission controls. */
public final class ControlCenterOverlay extends FrameLayout {

    private final MainActivity host;
    private final List<View> stagger = new ArrayList<>();

    private CapsuleSliderView brightnessSlider, volumeSlider;
    private AudioManager audioManager;
    private int volMax = 15;
    private int lastBrightness = 50;

    private Tile flashlightTile, rotateTile, dndTile;
    private TextView lockStatusBadge;
    private TextView lockServiceBtnText;
    private TextView overlayBtnText;
    private TextView brightnessValue;

    private CameraManager cameraManager;
    private String torchId = null;
    private boolean torchOn = false;

    public ControlCenterOverlay(MainActivity host) {
        super(host);
        this.host = host;
        build();
    }

    private void build() {
        View dim = new View(host);
        dim.setBackgroundColor(0x8C000000);
        dim.setAlpha(0f);
        addView(dim, new LayoutParams(-1, -1));
        dim.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { close(); }
        });

        ScrollView sv = new ScrollView(host);
        scrollView = sv;
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sv.setClipToPadding(false);
        LinearLayout col = new LinearLayout(host);
        col.setOrientation(LinearLayout.VERTICAL);
        int side = Ui.dp(host, 12f);
        col.setPadding(side, host.insetTop() + Ui.dp(host, 12f), side, host.insetBottom() + Ui.dp(host, 20f));

        // header
        LinearLayout header = new LinearLayout(host);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = Ui.text(host, "제어 센터", 16f, 0xE6FFFFFF, Ui.TF_BOLD);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        FrameLayout closeBtn = new FrameLayout(host);
        closeBtn.setBackground(Ui.ripple(Ui.roundRect(0x22FFFFFF, Math.max(1, Ui.dp(host, 1f)), 0x44FFFFFF, Ui.dpf(host, 17f)), 0x33FFFFFF));
        closeBtn.addView(new GlyphView(host, GlyphView.CLOSE, 0xFFFFFFFF, 16f), new LayoutParams(Ui.dp(host, 16f), Ui.dp(host, 16f), Gravity.CENTER));
        closeBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { close(); }
        });
        Ui.pressable(closeBtn);
        header.addView(closeBtn, new LinearLayout.LayoutParams(Ui.dp(host, 34f), Ui.dp(host, 34f)));
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-1, -2);
        hlp.bottomMargin = Ui.dp(host, 12f);
        col.addView(header, hlp);

        // main row: 2x2 tiles + two capsule sliders
        LinearLayout main = new LinearLayout(host);
        main.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout tilesCol = new LinearLayout(host);
        tilesCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tclp = new LinearLayout.LayoutParams(0, Ui.dp(host, 184f), 1f);
        main.addView(tilesCol, tclp);

        LinearLayout row1 = new LinearLayout(host);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(-1, 0, 1f);
        rowLp.bottomMargin = Ui.dp(host, 8f);
        tilesCol.addView(row1, rowLp);

        flashlightTile = makeTile(GlyphView.FLASHLIGHT, "손전등", "꺼짐", new Runnable() {
            @Override public void run() { toggleTorch(); }
        });
        row1.addView(flashlightTile.view, weighted(1f, Ui.dp(host, 8f)));
        Tile wifi = makeTile(GlyphView.WIFI, "Wi-Fi", "설정 열기", new Runnable() {
            @Override public void run() {
                host.openIntentChain(new Intent[]{
                        new Intent("android.settings.panel.action.WIFI"),
                        new Intent(Settings.ACTION_WIFI_SETTINGS)});
                host.showToast("Wi-Fi 설정을 열었어요 (Android 10+에서는 앱이 직접 켜고 끌 수 없어요)");
            }
        });
        row1.addView(wifi.view, weighted(1f, 0));

        LinearLayout row2 = new LinearLayout(host);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        tilesCol.addView(row2, new LinearLayout.LayoutParams(-1, 0, 1f));
        Tile bt = makeTile(GlyphView.BLUETOOTH, "블루투스", "설정 열기", new Runnable() {
            @Override public void run() {
                host.openIntentChain(new Intent[]{new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)});
                host.showToast("블루투스 설정을 열었어요");
            }
        });
        row2.addView(bt.view, weighted(1f, Ui.dp(host, 8f)));
        Tile airplane = makeTile(GlyphView.AIRPLANE, "비행기 모드", "설정 열기", new Runnable() {
            @Override public void run() {
                host.openIntentChain(new Intent[]{new Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)});
                host.showToast("비행기 모드 설정을 열었어요");
            }
        });
        row2.addView(airplane.view, weighted(1f, 0));

        // sliders
        LinearLayout sliders = new LinearLayout(host);
        sliders.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-2, Ui.dp(host, 184f));
        slp.leftMargin = Ui.dp(host, 8f);
        main.addView(sliders, slp);

        brightnessSlider = new CapsuleSliderView(host, GlyphView.SUN, 0xFFFFFFFF);
        brightnessSlider.setOnChange(new CapsuleSliderView.OnChange() {
            @Override public void onChange(int percent, boolean fromUser) { onBrightness(percent, fromUser); }
        });
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(Ui.dp(host, 76f), -1);
        blp.rightMargin = Ui.dp(host, 8f);
        sliders.addView(brightnessSlider, blp);
        volumeSlider = new CapsuleSliderView(host, GlyphView.VOLUME, 0xFFFFFFFF);
        volumeSlider.setOnChange(new CapsuleSliderView.OnChange() {
            @Override public void onChange(int percent, boolean fromUser) { onVolume(percent, fromUser); }
        });
        sliders.addView(volumeSlider, new LinearLayout.LayoutParams(Ui.dp(host, 76f), -1));
        col.addView(main, new LinearLayout.LayoutParams(-1, Ui.dp(host, 184f)));

        initSliders();

        // second row: small tiles
        LinearLayout smallRow = new LinearLayout(host);
        smallRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams srlp = new LinearLayout.LayoutParams(-1, Ui.dp(host, 84f));
        srlp.topMargin = Ui.dp(host, 10f);
        col.addView(smallRow, srlp);

        rotateTile = makeTile(GlyphView.ROTATE, "화면 회전", autoRotateLabel(), new Runnable() {
            @Override public void run() { toggleAutoRotate(); }
        });
        smallRow.addView(rotateTile.view, weighted(1f, Ui.dp(host, 8f)));
        dndTile = makeTile(GlyphView.MOON, "방해금지", dndLabel(), new Runnable() {
            @Override public void run() { toggleDnd(); }
        });
        smallRow.addView(dndTile.view, weighted(1f, Ui.dp(host, 8f)));
        Tile home = makeTile(GlyphView.HOME, "기본 홈 앱", "홈 앱 선택", new Runnable() {
            @Override public void run() {
                host.openIntentChain(new Intent[]{new Intent(Settings.ACTION_HOME_SETTINGS)});
            }
        });
        smallRow.addView(home.view, weighted(1f, Ui.dp(host, 8f)));
        Tile settings = makeTile(GlyphView.SETTINGS, "설정", "열기", new Runnable() {
            @Override public void run() {
                host.openIntentChain(new Intent[]{new Intent(Settings.ACTION_SETTINGS)});
            }
        });
        smallRow.addView(settings.view, weighted(1f, 0));

        // ---- lock screen section ----
        GlassView lockCard = new GlassView(host);
        host.glassify(lockCard, 4f);
        lockCard.setPadding(Ui.dp(host, 15f), Ui.dp(host, 14f), Ui.dp(host, 15f), Ui.dp(host, 14f));
        LinearLayout lockCol = new LinearLayout(host);
        lockCol.setOrientation(LinearLayout.VERTICAL);
        lockCard.addView(lockCol, new LayoutParams(-1, -2));

        LinearLayout lockHead = new LinearLayout(host);
        lockHead.setOrientation(LinearLayout.HORIZONTAL);
        lockHead.setGravity(Gravity.CENTER_VERTICAL);
        TextView lockTitle = Ui.text(host, "전원 버튼 잠금화면", 15f, 0xFFFFFFFF, Ui.TF_BOLD);
        lockHead.addView(lockTitle, new LinearLayout.LayoutParams(0, -2, 1f));
        lockStatusBadge = Ui.text(host, "", 11f, 0xFF0B1030, Ui.TF_BOLD);
        lockStatusBadge.setPadding(Ui.dp(host, 9f), Ui.dp(host, 3f), Ui.dp(host, 9f), Ui.dp(host, 3f));
        lockHead.addView(lockStatusBadge);
        lockCol.addView(lockHead);

        TextView lockDesc = Ui.text(host, "화면을 켤 때마다 iOS 리퀴드 글래스 잠금화면이 바로 나타나요 (기본 항상 켜짐). 위로 밀면 해제되고, 삼성 지문·PIN 보안 잠금은 그대로 유지돼요.", 12f, 0xAAFFFFFF, Ui.TF_REG);
        lockDesc.setLineSpacing(Ui.dpf(host, 1.5f), 1f);
        LinearLayout.LayoutParams ldlp = new LinearLayout.LayoutParams(-1, -2);
        ldlp.topMargin = Ui.dp(host, 6f);
        lockCol.addView(lockDesc, ldlp);

        LinearLayout lockBtns = new LinearLayout(host);
        lockBtns.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lblp = new LinearLayout.LayoutParams(-1, -2);
        lblp.topMargin = Ui.dp(host, 11f);
        TextView previewBtn = pill("잠금화면 미리보기", true);
        previewBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                close();
                host.postDelayed(new Runnable() {
                    @Override public void run() { host.openLockPreview(); }
                }, 180);
            }
        });
        lockBtns.addView(previewBtn, weighted(1f, Ui.dp(host, 8f)));
        overlayBtnText = pill("다른 앱 위에 표시", false);
        overlayBtnText.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                host.openIntentChain(new Intent[]{new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + host.getPackageName()))});
            }
        });
        lockBtns.addView(overlayBtnText, weighted(1f, 0));
        lockCol.addView(lockBtns, lblp);

        lockServiceBtnText = pill("잠금화면 서비스 끄기", false);
        LinearLayout.LayoutParams sl2 = new LinearLayout.LayoutParams(-1, -2);
        sl2.topMargin = Ui.dp(host, 8f);
        lockServiceBtnText.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean enabled = host.store().isLockServiceEnabled();
                host.setLockServiceEnabled(!enabled);
                refreshLockCard();
                host.showToast(enabled ? "잠금화면 서비스를 껐어요 (제어 센터에서 다시 켤 수 있어요)" : "잠금화면 서비스를 다시 켰어요");
            }
        });
        lockCol.addView(lockServiceBtnText, sl2);

        LinearLayout.LayoutParams lclp = new LinearLayout.LayoutParams(-1, -2);
        lclp.topMargin = Ui.dp(host, 10f);
        col.addView(lockCard, lclp);

        // ---- permissions section ----
        GlassView permCard = new GlassView(host);
        host.glassify(permCard, 4f);
        permCard.setPadding(Ui.dp(host, 15f), Ui.dp(host, 14f), Ui.dp(host, 15f), Ui.dp(host, 14f));
        LinearLayout permCol = new LinearLayout(host);
        permCol.setOrientation(LinearLayout.VERTICAL);
        permCard.addView(permCol, new LayoutParams(-1, -2));
        TextView permTitle = Ui.text(host, "권한 · 기본 앱 한 번에 설정", 15f, 0xFFFFFFFF, Ui.TF_BOLD);
        permCol.addView(permTitle);
        TextView permDesc = Ui.text(host, "각 권한이 왜 필요한지와 설정 경로를 카드마다 알려드려요. 버튼을 누르면 해당 설정 화면이 바로 열려요.", 12f, 0xAAFFFFFF, Ui.TF_REG);
        permDesc.setLineSpacing(Ui.dpf(host, 1.5f), 1f);
        LinearLayout.LayoutParams pdlp = new LinearLayout.LayoutParams(-1, -2);
        pdlp.topMargin = Ui.dp(host, 6f);
        permCol.addView(permDesc, pdlp);
        TextView permBtn = pill("권한 체크리스트 열기", true);
        LinearLayout.LayoutParams pblp = new LinearLayout.LayoutParams(-1, -2);
        pblp.topMargin = Ui.dp(host, 11f);
        permBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { host.openPermissionSheet(); }
        });
        permCol.addView(permBtn, pblp);
        LinearLayout.LayoutParams pclp = new LinearLayout.LayoutParams(-1, -2);
        pclp.topMargin = Ui.dp(host, 10f);
        col.addView(permCard, pclp);

        sv.addView(col, new ScrollView.LayoutParams(-1, -2));
        addView(sv, new LayoutParams(-1, -1));

        refreshLockCard();

        // entrance: sheet slides down from the top, tiles stagger in
        dim.animate().alpha(1f).setDuration(220).start();
        sv.setAlpha(0f);
        sv.setTranslationY(-Ui.dpf(host, 70f));
        sv.animate().alpha(1f).translationY(0f).setDuration(480)
                .setInterpolator(new OvershootInterpolator(0.85f)).start();
        for (int i = 0; i < stagger.size(); i++) {
            View v = stagger.get(i);
            v.setAlpha(0f);
            v.setTranslationY(-Ui.dpf(host, 18f));
            v.animate().alpha(1f).translationY(0f).setStartDelay(90 + i * 42L)
                    .setDuration(340).setInterpolator(new OvershootInterpolator(1.2f)).start();
        }
        host.animateHomeBlur(Ui.dpf(host, 12f), 300);
    }

    private LinearLayout.LayoutParams weighted(float w, int rightMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, w);
        lp.rightMargin = rightMargin;
        return lp;
    }

    private TextView pill(String text, boolean primary) {
        return host.pillButton(text, primary);
    }

    private boolean closing = false;
    private ScrollView scrollView;

    private void close() {
        if (closing) return;
        closing = true;
        host.animateHomeBlur(0f, 220);
        if (scrollView != null) {
            scrollView.animate().translationY(-Ui.dpf(host, 60f)).alpha(0f).setDuration(190)
                    .setInterpolator(new DecelerateInterpolator(1.8f)).start();
        }
        host.postDelayed(new Runnable() {
            @Override public void run() { host.closeOverlay(ControlCenterOverlay.this); }
        }, 150);
    }

    // ---------------- tiles ----------------

    private final class Tile {
        View view;
        GlyphView glyph;
        TextView label;
        TextView status;
        View activeOverlay;
        boolean active;
        String labelText;
    }

    private Tile makeTile(int glyphType, String labelText, String statusText, final Runnable action) {
        final Tile t = new Tile();
        t.labelText = labelText;
        GlassView gv = new GlassView(host);
        host.glassify(gv, 4f);
        gv.setClickable(true);
        LinearLayout col = new LinearLayout(host);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        col.setPadding(Ui.dp(host, 6f), Ui.dp(host, 6f), Ui.dp(host, 6f), Ui.dp(host, 6f));
        t.activeOverlay = new View(host);
        t.activeOverlay.setBackground(Ui.roundRect(ThemePresets.accentWithAlpha(host.shownConfig().accent, 0x55), 0, 0, Ui.dpf(host, 24f)));
        t.activeOverlay.setVisibility(View.INVISIBLE);
        gv.addView(t.activeOverlay, new LayoutParams(-1, -1));

        t.glyph = new GlyphView(host, glyphType, 0xFFFFFFFF, 25f);
        col.addView(t.glyph, new LinearLayout.LayoutParams(Ui.dp(host, 25f), Ui.dp(host, 25f)));
        t.label = Ui.text(host, labelText, 12f, 0xFFFFFFFF, Ui.TF_MED);
        t.label.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(-2, -2);
        llp.topMargin = Ui.dp(host, 5f);
        col.addView(t.label, llp);
        t.status = Ui.text(host, statusText, 10f, 0x99FFFFFF, Ui.TF_REG);
        t.status.setGravity(Gravity.CENTER);
        t.status.setMaxLines(1);
        col.addView(t.status, new LinearLayout.LayoutParams(-2, -2));

        gv.addView(col, new LayoutParams(-2, -2, Gravity.CENTER));
        gv.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Ui.haptic(v, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                action.run();
            }
        });
        Ui.pressable(gv, 0.94f);
        t.view = gv;
        stagger.add(gv);
        return t;
    }

    private void setTileActive(Tile t, boolean active, String status) {
        t.active = active;
        t.activeOverlay.setVisibility(active ? View.VISIBLE : View.INVISIBLE);
        t.glyph.setColor(active ? ThemePresets.accent(host.shownConfig().accent) : 0xFFFFFFFF);
        if (status != null) t.status.setText(status);
    }

    // ---------------- sliders ----------------

    private void initSliders() {
        // brightness
        int b = 128;
        try {
            b = Settings.System.getInt(host.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128);
        } catch (Throwable ignored) { }
        lastBrightness = Math.round(b * 100f / 255f);
        brightnessSlider.setPercent(lastBrightness, false);

        // volume
        audioManager = (AudioManager) host.getSystemService(Context.AUDIO_SERVICE);
        if (audioManager != null) {
            try {
                volMax = Math.max(1, audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
                int cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
                volumeSlider.setPercent(Math.round(cur * 100f / volMax), false);
            } catch (Throwable ignored) { }
        }
    }

    private void onBrightness(int percent, boolean fromUser) {
        if (!fromUser) return;
        if (!Settings.System.canWrite(host)) {
            brightnessSlider.setPercent(lastBrightness, false);
            host.showToast("밝기 조절에는 '시스템 설정 변경' 권한이 필요해요 — 설정 화면으로 이동할게요");
            host.openIntentChain(new Intent[]{new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + host.getPackageName()))});
            return;
        }
        lastBrightness = percent;
        try {
            Settings.System.putInt(host.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
            Settings.System.putInt(host.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, Math.round(percent * 255f / 100f));
        } catch (Throwable t) {
            host.showToast("밝기를 바꾸지 못했어요");
        }
    }

    private void onVolume(int percent, boolean fromUser) {
        if (!fromUser || audioManager == null) return;
        try {
            int v = Math.round(percent * volMax / 100f);
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0);
        } catch (Throwable t) {
            host.showToast("볼륨을 바꾸지 못했어요");
        }
    }

    // ---------------- torch ----------------

    private void toggleTorch() {
        if (cameraManager == null) cameraManager = (CameraManager) host.getSystemService(Context.CAMERA_SERVICE);
        if (cameraManager == null) return;
        try {
            if (torchId == null) {
                for (String id : cameraManager.getCameraIdList()) {
                    CameraCharacteristics ch = cameraManager.getCameraCharacteristics(id);
                    Boolean hasFlash = ch.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                    if (hasFlash != null && hasFlash) { torchId = id; break; }
                }
            }
            if (torchId == null) {
                host.showToast("이 기기에는 손전등이 없어요");
                return;
            }
            torchOn = !torchOn;
            cameraManager.setTorchMode(torchId, torchOn);
            setTileActive(flashlightTile, torchOn, torchOn ? "켜짐" : "꺼짐");
            Ui.haptic(flashlightTile.view);
        } catch (CameraAccessException | RuntimeException e) {
            torchOn = false;
            setTileActive(flashlightTile, false, "꺼짐");
            host.showToast("손전등을 켤 수 없어요 (카메라를 쓰는 다른 앱이 있을 수 있어요)");
        }
    }

    // ---------------- rotation / DND ----------------

    private String autoRotateLabel() {
        try {
            int v = Settings.System.getInt(host.getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 0);
            return v == 1 ? "자동 회전 켜짐" : "자동 회전 꺼짐";
        } catch (Throwable t) {
            return "자동 회전";
        }
    }

    private void toggleAutoRotate() {
        if (!Settings.System.canWrite(host)) {
            host.showToast("자동 회전 변경에는 '시스템 설정 변경' 권한이 필요해요 — 설정 화면으로 이동할게요");
            host.openIntentChain(new Intent[]{new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + host.getPackageName()))});
            return;
        }
        try {
            int v = Settings.System.getInt(host.getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 0);
            int next = v == 1 ? 0 : 1;
            Settings.System.putInt(host.getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, next);
            setTileActive(rotateTile, next == 1, next == 1 ? "자동 회전 켜짐" : "자동 회전 꺼짐");
            host.showToast(next == 1 ? "자동 회전을 켰어요" : "자동 회전을 껐어요");
        } catch (Throwable t) {
            host.showToast("자동 회전을 바꾸지 못했어요");
        }
    }

    private String dndLabel() {
        try {
            NotificationManager nm = (NotificationManager) host.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                int f = nm.getCurrentInterruptionFilter();
                if (f == NotificationManager.INTERRUPTION_FILTER_PRIORITY || f == NotificationManager.INTERRUPTION_FILTER_NONE) return "방해금지 켜짐";
            }
        } catch (Throwable ignored) { }
        return "방해금지 꺼짐";
    }

    private void toggleDnd() {
        NotificationManager nm = (NotificationManager) host.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        try {
            if (!nm.isNotificationPolicyAccessGranted()) {
                host.showToast("방해금지 전환에는 '방해금지 모드 접근' 권한이 필요해요 — 설정 화면으로 이동할게요");
                host.openIntentChain(new Intent[]{new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)});
                return;
            }
            int f = nm.getCurrentInterruptionFilter();
            boolean on = f == NotificationManager.INTERRUPTION_FILTER_PRIORITY || f == NotificationManager.INTERRUPTION_FILTER_NONE;
            nm.setInterruptionFilter(on ? NotificationManager.INTERRUPTION_FILTER_ALL : NotificationManager.INTERRUPTION_FILTER_PRIORITY);
            setTileActive(dndTile, !on, !on ? "방해금지 켜짐" : "방해금지 꺼짐");
            host.showToast(!on ? "방해금지를 켰어요" : "방해금지를 껐어요");
        } catch (Throwable t) {
            host.showToast("방해금지를 바꾸지 못했어요");
        }
    }

    // ---------------- lock card ----------------

    private void refreshLockCard() {
        if (lockStatusBadge == null) return;
        int accent = ThemePresets.accent(host.shownConfig().accent);
        boolean overlay = Settings.canDrawOverlays(host);
        boolean enabled = host.store().isLockServiceEnabled();
        boolean ready = overlay && enabled;
        lockStatusBadge.setText(ready ? "켜짐 ✓" : (enabled ? "권한 필요" : "꺼짐"));
        lockStatusBadge.setBackground(Ui.roundRect(ready ? accent : 0x44FFD166, 0, 0, Ui.dpf(host, 20f)));
        lockStatusBadge.setTextColor(ready ? 0xFF0B1030 : 0xFFFFF3D6);
        if (overlayBtnText != null) overlayBtnText.setText(overlay ? "다른 앱 위에 표시 ✓" : "다른 앱 위에 표시 허용");
        if (lockServiceBtnText != null) lockServiceBtnText.setText(enabled ? "잠금화면 서비스 끄기" : "잠금화면 서비스 켜기");
        if (rotateTile != null) setTileActive(rotateTile, autoRotateLabel().equals("자동 회전 켜짐"), autoRotateLabel());
        if (dndTile != null) {
            boolean on = dndLabel().equals("방해금지 켜짐");
            setTileActive(dndTile, on, dndLabel());
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (torchOn && cameraManager != null && torchId != null) {
            // keep torch state consistent even if the panel closes
        }
    }
}
