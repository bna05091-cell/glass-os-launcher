package com.yejun.glasslauncher;

import android.content.res.ColorStateList;
import android.view.Gravity;
import android.view.View;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * 예준님 전용 커스텀 UI 편집기 (liquid glass bottom sheet).
 * Live preview · Undo stack (persisted) · 초기값 복원 · 임시저장 → [적용] / [취소].
 * While this sheet is open the home icons jiggle and show a "–" hide badge.
 */
public final class EditSheetView extends FrameLayout {

    public interface SliderBinding {
        int get(LauncherConfig c);
        void set(LauncherConfig c, int value);
    }

    private final MainActivity host;
    private final LauncherStore store;
    private LauncherConfig working;
    private final LauncherConfig original;
    private final LauncherLogic.UndoStack<LauncherConfig> undo = new LauncherLogic.UndoStack<>(20);
    private final List<LauncherConfig> initialUndo;
    private final List<Runnable> syncers = new ArrayList<>();
    private final int accent;

    private boolean syncing = false;
    private LinearLayout scrollCol;
    private TextView undoBtn;
    private TextView resetBtn;
    private LinearLayout draftBanner;
    private TextView photoState;
    private final FrameLayout[] presetHolders = new FrameLayout[LauncherConfig.BG_PRESET_COUNT];
    private final View[] accentDots = new View[LauncherConfig.ACCENT_COUNT];
    private int dp(float v) { return Ui.dp(host, v); }

    public EditSheetView(MainActivity host) {
        super(host);
        this.host = host;
        this.store = host.store();
        this.original = host.committedConfig().copy();
        this.working = host.committedConfig().copy();
        this.accent = ThemePresets.accent(working.accent);
        for (LauncherConfig c : store.loadUndo()) undo.push(c);
        this.initialUndo = store.loadUndo();
        build();
    }

    // ------------------------------------------------------------------ build

    private void build() {
        View dim = new View(host);
        dim.setBackgroundColor(0xB3000000);
        dim.setAlpha(0f);
        addView(dim, new LayoutParams(-1, -1));
        dim.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { cancel(); }
        });

        int screenH = host.getResources().getDisplayMetrics().heightPixels;
        GlassView panel = new GlassView(host);
        host.glassify(panel, 10f);
        panel.setPadding(dp(16), dp(12), dp(16), dp(12));
        LinearLayout content = new LinearLayout(host);
        content.setOrientation(LinearLayout.VERTICAL);
        panel.addView(content, new LayoutParams(-1, -1));

        View grab = new View(host);
        grab.setBackground(Ui.roundRect(0x55FFFFFF, 0, 0, Ui.dpf(host, 2.5f)));
        content.addView(grab, new LinearLayout.LayoutParams(dp(38), dp(5)));

        // header
        LinearLayout header = new LinearLayout(host);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-1, -2);
        hlp.topMargin = dp(9);
        hlp.bottomMargin = dp(8);
        header.addView(Ui.text(host, "홈 화면 편집", 19f, 0xFFFFFFFF, Ui.TF_BOLD), new LinearLayout.LayoutParams(0, -2, 1f));

        undoBtn = Ui.text(host, "↩ 되돌리기", 12.5f, 0xFFFFFFFF, Ui.TF_MED);
        undoBtn.setPadding(dp(10), dp(7), dp(10), dp(7));
        undoBtn.setBackground(Ui.ripple(Ui.roundRect(0x26FFFFFF, Math.max(1, dp(0.8f)), 0x3DFFFFFF, Ui.dpf(host, 16f)), 0x33FFFFFF));
        undoBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { doUndo(); }
        });
        header.addView(undoBtn, new LinearLayout.LayoutParams(-2, -2));

        resetBtn = Ui.text(host, "초기값", 12.5f, 0xFFFFFFFF, Ui.TF_MED);
        resetBtn.setPadding(dp(10), dp(7), dp(10), dp(7));
        resetBtn.setBackground(Ui.ripple(Ui.roundRect(0x26FFFFFF, Math.max(1, dp(0.8f)), 0x3DFFFFFF, Ui.dpf(host, 16f)), 0x33FFFFFF));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-2, -2);
        rlp.leftMargin = dp(6);
        resetBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { doReset(); }
        });
        header.addView(resetBtn, rlp);

        FrameLayout close = new FrameLayout(host);
        close.setBackground(Ui.ripple(Ui.roundRect(0x22FFFFFF, 0, 0, Ui.dpf(host, 15f)), 0x33FFFFFF));
        close.addView(new GlyphView(host, GlyphView.CLOSE, 0xFFFFFFFF, 15f), new LayoutParams(dp(15), dp(15), Gravity.CENTER));
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { cancel(); }
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(dp(32), dp(32));
        clp.leftMargin = dp(6);
        header.addView(close, clp);
        content.addView(header, hlp);

        // scrollable sections
        ScrollView sv = new ScrollView(host);
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scrollCol = new LinearLayout(host);
        scrollCol.setOrientation(LinearLayout.VERTICAL);
        scrollCol.setPadding(0, 0, 0, dp(8));
        sv.addView(scrollCol, new ScrollView.LayoutParams(-1, -2));
        content.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));

        // draft banner
        if (store.hasDraft()) buildDraftBanner();

        buildBackgroundSection();
        buildGlassSection();
        buildLayoutSection();
        buildClockAccentSection();
        buildWidgetSection();
        buildSystemSection();

        // bottom action bar
        LinearLayout bar = new LinearLayout(host);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, -2);
        blp.topMargin = dp(8);
        TextView saveDraft = actionButton("임시저장", 0x2EFFFFFF, 0xFFFFFFFF);
        saveDraft.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { saveDraftAndClose(); }
        });
        bar.addView(saveDraft, actionLp(dp(6)));
        TextView cancelBtn = actionButton("취소", 0x2EFFFFFF, 0xFFFFFFFF);
        cancelBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { cancel(); }
        });
        bar.addView(cancelBtn, actionLp(dp(6)));
        TextView applyBtn = actionButton("적용", accent, 0xFF0B1030);
        applyBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { apply(); }
        });
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(0, dp(48), 1.2f);
        bar.addView(applyBtn, alp);
        content.addView(bar, blp);

        LayoutParams plp = new LayoutParams(-1, (int) (screenH * 0.86f), Gravity.BOTTOM);
        plp.setMargins(dp(6), 0, dp(6), dp(6) + host.insetBottom());
        addView(panel, plp);

        syncControls();

        dim.animate().alpha(1f).setDuration(220).start();
        panel.setTranslationY(Ui.dpf(host, 120f));
        panel.animate().translationY(0f).setDuration(500).setInterpolator(new OvershootInterpolator(0.85f)).start();
    }

    private LinearLayout.LayoutParams actionLp(int rightMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(48), 1f);
        lp.rightMargin = rightMargin;
        return lp;
    }

    private TextView actionButton(String text, int bg, int textColor) {
        TextView t = Ui.text(host, text, 14.5f, textColor, Ui.TF_BOLD);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.ripple(Ui.roundRect(bg, Math.max(1, dp(0.8f)), 0x44FFFFFF, Ui.dpf(host, 20f)), 0x44FFFFFF));
        Ui.pressable(t, 0.95f);
        return t;
    }

    private void buildDraftBanner() {
        draftBanner = new LinearLayout(host);
        draftBanner.setOrientation(LinearLayout.HORIZONTAL);
        draftBanner.setGravity(Gravity.CENTER_VERTICAL);
        draftBanner.setPadding(dp(12), dp(8), dp(8), dp(8));
        draftBanner.setBackground(Ui.roundRect(0x26FFD166, Math.max(1, dp(0.8f)), 0x55FFD166, Ui.dpf(host, 16f)));
        TextView t = Ui.text(host, "임시저장된 편집 내용이 있어요", 12.5f, 0xFFFFF3D6, Ui.TF_MED);
        draftBanner.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView load = Ui.text(host, "불러오기", 12f, 0xFF0B1030, Ui.TF_BOLD);
        load.setPadding(dp(10), dp(5), dp(10), dp(5));
        load.setBackground(Ui.roundRect(0xFFFFD166, 0, 0, Ui.dpf(host, 14f)));
        load.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                LauncherConfig d = LauncherConfig.fromJson(store.loadDraft());
                pushUndoSnapshot();
                working = d.copy().sanitize();
                host.previewConfig(working);
                store.clearDraft();
                draftBanner.setVisibility(GONE);
                syncControls();
                host.showToast("임시저장한 편집 내용을 불러왔어요");
            }
        });
        draftBanner.addView(load);
        TextView drop = Ui.text(host, "버리기", 12f, 0xCCFFFFFF, Ui.TF_MED);
        drop.setPadding(dp(10), dp(5), dp(6), dp(5));
        drop.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                store.clearDraft();
                draftBanner.setVisibility(GONE);
                host.showToast("임시저장 내용을 버렸어요");
            }
        });
        draftBanner.addView(drop);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(8);
        scrollCol.addView(draftBanner, lp);
    }

    private LinearLayout section(String title, String subtitle) {
        GlassView card = new GlassView(host);
        host.glassify(card, 2f);
        card.setPadding(dp(14), dp(13), dp(14), dp(12));
        LinearLayout col = new LinearLayout(host);
        col.setOrientation(LinearLayout.VERTICAL);
        card.addView(col, new LayoutParams(-1, -2));
        col.addView(Ui.text(host, title, 15f, 0xFFFFFFFF, Ui.TF_BOLD));
        if (subtitle != null) {
            TextView s = Ui.text(host, subtitle, 11.5f, 0x88FFFFFF, Ui.TF_REG);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2);
            slp.topMargin = dp(2);
            slp.bottomMargin = dp(4);
            col.addView(s, slp);
        }
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
        clp.bottomMargin = dp(9);
        scrollCol.addView(card, clp);
        return col;
    }

    // ---------------------------------------------------------------- sections

    private void buildBackgroundSection() {
        LinearLayout col = section("배경 테마", "프리셋 5종 또는 갤러리 사진 · 배경 블러 강도");

        LinearLayout swatches = new LinearLayout(host);
        swatches.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < LauncherConfig.BG_PRESET_COUNT; i++) {
            final int idx = i;
            FrameLayout holder = new FrameLayout(host);
            holder.setPadding(dp(2), dp(2), dp(2), dp(2));
            View sw = new View(host);
            sw.setBackground(ThemePresets.swatch(host, i, Ui.dpf(host, 12f)));
            FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(dp(40), dp(40), Gravity.CENTER_HORIZONTAL);
            slp.topMargin = dp(2);
            holder.addView(sw, slp);
            LinearLayout cell = new LinearLayout(host);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            cell.addView(holder, new LinearLayout.LayoutParams(-1, dp(46)));
            TextView name = Ui.text(host, ThemePresets.BG_NAMES[i], 9.5f, 0xB3FFFFFF, Ui.TF_MED);
            name.setGravity(Gravity.CENTER);
            name.setMaxLines(1);
            cell.addView(name, new LinearLayout.LayoutParams(-1, -2));
            cell.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Ui.haptic(v, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                    LauncherConfig next = working.copy();
                    next.bgPreset = idx;
                    pushUndoSnapshot();
                    commit(next, false);
                }
            });
            Ui.pressable(cell, 0.93f);
            swatches.addView(cell, new LinearLayout.LayoutParams(0, -2, 1f));
            presetHolders[i] = holder;
        }
        col.addView(swatches, new LinearLayout.LayoutParams(-1, -2));
        syncers.add(new Runnable() {
            @Override public void run() {
                int sel = working.bgPreset;
                for (int i = 0; i < presetHolders.length; i++) {
                    boolean on = i == sel;
                    presetHolders[i].setBackground(on ? Ui.roundRect(0, Math.max(2, dp(2)), accent, Ui.dpf(host, 15f))
                            : Ui.roundRect(0, dp(1), 0x00000000, Ui.dpf(host, 15f)));
                }
            }
        });

        // photo buttons
        LinearLayout photoRow = new LinearLayout(host);
        photoRow.setOrientation(LinearLayout.HORIZONTAL);
        photoRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams prlp = new LinearLayout.LayoutParams(-1, -2);
        prlp.topMargin = dp(8);
        TextView pick = Ui.text(host, "🖼  내 사진 선택", 12.5f, 0xFF0B1030, Ui.TF_BOLD);
        pick.setPadding(dp(14), dp(8), dp(14), dp(8));
        pick.setBackground(Ui.ripple(Ui.roundRect(accent, 0, 0, Ui.dpf(host, 18f)), 0x33FFFFFF));
        pick.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { host.pickPhoto(); }
        });
        Ui.pressable(pick, 0.95f);
        photoRow.addView(pick);
        photoState = Ui.text(host, "", 11.5f, 0x99FFFFFF, Ui.TF_REG);
        LinearLayout.LayoutParams pslp = new LinearLayout.LayoutParams(0, -2, 1f);
        pslp.leftMargin = dp(10);
        photoRow.addView(photoState, pslp);
        TextView clear = Ui.text(host, "제거", 12f, 0xFFFF9AA8, Ui.TF_MED);
        clear.setPadding(dp(8), dp(6), dp(4), dp(6));
        clear.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                LauncherConfig next = working.copy();
                next.photoUri = "";
                pushUndoSnapshot();
                commit(next, true);
            }
        });
        photoRow.addView(clear);
        col.addView(photoRow, prlp);
        syncers.add(new Runnable() {
            @Override public void run() {
                photoState.setText(working.photoUri.isEmpty() ? "사진 배경 없음 (프리셋 사용 중)" : "갤러리 사진 배경 사용 중");
            }
        });

        addSlider(col, "배경 블러 강도", 0, 100, new SliderBinding() {
            @Override public int get(LauncherConfig c) { return c.bgBlur; }
            @Override public void set(LauncherConfig c, int v) { c.bgBlur = v; }
        }, "%");
    }

    private void buildGlassSection() {
        LinearLayout col = section("글래스 효과", "리퀴드 글래스 유리 질감을 실시간으로 조절");
        addSlider(col, "유리 투명도", 0, 100, new SliderBinding() {
            @Override public int get(LauncherConfig c) { return c.glassOpacity; }
            @Override public void set(LauncherConfig c, int v) { c.glassOpacity = v; }
        }, "%");
        addSlider(col, "테두리 밝기", 0, 100, new SliderBinding() {
            @Override public int get(LauncherConfig c) { return c.borderBrightness; }
            @Override public void set(LauncherConfig c, int v) { c.borderBrightness = v; }
        }, "%");
        addSlider(col, "모서리 둥글기", 8, 36, new SliderBinding() {
            @Override public int get(LauncherConfig c) { return c.cornerRadiusDp; }
            @Override public void set(LauncherConfig c, int v) { c.cornerRadiusDp = v; }
        }, "dp");
    }

    private void buildLayoutSection() {
        LinearLayout col = section("레이아웃", "열 개수 · 아이콘 크기 · 이름 표시 · 독 아이콘 수");
        addSegment(col, new String[]{"4열", "5열"}, new Function<LauncherConfig, Integer>() {
            @Override public Integer apply(LauncherConfig c) { return c.columns == 5 ? 1 : 0; }
        }, new BiConsumer<LauncherConfig, Integer>() {
            @Override public void accept(LauncherConfig c, Integer v) { c.columns = v == 1 ? 5 : 4; }
        });
        addSlider(col, "아이콘 크기", 36, 72, new SliderBinding() {
            @Override public int get(LauncherConfig c) { return c.iconSizeDp; }
            @Override public void set(LauncherConfig c, int v) { c.iconSizeDp = v; }
        }, "dp");
        addSwitch(col, "앱 이름 표시", "아이콘 아래 앱 이름을 보여줘요", new Function<LauncherConfig, Boolean>() {
            @Override public Boolean apply(LauncherConfig c) { return c.showLabels; }
        }, new BiConsumer<LauncherConfig, Boolean>() {
            @Override public void accept(LauncherConfig c, Boolean v) { c.showLabels = v; }
        });
        addSegment(col, new String[]{"독 4개", "독 5개"}, new Function<LauncherConfig, Integer>() {
            @Override public Integer apply(LauncherConfig c) { return c.dockCount == 5 ? 1 : 0; }
        }, new BiConsumer<LauncherConfig, Integer>() {
            @Override public void accept(LauncherConfig c, Integer v) { c.dockCount = v == 1 ? 5 : 4; }
        });
    }

    private void buildClockAccentSection() {
        LinearLayout col = section("시계 스타일 & 포인트 컬러", "홈 시계 3종 · 포인트 컬러 5종");
        addSegment(col, new String[]{"미니멀", "볼드", "클래식"}, new Function<LauncherConfig, Integer>() {
            @Override public Integer apply(LauncherConfig c) { return c.clockStyle; }
        }, new BiConsumer<LauncherConfig, Integer>() {
            @Override public void accept(LauncherConfig c, Integer v) { c.clockStyle = v; }
        });

        LinearLayout dots = new LinearLayout(host);
        dots.setOrientation(LinearLayout.HORIZONTAL);
        dots.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, -2);
        dlp.topMargin = dp(8);
        for (int i = 0; i < LauncherConfig.ACCENT_COUNT; i++) {
            final int idx = i;
            FrameLayout holder = new FrameLayout(host);
            holder.setPadding(dp(3), dp(3), dp(3), dp(3));
            View dot = new View(host);
            dot.setBackground(Ui.roundRect(ThemePresets.ACCENTS[i], 0, 0, Ui.dpf(host, 14f)));
            holder.addView(dot, new FrameLayout.LayoutParams(dp(28), dp(28), Gravity.CENTER));
            holder.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    LauncherConfig next = working.copy();
                    next.accent = idx;
                    pushUndoSnapshot();
                    commit(next, false);
                }
            });
            Ui.pressable(holder, 0.9f);
            dots.addView(holder, new LinearLayout.LayoutParams(0, dp(40), 1f));
            accentDots[i] = holder;
        }
        col.addView(dots, dlp);
        syncers.add(new Runnable() {
            @Override public void run() {
                int sel = working.accent;
                for (int i = 0; i < accentDots.length; i++) {
                    accentDots[i].setBackground(i == sel ? Ui.roundRect(0, Math.max(2, dp(2)), 0xFFFFFFFF, Ui.dpf(host, 20f)) : null);
                }
            }
        });

        TextView lockPreview = Ui.text(host, "🌙  잠금화면 미리보기 / 스탠바이 시계 열기", 12.5f, 0xFFFFFFFF, Ui.TF_MED);
        lockPreview.setGravity(Gravity.CENTER);
        lockPreview.setPadding(dp(12), dp(10), dp(12), dp(10));
        lockPreview.setBackground(Ui.ripple(Ui.roundRect(0x26FFFFFF, Math.max(1, dp(0.8f)), 0x3DFFFFFF, Ui.dpf(host, 18f)), 0x33FFFFFF));
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(-1, -2);
        llp.topMargin = dp(8);
        lockPreview.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { host.openLockPreview(); }
        });
        Ui.pressable(lockPreview, 0.96f);
        col.addView(lockPreview, llp);
    }

    private void buildWidgetSection() {
        LinearLayout col = section("위젯 ON/OFF", "홈에 보여줄 리퀴드 글래스 위젯을 골라요");
        addSwitch(col, "시계 위젯", "날짜 + 큰 유리 시계 (탭하면 잠금화면 미리보기)", new Function<LauncherConfig, Boolean>() {
            @Override public Boolean apply(LauncherConfig c) { return c.showClock; }
        }, new BiConsumer<LauncherConfig, Boolean>() {
            @Override public void accept(LauncherConfig c, Boolean v) { c.showClock = v; }
        });
        addSwitch(col, "다이나믹 아일랜드", "상단 검은 유리 알약 — 탭하면 확장돼요", new Function<LauncherConfig, Boolean>() {
            @Override public Boolean apply(LauncherConfig c) { return c.showIsland; }
        }, new BiConsumer<LauncherConfig, Boolean>() {
            @Override public void accept(LauncherConfig c, Boolean v) { c.showIsland = v; }
        });
        addSwitch(col, "배터리 카드", "잔량 % 와 원형 링", new Function<LauncherConfig, Boolean>() {
            @Override public Boolean apply(LauncherConfig c) { return c.showBattery; }
        }, new BiConsumer<LauncherConfig, Boolean>() {
            @Override public void accept(LauncherConfig c, Boolean v) { c.showBattery = v; }
        });
        addSwitch(col, "저장공간 카드", "전체 / 사용 / 여유 용량", new Function<LauncherConfig, Boolean>() {
            @Override public Boolean apply(LauncherConfig c) { return c.showStorage; }
        }, new BiConsumer<LauncherConfig, Boolean>() {
            @Override public void accept(LauncherConfig c, Boolean v) { c.showStorage = v; }
        });
        addSwitch(col, "빠른 메모 카드", "홈에서 바로 탭해 수정", new Function<LauncherConfig, Boolean>() {
            @Override public Boolean apply(LauncherConfig c) { return c.showMemo; }
        }, new BiConsumer<LauncherConfig, Boolean>() {
            @Override public void accept(LauncherConfig c, Boolean v) { c.showMemo = v; }
        });
        addSwitch(col, "디데이 카드", "리센느 컴백 등 문구·날짜 직접 입력", new Function<LauncherConfig, Boolean>() {
            @Override public Boolean apply(LauncherConfig c) { return c.showDday; }
        }, new BiConsumer<LauncherConfig, Boolean>() {
            @Override public void accept(LauncherConfig c, Boolean v) { c.showDday = v; }
        });
    }

    private void buildSystemSection() {
        LinearLayout col = section("시스템 · 권한", "처음 쓰는 사람도 헷갈리지 않게 경로까지 안내해요");
        TextView perm = Ui.text(host, "🔐  권한 한 번에 확인 (이유 · 설정 경로 · 바로 이동)", 12.5f, 0xFFFFFFFF, Ui.TF_MED);
        perm.setGravity(Gravity.CENTER);
        perm.setPadding(dp(12), dp(10), dp(12), dp(10));
        perm.setBackground(Ui.ripple(Ui.roundRect(0x26FFFFFF, Math.max(1, dp(0.8f)), 0x3DFFFFFF, Ui.dpf(host, 18f)), 0x33FFFFFF));
        perm.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { host.openPermissionSheet(); }
        });
        Ui.pressable(perm, 0.96f);
        col.addView(perm, new LinearLayout.LayoutParams(-1, -2));
    }

    // ---------------------------------------------------------------- controls

    private void addSlider(LinearLayout parent, String label, final int min, final int max,
                           final SliderBinding binding, final String suffix) {
        LinearLayout header = new LinearLayout(host);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-1, -2);
        hlp.topMargin = dp(8);
        header.addView(Ui.text(host, label, 13f, 0xE6FFFFFF, Ui.TF_MED), new LinearLayout.LayoutParams(0, -2, 1f));
        final TextView value = Ui.text(host, "", 12.5f, accent, Ui.TF_BOLD);
        header.addView(value);
        parent.addView(header, hlp);

        final SeekBar sb = new SeekBar(host);
        sb.setMax(max - min);
        sb.setProgressTintList(ColorStateList.valueOf(accent));
        sb.setProgressBackgroundTintList(ColorStateList.valueOf(0x33FFFFFF));
        sb.setThumbTintList(ColorStateList.valueOf(accent));
        sb.setPadding(0, 0, 0, 0);
        parent.addView(sb, new LinearLayout.LayoutParams(-1, dp(34)));
        final Runnable sync = new Runnable() {
            @Override public void run() {
                int v = LauncherLogic.clamp(binding.get(working), min, max);
                sb.setProgress(v - min);
                value.setText(v + suffix);
            }
        };
        syncers.add(sync);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (syncing || !fromUser) return;
                int v = min + progress;
                value.setText(v + suffix);
                LauncherConfig next = working.copy();
                binding.set(next, v);
                next.sanitize();
                if (!next.equals(working)) {
                    working = next;
                    host.previewConfig(working);
                }
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {
                if (!syncing) pushUndoSnapshot();
            }
            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                syncControls();
            }
        });
    }

    private void addSwitch(LinearLayout parent, String label, String sub,
                           final Function<LauncherConfig, Boolean> getter,
                           final BiConsumer<LauncherConfig, Boolean> setter) {
        LinearLayout row = new LinearLayout(host);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(6);
        LinearLayout texts = new LinearLayout(host);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(Ui.text(host, label, 13f, 0xE6FFFFFF, Ui.TF_MED));
        if (sub != null) texts.addView(Ui.text(host, sub, 10.5f, 0x80FFFFFF, Ui.TF_REG));
        row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));

        final Switch sw = new Switch(host);
        sw.setShowText(false);
        int[][] states = new int[][]{{-android.R.attr.state_checked}, {android.R.attr.state_checked}};
        sw.setThumbTintList(new ColorStateList(states, new int[]{0xFFFFFFFF, 0xFFFFFFFF}));
        sw.setTrackTintList(new ColorStateList(states, new int[]{0x3DFFFFFF, accent}));
        row.addView(sw, new LinearLayout.LayoutParams(-2, -2));

        syncers.add(new Runnable() {
            @Override public void run() {
                sw.setChecked(Boolean.TRUE.equals(getter.apply(working)));
            }
        });
        sw.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(android.widget.CompoundButton buttonView, boolean isChecked) {
                if (syncing) return;
                LauncherConfig next = working.copy();
                setter.accept(next, isChecked);
                pushUndoSnapshot();
                commit(next, false);
                Ui.haptic(buttonView, android.view.HapticFeedbackConstants.CLOCK_TICK);
            }
        });
        parent.addView(row, lp);
    }

    private void addSegment(LinearLayout parent, final String[] labels,
                            final Function<LauncherConfig, Integer> getter,
                            final BiConsumer<LauncherConfig, Integer> setter) {
        final LinearLayout track = new LinearLayout(host);
        track.setOrientation(LinearLayout.HORIZONTAL);
        track.setPadding(dp(3), dp(3), dp(3), dp(3));
        track.setBackground(Ui.roundRect(0x1FFFFFFF, Math.max(1, dp(0.8f)), 0x33FFFFFF, Ui.dpf(host, 18f)));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-1, -2);
        tlp.topMargin = dp(8);
        final TextView[] items = new TextView[labels.length];
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            TextView tv = Ui.text(host, labels[i], 12.5f, 0xE6FFFFFF, Ui.TF_MED);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(0, dp(7), 0, dp(7));
            tv.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (syncing) return;
                    Ui.haptic(v, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                    LauncherConfig next = working.copy();
                    setter.accept(next, idx);
                    next.sanitize();
                    if (next.equals(working)) return;
                    pushUndoSnapshot();
                    commit(next, false);
                }
            });
            items[i] = tv;
            track.addView(tv, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        parent.addView(track, tlp);
        syncers.add(new Runnable() {
            @Override public void run() {
                int sel = getter.apply(working);
                for (int i = 0; i < items.length; i++) {
                    boolean on = i == sel;
                    items[i].setBackground(on ? Ui.roundRect(accent, 0, 0, Ui.dpf(host, 15f)) : null);
                    items[i].setTextColor(on ? 0xFF0B1030 : 0xCCFFFFFF);
                }
            }
        });
    }

    // ---------------------------------------------------------------- logic

    private void pushUndoSnapshot() {
        undo.push(working.copy());
        store.saveUndo(undo.snapshot());
        updateButtons();
    }

    private void commit(LauncherConfig next, boolean refreshSync) {
        next.sanitize();
        if (next.equals(working)) {
            if (refreshSync) syncControls();
            return;
        }
        working = next.copy();
        host.previewConfig(working);
        if (refreshSync) syncControls();
        else updateButtons();
    }

    private void updateWorking(LauncherConfig next, boolean refreshSync) {
        commit(next, refreshSync);
    }

    public void syncControls() {
        syncing = true;
        for (Runnable r : syncers) r.run();
        syncing = false;
        updateButtons();
    }

    private void updateButtons() {
        if (undoBtn != null) {
            undoBtn.setAlpha(undo.canUndo() ? 1f : 0.35f);
            undoBtn.setEnabled(undo.canUndo());
        }
    }

    public void doUndo() {
        if (!undo.canUndo()) {
            host.showToast("되돌릴 변경이 없어요");
            return;
        }
        LauncherConfig prev = undo.pop();
        store.saveUndo(undo.snapshot());
        working = prev.copy().sanitize();
        host.previewConfig(working);
        syncControls();
        host.showToast("한 단계 되돌렸어요");
    }

    public void doReset() {
        pushUndoSnapshot();
        LauncherConfig d = LauncherConfig.restoreDefaultsKeepingContent(working);
        working = d;
        host.previewConfig(working);
        syncControls();
        host.showToast("초기값으로 복원했어요 (메모·디데이·사진은 유지)");
    }

    /** Called by MainActivity when the gallery picker returned a photo uri. */
    public void onPhotoPicked(String uri) {
        if (working == null || uri == null || uri.isEmpty()) return;
        LauncherConfig next = working.copy();
        next.photoUri = uri;
        pushUndoSnapshot();
        commit(next, true);
        host.showToast("배경 사진을 적용했어요");
    }

    public void saveDraftAndClose() {
        store.saveDraft(working.toJson());
        store.saveUndo(undo.snapshot());
        host.previewConfig(original);
        host.endEditMode();
        host.closeOverlay(this);
        host.showToast("임시저장했어요 — 편집을 다시 열면 이어서 할 수 있어요");
    }

    public void apply() {
        host.applyConfigFromEditor(working.copy());
        host.endEditMode();
        host.closeOverlay(this);
        host.showToast("적용했어요!");
    }

    public void cancel() {
        store.saveUndo(initialUndo);
        host.previewConfig(original);
        host.endEditMode();
        host.closeOverlay(this);
    }

    public LauncherConfig working() { return working; }
}
