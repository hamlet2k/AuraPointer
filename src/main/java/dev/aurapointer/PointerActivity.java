package dev.aurapointer;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public final class PointerActivity extends Activity {
    private TargetView field;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setBackgroundResource(R.color.surface);
        int pad = Math.round(12 * getResources().getDisplayMetrics().density);
        layout.setPadding(pad, pad, pad, pad);
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        title.setText(R.string.test_pointer_settings);
        title.setTextSize(23);
        title.setAccessibilityHeading(true);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        Button back = new Button(this);
        back.setText(R.string.back_to_main);
        back.setOnClickListener(v -> {
            if (isTaskRoot()) {
                startActivity(new Intent(this, SettingsActivity.class));
            }
            finish();
        });
        header.addView(back);
        layout.addView(header);
        LinearLayout body = new LinearLayout(this);
        body.setPadding(0, pad, 0, 0);
        layout.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout target = new LinearLayout(this);
        target.setOrientation(LinearLayout.VERTICAL);
        TextView instructions = new TextView(this);
        instructions.setTextSize(16);
        instructions.setText(R.string.test_pointer_hint);
        target.addView(instructions);
        field = new TargetView(this);
        target.addView(field, new LinearLayout.LayoutParams(-1, 0, 1));
        body.addView(target);
        ScrollView controls = new ScrollView(this);
        controls.setBackgroundResource(R.drawable.pointer_panel);
        controls.setPadding(pad, pad, pad, pad);
        controls.addView(new TuningControls(this));
        body.addView(controls);
        body.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (right - left == oldRight - oldLeft) return;
            boolean wide = right - left >= Math.round(600 * getResources().getDisplayMetrics().density);
            body.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
            target.setLayoutParams(wide ? new LinearLayout.LayoutParams(0, -1, 3)
                    : new LinearLayout.LayoutParams(-1, 0, 2));
            LinearLayout.LayoutParams params = wide ? new LinearLayout.LayoutParams(0, -1, 2)
                    : new LinearLayout.LayoutParams(-1, 0, 3);
            if (wide) params.setMarginStart(pad); else params.topMargin = pad;
            controls.setLayoutParams(params);
        });
        setContentView(layout);
    }

    @Override protected void onPause() {
        field.cancelDwell();
        super.onPause();
    }

    private static final class TargetView extends View {
        private static final float[][] TARGETS = {{.72f, .5f}, {.28f, .5f}, {.5f, .25f}, {.5f, .75f}};
        private static final int DWELL_MS = 550;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float density;
        private long enteredAt;
        private int hits;
        private final Runnable scoreHit = () -> {
            hits++;
            enteredAt = 0;
            setContentDescription("Ring target, hits " + hits);
            invalidate();
        };

        TargetView(Context context) {
            super(context);
            density = getResources().getDisplayMetrics().density;
            setContentDescription("Ring target, hits 0");
        }

        private float targetX() { return TARGETS[hits % TARGETS.length][0] * getWidth(); }
        private float targetY() { return TARGETS[hits % TARGETS.length][1] * getHeight(); }
        private float radius() { return Math.min(32 * density, .1f * Math.min(getWidth(), getHeight())); }

        @Override public boolean onHoverEvent(MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_HOVER_ENTER:
                case MotionEvent.ACTION_HOVER_MOVE:
                    boolean inside = Math.hypot(event.getX() - targetX(), event.getY() - targetY()) <= radius();
                    if (!inside) {
                        cancelDwell();
                    } else if (enteredAt == 0) {
                        enteredAt = SystemClock.uptimeMillis();
                        postDelayed(scoreHit, DWELL_MS);
                        invalidate();
                    }
                    return true;
                case MotionEvent.ACTION_HOVER_EXIT:
                    cancelDwell();
                    return true;
                default:
                    return super.onHoverEvent(event);
            }
        }

        void cancelDwell() {
            if (enteredAt == 0) return;
            removeCallbacks(scoreHit);
            enteredAt = 0;
            invalidate();
        }

        @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
            super.onSizeChanged(w, h, oldW, oldH);
            cancelDwell();
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float x = targetX(), y = targetY(), r = radius();
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(3 * density);
            paint.setColor(0xff63d6b6);
            canvas.drawCircle(x, y, r, paint);
            if (enteredAt != 0) {
                float progress = Math.min(1f, (SystemClock.uptimeMillis() - enteredAt) / (float) DWELL_MS);
                paint.setColor(0xfff8cc79);
                paint.setStrokeWidth(6 * density);
                canvas.drawArc(x - r, y - r, x + r, y + r, -90, 360 * progress, false, paint);
                postInvalidateOnAnimation();
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xffedf2f5);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(Math.min(22 * density, r));
            String score = Integer.toString(hits);
            float maxWidth = 1.5f * r;
            float textWidth = paint.measureText(score);
            if (textWidth > maxWidth) paint.setTextSize(paint.getTextSize() * maxWidth / textWidth);
            canvas.drawText(score, x, y - (paint.ascent() + paint.descent()) / 2, paint);
        }
    }
}
