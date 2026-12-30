package com.example.aeropopup;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.text.TextUtils;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.text.Collator;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class DeviceProfiles {
    static final String IMAGE_SCALE = "imageScale", IMAGE_X = "imageX", IMAGE_Y = "imageY";
    static final String POPUP = "popup";
    static final int AUTO = 0, ALWAYS = 1, NEVER = 2;
    static final ExecutorService IMAGE_WORKER = Executors.newSingleThreadExecutor();

    final SharedPreferences defaults;
    private final Context context;
    private final SharedPreferences devices;

    DeviceProfiles(Context context) {
        this.context = context.getApplicationContext();
        defaults = context.getSharedPreferences(MainActivity.PREF, Context.MODE_PRIVATE);
        devices = context.getSharedPreferences("devices", Context.MODE_PRIVATE);
    }

    Profile defaults() { return new Profile(defaults, null, null); }

    Profile remember(BluetoothDevice device) {
        String address = device.getAddress();
        String name = device.getName();
        if (name != null || !devices.contains(address)) {
            devices.edit().putString(address, TextUtils.isEmpty(name) ? address : name).apply();
        }
        return profile(address, devices.getString(address, address));
    }

    List<Profile> list() {
        BluetoothManager manager = context.getSystemService(BluetoothManager.class);
        BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
        if (adapter != null) {
            try {
                for (BluetoothDevice device : adapter.getBondedDevices()) remember(device);
            } catch (SecurityException ignored) {
                // Previously seen devices remain editable if the permission is revoked.
            }
        }
        List<Profile> profiles = new ArrayList<>();
        for (String address : devices.getAll().keySet()) {
            profiles.add(profile(address, devices.getString(address, address)));
        }
        Collator order = Collator.getInstance();
        profiles.sort((left, right) -> order.compare(left.deviceName, right.deviceName));
        return profiles;
    }

    void migrateImages() {
        IMAGE_WORKER.execute(() -> {
            defaults().migrateImage();
            for (String address : devices.getAll().keySet()) {
                profile(address, devices.getString(address, address)).migrateImage();
            }
        });
    }

    private Profile profile(String address, String name) {
        return new Profile(context.getSharedPreferences("device_" + address, Context.MODE_PRIVATE),
                address, name);
    }

    final class Profile {
        final SharedPreferences settings;
        final String address;
        final String deviceName;

        Profile(SharedPreferences settings, String address, String deviceName) {
            this.settings = settings;
            this.address = address;
            this.deviceName = deviceName;
        }

        String name() {
            String name = settings.getString(MainActivity.NAME,
                    defaults.getString(MainActivity.NAME, deviceName));
            return TextUtils.isEmpty(name) ? "我的耳机" : name;
        }

        boolean hasImageOverride() {
            return imageFile().isFile() || settings.contains(MainActivity.IMAGE);
        }

        ImageDecoder.Source imageSource() {
            File file = imageFile();
            if (file.isFile()) return ImageDecoder.createSource(file);
            String legacy = settings.getString(MainActivity.IMAGE, null);
            if (legacy == null && address != null) return defaults().imageSource();
            return TextUtils.isEmpty(legacy) ? null : ImageDecoder.createSource(
                    context.getContentResolver(), Uri.parse(legacy));
        }

        void saveImage(Uri source) throws IOException {
            ArtworkImages.copy(context, source, imageFile());
            settings.edit().remove(MainActivity.IMAGE).apply();
        }

        void resetImage(boolean inheritDefault) throws IOException {
            Files.deleteIfExists(imageFile().toPath());
            SharedPreferences.Editor editor = settings.edit();
            if (inheritDefault || address == null) editor.remove(MainActivity.IMAGE);
            else editor.putString(MainActivity.IMAGE, "");
            editor.apply();
        }

        private void migrateImage() {
            String legacy = settings.getString(MainActivity.IMAGE, null);
            if (TextUtils.isEmpty(legacy)) return;
            try {
                if (!imageFile().isFile()) saveImage(Uri.parse(legacy));
                else settings.edit().remove(MainActivity.IMAGE).apply();
            } catch (IOException | RuntimeException ignored) {
                // Keep the legacy selection so a temporarily unavailable image can be retried.
            }
        }

        private File imageFile() {
            String filename = address == null ? "default" : "device-" + Uri.encode(address);
            return new File(new File(context.getFilesDir(), "earbud-images"), filename);
        }

        int artwork(String key, int fallback) {
            return settings.getInt(key, defaults.getInt(key, fallback));
        }

        int popupMode() { return settings.getInt(POPUP, AUTO); }

        void resetArtwork() {
            settings.edit().remove(IMAGE_SCALE).remove(IMAGE_X).remove(IMAGE_Y).apply();
        }
    }
}
