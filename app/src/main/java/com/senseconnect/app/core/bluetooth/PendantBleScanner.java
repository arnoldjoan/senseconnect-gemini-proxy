package com.senseconnect.app.core.bluetooth;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanResult;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.senseconnect.app.core.security.PermissionGuard;

import java.util.Locale;

/**
 * Real Android BLE scanner wrapper for ESP32 SenseConnect pendant discovery.
 * Strictly checks runtime permissions via PermissionGuard and safely degrades
 * when Bluetooth hardware is absent or powered off.
 */
public class PendantBleScanner {

    public interface Callback {
        void onScanStarted();
        void onDeviceFound(@NonNull String name, @NonNull String address, int rssi);
        void onScanFinished(boolean foundAny);
        void onBluetoothUnavailable();
        void onPermissionMissing();
    }

    private static final long SCAN_DURATION_MS = 8000L;

    private final Context appContext;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    @Nullable
    private BluetoothLeScanner scanner;
    @Nullable
    private Callback callback;
    private boolean scanning = false;
    private boolean foundAnyMatch = false;

    private final Runnable stopRunnable = () -> stopScan(true);

    private final ScanCallback scanCallback = new ScanCallback() {
        @SuppressLint("MissingPermission")
        @Override
        public void onScanResult(int callbackType, ScanResult result) {
            if (!scanning || callback == null || result == null) {
                return;
            }
            BluetoothDevice device = result.getDevice();
            if (device == null) {
                return;
            }
            if (!PermissionGuard.hasBluetoothPermissions(appContext)) {
                return;
            }
            String name = device.getName();
            if (name == null || name.trim().isEmpty()) {
                return;
            }
            String lower = name.toLowerCase(Locale.ROOT);
            if (lower.contains("senseconnect") || lower.contains("esp32") || lower.contains("pendant")) {
                foundAnyMatch = true;
                String address = device.getAddress() != null ? device.getAddress() : "";
                mainHandler.post(() -> {
                    if (callback != null) {
                        callback.onDeviceFound(name.trim(), address, result.getRssi());
                    }
                });
            }
        }
    };

    public PendantBleScanner(Context context) {
        this.appContext = context.getApplicationContext();
    }

    public boolean isScanning() {
        return scanning;
    }

    @SuppressLint("MissingPermission")
    public void startScan(@NonNull Callback cb) {
        this.callback = cb;
        if (!PermissionGuard.hasBluetoothPermissions(appContext)) {
            cb.onPermissionMissing();
            return;
        }
        BluetoothManager btManager = (BluetoothManager) appContext.getSystemService(Context.BLUETOOTH_SERVICE);
        BluetoothAdapter adapter = btManager != null ? btManager.getAdapter() : null;
        if (adapter == null || !adapter.isEnabled()) {
            cb.onBluetoothUnavailable();
            return;
        }
        scanner = adapter.getBluetoothLeScanner();
        if (scanner == null) {
            cb.onBluetoothUnavailable();
            return;
        }
        if (scanning) {
            return;
        }
        foundAnyMatch = false;
        scanning = true;
        cb.onScanStarted();
        try {
            scanner.startScan(scanCallback);
            mainHandler.postDelayed(stopRunnable, SCAN_DURATION_MS);
        } catch (SecurityException e) {
            scanning = false;
            cb.onPermissionMissing();
        }
    }

    @SuppressLint("MissingPermission")
    public void stopScan(boolean notifyFinished) {
        mainHandler.removeCallbacks(stopRunnable);
        if (!scanning) {
            return;
        }
        scanning = false;
        if (scanner != null && PermissionGuard.hasBluetoothPermissions(appContext)) {
            try {
                scanner.stopScan(scanCallback);
            } catch (Exception ignored) {
            }
        }
        if (notifyFinished && callback != null) {
            Callback current = callback;
            boolean found = foundAnyMatch;
            mainHandler.post(() -> current.onScanFinished(found));
        }
    }
}
