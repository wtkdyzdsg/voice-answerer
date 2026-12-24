package com.example.aeropopup;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

final class SettingsDialog extends Dialog {
    private final Activity activity;
    private final LinearLayout panel;
    final LinearLayout content;

    SettingsDialog(Activity activity, String title) {
        super(activity, R.style.SettingsDialogTheme);
        this.activity = activity;
        panel = column();
        panel.setPadding(dp(18), dp(20), dp(18), dp(16));
        panel.setBackground(shape(Color.WHITE, 26));
        panel.setFocusableInTouchMode(true);

        TextView heading = text(title, 20, MainActivity.INK);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        panel.addView(heading, new LinearLayout.LayoutParams(-1, -2));
        content = column();
        LinearLayout.LayoutParams body = new LinearLayout.LayoutParams(-1, -2);
        body.topMargin = dp(15);
        panel.addView(content, body);
        setContentView(panel);
        setCanceledOnTouchOutside(true);
    }

    void show(boolean keyboard) {
        Window window = getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setDimAmount(.30f);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | (keyboard ? WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
                : WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN));
        if (!keyboard) panel.requestFocus();
        super.show();
        int width;
        if (Build.VERSION.SDK_INT >= 30) {
            width = activity.getWindowManager().getCurrentWindowMetrics().getBounds().width();
        } else {
            width = activity.getResources().getDisplayMetrics().widthPixels;
        }
        window.setLayout(Math.min(dp(420), Math.max(1, width - dp(40))), -2);
    }

    void addField(EditText field) {
        field.setSingleLine(true);
        field.setTextColor(MainActivity.INK);
        field.setHintTextColor(MainActivity.MUTED);
        field.setTextSize(15);
        field.setPadding(dp(14), dp(9), dp(14), dp(9));
        field.setMinHeight(dp(48));
        field.setBackground(shape(MainActivity.PAGE, 14));
        content.addView(field, new LinearLayout.LayoutParams(-1, -2));
    }

    void addDescription(String description) {
        TextView value = text(description, 13, MainActivity.MUTED);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(10);
        content.addView(value, params);
    }

    void addOption(String label, boolean selected, Runnable action) {
        View row = item(label, null, selected);
        row.setOnClickListener(view -> action.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(6);
        content.addView(row, params);
    }

    View item(String label, android.graphics.drawable.Drawable icon, boolean selected) {
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(13), dp(5), dp(12), dp(5));
        row.setMinimumHeight(dp(49));
        int color = selected ? 0xffedf4ff : MainActivity.PAGE;
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(0x202a7ef5), shape(color, 14), null));
        if (icon != null) {
            ImageView image = new ImageView(activity);
            image.setImageDrawable(icon);
            image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(29), dp(29));
            params.setMarginEnd(dp(11));
            row.addView(image, params);
        }
        TextView title = text(label, 15, selected ? MainActivity.BLUE : MainActivity.INK);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        if (selected) title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        row.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        if (selected) {
            TextView check = text("✓", 18, MainActivity.BLUE);
            check.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            row.addView(check);
            row.setSelected(true);
        }
        return row;
    }

    void addActions(String reset, Runnable onReset, String confirm, Runnable onConfirm) {
        LinearLayout actions = new LinearLayout(activity);
        actions.setGravity(Gravity.END);
        LinearLayout.LayoutParams footer = new LinearLayout.LayoutParams(-1, -2);
        footer.topMargin = dp(15);
        panel.addView(actions, footer);
        if (reset != null) {
            TextView resetButton = action(reset, false, onReset);
            actions.addView(resetButton);
        }
        View gap = new View(activity);
        actions.addView(gap, new LinearLayout.LayoutParams(0, 1, 1));
        actions.addView(action("取消", false, this::dismiss));
        if (confirm != null) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
            params.setMarginStart(dp(7));
            actions.addView(action(confirm, true, onConfirm), params);
        }
    }

    private TextView action(String label, boolean primary, Runnable action) {
        TextView button = text(label, 14, primary ? Color.WHITE : MainActivity.INK);
        button.setGravity(Gravity.CENTER);
        button.setMinHeight(dp(44));
        button.setPadding(dp(12), dp(6), dp(12), dp(6));
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(primary ? 0x30ffffff : 0x140d1b30),
                shape(primary ? MainActivity.BLUE : MainActivity.PAGE, 14), null));
        button.setFocusable(true);
        button.setOnClickListener(view -> action.run());
        return button;
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(activity);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private TextView text(String label, int size, int color) {
        TextView view = new TextView(activity);
        view.setText(label);
        view.setTextSize(size);
        view.setTextColor(color);
        return view;
    }

    private GradientDrawable shape(int color, int radius) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(dp(radius));
        return background;
    }

    private int dp(float value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}
