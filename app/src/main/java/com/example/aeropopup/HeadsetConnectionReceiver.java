package com.example.aeropopup;

import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.ParcelUuid;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import java.util.Locale;

public final class HeadsetConnectionReceiver extends BroadcastReceiver {
    private static String lastAddress;
    private static long lastEvent;

    @Override public void onReceive(Context context, Intent intent) {
        if (!BluetoothDevice.ACTION_ACL_CONNECTED.equals(intent.getAction())) return;
        BluetoothDevice device = HeadsetBattery.deviceFrom(intent);
        if (device == null) return;
        try {
            DeviceProfiles.Profile profile = new DeviceProfiles(context).remember(device);
            int mode = profile.popupMode();
            if (mode == DeviceProfiles.NEVER || !Settings.canDrawOverlays(context)
                    || (mode == DeviceProfiles.AUTO && !isAudioDevice(device))) return;
            int transport = Build.VERSION.SDK_INT >= 33
                    ? intent.getIntExtra(BluetoothDevice.EXTRA_TRANSPORT, BluetoothDevice.TRANSPORT_AUTO)
                    : BluetoothDevice.TRANSPORT_AUTO;
            if (PopupOverlay.offerBatteryLink(device, transport)) return;
            long now = SystemClock.elapsedRealtime();
            String address = device.getAddress();
            if (address.equals(lastAddress) && now - lastEvent < 1500) return;
            lastAddress = address;
            lastEvent = now;
            Log.i("AeroPopup", "Bluetooth connection matched popup settings");
            PopupOverlay.show(context, profile, device, transport);
        } catch (SecurityException exception) {
            Log.w("AeroPopup", "Bluetooth permission unavailable", exception);
        }
    }

    private boolean isAudioDevice(BluetoothDevice device) {
        BluetoothClass bluetoothClass = device.getBluetoothClass();
        if (bluetoothClass != null) {
            switch (bluetoothClass.getDeviceClass()) {
                case BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET:
                case BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE:
                case BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES:
                case BluetoothClass.Device.AUDIO_VIDEO_PORTABLE_AUDIO:
                    return true;
            }
        }
        ParcelUuid[] uuids = device.getUuids();
        if (uuids == null) return false;
        for (ParcelUuid uuid : uuids) {
            String value = uuid.toString().toLowerCase(Locale.ROOT);
            if (value.startsWith("0000110b-") || value.startsWith("0000111e-")
                    || value.startsWith("00001108-") || value.startsWith("0000184e-")) return true;
        }
        return false;
    }
}
