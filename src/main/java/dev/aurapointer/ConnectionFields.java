package dev.aurapointer;

import android.content.Context;
import android.text.InputFilter;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

final class ConnectionFields {
    static EditText add(LinearLayout parent, String label, int type, int limit) {
        Context context = parent.getContext();
        TextView caption = new TextView(context);
        caption.setText(label);
        caption.setTextSize(14);
        caption.setTextColor(context.getColor(R.color.muted));
        caption.setPadding(0, Math.round(8 * context.getResources().getDisplayMetrics().density), 0, 0);
        parent.addView(caption);
        EditText field = new EditText(context);
        field.setId(View.generateViewId());
        caption.setLabelFor(field.getId());
        field.setSingleLine(true);
        field.setContentDescription(label);
        field.setInputType(type);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(limit)});
        parent.addView(field);
        return field;
    }

    static EditText number(LinearLayout parent, String label, int digits, boolean secret) {
        return add(parent, label, InputType.TYPE_CLASS_NUMBER
                | (secret ? InputType.TYPE_NUMBER_VARIATION_PASSWORD : 0), digits);
    }

    static int port(EditText field) {
        String value = field.getText().toString().trim();
        if (value.matches("[0-9]{1,5}")) {
            int port = Integer.parseInt(value);
            if (port >= 1 && port <= 65535) return port;
        }
        field.setError("Enter a port between 1 and 65535.");
        return 0;
    }
}
