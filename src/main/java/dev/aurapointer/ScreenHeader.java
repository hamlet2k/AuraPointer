package dev.aurapointer;

import android.app.Activity;
import android.content.Intent;
import android.view.Gravity;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

final class ScreenHeader extends LinearLayout {
    private final TextView heading;
    void setTitle(String title) { heading.setText(title); }
    ScreenHeader(Activity page, String title) {
        super(page);
        setGravity(Gravity.CENTER_VERTICAL);
        float density = getResources().getDisplayMetrics().density;
        int touchSize = Math.round(48 * density);
        ImageButton back = new ImageButton(page, null, android.R.attr.borderlessButtonStyle);
        back.setImageResource(R.drawable.ic_back);
        back.setScaleType(ImageView.ScaleType.CENTER);
        back.setPadding(0, 0, 0, 0);
        back.setContentDescription(getResources().getString(R.string.back_to_main));
        back.setTooltipText(back.getContentDescription());
        back.setOnClickListener(v -> {
            if (page.isTaskRoot()) page.startActivity(new Intent(page, SettingsActivity.class));
            page.finish();
        });
        addView(back, new LayoutParams(touchSize, touchSize));
        heading = new TextView(page);
        heading.setText(title);
        heading.setTextColor(page.getColor(R.color.ink));
        heading.setTextSize(23);
        heading.setTypeface(android.graphics.Typeface.DEFAULT,android.graphics.Typeface.BOLD);
        heading.setAccessibilityHeading(true);
        heading.setPaddingRelative(Math.round(8 * density), 0, 0, 0);
        addView(heading, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
    }
}
