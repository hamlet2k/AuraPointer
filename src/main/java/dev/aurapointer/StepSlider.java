package dev.aurapointer;

import android.content.Context;
import android.view.Gravity;
import android.view.MotionEvent;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import java.util.function.IntConsumer;

/** A drag previews a value. A release, step button or accessibility action commits it. */
final class StepSlider extends LinearLayout {
    private final SeekBar bar;
    private final Button minus, plus;
    private final IntConsumer display, apply;
    private int saved, dragStart;
    private boolean dragging, cancelled;

    StepSlider(Context context, String name, int min, int max, int value, IntConsumer display, IntConsumer apply) {
        super(context);
        this.display = display;
        this.apply = apply;
        saved = value;
        setGravity(Gravity.CENTER_VERTICAL);
        int size = Math.round(48 * getResources().getDisplayMetrics().density);
        bar = new SeekBar(context, null, 0, R.style.TuningRange);
        bar.setContentDescription(name);
        bar.setMin(min);
        bar.setMax(max);
        bar.setProgress(value);
        minus = stepButton("−", "Decrease " + name, -1);
        plus = stepButton("+", "Increase " + name, 1);
        addView(minus, size, size);
        addView(bar, new LayoutParams(0, size, 1));
        addView(plus, size, size);
        bar.setOnTouchListener((view, event) -> {
            // SeekBar sends onStopTrackingTouch for both UP and CANCEL.
            cancelled = event.getActionMasked() == MotionEvent.ACTION_CANCEL;
            return false;
        });
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onStartTrackingTouch(SeekBar slider) {
                dragStart = slider.getProgress();
                dragging = true;
                render(dragStart);
            }
            @Override public void onProgressChanged(SeekBar slider, int progress, boolean fromUser) {
                render(progress);
                if (fromUser && !dragging) commit(progress);
            }
            @Override public void onStopTrackingTouch(SeekBar slider) {
                boolean accept = dragging && !cancelled && isEnabled() && slider.getProgress() != dragStart;
                dragging = false;
                if (accept && slider.getProgress() != saved) commit(slider.getProgress());
                else setProgress(saved);
                render(slider.getProgress());
            }
        });
        render(value);
    }

    private Button stepButton(String glyph, String description, int step) {
        Button button = new Button(getContext(), null, android.R.attr.borderlessButtonStyle);
        button.setText(glyph);
        button.setTextSize(22);
        button.setPadding(0, 0, 0, 0);
        button.setContentDescription(description);
        button.setOnClickListener(v -> commit(saved + step));
        return button;
    }

    private void render(int value) {
        display.accept(value);
        minus.setEnabled(isEnabled() && !dragging && value > bar.getMin());
        plus.setEnabled(isEnabled() && !dragging && value < bar.getMax());
    }

    private void commit(int value) {
        if (!isEnabled() || dragging || value == saved || value < bar.getMin() || value > bar.getMax()) return;
        setProgress(value);
        apply.accept(value);
    }

    int getProgress() { return saved; }

    void setProgress(int value) {
        saved = value;
        if (!dragging && bar.getProgress() != value) bar.setProgress(value);
    }

    void setEditable(boolean enabled) {
        if (isEnabled() == enabled) return;
        setEnabled(enabled);
        bar.setEnabled(enabled);
        if (!enabled) dragging = false;
        setProgress(saved);
        render(bar.getProgress());
    }

    @Override protected void onDetachedFromWindow() {
        dragging = false;
        setProgress(saved);
        render(saved);
        super.onDetachedFromWindow();
    }
}
