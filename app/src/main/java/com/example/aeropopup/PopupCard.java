package com.example.aeropopup;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.graphics.Typeface;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

final class PopupCard extends LinearLayout {
    private final SharedPreferences prefs;
    private final DeviceProfiles.Profile profile;
    private final ImageView artwork;
    private final BatteryPanel batteryPanel;
    private boolean backdropBlur;

    PopupCard(Context context, SharedPreferences prefs, DeviceProfiles.Profile profile,
            Runnable settingsAction, Runnable musicAction) {
        super(context);
        this.prefs = prefs;
        this.profile = profile;
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);
        setPadding(dp(16), dp(12), dp(16), dp(13));

        TextView title = new TextView(context);
        title.setText(profile.name());
        title.setTextColor(MainActivity.INK);
        title.setTextSize(17);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setGravity(Gravity.CENTER);
        addView(title, new LayoutParams(-1, -2));

        artwork = new ImageView(context);
        artwork.setScaleType(ImageView.ScaleType.FIT_CENTER);
        artwork.setImageDrawable(loadArtwork());
        LayoutParams image = new LayoutParams(-1, 0, 1);
        image.topMargin = dp(3);
        image.bottomMargin = dp(5);
        FrameLayout imageArea = new FrameLayout(context);
        imageArea.addView(artwork, new FrameLayout.LayoutParams(-1, -1));
        if (prefs.getBoolean(MainActivity.SHOW_BATTERY, false)) {
            LinearLayout middle = new LinearLayout(context);
            middle.setGravity(Gravity.CENTER_VERTICAL);
            middle.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            middle.addView(imageArea, new LayoutParams(0, -1, 1));
            batteryPanel = new BatteryPanel(context);
            LayoutParams panel = new LayoutParams(-2, -2);
            panel.leftMargin = dp(8);
            middle.addView(batteryPanel, panel);
            addView(middle, image);
        } else {
            batteryPanel = null;
            addView(imageArea, image);
        }
        updateArtwork();

        LinearLayout buttons = new LinearLayout(context);
        LayoutParams left = new LayoutParams(0, -2, 1);
        left.setMarginEnd(dp(8));
        buttons.addView(button("设置", 0xffebedf0, MainActivity.INK, settingsAction), left);
        buttons.addView(button("音乐", MainActivity.BLUE, Color.WHITE, musicAction),
                new LayoutParams(0, -2, 1));
        addView(buttons, new LayoutParams(-1, -2));
        updateSurface();
    }

    void setBatteryLevels(int left, int right, int overall) {
        if (batteryPanel != null) batteryPanel.setLevels(left, right, overall);
    }

    void showBatteryExample() {
        setBatteryLevels(100, 75, -1);
    }

    void updateArtwork() {
        float scale = profile.artwork(DeviceProfiles.IMAGE_SCALE, 100) / 100f;
        artwork.setScaleX(scale);
        artwork.setScaleY(scale);
        artwork.setTranslationX(dp(profile.artwork(DeviceProfiles.IMAGE_X, 0)));
        artwork.setTranslationY(dp(profile.artwork(DeviceProfiles.IMAGE_Y, 0)));
    }

    void setBackdropBlur(boolean enabled) {
        backdropBlur = enabled;
        updateSurface();
    }

    void updateSurface() {
        int style = prefs.getInt(MainActivity.STYLE, 0);
        int radius = dp(prefs.getInt(MainActivity.CORNER, 24));
        if (style == 0) {
            setBackground(surface(radius, 0xfff9fafc, 0xfff5f7fa));
        } else {
            GradientDrawable matte = backdropBlur
                    ? surface(radius, 0xd0ffffff, 0xbbeef4fd, 0xccdce8f7)
                    : surface(radius, 0xf6ffffff, 0xe6eef4fc, 0xf4dce8f7);
            matte.setStroke(dp(1), 0xdfffffff);
            setBackground(matte);
        }
        setElevation(dp(style == 0 ? 2 : 5));
    }

    private GradientDrawable surface(int radius, int... tones) {
        GradientDrawable shape = new GradientDrawable(GradientDrawable.Orientation.TL_BR, tones);
        shape.setCornerRadius(Math.max(0, radius));
        return shape;
    }

    private Drawable loadArtwork() {
        try {
            ImageDecoder.Source source = profile.imageSource();
            if (source != null) return ArtworkImages.decode(source);
        } catch (java.io.IOException | RuntimeException ignored) {
            // An unreadable image falls back to the bundled artwork.
        }
        return getContext().getDrawable(R.drawable.earbuds_default);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (artwork.getDrawable() instanceof Animatable) ((Animatable) artwork.getDrawable()).start();
    }

    @Override protected void onDetachedFromWindow() {
        if (artwork.getDrawable() instanceof Animatable) ((Animatable) artwork.getDrawable()).stop();
        super.onDetachedFromWindow();
    }

    private TextView button(String label, int color, int textColor, Runnable action) {
        TextView button = new TextView(getContext());
        button.setText(label);
        button.setTextSize(14);
        button.setTextColor(textColor);
        button.setGravity(Gravity.CENTER);
        button.setMinHeight(dp(44));
        button.setPadding(dp(8), dp(5), dp(8), dp(5));
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(15));
        button.setBackground(action == null ? shape
                : new RippleDrawable(ColorStateList.valueOf(0x240e2038), shape, null));
        if (action != null) {
            button.setOnClickListener(view -> action.run());
            button.setFocusable(true);
        }
        return button;
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
