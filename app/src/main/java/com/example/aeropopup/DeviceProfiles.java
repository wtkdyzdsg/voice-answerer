package com.example.aeropopup;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;
import java.text.Collator;
import java.util.ArrayList;
import java.util.List;

final class DeviceProfiles {
    static final String IMAGE_SCALE = "imageScale", IMAGE_X = "imageX", IMAGE_Y = "imageY";
    static final String POPUP = "popup";
    static final int AUTO = 0, ALWAYS = 1, NEVER = 2;

    final SharedPreferences defaults;
    private final Context context;
    private final SharedPreferences devices;

    DeviceProfiles(Context context) {
        this.context = context;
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

        String image() {
            return settings.getString(MainActivity.IMAGE, defaults.getString(MainActivity.IMAGE, null));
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
