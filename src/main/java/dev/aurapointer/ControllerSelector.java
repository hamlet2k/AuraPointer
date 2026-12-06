package dev.aurapointer;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;

/** Rows open controller details. Their status is independent of which details are open. */
final class ControllerSelector extends LinearLayout {
    enum Source { PUCK, BLUETOOTH, NETWORK, BROWSER }
    enum Status {
        ACTIVE("Active"), CONNECTED("Connected"), PAUSED("Wrist paused"), HANDS("Using hands"),
        READY("Ready"), OFFLINE("Offline"), STARTING("Starting…"), WAITING("Waiting for browser"),
        SETUP("Setup needed"), UNKNOWN("Status unavailable"), SAVED("Saved"), PAIRED("Paired"),
        CHECK("Check connection"), WIRELESS_OFF("Wireless debugging off");
        final String label;
        Status(String label) { this.label = label; }
    }
    private final Button[] rows = new Button[Source.values().length];
    private final boolean puck = AuraHardware.isPuck();
    private final String[] descriptions = new String[rows.length];
    private final Status[] statuses = new Status[rows.length];
    String statusLabel(Source source) { return statuses[source.ordinal()].label; }

    ControllerSelector(Context context, java.util.function.Consumer<Source> viewDetails) {
        super(context);
        setOrientation(VERTICAL);
        for (Source source : Source.values()) {
            Button row = new Button(context);
            row.setId(generateViewId());
            row.setTextSize(16);
            row.setAllCaps(false);
            row.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            row.setBackgroundResource(R.drawable.controller_row);
            row.setTextColor(context.getColor(R.color.ink));
            row.setPaddingRelative(dp(10), dp(7), dp(10), dp(7));
            row.setCompoundDrawablePadding(dp(12));
            row.setMinHeight(dp(64));
            row.setOnClickListener(v -> viewDetails.accept(source));
            rows[source.ordinal()] = row;
            LayoutParams bounds=new LayoutParams(-1,-2);
            bounds.bottomMargin=dp(6);
            addView(row,bounds);
        }
    }

    void row(Source source, String name, Status status, boolean visible) {
        int index = source.ordinal();
        Button row = rows[index];
        statuses[index]=status;
        row.setVisibility(visible ? VISIBLE : GONE);
        String description = name + ", " + status.label;
        if (!visible || description.equals(descriptions[index])) return;
        descriptions[index] = description;
        String title = puck && source == Source.NETWORK ? "Network device" : name;
        String method = puck && source == Source.PUCK ? "Built-in · " : puck && source == Source.NETWORK ? "Wi-Fi · " : "";
        SpannableString text = new SpannableString(title + "\n" + method + status.label);
        text.setSpan(new StyleSpan(Typeface.BOLD), 0, title.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        int color = getContext().getColor(status == Status.ACTIVE ? R.color.mint : R.color.muted);
        text.setSpan(new ForegroundColorSpan(color), title.length() + 1, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        text.setSpan(new RelativeSizeSpan(.85f), title.length() + 1, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        row.setText(text);
        row.setContentDescription(description);
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(status == Status.ACTIVE ? color : 0xff86999d);
        dot.setBounds(0, 0, dp(10), dp(10));
        android.graphics.drawable.LayerDrawable badge = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{
                ControllerUi.shape(getContext(),0xff253a40,0,8),
                ControllerUi.icon(getContext(),ControllerUi.symbol(source),22,getContext().getColor(R.color.muted))});
        badge.setLayerSize(1,dp(22),dp(22)); badge.setLayerGravity(1,Gravity.CENTER);
        badge.setBounds(0,0,dp(38),dp(38));
        row.setCompoundDrawablesRelative(badge,null,dot,null);
    }

    void viewDetails(Source source) {
        for (Source option : Source.values()) rows[option.ordinal()].setActivated(option == source);
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
