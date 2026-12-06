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
        SETUP("Setup needed"), UNKNOWN("Status unavailable"), SAVED("Saved");
        final String label;
        Status(String label) { this.label = label; }
    }
    private final Button[] rows = new Button[Source.values().length];
    private final String[] descriptions = new String[rows.length];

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
            row.setMinHeight(dp(52));
            row.setOnClickListener(v -> viewDetails.accept(source));
            rows[source.ordinal()] = row;
            addView(row, -1, -2);
        }
    }

    void row(Source source, String name, Status status, boolean visible) {
        int index = source.ordinal();
        Button row = rows[index];
        row.setVisibility(visible ? VISIBLE : GONE);
        String description = name + ", " + status.label;
        if (!visible || description.equals(descriptions[index])) return;
        descriptions[index] = description;
        SpannableString text = new SpannableString(name + "\n" + status.label);
        text.setSpan(new StyleSpan(Typeface.BOLD), 0, name.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        int color = getContext().getColor(status == Status.ACTIVE ? R.color.mint : R.color.muted);
        text.setSpan(new ForegroundColorSpan(color), name.length() + 1, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        text.setSpan(new RelativeSizeSpan(.82f), name.length() + 1, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        row.setText(text);
        row.setContentDescription(description);
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(status == Status.ACTIVE ? color : 0xff86999d);
        dot.setBounds(0, 0, dp(10), dp(10));
        row.setCompoundDrawablesRelative(dot, null, null, null);
    }

    void viewDetails(Source source) {
        for (Source option : Source.values()) rows[option.ordinal()].setActivated(option == source);
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
