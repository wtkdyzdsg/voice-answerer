package com.example.aeropopup;

import android.Manifest;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.animation.PathInterpolator;
import android.widget.*;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.IntSupplier;

public class MainActivity extends Activity {
    static final String PREF = "aero", NAME = "name", IMAGE = "image", MUSIC = "music";
    static final String STYLE = "style", WIDTH = "width", HEIGHT = "height", CORNER = "corner";
    static final String X = "x", Y_DP = "yDp", DURATION = "duration";
    static final String SHOW_BATTERY = "showBattery";
    static final int DEFAULT_DURATION = 6;
    static final int BLUE = 0xff2a7ef5, INK = 0xff1c1f24, MUTED = 0xff777d86, PAGE = 0xfff6f7f9;
    private static final String[] MODES = {"自动识别音频设备", "连接时弹出", "关闭弹窗"};
    private static final int IMAGE_REQUEST = 3, BLUETOOTH_REQUEST = 10;

    private DeviceProfiles profiles;
    private SharedPreferences prefs;
    private LinearLayout root;
    private ScrollView scroll;
    private FrameLayout pages;
    private int displayedDepth;
    private final int[] pageScroll = new int[3];
    private PopupCard preview;
    private View previewBackdrop;
    private DeviceProfiles.Profile editedProfile;
    private boolean listingDevices;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        profiles = new DeviceProfiles(this);
        profiles.migrateImages();
        prefs = profiles.defaults;
        if (prefs.getInt(STYLE, 0) == 2) prefs.edit().putInt(STYLE, 1).apply();
        if (state != null) {
            String target = state.getString("device");
            if (target != null) {
                if (target.isEmpty()) {
                    editedProfile = profiles.defaults();
                } else {
                    for (DeviceProfiles.Profile profile : profiles.list()) {
                        if (target.equals(profile.address)) editedProfile = profile;
                    }
                }
            }
            listingDevices = state.getBoolean("listing");
        }
        getWindow().setStatusBarColor(PAGE);
        getWindow().setNavigationBarColor(PAGE);
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::goBack);
        }
        render();
        if (state != null) restoreScroll(scroll, state.getInt("scroll"));
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (editedProfile != null) state.putString("device", editedProfile.address == null ? "" : editedProfile.address);
        state.putBoolean("listing", listingDevices);
        state.putInt("scroll", scroll.getScrollY());
    }

    @Override public void onBackPressed() { goBack(); }

    private void goBack() {
        if (editedProfile != null) {
            editedProfile = null;
            render();
        } else if (listingDevices) {
            listingDevices = false;
            render();
        } else {
            finishAndRemoveTask();
        }
    }

    private void refresh() {
        int position = scroll.getScrollY();
        render();
        restoreScroll(scroll, position);
    }

    private void render() {
        ScrollView previous = scroll;
        int depth = editedProfile == null ? (listingDevices ? 1 : 0) : (listingDevices ? 2 : 1);
        int oldDepth = displayedDepth;
        displayedDepth = depth;
        scroll = new ScrollView(this);
        scroll.setBackgroundColor(PAGE);
        scroll.setFillViewport(true);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(22), dp(18), dp(22), dp(28));
        scroll.addView(root);
        if (pages == null) {
            pages = new FrameLayout(this);
            pages.setBackgroundColor(PAGE);
            if (Build.VERSION.SDK_INT >= 30) {
                pages.setOnApplyWindowInsetsListener((view, insets) -> {
                    android.graphics.Insets bars = insets.getInsets(
                            WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                    view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
                    return insets;
                });
            }
            setContentView(pages);
        }
        if (editedProfile != null) buildProfile(editedProfile);
        else if (listingDevices) buildDevices();
        else buildHome();
        if (previous != null && oldDepth != depth) {
            pageScroll[oldDepth] = previous.getScrollY();
            if (depth > oldDepth) pageScroll[depth] = 0;
            restoreScroll(scroll, pageScroll[depth]);
        }
        showPage(previous, depth - oldDepth);
    }

    private void showPage(ScrollView previous, int direction) {
        for (int i = 0; i < pages.getChildCount(); i++) {
            pages.getChildAt(i).animate().cancel();
        }
        pages.removeAllViews();
        ScrollView incoming = scroll;
        if (previous == null || direction == 0 || !ValueAnimator.areAnimatorsEnabled()) {
            pages.addView(incoming);
            return;
        }
        int sign = Integer.signum(direction);
        if (getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL) sign *= -1;
        previous.setAlpha(1);
        previous.setTranslationX(0);
        previous.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        pages.addView(previous);
        incoming.setAlpha(0);
        incoming.setTranslationX(dp(30) * sign);
        pages.addView(incoming);
        PathInterpolator easing = new PathInterpolator(.2f, .72f, .27f, 1f);
        incoming.animate().alpha(1).translationX(0).setInterpolator(easing).setDuration(245).start();
        previous.animate().alpha(0).translationX(-dp(16) * sign).setInterpolator(easing)
                .setDuration(210).withEndAction(() -> pages.removeView(previous)).start();
    }

    private void restoreScroll(ScrollView page, int position) {
        page.post(() -> page.scrollTo(0, position));
    }

    private void buildHome() {
        pageHeading(getString(R.string.home_title), getString(R.string.home_subtitle), false);
        addPreview(profiles.defaults());
        section("弹窗内容");
        row("蓝牙设备", "分别设置名称、图片和是否弹出", this::openDevices);
        row("默认名称和图片", "自定义图片大小和位置", () -> {
            editedProfile = profiles.defaults();
            render();
        });
        row("音乐应用", MusicApps.label(this, prefs.getString(MUSIC, null)), this::pickMusic);
        batterySwitch();

        section("外观与位置");
        addChoice("材质风格", new String[]{"无模糊", "高级材质"},
                new int[]{0, 1}, prefs, STYLE, 0);
        addChoice("弹窗自动消失", new String[]{"不自动消失", "2 秒", "4 秒", "6 秒", "10 秒"},
                new int[]{0, 2, 4, 6, 10}, prefs, DURATION, DEFAULT_DURATION);
        int savedY = PopupOverlay.verticalDp(this, prefs);
        NumericControl vertical = new NumericControl("垂直位置", prefs, Y_DP, savedY, 0,
                () -> PopupOverlay.maxVerticalDp(this, prefs.getInt(HEIGHT, 230)), " dp", null);
        numeric("圆角", prefs, CORNER, 24, 4, 48, " dp", this::updatePreviewSurface);
        numeric("卡片宽度", prefs, WIDTH, 320, 260, 390, " dp", null);
        numeric("卡片高度", prefs, HEIGHT, 230, 190, 320, " dp", vertical::syncRange);
        numeric("水平位置", prefs, X, 0, 0, 100, "%", null);
        root.addView(vertical.box, spaced(7));
        row("预览弹窗", "查看实际大小、位置与动效", () -> showPreview(profiles.defaults()));

        section("权限设置");
        row("附近的设备", bluetoothAllowed() ? "已授权" : "用于识别连接的耳机", this::requestBluetooth);
        row("悬浮窗权限设置", Settings.canDrawOverlays(this) ? "已授权" : "连接后在桌面显示弹窗",
                this::openOverlaySettings);
        row("应用省电策略设置", "打开系统的应用电池使用设置", this::openBatterySettings);
        row("自启动权限设置", "打开系统自启动管理", this::openAutostartSettings);
    }

    private void openDevices() {
        listingDevices = true;
        render();
        if (!bluetoothAllowed()) requestBluetooth();
    }

    private void buildDevices() {
        pageHeading("蓝牙设备", null, true);
        section("已配对与已记录设备");
        if (!bluetoothAllowed()) row("授权附近的设备", "读取已配对设备", this::requestBluetooth);
        List<DeviceProfiles.Profile> devices = profiles.list();
        if (devices.isEmpty()) {
            root.addView(text("连接或配对蓝牙设备后，在这里刷新列表。", 14, MUTED), spaced(15));
        }
        for (DeviceProfiles.Profile profile : devices) {
            String suffix = profile.address.substring(Math.max(0, profile.address.length() - 5));
            row(profile.deviceName, MODES[profile.popupMode()] + " · " + suffix, () -> {
                editedProfile = profile;
                render();
            });
        }
        section("设备管理");
        row("刷新设备列表", null, this::refresh);
        row("系统蓝牙设置", null, () -> openSettings(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)));
    }

    private void buildProfile(DeviceProfiles.Profile profile) {
        boolean isDefault = profile.address == null;
        pageHeading(isDefault ? "默认名称和图片" : profile.deviceName, null, true);
        addPreview(profile);
        section("弹窗内容");
        if (!isDefault) {
            addChoice("是否弹出", MODES, new int[]{DeviceProfiles.AUTO, DeviceProfiles.ALWAYS, DeviceProfiles.NEVER},
                    profile.settings, DeviceProfiles.POPUP, DeviceProfiles.AUTO);
        }
        row("显示名称", profile.name(), () -> editName(profile));
        row("耳机图片", imageLabel(profile), () -> selectArtwork(profile));
        section("图片大小与位置");
        numeric("图片缩放", profile.settings, DeviceProfiles.IMAGE_SCALE,
                profile.artwork(DeviceProfiles.IMAGE_SCALE, 100), 20, 250, "%", preview::updateArtwork);
        numeric("图片水平偏移", profile.settings, DeviceProfiles.IMAGE_X,
                profile.artwork(DeviceProfiles.IMAGE_X, 0), -200, 200, " dp", preview::updateArtwork);
        numeric("图片垂直偏移", profile.settings, DeviceProfiles.IMAGE_Y,
                profile.artwork(DeviceProfiles.IMAGE_Y, 0), -200, 200, " dp", preview::updateArtwork);
        row("重置图片大小和位置", isDefault ? "恢复居中与原始大小" : "恢复默认图片位置和大小", () -> {
            profile.resetArtwork();
            refresh();
        });
        row("预览弹窗", "在屏幕上预览此设备的弹窗", () -> showPreview(profile));
    }

    private void addPreview(DeviceProfiles.Profile profile) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(13), dp(16), dp(16));
        box.setBackground(shape(Color.WHITE, 24));
        root.addView(box, spaced(16));
        box.addView(text("弹窗预览", 12, MUTED));

        FrameLayout stage = new FrameLayout(this);
        stage.setBackground(shape(0xffe4eaf7, 18));
        stage.setClipToOutline(true);
        box.addView(stage, spaced(8));
        previewBackdrop = new View(this);
        GradientDrawable backdrop = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xffd9e9ff, 0xffebedf9, 0xffd4dfef, 0xffeee3f8});
        previewBackdrop.setBackground(backdrop);
        stage.addView(previewBackdrop, new FrameLayout.LayoutParams(-1, -1));
        preview = new PopupCard(this, prefs, profile, null, null);
        preview.showBatteryExample();
        FrameLayout.LayoutParams card = new FrameLayout.LayoutParams(-1, dp(184), Gravity.CENTER);
        card.setMargins(dp(12), dp(12), dp(12), dp(12));
        stage.addView(preview, card);
        updatePreviewSurface();
    }

    private void updatePreviewSurface() {
        int style = prefs.getInt(STYLE, 0);
        boolean blur = Build.VERSION.SDK_INT >= 31 && style != 0;
        if (Build.VERSION.SDK_INT >= 31) {
            float radius = dp(18);
            previewBackdrop.setRenderEffect(blur
                    ? RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP) : null);
        }
        preview.setBackdropBlur(blur);
    }

    private void showPreview(DeviceProfiles.Profile profile) {
        if (!Settings.canDrawOverlays(this)) {
            openOverlaySettings();
        } else if (!PopupOverlay.show(this, profile)) {
            Toast.makeText(this, "无法显示悬浮窗，请检查权限", Toast.LENGTH_SHORT).show();
        }
    }

    private void editName(DeviceProfiles.Profile profile) {
        SettingsDialog dialog = new SettingsDialog(this, "显示名称");
        EditText field = new EditText(this);
        field.setText(profile.settings.getString(NAME, ""));
        field.setHint(profile.name());
        dialog.addField(field);
        dialog.addActions("恢复默认", () -> {
            profile.settings.edit().remove(NAME).apply();
            dialog.dismiss();
            refresh();
        }, "保存", () -> {
            String name = field.getText().toString().trim();
            if (name.isEmpty()) profile.settings.edit().remove(NAME).apply();
            else profile.settings.edit().putString(NAME, name).apply();
            dialog.dismiss();
            refresh();
        });
        field.requestFocus();
        field.selectAll();
        dialog.show(true);
    }

    private String imageLabel(DeviceProfiles.Profile profile) {
        if (profile.address != null && !profile.hasImageOverride()) return "使用默认图片";
        return profile.imageSource() == null ? "内置耳机图" : "自定义图片";
    }

    private void selectArtwork(DeviceProfiles.Profile profile) {
        boolean isDefault = profile.address == null;
        String[] options = isDefault ? new String[]{"选择图片", "恢复内置耳机图"}
                : new String[]{"选择图片", "使用内置耳机图", "使用默认图片"};
        showOptions("耳机图片", options, -1, item -> {
            if (item == 0) {
                Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*")
                        .addCategory(Intent.CATEGORY_OPENABLE);
                startActivityForResult(pick, IMAGE_REQUEST);
            } else {
                updateImage(profile, null, item == 2);
            }
        });
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != IMAGE_REQUEST || result != RESULT_OK || data == null || editedProfile == null) return;
        Uri uri = data.getData();
        if (uri == null) return;
        Toast.makeText(this, "正在保存图片…", Toast.LENGTH_SHORT).show();
        updateImage(editedProfile, uri, false);
    }

    private void updateImage(DeviceProfiles.Profile profile, Uri source, boolean inheritDefault) {
        DeviceProfiles.IMAGE_WORKER.execute(() -> {
            try {
                if (source == null) profile.resetImage(inheritDefault);
                else profile.saveImage(source);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    refresh();
                    if (source != null) {
                        Toast.makeText(this, "图片已保存到应用", Toast.LENGTH_SHORT).show();
                    }
                });
            } catch (IOException | RuntimeException exception) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    String message = source == null ? "无法清除图片，请重试"
                            : "无法保存图片，请重新选择或检查存储空间";
                    Toast.makeText(this, message, Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void numeric(String title, SharedPreferences settings, String key, int def, int min, int max,
            String unit, Runnable changed) {
        NumericControl control = new NumericControl(title, settings, key, def, min, () -> max, unit, changed);
        root.addView(control.box, spaced(7));
    }

    private final class NumericControl {
        final LinearLayout box = new LinearLayout(MainActivity.this);
        private final SeekBar slider = new SeekBar(MainActivity.this);
        private final TextView value = text("", 14, BLUE);
        private final SharedPreferences settings;
        private final String title, key, unit;
        private final int min, def;
        private final IntSupplier max;
        private final Runnable changed;

        NumericControl(String title, SharedPreferences settings, String key, int def, int min,
                IntSupplier max, String unit, Runnable changed) {
            this.title = title;
            this.settings = settings;
            this.key = key;
            this.def = def;
            this.min = min;
            this.max = max;
            this.unit = unit;
            this.changed = changed;
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(dp(14), dp(5), dp(14), dp(7));
            box.setBackground(shape(Color.WHITE, 16));

            LinearLayout header = new LinearLayout(MainActivity.this);
            header.setGravity(Gravity.CENTER_VERTICAL);
            header.addView(text(title, 14, INK), new LinearLayout.LayoutParams(0, -2, 1));
            value.setGravity(Gravity.CENTER);
            value.setPadding(dp(12), 0, dp(12), 0);
            value.setMinHeight(dp(44));
            value.setBackground(shape(0xffedf4ff, 12));
            value.setFocusable(true);
            value.setOnClickListener(view -> editNumber());
            header.addView(value, new LinearLayout.LayoutParams(-2, -2));
            box.addView(header, new LinearLayout.LayoutParams(-1, -2));
            slider.setContentDescription(title);
            slider.setProgressTintList(ColorStateList.valueOf(BLUE));
            slider.setThumbTintList(ColorStateList.valueOf(BLUE));
            box.addView(slider, new LinearLayout.LayoutParams(-1, -2));
            syncRange();
            slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onStartTrackingTouch(SeekBar seekBar) {}
                @Override public void onStopTrackingTouch(SeekBar seekBar) {}
                @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    if (fromUser) save(progress + min);
                }
            });
        }

        void syncRange() {
            int high = max.getAsInt();
            int existing = settings.getInt(key, def);
            int shown = Math.max(min, Math.min(existing, high));
            slider.setMax(high - min);
            slider.setProgress(shown - min);
            showValue(shown);
        }

        private void showValue(int number) {
            value.setText(number + unit);
            value.setContentDescription("编辑" + title + "，当前 " + number + unit);
        }

        private void save(int number) {
            settings.edit().putInt(key, number).apply();
            showValue(number);
            if (changed != null) changed.run();
        }

        private void editNumber() {
            int high = max.getAsInt();
            SettingsDialog dialog = new SettingsDialog(MainActivity.this, title);
            dialog.addDescription("范围 " + min + " 至 " + high + unit);
            EditText field = new EditText(MainActivity.this);
            dialog.addField(field);
            field.setInputType(InputType.TYPE_CLASS_NUMBER
                    | (min < 0 ? InputType.TYPE_NUMBER_FLAG_SIGNED : 0));
            field.setText(String.valueOf(slider.getProgress() + min));
            dialog.addActions(null, null, "保存", () -> {
                int number;
                try {
                    number = Integer.parseInt(field.getText().toString().trim());
                } catch (NumberFormatException ignored) {
                    field.setError("请输入整数");
                    return;
                }
                if (number < min || number > high) {
                    field.setError("请输入范围内的数值");
                    return;
                }
                save(number);
                slider.setProgress(number - min);
                dialog.dismiss();
            });
            field.requestFocus();
            field.selectAll();
            dialog.show(true);
        }
    }

    private void addChoice(String title, String[] labels, int[] values, SharedPreferences settings,
            String key, int defaultValue) {
        int saved = settings.getInt(key, defaultValue);
        int index = 0;
        for (int i = 0; i < values.length; i++) {
            if (values[i] == saved) index = i;
        }
        int selected = index;
        row(title, labels[selected], () -> showOptions(title, labels, selected, which -> {
            settings.edit().putInt(key, values[which]).apply();
            refresh();
        }));
    }

    private void showOptions(String title, String[] labels, int selected, java.util.function.IntConsumer action) {
        SettingsDialog dialog = new SettingsDialog(this, title);
        for (int index = 0; index < labels.length; index++) {
            int option = index;
            dialog.addOption(labels[index], index == selected, () -> {
                dialog.dismiss();
                action.accept(option);
            });
        }
        dialog.addActions(null, null, null, null);
        dialog.show(false);
    }

    private void pickMusic() {
        List<MusicApps.Entry> apps = MusicApps.list(this);
        if (apps.isEmpty()) {
            Toast.makeText(this, "未找到可启动的应用", Toast.LENGTH_SHORT).show();
            return;
        }
        SettingsDialog dialog = new SettingsDialog(this, "选择音乐应用");
        EditText search = new EditText(this);
        search.setHint("搜索应用名称或包名");
        dialog.addField(search);
        ListView list = new ListView(this);
        list.setDivider(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        list.setDividerHeight(dp(6));
        list.setSelector(android.R.color.transparent);
        TextView empty = text("没有匹配的应用", 14, MUTED);
        empty.setGravity(Gravity.CENTER);
        FrameLayout results = new FrameLayout(this);
        results.addView(list, new FrameLayout.LayoutParams(-1, -1));
        results.addView(empty, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout.LayoutParams listParams = new LinearLayout.LayoutParams(-1,
                Math.min(dp(320), getResources().getDisplayMetrics().heightPixels / 2));
        listParams.topMargin = dp(10);
        dialog.content.addView(results, listParams);
        String selected = prefs.getString(MUSIC, null);
        ArrayList<MusicApps.Entry> matches = new ArrayList<>(apps);
        BaseAdapter adapter = new BaseAdapter() {
            @Override public int getCount() { return matches.size(); }
            @Override public MusicApps.Entry getItem(int position) { return matches.get(position); }
            @Override public long getItemId(int position) { return position; }
            @Override public View getView(int position, View old, ViewGroup parent) {
                MusicApps.Entry entry = getItem(position);
                return dialog.item(entry.label, entry.icon(getPackageManager()),
                        entry.component.flattenToString().equals(selected));
            }
        };
        list.setAdapter(adapter);
        list.setEmptyView(empty);
        list.setOnItemClickListener((parent, view, position, id) -> {
            MusicApps.Entry entry = matches.get(position);
            prefs.edit().putString(MUSIC, entry.component.flattenToString()).apply();
            dialog.dismiss();
            refresh();
        });
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void afterTextChanged(Editable value) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                String query = s.toString().trim().toLowerCase(Locale.ROOT);
                matches.clear();
                for (MusicApps.Entry app : apps) {
                    if (app.label.toLowerCase(Locale.ROOT).contains(query)
                            || app.component.getPackageName().toLowerCase(Locale.ROOT).contains(query)) {
                        matches.add(app);
                    }
                }
                adapter.notifyDataSetChanged();
            }
        });
        dialog.addActions(null, null, null, null);
        dialog.show(false);
    }

    private boolean bluetoothAllowed() {
        return Build.VERSION.SDK_INT < 31
                || checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestBluetooth() {
        if (bluetoothAllowed()) return;
        requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, BLUETOOTH_REQUEST);
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request == BLUETOOTH_REQUEST) refresh();
    }

    private Uri packageUri() { return Uri.fromParts("package", getPackageName(), null); }

    private void openOverlaySettings() {
        openSettings(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, packageUri()), appDetails());
    }

    private void openBatterySettings() {
        Intent appBattery = new Intent(Intent.ACTION_VIEW).setAction("android.settings.VIEW_ADVANCED_POWER_USAGE_DETAIL")
                .setData(packageUri()).putExtra(Intent.EXTRA_PACKAGE_NAME, getPackageName());
        openSettings(appBattery, new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS), appDetails());
    }

    private void openAutostartSettings() {
        openSettings(new Intent("miui.intent.action.OP_AUTO_START").setPackage("com.miui.securitycenter"),
                appDetails());
    }

    private Intent appDetails() { return new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri()); }

    private void openSettings(Intent... targets) {
        for (Intent target : targets) {
            try {
                startActivity(target);
                return;
            } catch (ActivityNotFoundException | SecurityException ignored) {}
        }
        Toast.makeText(this, "系统未提供此设置入口", Toast.LENGTH_SHORT).show();
    }

    private void section(String title) {
        LinearLayout.LayoutParams params = spaced(21);
        params.bottomMargin = dp(8);
        root.addView(text(title, 18, INK), params);
    }

    private void pageHeading(String title, String subtitle, boolean back) {
        if (back) {
            TextView button = text("‹", 28, BLUE);
            button.setGravity(Gravity.CENTER);
            button.setContentDescription("返回");
            button.setBackground(shape(0xffedf4ff, 16));
            button.setFocusable(true);
            button.setOnClickListener(view -> goBack());
            root.addView(button, new LinearLayout.LayoutParams(dp(46), dp(46)));
        }
        TextView heading = text(title, 28, INK);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        root.addView(heading, spaced(back ? 9 : 0));
        if (subtitle != null) root.addView(text(subtitle, 14, MUTED), spaced(4));
    }

    private void row(String title, String detail, Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(15), dp(12), dp(14), dp(12));
        row.setBackground(shape(Color.WHITE, 16));
        row.setFocusable(true);
        row.setOnClickListener(view -> action.run());
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        row.addView(column, new LinearLayout.LayoutParams(0, -2, 1));
        column.addView(text(title, 15, INK));
        if (detail != null) column.addView(text(detail, 12, MUTED), spaced(4));
        row.addView(text("›", 24, MUTED));
        root.addView(row, spaced(7));
    }

    private void batterySwitch() {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(15), dp(12), dp(14), dp(12));
        row.setBackground(shape(Color.WHITE, 16));
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        row.addView(column, new LinearLayout.LayoutParams(0, -2, 1));
        column.addView(text("显示耳机电量", 15, INK));
        TextView detail = text("在图片右侧显示，预览使用示例电量", 12, MUTED);
        column.addView(detail, spaced(4));

        Switch toggle = new Switch(this);
        toggle.setContentDescription("显示耳机电量");
        toggle.setMinHeight(dp(48));
        toggle.setChecked(prefs.getBoolean(SHOW_BATTERY, false));
        row.addView(toggle);
        row.setOnClickListener(view -> toggle.performClick());
        toggle.setOnCheckedChangeListener((button, enabled) -> {
            prefs.edit().putBoolean(SHOW_BATTERY, enabled).apply();
            refresh();
        });
        root.addView(row, spaced(7));
    }

    private LinearLayout.LayoutParams spaced(int topDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(topDp);
        return params;
    }

    private TextView text(String label, int size, int color) {
        TextView view = new TextView(this);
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
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
