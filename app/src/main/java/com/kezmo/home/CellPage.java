package com.kezmo.home;

import android.content.Context;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;

/** A grid of cells: one home screen page, or the dock. */
final class CellPage extends ViewGroup {
    /** Holds one item and notices when it is held down. */
    static final class Cell extends FrameLayout {
        final Prefs.Item item;
        private float downX, downY;
        private final int slop;
        private final Runnable held;

        Cell(Context c, Prefs.Item item, final Holder holder) {
            super(c);
            this.item = item;
            slop = ViewConfiguration.get(c).getScaledTouchSlop();
            held = new Runnable() {
                @Override
                public void run() {
                    holder.held(Cell.this);
                }
            };
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent e) {
            int action = e.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                downX = e.getRawX();
                downY = e.getRawY();
                removeCallbacks(held);
                postDelayed(held, ViewConfiguration.getLongPressTimeout());
            } else if (action == MotionEvent.ACTION_MOVE) {
                if (Math.hypot(e.getRawX() - downX, e.getRawY() - downY) > slop) removeCallbacks(held);
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL
                    || action == MotionEvent.ACTION_POINTER_DOWN) {
                removeCallbacks(held);
            }
            super.dispatchTouchEvent(e);
            return true;
        }

        @Override
        protected void onDetachedFromWindow() {
            removeCallbacks(held);
            super.onDetachedFromWindow();
        }

        @Override
        public void setPressed(boolean pressed) {
            super.setPressed(pressed);
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                if (child instanceof IconView) child.setPressed(pressed);
            }
        }
    }

    interface Holder {
        void held(Cell cell);
    }

    final int cols, rows;

    CellPage(Context c, int cols, int rows) {
        super(c);
        this.cols = cols;
        this.rows = rows;
        setClipChildren(false);
    }

    float cellWidth() {
        return (getWidth() - getPaddingLeft() - getPaddingRight()) / (float) cols;
    }

    float cellHeight() {
        return (getHeight() - getPaddingTop() - getPaddingBottom()) / (float) rows;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec), h = MeasureSpec.getSize(heightSpec);
        setMeasuredDimension(w, h);
        float cw = (w - getPaddingLeft() - getPaddingRight()) / (float) cols;
        float ch = (h - getPaddingTop() - getPaddingBottom()) / (float) rows;
        for (int i = 0; i < getChildCount(); i++) {
            Cell cell = (Cell) getChildAt(i);
            cell.measure(MeasureSpec.makeMeasureSpec(Math.max(0, Math.round(cw * cell.item.w)), MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(Math.max(0, Math.round(ch * cell.item.h)), MeasureSpec.EXACTLY));
        }
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        float cw = (r - l - getPaddingLeft() - getPaddingRight()) / (float) cols;
        float ch = (b - t - getPaddingTop() - getPaddingBottom()) / (float) rows;
        for (int i = 0; i < getChildCount(); i++) {
            Cell cell = (Cell) getChildAt(i);
            int x = getPaddingLeft() + Math.round(cw * cell.item.x);
            int y = getPaddingTop() + Math.round(ch * cell.item.y);
            cell.layout(x, y, x + cell.getMeasuredWidth(), y + cell.getMeasuredHeight());
        }
    }
}
