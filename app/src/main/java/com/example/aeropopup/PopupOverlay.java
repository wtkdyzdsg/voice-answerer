package com.example.aeropopup;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Dialog;
import android.bluetooth.BluetoothDevice;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.view.Display;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.WindowMetrics;
import android.view.animation.PathInterpolator;
import android.widget.Toast;
import java.util.function.Consumer;

final class PopupOverlay {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final int TYPE = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
    private static PopupOverlay current;

    private final Context app;
    private final Dialog dialog;
    private final Window window;
    private final WindowManager manager;
    private final PopupCard card;
    private final View animatedSurface;
    private final int blurRadius;
    private final Runnable timeout = () -> close(null);
    private Consumer<Boolean> blurListener;
    private HeadsetBattery battery;
    private ValueAnimator animator;
    private boolean blurEnabled;
    private boolean closing;
    private boolean detached;
    private float progress;
    private int appliedBlurRadius;

    private PopupOverlay(Context context, DeviceProfiles.Profile profile, BluetoothDevice device, int transport) {
        app = context.getApplicationContext();
        Context surfaceContext = windowContext(app);
        manager = surfaceContext.getSystemService(WindowManager.class);
        SharedPreferences prefs = app.getSharedPreferences(MainActivity.PREF, Context.MODE_PRIVATE);
        int style = prefs.getInt(MainActivity.STYLE, 0);
        blurRadius = style == 0 ? 0 : dp(surfaceContext, 28);
        card = new PopupCard(surfaceContext, prefs, profile,
                () -> close(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)),
                () -> openMusic(prefs));
        card.setElevation(0);
        card.setOnTouchListener(new View.OnTouchListener() {
            private float x, y;
            @Override public boolean onTouch(View view, MotionEvent event) {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    x = event.getRawX();
                    y = event.getRawY();
                } else if (event.getActionMasked() == MotionEvent.ACTION_UP
                        && (Math.abs(event.getRawX() - x) > dp(surfaceContext, 20)
                        || Math.abs(event.getRawY() - y) > dp(surfaceContext, 20))) {
                    close(null);
                }
                return true;
            }
        });

        dialog = new Dialog(surfaceContext, R.style.PopupWindowTheme) {
            @Override public boolean dispatchTouchEvent(MotionEvent event) {
                if (event.getActionMasked() == MotionEvent.ACTION_OUTSIDE) {
                    close(null);
                    return true;
                }
                return super.dispatchTouchEvent(event);
            }
        };
        dialog.setContentView(card);
        dialog.setCancelable(false);
        window = dialog.getWindow();
        window.setType(TYPE);
        window.setDimAmount(0f);
        GradientDrawable clip = new GradientDrawable();
        clip.setColor(Color.TRANSPARENT);
        clip.setCornerRadius(dp(surfaceContext, prefs.getInt(MainActivity.CORNER, 24)));
        window.setBackgroundDrawable(clip);
        WindowManager.LayoutParams params = layout(surfaceContext, prefs, window.getAttributes());
        window.setAttributes(params);
        // The window background owns the blur. Move its decor and the card together.
        animatedSurface = window.getDecorView();
        render(ValueAnimator.areAnimatorsEnabled() ? 0f : 1f);
        dialog.show();

        if (Build.VERSION.SDK_INT >= 31 && blurRadius > 0) {
            blurListener = enabled -> {
                if (detached) return;
                blurEnabled = enabled;
                card.setBackdropBlur(enabled);
                updateBlur();
            };
            manager.addCrossWindowBlurEnabledListener(blurListener);
        }
        animateTo(1f, 310, null);
        int seconds = prefs.getInt(MainActivity.DURATION, MainActivity.DEFAULT_DURATION);
        if (seconds > 0) MAIN.postDelayed(timeout, seconds * 1000L);
        if (device == null) {
            card.showBatteryExample();
        } else if (prefs.getBoolean(MainActivity.SHOW_BATTERY, false)) {
            battery = new HeadsetBattery(app, device, card::setBatteryLevels);
            battery.onConnected(transport);
        }
        Log.i("AeroPopup", "Popup shown");
    }

    static boolean show(Context context, DeviceProfiles.Profile profile) {
        return show(context, profile, null, BluetoothDevice.TRANSPORT_AUTO);
    }

    static boolean show(Context context, DeviceProfiles.Profile profile, BluetoothDevice device, int transport) {
        if (!Settings.canDrawOverlays(context)) return false;
        if (current != null) current.remove(null);
        try {
            current = new PopupOverlay(context, profile, device, transport);
            return true;
        } catch (WindowManager.BadTokenException | WindowManager.InvalidDisplayException
                | SecurityException exception) {
            Log.w("AeroPopup", "Overlay was not permitted", exception);
            return false;
        }
    }

    static boolean offerBatteryLink(BluetoothDevice device, int transport) {
        if (current == null || current.battery == null || !current.battery.matches(device)) return false;
        if (!current.closing) current.battery.onConnected(transport);
        return true;
    }

    private void render(float fraction) {
        progress = fraction;
        float remaining = 1f - fraction;
        animatedSurface.setAlpha(fraction);
        animatedSurface.setTranslationY(dp(card.getContext(), closing ? 26 : 16) * remaining);
        animatedSurface.setScaleX(1f - .05f * remaining);
        animatedSurface.setScaleY(1f - .05f * remaining);
        updateBlur();
    }

    private void updateBlur() {
        if (Build.VERSION.SDK_INT < 31) return;
        // A small blur is still visible behind a nearly transparent card.
        float strength = closing ? progress * progress : progress;
        int target = blurEnabled ? Math.round(blurRadius * strength) : 0;
        if (target == appliedBlurRadius) return;
        appliedBlurRadius = target;
        window.setBackgroundBlurRadius(target);
    }

    private void animateTo(float target, int duration, Runnable done) {
        stopAnimation();
        if (!ValueAnimator.areAnimatorsEnabled()) {
            render(target);
            if (done != null) done.run();
            return;
        }
        animator = ValueAnimator.ofFloat(progress, target);
        animator.setDuration(duration);
        animator.setInterpolator(closing ? new PathInterpolator(.36f, 0f, .68f, 1f)
                : new PathInterpolator(.18f, .86f, .24f, 1f));
        animator.addUpdateListener(animation -> render((float) animation.getAnimatedValue()));
        if (done != null) {
            animator.addListener(new AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(Animator ignored) { done.run(); }
            });
        }
        animator.start();
    }

    private void stopAnimation() {
        if (animator == null) return;
        animator.removeAllListeners();
        animator.removeAllUpdateListeners();
        animator.cancel();
        animator = null;
    }

    private void openMusic(SharedPreferences prefs) {
        Intent launch = MusicApps.launchIntent(prefs.getString(MainActivity.MUSIC, null));
        if (launch == null) {
            Toast.makeText(app, "请在耳机弹窗设置中选择音乐应用", Toast.LENGTH_SHORT).show();
        }
        close(launch);
    }

    private void close(Intent launch) {
        if (closing || detached) return;
        closing = true;
        MAIN.removeCallbacks(timeout);
        animateTo(0f, 380, () -> remove(launch));
    }

    private void remove(Intent launch) {
        if (detached) return;
        detached = true;
        MAIN.removeCallbacks(timeout);
        stopAnimation();
        if (battery != null) battery.close();
        if (Build.VERSION.SDK_INT >= 31 && blurListener != null) {
            manager.removeCrossWindowBlurEnabledListener(blurListener);
        }
        if (launch != null) {
            try {
                app.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (android.content.ActivityNotFoundException | SecurityException ignored) {
                Toast.makeText(app, "无法打开目标应用", Toast.LENGTH_SHORT).show();
            }
        }
        dialog.dismiss();
        if (current == this) current = null;
        Log.i("AeroPopup", "Popup dismissed");
    }

    static int maxVerticalDp(Context context, int heightDp) {
        Context surface = windowContext(context.getApplicationContext());
        int travel = travel(surface, availableArea(surface).height(), heightDp);
        return Math.max(0, Math.round(travel / surface.getResources().getDisplayMetrics().density));
    }

    static int verticalDp(Context context, SharedPreferences prefs) {
        if (prefs.contains(MainActivity.Y_DP)) return prefs.getInt(MainActivity.Y_DP, 0);
        int max = maxVerticalDp(context, prefs.getInt(MainActivity.HEIGHT, 230));
        int migrated = Math.round(max * prefs.getInt("y", 12) / 100f);
        prefs.edit().putInt(MainActivity.Y_DP, migrated).remove("y").apply();
        return migrated;
    }

    private static Context windowContext(Context app) {
        Display display = app.getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
        if (display == null) return app;
        Context displayContext = app.createDisplayContext(display);
        return Build.VERSION.SDK_INT >= 30 ? displayContext.createWindowContext(TYPE, null) : displayContext;
    }

    private static Rect availableArea(Context surface) {
        WindowManager manager = surface.getSystemService(WindowManager.class);
        if (Build.VERSION.SDK_INT >= 30) {
            WindowMetrics metrics = manager.getCurrentWindowMetrics();
            Rect bounds = metrics.getBounds();
            Insets insets = metrics.getWindowInsets().getInsetsIgnoringVisibility(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            return new Rect(insets.left, insets.top, bounds.width() - insets.right,
                    bounds.height() - insets.bottom);
        }
        android.util.DisplayMetrics metrics = new android.util.DisplayMetrics();
        manager.getDefaultDisplay().getMetrics(metrics);
        return new Rect(0, 0, metrics.widthPixels, metrics.heightPixels);
    }

    private static int fitted(Context context, int availablePx, int sizeDp) {
        return Math.max(1, Math.min(dp(context, sizeDp), availablePx - 2 * dp(context, 8)));
    }

    private static int travel(Context context, int availablePx, int sizeDp) {
        return Math.max(0, availablePx - 2 * dp(context, 8) - fitted(context, availablePx, sizeDp));
    }

    private static WindowManager.LayoutParams layout(Context context, SharedPreferences prefs,
            WindowManager.LayoutParams params) {
        Rect area = availableArea(context);
        int width = prefs.getInt(MainActivity.WIDTH, 320);
        int height = prefs.getInt(MainActivity.HEIGHT, 230);
        int margin = dp(context, 8);
        params.width = fitted(context, area.width(), width);
        params.height = fitted(context, area.height(), height);
        params.format = PixelFormat.TRANSLUCENT;
        params.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED;
        params.windowAnimations = 0;
        if (Build.VERSION.SDK_INT >= 30) {
            params.flags |= WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
            params.setFitInsetsTypes(0);
            params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        }
        params.gravity = Gravity.TOP | Gravity.LEFT;
        params.x = area.left + margin + Math.round(travel(context, area.width(), width)
                * prefs.getInt(MainActivity.X, 0) / 100f);
        params.y = area.top + margin + Math.min(travel(context, area.height(), height),
                Math.max(0, dp(context, verticalDp(context, prefs))));
        return params;
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
