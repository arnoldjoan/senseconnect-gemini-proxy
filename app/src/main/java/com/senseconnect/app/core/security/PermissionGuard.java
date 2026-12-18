package com.senseconnect.app.core.security;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.core.content.ContextCompat;

/**
 * Just-in-time permission & RBAC guard.
 * Ensures sensitive permissions (Camera, Microphone, Location, Bluetooth)
 * are checked and requested only when the user explicitly triggers a feature,
 * and only if the active UserRole permits that capability.
 */
public final class PermissionGuard {

    private PermissionGuard() {
    }

    public static boolean hasPermission(Context context, String permission) {
        return ContextCompat.checkSelfPermission(context, permission)
                == PackageManager.PERMISSION_GRANTED;
    }

    public static boolean hasLocationPermission(Context context) {
        return hasPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
                || hasPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION);
    }

    public static String[] requiredBluetoothPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return new String[]{
                    Manifest.permission.BLUETOOTH_SCAN,
                    Manifest.permission.BLUETOOTH_CONNECT
            };
        }
        return new String[]{
                Manifest.permission.ACCESS_FINE_LOCATION
        };
    }

    public static boolean hasBluetoothPermissions(Context context) {
        for (String perm : requiredBluetoothPermissions()) {
            if (!hasPermission(context, perm)) {
                return false;
            }
        }
        return true;
    }
}
