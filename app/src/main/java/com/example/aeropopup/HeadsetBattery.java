package com.example.aeropopup;

import android.Manifest;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothProfile;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import java.util.ArrayDeque;
import java.util.UUID;

final class HeadsetBattery extends BluetoothGattCallback {
    private static final String LEVEL_CHANGED = "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED";
    private static final String EXTRA_LEVEL = "android.bluetooth.device.extra.BATTERY_LEVEL";
    private static final UUID BATTERY_SERVICE = UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb");
    private static final UUID BATTERY_LEVEL = UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb");
    private static final UUID PRESENTATION_FORMAT = UUID.fromString("00002904-0000-1000-8000-00805f9b34fb");
    private static final int UNIDENTIFIED = 0, MAIN = 0x0106, LEFT = 0x010d, RIGHT = 0x010e;

    interface Update {
        void setLevels(int left, int right, int overall);
    }

    private final Context app;
    private final BluetoothDevice device;
    private final Update update;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable gattTimeout = this::closeGatt;
    private final ArrayDeque<BluetoothGattCharacteristic> pending = new ArrayDeque<>();
    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (!LEVEL_CHANGED.equals(intent.getAction()) || !matches(deviceFrom(intent))) return;
            systemLevel = levelOrUnknown(intent.getIntExtra(EXTRA_LEVEL, -1));
            publish();
        }
    };

    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic reading;
    private int description;
    private boolean registered, attemptedGatt, singleBattery;
    private int left = -1, right = -1, gattLevel = -1, systemLevel = -1;

    HeadsetBattery(Context app, BluetoothDevice device, Update update) {
        this.app = app;
        this.device = device;
        this.update = update;
        IntentFilter filter = new IntentFilter(LEVEL_CHANGED);
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                app.registerReceiver(receiver, filter, Manifest.permission.BLUETOOTH_PRIVILEGED,
                        handler, Context.RECEIVER_EXPORTED);
            } else {
                app.registerReceiver(receiver, filter, Manifest.permission.BLUETOOTH_PRIVILEGED, handler);
            }
            registered = true;
        } catch (SecurityException ignored) {
            // The direct BLE read is still available when permitted.
        }
    }

    static BluetoothDevice deviceFrom(Intent intent) {
        return Build.VERSION.SDK_INT >= 33
                ? intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice.class)
                : intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
    }

    boolean matches(BluetoothDevice other) {
        return device.equals(other);
    }

    void onConnected(int transport) {
        if (attemptedGatt) return;
        try {
            // Use the headset's existing LE link. Starting a new link from a Classic-only
            // connection can wake the headset and trigger another ACL_CONNECTED event.
            if (transport != BluetoothDevice.TRANSPORT_LE &&
                    (transport != BluetoothDevice.TRANSPORT_AUTO
                            || device.getType() != BluetoothDevice.DEVICE_TYPE_LE)) return;
            attemptedGatt = true;
            gatt = device.connectGatt(app, false, this, BluetoothDevice.TRANSPORT_LE,
                    BluetoothDevice.PHY_LE_1M_MASK, handler);
            if (gatt != null) handler.postDelayed(gattTimeout, 4500);
        } catch (SecurityException ignored) {
            closeGatt();
        }
    }

    @Override public void onConnectionStateChange(BluetoothGatt connection, int status, int state) {
        if (connection != gatt) return;
        if (status == BluetoothGatt.GATT_SUCCESS && state == BluetoothProfile.STATE_CONNECTED) {
            try {
                if (connection.discoverServices()) return;
            } catch (SecurityException ignored) {
                // Permission may have been revoked since the ACL event.
            }
        }
        closeGatt();
    }

    @Override public void onServicesDiscovered(BluetoothGatt connection, int status) {
        if (connection != gatt) return;
        if (status == BluetoothGatt.GATT_SUCCESS) {
            for (BluetoothGattService service : connection.getServices()) {
                if (!BATTERY_SERVICE.equals(service.getUuid())) continue;
                for (BluetoothGattCharacteristic characteristic : service.getCharacteristics()) {
                    if (BATTERY_LEVEL.equals(characteristic.getUuid())
                            && (characteristic.getProperties() & BluetoothGattCharacteristic.PROPERTY_READ) != 0) {
                        pending.add(characteristic);
                    }
                }
            }
        }
        singleBattery = pending.size() == 1;
        readNext();
    }

    private void readNext() {
        try {
            while ((reading = pending.poll()) != null) {
                description = UNIDENTIFIED;
                BluetoothGattDescriptor format = reading.getDescriptor(PRESENTATION_FORMAT);
                if (format != null && gatt.readDescriptor(format)) return;
                if (gatt.readCharacteristic(reading)) return;
            }
        } catch (SecurityException ignored) {
            // Stop issuing reads if permission has changed.
        }
        closeGatt();
    }

    @Override public void onDescriptorRead(BluetoothGatt connection, BluetoothGattDescriptor descriptor,
            int status, byte[] value) {
        if (connection != gatt || reading != descriptor.getCharacteristic()
                || !PRESENTATION_FORMAT.equals(descriptor.getUuid())) return;
        description = status == BluetoothGatt.GATT_SUCCESS ? batteryDescription(value) : UNIDENTIFIED;
        try {
            if (gatt.readCharacteristic(reading)) return;
        } catch (SecurityException ignored) {
            closeGatt();
            return;
        }
        readNext();
    }

    @Override public void onDescriptorRead(BluetoothGatt connection, BluetoothGattDescriptor descriptor,
            int status) {
        if (Build.VERSION.SDK_INT < 33) onDescriptorRead(connection, descriptor, status, descriptor.getValue());
    }

    @Override public void onCharacteristicRead(BluetoothGatt connection, BluetoothGattCharacteristic characteristic,
            byte[] value, int status) {
        if (connection != gatt || reading != characteristic) return;
        if (status == BluetoothGatt.GATT_SUCCESS && value != null && value.length == 1) {
            int level = levelOrUnknown(value[0] & 0xff);
            if (level >= 0) {
                if (description == LEFT) left = level;
                else if (description == RIGHT) right = level;
                else if (description == MAIN || singleBattery) gattLevel = level;
                publish();
            }
        }
        readNext();
    }

    @Override public void onCharacteristicRead(BluetoothGatt connection, BluetoothGattCharacteristic characteristic,
            int status) {
        if (Build.VERSION.SDK_INT < 33) {
            onCharacteristicRead(connection, characteristic, characteristic.getValue(), status);
        }
    }

    static int batteryDescription(byte[] format) {
        // CPF uses a little-endian description at bytes 5–6. Namespace 1 is Bluetooth SIG.
        if (format == null || format.length != 7 || format[4] != 1) return UNIDENTIFIED;
        return (format[5] & 0xff) | ((format[6] & 0xff) << 8);
    }

    static int levelOrUnknown(int level) {
        return level >= 0 && level <= 100 ? level : -1;
    }

    private void publish() {
        update.setLevels(left, right, gattLevel >= 0 ? gattLevel : systemLevel);
    }

    void close() {
        if (registered) {
            app.unregisterReceiver(receiver);
            registered = false;
        }
        closeGatt();
    }

    private void closeGatt() {
        handler.removeCallbacks(gattTimeout);
        pending.clear();
        reading = null;
        if (gatt != null) {
            BluetoothGatt connection = gatt;
            gatt = null;
            try {
                connection.close();
            } catch (SecurityException ignored) {
                // The system also tears down clients when their Bluetooth permission is revoked.
            }
        }
    }
}
