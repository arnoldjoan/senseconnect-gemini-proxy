package com.senseconnect.app.ui.obstacle;

import android.Manifest;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.senseconnect.app.R;
import com.senseconnect.app.core.accessibility.HapticManager;
import com.senseconnect.app.core.accessibility.PreferredLanguage;
import com.senseconnect.app.core.accessibility.ThemeHelper;
import com.senseconnect.app.core.accessibility.TtsManager;
import com.senseconnect.app.core.accessibility.WindowInsetsHelper;
import com.senseconnect.app.core.bluetooth.PendantBleScanner;
import com.senseconnect.app.core.obstacle.ObstacleGuidanceEngine;
import com.senseconnect.app.core.obstacle.ObstacleReading;
import com.senseconnect.app.core.security.AccessControlManager;
import com.senseconnect.app.core.security.PermissionGuard;
import com.senseconnect.app.core.utils.AppExecutors;
import com.senseconnect.app.data.repository.AuthRepository;
import com.senseconnect.app.data.repository.ProfileRepository;
import com.senseconnect.app.databinding.ActivityObstacleNavigationBinding;

/**
 * R1 — Obstacle Detection and Navigation Assistant.
 * Supports:
 * 1. Real Android compass orientation sensors (SensorManager)
 * 2. Real BLE pendant discovery (PendantBleScanner) with just-in-time Bluetooth permissions
 * 3. Privacy-safe on-device camera brightness & edge-density scene check (RBAC + JIT camera perm)
 * 4. Clearly labeled Testable Simulation Mode so distance/direction/voice/haptic guidance can
 *    be tested honestly even when physical ESP32 hardware is not attached.
 */
public class ObstacleNavigationActivity extends AppCompatActivity implements SensorEventListener {

    private static final long MIN_ALERT_INTERVAL_MS = 2500L;

    private ActivityObstacleNavigationBinding binding;
    private AuthRepository authRepository;
    private TtsManager ttsManager;
    private PendantBleScanner bleScanner;

    private SensorManager sensorManager;
    private Sensor rotationSensor;

    private ObstacleReading currentReading;
    private ObstacleReading lastAnnouncedReading;
    private boolean voiceAlertsEnabled = true;

    private ActivityResultLauncher<String[]> blePermissionLauncher;
    private ActivityResultLauncher<String> cameraPermissionLauncher;
    private ActivityResultLauncher<Void> cameraSceneLauncher;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(ThemeHelper.wrapContextWithFontScale(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ThemeHelper.applyUserTheme(this);
        WindowInsetsHelper.enableEdgeToEdge(this);
        super.onCreate(savedInstanceState);

        binding = ActivityObstacleNavigationBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        WindowInsetsHelper.applySystemBarPadding(binding.rootScroll);

        authRepository = new AuthRepository(this);
        bleScanner = new PendantBleScanner(this);
        ttsManager = new TtsManager(this, null);

        sensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        if (sensorManager != null) {
            rotationSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
        }

        registerLaunchers();
        loadVoicePreferences();
        setupActions();

        // Initialize neutral clear state
        updateReading(ObstacleGuidanceEngine.createReading(
                220,
                ObstacleReading.Direction.CENTER,
                ObstacleReading.SourceType.SIMULATED_TEST,
                System.currentTimeMillis()
        ), false);
    }

    private void registerLaunchers() {
        blePermissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestMultiplePermissions(),
                results -> {
                    boolean allGranted = true;
                    for (Boolean granted : results.values()) {
                        if (!Boolean.TRUE.equals(granted)) {
                            allGranted = false;
                            break;
                        }
                    }
                    if (allGranted) {
                        startBleScan();
                    } else {
                        binding.tvBleStatus.setText(R.string.obstacle_ble_permission_needed);
                    }
                }
        );

        cameraSceneLauncher = registerForActivityResult(
                new ActivityResultContracts.TakePicturePreview(),
                bitmap -> {
                    if (bitmap != null) {
                        analyzeCameraScene(bitmap);
                    }
                }
        );

        cameraPermissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                granted -> {
                    if (Boolean.TRUE.equals(granted)) {
                        cameraSceneLauncher.launch(null);
                    } else {
                        Toast.makeText(this, R.string.permission_camera_rationale_title, Toast.LENGTH_SHORT).show();
                    }
                }
        );
    }

    private void loadVoicePreferences() {
        String uid = authRepository.getActiveUid();
        if (uid == null) {
            return;
        }
        new ProfileRepository(this).observeAccessibilityProfile(uid).observe(this, profile -> {
            if (profile == null || ttsManager == null) {
                return;
            }
            ttsManager.setSpeechRate(profile.speechRate);
            ttsManager.setPreferredLanguage(PreferredLanguage.fromCode(profile.preferredLanguage));
        });
    }

    private void setupActions() {
        binding.btnBack.setOnClickListener(v -> finish());

        binding.switchVoiceAlerts.setOnCheckedChangeListener((btn, isChecked) -> {
            voiceAlertsEnabled = isChecked;
            if (!isChecked && ttsManager != null) {
                ttsManager.stop();
            }
        });

        binding.btnAnnounceGuidance.setOnClickListener(v -> {
            if (currentReading != null) {
                announceReading(currentReading, true);
            }
        });

        binding.chipGroupMode.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) {
                return;
            }
            boolean hardware = checkedIds.get(0) == R.id.chipHardwareMode;
            binding.panelHardware.setVisibility(hardware ? View.VISIBLE : View.GONE);
            binding.panelSimulation.setVisibility(hardware ? View.GONE : View.VISIBLE);
            if (!hardware) {
                bleScanner.stopScan(false);
                applySimulatedInputs(false);
            }
        });

        binding.btnScanBle.setOnClickListener(v -> {
            if (bleScanner.isScanning()) {
                bleScanner.stopScan(true);
                binding.btnScanBle.setText(R.string.obstacle_scan_ble);
                return;
            }
            if (PermissionGuard.hasBluetoothPermissions(this)) {
                startBleScan();
            } else {
                blePermissionLauncher.launch(PermissionGuard.requiredBluetoothPermissions());
            }
        });

        binding.btnCameraCheck.setOnClickListener(v -> triggerCameraSceneCheck());

        binding.sliderSimDistance.addOnChangeListener((slider, value, fromUser) -> {
            if (fromUser) {
                applySimulatedInputs(true);
            }
        });

        binding.chipGroupSimDir.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (!checkedIds.isEmpty() && binding.panelSimulation.getVisibility() == View.VISIBLE) {
                applySimulatedInputs(true);
            }
        });
    }

    private void startBleScan() {
        bleScanner.startScan(new PendantBleScanner.Callback() {
            @Override
            public void onScanStarted() {
                binding.tvBleStatus.setText(R.string.obstacle_ble_status_scanning);
                binding.btnScanBle.setText(R.string.obstacle_stop_scan);
            }

            @Override
            public void onDeviceFound(@NonNull String name, @NonNull String address, int rssi) {
                binding.tvBleStatus.setText(getString(R.string.obstacle_ble_status_connected, name + " (" + rssi + " dBm)"));
                HapticManager.performConfirmation(ObstacleNavigationActivity.this);
            }

            @Override
            public void onScanFinished(boolean foundAny) {
                binding.btnScanBle.setText(R.string.obstacle_scan_ble);
                if (!foundAny) {
                    binding.tvBleStatus.setText(R.string.obstacle_ble_no_devices);
                }
            }

            @Override
            public void onBluetoothUnavailable() {
                binding.btnScanBle.setText(R.string.obstacle_scan_ble);
                binding.tvBleStatus.setText(R.string.obstacle_ble_status_unavailable);
            }

            @Override
            public void onPermissionMissing() {
                binding.btnScanBle.setText(R.string.obstacle_scan_ble);
                binding.tvBleStatus.setText(R.string.obstacle_ble_permission_needed);
            }
        });
    }

    private void triggerCameraSceneCheck() {
        if (!authRepository.hasCapability(AccessControlManager.Capability.CAMERA_OBSTACLE)) {
            new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.rbac_denied_title)
                    .setMessage(R.string.rbac_denied_camera)
                    .setPositiveButton(R.string.action_close, null)
                    .show();
            return;
        }
        if (PermissionGuard.hasPermission(this, Manifest.permission.CAMERA)) {
            cameraSceneLauncher.launch(null);
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA);
        }
    }

    /**
     * Local, ephemeral scene analysis estimating ambient brightness & vertical edge contrast
     * from a thumbnail frame (never persisted to disk or uploaded).
     */
    private void analyzeCameraScene(Bitmap bitmap) {
        AppExecutors.getInstance().diskIO().execute(() -> {
            int w = bitmap.getWidth();
            int h = bitmap.getHeight();
            int step = Math.max(1, Math.min(w, h) / 48);
            long lumaSum = 0;
            long edgeCount = 0;
            long samples = 0;

            for (int y = step; y < h - step; y += step) {
                for (int x = step; x < w - step; x += step) {
                    int p = bitmap.getPixel(x, y);
                    int pRight = bitmap.getPixel(x + step, y);
                    int luma = (Color.red(p) * 30 + Color.green(p) * 59 + Color.blue(p) * 11) / 100;
                    int lumaR = (Color.red(pRight) * 30 + Color.green(pRight) * 59 + Color.blue(pRight) * 11) / 100;
                    lumaSum += luma;
                    if (Math.abs(luma - lumaR) > 28) {
                        edgeCount++;
                    }
                    samples++;
                }
            }
            int brightnessPct = samples > 0 ? (int) Math.round((lumaSum * 100.0) / (samples * 255.0)) : 0;
            double edgeRatio = samples > 0 ? (edgeCount * 100.0) / samples : 0.0;
            int edgeLabelRes = edgeRatio > 28.0
                    ? R.string.obstacle_edge_high
                    : (edgeRatio > 14.0 ? R.string.obstacle_edge_moderate : R.string.obstacle_edge_low);

            AppExecutors.getInstance().runOnMainThread(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                String summary = getString(
                        R.string.obstacle_camera_scene_result,
                        brightnessPct,
                        getString(edgeLabelRes)
                );
                binding.tvCameraCheckResult.setText(summary);
                binding.tvCameraCheckResult.setVisibility(View.VISIBLE);
                if (voiceAlertsEnabled && ttsManager != null && ttsManager.getStatus() == TtsManager.Status.READY) {
                    ttsManager.speak(summary, "OBSTACLE_CAMERA_SCENE");
                }
            });
        });
    }

    private void applySimulatedInputs(boolean allowVoice) {
        int dist = Math.round(binding.sliderSimDistance.getValue());
        ObstacleReading.Direction dir = ObstacleReading.Direction.CENTER;
        int checked = binding.chipGroupSimDir.getCheckedChipId();
        if (checked == R.id.chipDirLeft) {
            dir = ObstacleReading.Direction.LEFT;
        } else if (checked == R.id.chipDirRight) {
            dir = ObstacleReading.Direction.RIGHT;
        }
        ObstacleReading reading = ObstacleGuidanceEngine.createReading(
                dist, dir, ObstacleReading.SourceType.SIMULATED_TEST, System.currentTimeMillis());
        updateReading(reading, allowVoice);
    }

    private void updateReading(ObstacleReading reading, boolean allowVoice) {
        this.currentReading = reading;

        int bgRes;
        int fgRes;
        int strokeRes;
        switch (reading.zone) {
            case DANGER:
                bgRes = R.color.sc_error_container;
                fgRes = R.color.sc_on_error_container;
                strokeRes = R.color.sc_error;
                break;
            case WARNING:
            case CAUTION:
                bgRes = R.color.sc_warning_container;
                fgRes = R.color.sc_on_warning_container;
                strokeRes = R.color.sc_warning;
                break;
            case CLEAR:
            default:
                bgRes = R.color.sc_success_container;
                fgRes = R.color.sc_on_success_container;
                strokeRes = R.color.sc_success;
                break;
        }

        int bg = ContextCompat.getColor(this, bgRes);
        int fg = ContextCompat.getColor(this, fgRes);
        int stroke = ContextCompat.getColor(this, strokeRes);

        binding.cardAlertStatus.setCardBackgroundColor(bg);
        binding.cardAlertStatus.setStrokeColor(stroke);
        binding.tvZoneHeadline.setTextColor(fg);
        binding.tvDistanceDirection.setTextColor(fg);
        binding.tvGuidanceDetail.setTextColor(fg);
        binding.tvCompassHeading.setTextColor(fg);

        binding.tvZoneHeadline.setText(ObstacleGuidanceEngine.getZoneLabelRes(reading.zone));
        String dirText = getString(ObstacleGuidanceEngine.getDirectionLabelRes(reading.direction));
        binding.tvDistanceDirection.setText(
                getString(R.string.obstacle_distance_label, reading.distanceCm) + "  •  " + dirText
        );

        String guidanceSentence = formatAlertSentence(reading);
        binding.tvGuidanceDetail.setText(guidanceSentence);

        if (allowVoice) {
            long now = System.currentTimeMillis();
            if (ObstacleGuidanceEngine.shouldAnnounce(reading, lastAnnouncedReading, now, MIN_ALERT_INTERVAL_MS)) {
                announceReading(reading, false);
            }
        }
    }

    private void announceReading(ObstacleReading reading, boolean force) {
        lastAnnouncedReading = reading;
        if (reading.zone == ObstacleReading.ProximityZone.DANGER) {
            HapticManager.performAlertPattern(this);
        } else if (reading.zone == ObstacleReading.ProximityZone.WARNING) {
            HapticManager.performConfirmation(this);
        }

        if ((voiceAlertsEnabled || force) && ttsManager != null
                && ttsManager.getStatus() == TtsManager.Status.READY) {
            ttsManager.speak(formatAlertSentence(reading), "OBSTACLE_ALERT");
        }
    }

    private String formatAlertSentence(ObstacleReading reading) {
        String dir = getString(ObstacleGuidanceEngine.getDirectionLabelRes(reading.direction));
        String suggest = getString(
                ObstacleGuidanceEngine.getAvoidanceSuggestionRes(reading.direction, reading.zone));
        switch (reading.zone) {
            case DANGER:
                return getString(R.string.obstacle_alert_danger, dir, reading.distanceCm, suggest);
            case WARNING:
                return getString(R.string.obstacle_alert_warning, dir, reading.distanceCm, suggest);
            case CAUTION:
                return getString(R.string.obstacle_alert_caution, dir, reading.distanceCm);
            case CLEAR:
            default:
                return getString(R.string.obstacle_alert_clear, reading.distanceCm);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (sensorManager != null && rotationSensor != null) {
            sensorManager.registerListener(this, rotationSensor, SensorManager.SENSOR_DELAY_UI);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (sensorManager != null) {
            sensorManager.unregisterListener(this);
        }
        bleScanner.stopScan(false);
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event.sensor.getType() == Sensor.TYPE_ROTATION_VECTOR) {
            float[] rotationMatrix = new float[9];
            float[] orientation = new float[3];
            SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values);
            SensorManager.getOrientation(rotationMatrix, orientation);
            int azimuth = (int) Math.round(Math.toDegrees(orientation[0]));
            int normalized = ((azimuth % 360) + 360) % 360;
            String cardinal = getString(ObstacleGuidanceEngine.azimuthToCardinalRes(normalized));
            binding.tvCompassHeading.setText(getString(R.string.obstacle_compass_label, cardinal, normalized));
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }

    @Override
    protected void onDestroy() {
        bleScanner.stopScan(false);
        if (ttsManager != null) {
            ttsManager.shutdown();
            ttsManager = null;
        }
        super.onDestroy();
    }
}
