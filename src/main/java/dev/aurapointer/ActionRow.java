package dev.aurapointer;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

/** Keeps related actions together and wraps them at their measured text widths. */
final class ActionRow extends ViewGroup {
    private final int gap;

    ActionRow(Context context) {
        super(context);
        gap = Math.round(8 * getResources().getDisplayMetrics().density);
    }

    @Override protected LayoutParams generateDefaultLayoutParams() {
        return new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child.getVisibility() != GONE) measureChild(child, widthSpec, MeasureSpec.UNSPECIFIED);
        }
        setMeasuredDimension(width, resolveSize(arrange(width, false), heightSpec));
    }

    @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        arrange(right - left, true);
    }

    private int arrange(int width, boolean layout) {
        int available = width - getPaddingLeft() - getPaddingRight();
        int used = 0, y = getPaddingTop(), lineHeight = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == GONE) continue;
            int w = child.getMeasuredWidth(), h = child.getMeasuredHeight();
            if (used > 0 && used + gap + w > available) {
                used = 0;
                y += lineHeight + gap;
                lineHeight = 0;
            }
            if (used > 0) used += gap;
            if (layout) {
                int x = getLayoutDirection() == LAYOUT_DIRECTION_RTL
                        ? width - getPaddingRight() - used - w : getPaddingLeft() + used;
                child.layout(x, y, x + w, y + h);
            }
            used += w;
            lineHeight = Math.max(lineHeight, h);
        }
        return lineHeight == 0 ? 0 : y + lineHeight + getPaddingBottom();
    }
}
