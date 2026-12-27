package com.example.kuroappmanager;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public class MediaControlActivity extends AppCompatActivity implements BluetoothHidHelper.StatusListener {

    private TextView tvStatus;
    private BluetoothHidHelper hidHelper;
    private BluetoothAdapter bluetoothAdapter;
    private List<BluetoothDevice> pairedDevicesList = new ArrayList<>();

    private final ActivityResultLauncher<String[]> requestPermissionsLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                boolean allGranted = true;
                for (Boolean granted : result.values()) {
                    if (!granted) {
                        allGranted = false;
                        break;
                    }
                }
                if (allGranted) {
                    initBluetooth();
                } else {
                    Toast.makeText(this, "Se requieren permisos de Bluetooth para esta función", Toast.LENGTH_LONG).show();
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_media_control);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.media_control_root), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        initViews();
        checkPermissionsAndInit();
    }

    private void initViews() {
        tvStatus = findViewById(R.id.tvStatus);
        MaterialButton btnSelectDevice = findViewById(R.id.btnSelectDevice);

        btnSelectDevice.setOnClickListener(v -> showDeviceSelectionDialog());

        MaterialButton btnPlayPause = findViewById(R.id.btnPlayPause);
        MaterialButton btnPrevious = findViewById(R.id.btnPrevious);
        MaterialButton btnNext = findViewById(R.id.btnNext);
        MaterialButton btnVolUp = findViewById(R.id.btnVolUp);
        MaterialButton btnVolDown = findViewById(R.id.btnVolDown);
        MaterialButton btnMute = findViewById(R.id.btnMute);
        MaterialButton btnBrightnessUp = findViewById(R.id.btnBrightnessUp);
        MaterialButton btnBrightnessDown = findViewById(R.id.btnBrightnessDown);

        btnPlayPause.setOnClickListener(v -> sendCommand(BluetoothHidHelper.MASK_PLAY_PAUSE));
        btnPrevious.setOnClickListener(v -> sendCommand(BluetoothHidHelper.MASK_PREVIOUS));
        btnNext.setOnClickListener(v -> sendCommand(BluetoothHidHelper.MASK_NEXT));
        btnVolUp.setOnClickListener(v -> sendCommand(BluetoothHidHelper.MASK_VOL_UP));
        btnVolDown.setOnClickListener(v -> sendCommand(BluetoothHidHelper.MASK_VOL_DOWN));
        btnMute.setOnClickListener(v -> sendCommand(BluetoothHidHelper.MASK_MUTE));
        btnBrightnessUp.setOnClickListener(v -> sendCommand(BluetoothHidHelper.MASK_BRIGHTNESS_UP));
        btnBrightnessDown.setOnClickListener(v -> sendCommand(BluetoothHidHelper.MASK_BRIGHTNESS_DOWN));
    }

    private void checkPermissionsAndInit() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            requestPermissionsLauncher.launch(new String[]{
                    Manifest.permission.BLUETOOTH_CONNECT,
                    Manifest.permission.BLUETOOTH_SCAN
            });
            return;
        }
        initBluetooth();
    }

    private void initBluetooth() {
        BluetoothManager manager = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
        if (manager != null) {
            bluetoothAdapter = manager.getAdapter();
        }
        hidHelper = new BluetoothHidHelper(this, this);
        hidHelper.initialize();
    }

    private void sendCommand(byte mask) {
        if (hidHelper != null) {
            hidHelper.sendMediaCommand(mask);
        }
    }

    @SuppressLint("MissingPermission")
    private void showDeviceSelectionDialog() {
        if (bluetoothAdapter == null || !bluetoothAdapter.isEnabled()) {
            Toast.makeText(this, "Por favor, activa el Bluetooth en tu dispositivo", Toast.LENGTH_SHORT).show();
            return;
        }

        Set<BluetoothDevice> bondedDevices = bluetoothAdapter.getBondedDevices();
        if (bondedDevices == null || bondedDevices.isEmpty()) {
            Toast.makeText(this, getString(R.string.no_paired_devices), Toast.LENGTH_LONG).show();
            return;
        }

        pairedDevicesList = new ArrayList<>(bondedDevices);
        String[] deviceNames = new String[pairedDevicesList.size()];
        for (int i = 0; i < pairedDevicesList.size(); i++) {
            BluetoothDevice device = pairedDevicesList.get(i);
            String name = device.getName();
            deviceNames[i] = (name != null && !name.isEmpty()) ? name : device.getAddress();
        }

        new AlertDialog.Builder(this)
                .setTitle(R.string.select_device_dialog)
                .setItems(deviceNames, (dialog, which) -> {
                    BluetoothDevice selectedDevice = pairedDevicesList.get(which);
                    tvStatus.setText(getString(R.string.status_connecting));
                    if (hidHelper != null) {
                        hidHelper.connect(selectedDevice);
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    @Override
    public void onServiceStateChanged(boolean ready) {
        if (!ready) {
            tvStatus.setText(getString(R.string.status_disconnected));
        }
    }

    @SuppressLint("MissingPermission")
    @Override
    public void onConnectionStateChanged(BluetoothDevice device, int state) {
        switch (state) {
            case BluetoothProfile.STATE_CONNECTED:
                String deviceName = (device != null && device.getName() != null) ? device.getName() : "Dispositivo";
                tvStatus.setText(getString(R.string.status_connected, deviceName));
                break;
            case BluetoothProfile.STATE_CONNECTING:
                tvStatus.setText(getString(R.string.status_connecting));
                break;
            case BluetoothProfile.STATE_DISCONNECTING:
            case BluetoothProfile.STATE_DISCONNECTED:
            default:
                tvStatus.setText(getString(R.string.status_disconnected));
                break;
        }
    }

    @Override
    public void onError(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (hidHelper != null) {
            hidHelper.release();
        }
    }
}