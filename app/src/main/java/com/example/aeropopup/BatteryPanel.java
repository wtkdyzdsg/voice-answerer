package com.example.aeropopup;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.text.NumberFormat;

final class BatteryPanel extends LinearLayout {
    private final BatteryRow overall;
    private final BatteryRow left;
    private final BatteryRow right;

    BatteryPanel(Context context) {
        super(context);
        setOrientation(VERTICAL);
        overall = new BatteryRow(context, "电量");
        left = new BatteryRow(context, "左耳");
        right = new BatteryRow(context, "右耳");
        addView(overall);
        addView(left);
        LayoutParams second = new LayoutParams(-2, -2);
        second.topMargin = dp(7);
        addView(right, second);
        setLevels(-1, -1, -1);
    }

    void setLevels(int leftLevel, int rightLevel, int overallLevel) {
        boolean separated = leftLevel >= 0 || rightLevel >= 0;
        overall.setVisibility(separated ? GONE : VISIBLE);
        left.setVisibility(separated ? VISIBLE : GONE);
        right.setVisibility(separated ? VISIBLE : GONE);
        if (separated) {
            left.setLevel(leftLevel);
            right.setLevel(rightLevel);
        } else {
            overall.setLevel(overallLevel);
        }
    }

    private final class BatteryRow extends LinearLayout {
        private final Meter meter;
        private final TextView value;

        BatteryRow(Context context, String label) {
            super(context);
            setGravity(Gravity.CENTER_VERTICAL);
            addView(batteryText(context, label));
            meter = new Meter(context);
            LayoutParams icon = new LayoutParams(dp(31), dp(17));
            icon.leftMargin = dp(6);
            icon.rightMargin = dp(6);
            addView(meter, icon);
            value = batteryText(context, "");
            value.setMinWidth(dp(38));
            addView(value);
        }

        void setLevel(int level) {
            value.setText(level < 0 ? "—" : NumberFormat.getPercentInstance().format(level / 100d));
            value.setContentDescription(level < 0 ? "电量未知" : null);
            meter.level = level;
            meter.invalidate();
        }
    }

    private static final class Meter extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int level;

        Meter(Context context) {
            super(context);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            canvas.save();
            canvas.scale(getWidth() / 31f, getHeight() / 17f);
            paint.setColor(MainActivity.INK);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.6f);
            canvas.drawRoundRect(1, 1.5f, 27, 15.5f, 3.5f, 3.5f, paint);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawRoundRect(28.5f, 5.6f, 30.5f, 11.4f, 1, 1, paint);
            if (level > 0) {
                paint.setColor(level <= 20 ? 0xfff05b50 : 0xff29ca62);
                canvas.drawRoundRect(3.7f, 4.2f, 3.7f + 20.6f * level / 100f, 12.8f,
                        1.6f, 1.6f, paint);
            }
            canvas.restore();
        }
    }

    private TextView batteryText(Context context, String contents) {
        TextView text = new TextView(context);
        text.setText(contents);
        text.setTextColor(MainActivity.INK);
        text.setTextSize(14);
        text.setSingleLine(true);
        return text;
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
