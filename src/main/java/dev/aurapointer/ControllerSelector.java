package dev.aurapointer;

import android.content.Context;
import android.graphics.Typeface;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;

/** Selecting a source only changes the detail pane. Starting or switching is explicit. */
final class ControllerSelector extends RadioGroup {
    enum Source { PUCK, BLUETOOTH, NETWORK, BROWSER }
    private final RadioButton[] rows = new RadioButton[Source.values().length];

    ControllerSelector(Context context, java.util.function.Consumer<Source> select) {
        super(context);
        setOrientation(LinearLayout.VERTICAL);
        String[] labels = {"Aura puck", "Bluetooth phone", "Network device", "Browser trackpad"};
        for (Source source : Source.values()) {
            RadioButton row = new RadioButton(context);
            row.setId(View.generateViewId());
            row.setText(labels[source.ordinal()]);
            row.setTextSize(16);
            row.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            row.setMinHeight(Math.round(48 * getResources().getDisplayMetrics().density));
            addView(row);
            rows[source.ordinal()] = row;
            row.setOnClickListener(view -> select.accept(source));
        }
    }

    void row(Source source, String label, boolean visible) {
        RadioButton row = rows[source.ordinal()];
        row.setVisibility(visible ? VISIBLE : GONE);
        row.setText(label);
    }

    void select(Source source) { if (source == null) clearCheck(); else check(rows[source.ordinal()].getId()); }
}
