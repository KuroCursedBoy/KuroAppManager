package com.example.kuroappmanager;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothHidDevice;
import android.bluetooth.BluetoothHidDeviceAppSdpSettings;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.util.concurrent.Executors;

@SuppressLint("MissingPermission")
public class BluetoothHidHelper {

    private static final String TAG = "BluetoothHidHelper";

    // Standard HID Report Descriptor for Consumer Control (Media + Volume + Brightness)
    public static final byte[] HID_REPORT_DESCRIPTOR = new byte[]{
            (byte) 0x05, (byte) 0x0C, // USAGE_PAGE (Consumer)
            (byte) 0x09, (byte) 0x01, // USAGE (Consumer Control)
            (byte) 0xA1, (byte) 0x01, // COLLECTION (Application)
            (byte) 0x85, (byte) 0x01, //   REPORT_ID (1)
            (byte) 0x15, (byte) 0x00, //   LOGICAL_MINIMUM (0)
            (byte) 0x25, (byte) 0x01, //   LOGICAL_MAXIMUM (1)
            (byte) 0x75, (byte) 0x01, //   REPORT_SIZE (1)
            (byte) 0x95, (byte) 0x08, //   REPORT_COUNT (8)
            (byte) 0x09, (byte) 0xCD, //   USAGE (Play/Pause)       - Bit 0 (0x01)
            (byte) 0x09, (byte) 0xB5, //   USAGE (Scan Next Track)  - Bit 1 (0x02)
            (byte) 0x09, (byte) 0xB6, //   USAGE (Scan Previous)    - Bit 2 (0x04)
            (byte) 0x09, (byte) 0xE9, //   USAGE (Volume Increment) - Bit 3 (0x08)
            (byte) 0x09, (byte) 0xEA, //   USAGE (Volume Decrement) - Bit 4 (0x10)
            (byte) 0x09, (byte) 0xE2, //   USAGE (Mute)             - Bit 5 (0x20)
            (byte) 0x09, (byte) 0x6F, //   USAGE (Brightness Up)   - Bit 6 (0x40)
            (byte) 0x09, (byte) 0x70, //   USAGE (Brightness Down) - Bit 7 (0x80)
            (byte) 0x81, (byte) 0x02, //   INPUT (Data,Var,Abs)
            (byte) 0xC0               // END_COLLECTION
    };

    public static final byte MASK_PLAY_PAUSE = 0x01;
    public static final byte MASK_NEXT = 0x02;
    public static final byte MASK_PREVIOUS = 0x04;
    public static final byte MASK_VOL_UP = 0x08;
    public static final byte MASK_VOL_DOWN = 0x10;
    public static final byte MASK_MUTE = 0x20;
    public static final byte MASK_BRIGHTNESS_UP = 0x40;
    public static final byte MASK_BRIGHTNESS_DOWN = (byte) 0x80;

    public interface StatusListener {
        void onServiceStateChanged(boolean ready);
        void onConnectionStateChanged(BluetoothDevice device, int state);
        void onError(String message);
    }

    private final Context context;
    private final StatusListener listener;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private BluetoothAdapter bluetoothAdapter;
    private BluetoothHidDevice hidDevice;
    private BluetoothDevice connectedDevice;
    private boolean isAppRegistered = false;

    private final BluetoothProfile.ServiceListener serviceListener = new BluetoothProfile.ServiceListener() {
        @Override
        public void onServiceConnected(int profile, BluetoothProfile proxy) {
            if (profile == BluetoothProfile.HID_DEVICE) {
                hidDevice = (BluetoothHidDevice) proxy;
                registerHidApp();
                notifyServiceState(true);
            }
        }

        @Override
        public void onServiceDisconnected(int profile) {
            if (profile == BluetoothProfile.HID_DEVICE) {
                hidDevice = null;
                isAppRegistered = false;
                connectedDevice = null;
                notifyServiceState(false);
            }
        }
    };

    private final BluetoothHidDevice.Callback hidCallback = new BluetoothHidDevice.Callback() {
        @Override
        public void onAppStatusChanged(BluetoothDevice pluggedDevice, boolean registered) {
            isAppRegistered = registered;
            Log.d(TAG, "onAppStatusChanged: registered = " + registered);
        }

        @Override
        public void onConnectionStateChanged(BluetoothDevice device, int state) {
            Log.d(TAG, "onConnectionStateChanged: state = " + state);
            if (state == BluetoothProfile.STATE_CONNECTED) {
                connectedDevice = device;
            } else if (state == BluetoothProfile.STATE_DISCONNECTED) {
                if (device != null && device.equals(connectedDevice)) {
                    connectedDevice = null;
                }
            }
            mainHandler.post(() -> {
                if (listener != null) {
                    listener.onConnectionStateChanged(device, state);
                }
            });
        }
    };

    public BluetoothHidHelper(Context context, StatusListener listener) {
        this.context = context.getApplicationContext();
        this.listener = listener;
        BluetoothManager manager = (BluetoothManager) context.getSystemService(Context.BLUETOOTH_SERVICE);
        if (manager != null) {
            bluetoothAdapter = manager.getAdapter();
        }
    }

    public void initialize() {
        if (bluetoothAdapter == null || !bluetoothAdapter.isEnabled()) {
            if (listener != null) {
                listener.onError("El Bluetooth no está activado.");
            }
            return;
        }
        bluetoothAdapter.getProfileProxy(context, serviceListener, BluetoothProfile.HID_DEVICE);
    }

    public void release() {
        if (hidDevice != null && isAppRegistered) {
            try {
                hidDevice.unregisterApp();
            } catch (Exception e) {
                Log.e(TAG, "Error al desregistrar app HID", e);
            }
        }
        if (bluetoothAdapter != null && hidDevice != null) {
            bluetoothAdapter.closeProfileProxy(BluetoothProfile.HID_DEVICE, hidDevice);
        }
        hidDevice = null;
        isAppRegistered = false;
        connectedDevice = null;
    }

    private void registerHidApp() {
        if (hidDevice == null) return;

        BluetoothHidDeviceAppSdpSettings sdpSettings = new BluetoothHidDeviceAppSdpSettings(
                "Kuro Remote",
                "Control Remoto Multimedia Bluetooth",
                "KuroAppManager",
                (byte) 0x80,
                HID_REPORT_DESCRIPTOR
        );

        hidDevice.registerApp(sdpSettings, null, null, Executors.newSingleThreadExecutor(), hidCallback);
    }

    public void connect(BluetoothDevice device) {
        if (hidDevice != null && device != null) {
            hidDevice.connect(device);
        }
    }

    public void disconnect(BluetoothDevice device) {
        if (hidDevice != null && device != null) {
            hidDevice.disconnect(device);
        }
    }

    public void sendMediaCommand(byte keyMask) {
        if (hidDevice == null || connectedDevice == null) {
            if (listener != null) {
                listener.onError("No hay ningún dispositivo conectado.");
            }
            return;
        }

        // Pulse key (press then release)
        byte[] pressReport = new byte[]{keyMask};
        byte[] releaseReport = new byte[]{0x00};

        hidDevice.sendReport(connectedDevice, 1, pressReport);
        mainHandler.postDelayed(() -> {
            if (hidDevice != null && connectedDevice != null) {
                hidDevice.sendReport(connectedDevice, 1, releaseReport);
            }
        }, 80);
    }

    public BluetoothDevice getConnectedDevice() {
        return connectedDevice;
    }

    public boolean isConnected() {
        return connectedDevice != null;
    }

    private void notifyServiceState(boolean ready) {
        mainHandler.post(() -> {
            if (listener != null) {
                listener.onServiceStateChanged(ready);
            }
        });
    }
}