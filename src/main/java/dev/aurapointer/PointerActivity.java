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
import android.widget.TextView;

public final class PointerActivity extends Activity {
    private TargetView field;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setBackgroundColor(0xff101820);
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        Button back = new Button(this);
        back.setText("Back to settings");
        back.setOnClickListener(v -> {
            if (isTaskRoot()) {
                startActivity(new Intent(this, SettingsActivity.class));
            }
            finish();
        });
        header.addView(back);
        TextView instructions = new TextView(this);
        int pad = Math.round(12 * getResources().getDisplayMetrics().density);
        instructions.setPadding(pad, pad, pad, pad);
        instructions.setTextSize(18);
        instructions.setText("Hold the system cursor inside each ring.");
        header.addView(instructions, new LinearLayout.LayoutParams(0, -2, 1));
        layout.addView(header);
        field = new TargetView(this);
        layout.addView(field, new LinearLayout.LayoutParams(-1, 0, 1));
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
            paint.setTextSize(16 * density);
            canvas.drawText("Hits  " + hits, 12 * density, 24 * density, paint);
        }
    }
}
