package com.kezmo.home;

import android.content.Context;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.Scroller;

/** Home screen pages that swipe sideways. */
final class Pager extends ViewGroup {
    interface Listener {
        void scrolled();
    }

    Listener listener;
    private Scroller scroller;
    private VelocityTracker velocity;
    private int page;
    private float downX, downY, lastX;
    private boolean dragging;
    private final int slop, fling;
    private boolean animate = true;

    Pager(Context c) {
        super(c);
        ViewConfiguration v = ViewConfiguration.get(c);
        slop = v.getScaledTouchSlop();
        fling = v.getScaledMinimumFlingVelocity() * 6;
        style(true, true);
    }

    void style(boolean spring, boolean moving) {
        animate = moving;
        scroller = new Scroller(getContext(), spring && moving ? new OvershootInterpolator(0.8f)
                : new DecelerateInterpolator(1.6f));
    }

    int page() {
        return page;
    }

    /** Scroll position from 0 (first page) to 1 (last page). */
    float fraction() {
        int max = (getChildCount() - 1) * getWidth();
        return max <= 0 ? 0.5f : U.clamp(getScrollX() / (float) max, 0f, 1f);
    }

    void setPage(int wanted, boolean smooth) {
        page = U.clamp(wanted, 0, Math.max(0, getChildCount() - 1));
        int target = page * getWidth();
        if (smooth && animate && getWidth() > 0) {
            scroller.startScroll(getScrollX(), 0, target - getScrollX(), 0, 340);
            invalidate();
        } else {
            scroller.forceFinished(true);
            scrollTo(target, 0);
        }
        if (listener != null) listener.scrolled();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec), h = MeasureSpec.getSize(heightSpec);
        setMeasuredDimension(w, h);
        for (int i = 0; i < getChildCount(); i++) {
            getChildAt(i).measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
        }
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int w = r - l;
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            child.layout(i * w, 0, (i + 1) * w, b - t);
        }
        if (!dragging && scroller.isFinished()) scrollTo(page * w, 0);
    }

    private boolean startsDrag(MotionEvent e) {
        float dx = Math.abs(e.getX() - downX), dy = Math.abs(e.getY() - downY);
        return getChildCount() > 1 && dx > slop && dx > dy * 1.2f;
    }

    private void begin(MotionEvent e) {
        downX = lastX = e.getX();
        downY = e.getY();
        dragging = !scroller.isFinished();
        scroller.forceFinished(true);
        if (velocity != null) velocity.recycle();
        velocity = VelocityTracker.obtain();
        velocity.addMovement(e);
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            begin(e);
        } else if (action == MotionEvent.ACTION_MOVE) {
            if (velocity != null) velocity.addMovement(e);
            if (!dragging && startsDrag(e)) {
                dragging = true;
                lastX = e.getX();
                getParent().requestDisallowInterceptTouchEvent(true);
            }
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            dragging = false;
        }
        return dragging;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            if (velocity == null) begin(e);
            return true;
        }
        if (velocity != null) velocity.addMovement(e);
        if (action == MotionEvent.ACTION_MOVE) {
            if (!dragging && startsDrag(e)) {
                dragging = true;
                lastX = e.getX();
                getParent().requestDisallowInterceptTouchEvent(true);
            }
            if (dragging) {
                float dx = lastX - e.getX();
                lastX = e.getX();
                int max = (getChildCount() - 1) * getWidth();
                if (getScrollX() < 0 || getScrollX() > max) dx *= 0.35f;
                scrollBy(Math.round(dx), 0);
            }
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            if (dragging && getWidth() > 0) {
                int target = Math.round(getScrollX() / (float) getWidth());
                if (action == MotionEvent.ACTION_UP && velocity != null) {
                    velocity.computeCurrentVelocity(1000);
                    float v = velocity.getXVelocity();
                    if (v < -fling) target = page + 1;
                    else if (v > fling) target = page - 1;
                }
                dragging = false;
                setPage(U.clamp(target, page - 1, page + 1), true);
            }
            dragging = false;
            if (velocity != null) velocity.recycle();
            velocity = null;
        }
        return true;
    }

    @Override
    public void computeScroll() {
        if (scroller.computeScrollOffset()) {
            scrollTo(scroller.getCurrX(), 0);
            postInvalidateOnAnimation();
        }
    }

    @Override
    protected void onScrollChanged(int l, int t, int oldl, int oldt) {
        super.onScrollChanged(l, t, oldl, oldt);
        if (listener != null) listener.scrolled();
    }
}
