package com.yejun.glasslauncher;

import android.content.Context;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;

import java.util.ArrayList;
import java.util.List;

/** Horizontal paging container (home pages + App Library page at the far right) with snap. */
public final class SnapPager extends HorizontalScrollView {

    public interface Listener {
        /** page = nearest page index, position = continuous scroll position in pages. */
        void onPageChanged(int page, float position);
    }

    private final LinearLayout strip;
    private final List<View> pages = new ArrayList<>();
    private int currentPage = 0;
    private Listener listener;
    private boolean flungThisTouch = false;

    public SnapPager(Context c) {
        super(c);
        setHorizontalScrollBarEnabled(false);
        setOverScrollMode(OVER_SCROLL_NEVER);
        setFillViewport(true);
        setClipChildren(false);
        setClipToPadding(false);
        strip = new LinearLayout(c);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setLayoutParams(new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        addView(strip);
    }

    public void setListener(Listener l) { this.listener = l; }

    public int getPageCount() { return pages.size(); }

    public int getCurrentPage() { return currentPage; }

    public void setPages(List<View> newPages) {
        // 1) Drop nulls and duplicate View instances: a View can only ever have one parent.
        //    (The cached App Library page is handed to every new SnapPager after a rebuild.)
        List<View> clean = LauncherLogic.uniqueNonNull(newPages);
        strip.removeAllViews();
        pages.clear();
        int w = getWidth();
        for (View p : clean) {
            // 2) Detach the page from whatever still holds it (usually the previous pager's strip)
            //    before attaching it here — strip.addView() throws IllegalStateException otherwise:
            //    "The specified child already has a parent. You must call removeView() on the
            //    child's parent first." (v1.1.2 edit-mode back crash)
            try {
                ViewParent parent = p.getParent();
                if (parent instanceof ViewGroup) ((ViewGroup) parent).removeView(p);
            } catch (Throwable ignored) { }
            if (p.getParent() != null) continue; // never crash on a stray/unremovable parent
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w > 0 ? w : ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT);
            try {
                strip.addView(p, lp);
                pages.add(p);
            } catch (Throwable ignored) { }
        }
        final int target = LauncherLogic.clamp(currentPage, 0, Math.max(0, pages.size() - 1));
        post(new Runnable() {
            @Override
            public void run() {
                scrollTo(target * Math.max(1, getWidth()), 0);
                notifyListener();
            }
        });
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        for (int i = 0; i < strip.getChildCount(); i++) {
            View ch = strip.getChildAt(i);
            ViewGroup.LayoutParams lp = ch.getLayoutParams();
            if (lp.width != w) {
                lp.width = w;
                ch.setLayoutParams(lp);
            }
        }
        post(new Runnable() {
            @Override
            public void run() {
                scrollTo(currentPage * Math.max(1, getWidth()), 0);
                notifyListener();
            }
        });
    }

    public void goToPage(int index, boolean smooth) {
        if (pages.isEmpty()) return;
        int target = LauncherLogic.clamp(index, 0, pages.size() - 1);
        currentPage = target;
        int x = target * Math.max(1, getWidth());
        if (smooth) smoothScrollTo(x, 0);
        else scrollTo(x, 0);
        notifyListener();
    }

    public void goToLastPage() {
        goToPage(pages.size() - 1, true);
    }

    @Override
    public void fling(int velocityX) {
        if (Math.abs(velocityX) < Ui.dp(getContext(), 40)) return;
        flungThisTouch = true;
        int target = currentPage + (velocityX > 0 ? 1 : -1);
        target = LauncherLogic.clamp(target, 0, Math.max(0, pages.size() - 1));
        currentPage = target;
        smoothScrollTo(target * Math.max(1, getWidth()), 0);
        notifyListener();
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        int a = ev.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) flungThisTouch = false;
        boolean handled = super.onTouchEvent(ev);
        if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
            postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (!flungThisTouch) snapToNearest();
                }
            }, 48);
        }
        return handled;
    }

    private void snapToNearest() {
        if (pages.isEmpty()) return;
        int w = Math.max(1, getWidth());
        int nearest = Math.round(getScrollX() / (float) w);
        nearest = LauncherLogic.clamp(nearest, 0, pages.size() - 1);
        if (getScrollX() % w != 0) {
            currentPage = nearest;
            smoothScrollTo(nearest * w, 0);
        }
        notifyListener();
    }

    @Override
    protected void onScrollChanged(int l, int t, int oldl, int oldt) {
        super.onScrollChanged(l, t, oldl, oldt);
        if (pages.isEmpty()) return;
        int w = Math.max(1, getWidth());
        float pos = l / (float) w;
        int page = LauncherLogic.clamp(Math.round(pos), 0, pages.size() - 1);
        if (page != currentPage) {
            currentPage = page;
            Ui.haptic(this, android.view.HapticFeedbackConstants.CLOCK_TICK);
        }
        if (listener != null) listener.onPageChanged(currentPage, pos);
    }

    private void notifyListener() {
        if (listener != null) {
            int w = Math.max(1, getWidth());
            listener.onPageChanged(currentPage, getScrollX() / (float) w);
        }
    }
}
