package dev.aurapointer;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

final class ControllerUi {
    static int dp(Context c, int n) { return Math.round(n * c.getResources().getDisplayMetrics().density); }
    static GradientDrawable shape(Context c, int fill, int border, int radius) {
        GradientDrawable result = new GradientDrawable();
        result.setColor(fill);
        result.setCornerRadius(dp(c,radius));
        if (border != 0) result.setStroke(dp(c,1), border);
        return result;
    }
    static void interactive(View v) {
        TypedValue value = new TypedValue();
        v.getContext().getTheme().resolveAttribute(android.R.attr.selectableItemBackground, value, true);
        v.setBackgroundResource(value.resourceId);
    }
    static Drawable icon(Context c, int resource, int size, int color) {
        Drawable d = c.getDrawable(resource).mutate();
        d.setTint(color);
        d.setBounds(0,0,dp(c,size),dp(c,size));
        return d;
    }
    static int symbol(ControllerSelector.Source source) {
        switch (source) {
            case PUCK: return R.drawable.ic_nav_puck;
            case NETWORK: return R.drawable.ic_nav_wifi;
            case BLUETOOTH: return R.drawable.ic_nav_bluetooth;
            case BROWSER: return R.drawable.ic_nav_display;
            default: throw new AssertionError(source);
        }
    }
    static ImageView badge(Context c, int resource) {
        ImageView badge = new ImageView(c);
        badge.setImageDrawable(icon(c,resource,22,c.getColor(R.color.mint)));
        badge.setScaleType(ImageView.ScaleType.CENTER);
        badge.setBackground(shape(c,0xff27403f,0,9));
        badge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return badge;
    }
    static TextView text(Context c, String value, int size, boolean bold) {
        TextView t = new TextView(c);
        t.setText(value); t.setTextSize(size);
        t.setTextColor(c.getColor(bold ? R.color.ink : R.color.muted));
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }
    static void textAction(Button b) {
        Context c=b.getContext();
        interactive(b);
        b.setStateListAnimator(null);
        b.setTextColor(c.getColor(R.color.mint));
        b.setPaddingRelative(dp(c,10),0,dp(c,10),0);
        b.setMinHeight(dp(c,48));
    }
    static void buttonIcon(Button b, int res, int size, int color) {
        b.setCompoundDrawablesRelative(icon(b.getContext(),res,size,color),null,null,null);
        b.setCompoundDrawablePadding(dp(b.getContext(),7));
    }
    static LinearLayout item(Context c, int resource, String title, String subtitle, String end, Runnable action) {
        LinearLayout row = new LinearLayout(c);
        interactive(row);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPaddingRelative(dp(c,12),dp(c,9),dp(c,12),dp(c,9));
        row.setMinimumHeight(dp(c,62));
        row.addView(badge(c,resource),dp(c,40),dp(c,40));
        LinearLayout copy = new LinearLayout(c);
        copy.setOrientation(LinearLayout.VERTICAL);
        copy.setPaddingRelative(dp(c,12),0,dp(c,5),0);
        row.addView(copy,new LinearLayout.LayoutParams(0,-2,1));
        copy.addView(text(c,title,16,true));
        if (!subtitle.isEmpty()) copy.addView(text(c,subtitle,14,false));
        TextView tail=text(c,end,14,false);
        tail.setCompoundDrawablesRelative(null,null,icon(c,R.drawable.ic_nav_chevron,16,c.getColor(R.color.muted)),null);
        row.addView(tail);
        row.setContentDescription(title + (subtitle.isEmpty() ? "" : ", " + subtitle) + (end.isEmpty() ? "" : ", " + end));
        row.setFocusable(true); row.setOnClickListener(v -> action.run());
        return row;
    }
    static void line(LinearLayout parent) {
        View rule=new View(parent.getContext());
        rule.setBackgroundColor(parent.getContext().getColor(R.color.panel_border));
        parent.addView(rule,-1,dp(parent.getContext(),1));
    }
}
