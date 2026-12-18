package com.senseconnect.app;

import android.Manifest;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.exifinterface.media.ExifInterface;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import com.senseconnect.app.core.accessibility.PreferredLanguage;
import com.senseconnect.app.core.accessibility.ThemeHelper;
import com.senseconnect.app.core.accessibility.TtsManager;
import com.senseconnect.app.core.accessibility.WindowInsetsHelper;
import com.senseconnect.app.core.security.AccessControlManager;
import com.senseconnect.app.core.utils.AppExecutors;
import com.senseconnect.app.data.repository.AuthRepository;
import com.senseconnect.app.data.repository.ProfileRepository;
import com.senseconnect.app.databinding.ActivityVisionBinding;
import com.senseconnect.app.ui.vision.VisionViewModel;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;

public class VisionActivity extends AppCompatActivity {

    public static final String EXTRA_AUTO_TRIGGER_CAPTURE = "extra_auto_trigger_capture";
    private static final int MAX_IMAGE_DIMENSION = 1920;
    private static final String UTTERANCE_VISION_READ = "VISION_READ";

    private ActivityVisionBinding binding;
    private VisionViewModel viewModel;
    private TextRecognizer textRecognizer;
    private TtsManager ttsManager;
    private ProfileRepository profileRepository;
    private AuthRepository authRepository;
    @Nullable
    private String activeUid;
    private boolean bindingAutoRead = false;
    private boolean autoReadEnabled = true;

    private ActivityResultLauncher<Uri> takePictureLauncher;
    private ActivityResultLauncher<String> permissionLauncher;
    @Nullable
    private Uri pendingPhotoUri;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(ThemeHelper.wrapContextWithFontScale(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ThemeHelper.applyUserTheme(this);
        WindowInsetsHelper.enableEdgeToEdge(this);
        super.onCreate(savedInstanceState);

        binding = ActivityVisionBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        WindowInsetsHelper.applySystemBarPadding(binding.rootScroll);

        viewModel = new ViewModelProvider(this).get(VisionViewModel.class);
        textRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        profileRepository = new ProfileRepository(this);
        authRepository = new AuthRepository(this);
        activeUid = authRepository.getActiveUid();

        initTts();
        registerLaunchers();
        setupActions();
        observeState();

        if (savedInstanceState == null
                && getIntent().getBooleanExtra(EXTRA_AUTO_TRIGGER_CAPTURE, false)) {
            binding.getRoot().post(this::requestCameraAndCapture);
        }
    }

    private void initTts() {
        ttsManager = new TtsManager(this, new TtsManager.Listener() {
            @Override
            public void onStatusChanged(TtsManager.Status status) {
                if (status == TtsManager.Status.LANGUAGE_MISSING) {
                    Toast.makeText(VisionActivity.this,
                            R.string.vision_tts_language_missing, Toast.LENGTH_LONG).show();
                } else if (status == TtsManager.Status.UNAVAILABLE) {
                    Toast.makeText(VisionActivity.this,
                            R.string.vision_tts_unavailable, Toast.LENGTH_LONG).show();
                }
            }

            @Override
            public void onSpeakingChanged(boolean isSpeaking) {
                if (binding != null) {
                    binding.btnStop.setEnabled(isSpeaking);
                }
            }
        });
    }

    private void registerLaunchers() {
        takePictureLauncher = registerForActivityResult(
                new ActivityResultContracts.TakePicture(),
                success -> {
                    if (Boolean.TRUE.equals(success) && pendingPhotoUri != null) {
                        decodeAndRecognize(pendingPhotoUri);
                    }
                }
        );

        permissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                granted -> {
                    if (granted) {
                        launchFullResCamera();
                    } else if (!ActivityCompat.shouldShowRequestPermissionRationale(
                            this, Manifest.permission.CAMERA)) {
                        showOpenSettingsDialog();
                    } else {
                        Toast.makeText(this,
                                R.string.permission_camera_rationale_title,
                                Toast.LENGTH_SHORT).show();
                    }
                }
        );
    }

    private void setupActions() {
        binding.btnBack.setOnClickListener(v -> finish());
        binding.btnCapture.setOnClickListener(v -> requestCameraAndCapture());

        binding.switchAutoRead.setOnCheckedChangeListener((buttonView, isChecked) -> {
            autoReadEnabled = isChecked;
            if (!bindingAutoRead && activeUid != null) {
                profileRepository.setAutoReadOcr(activeUid, isChecked);
            }
        });

        binding.btnRead.setOnClickListener(v -> {
            String text = viewModel.getRecognizedText().getValue();
            if (text == null || text.trim().isEmpty()) {
                Toast.makeText(this, R.string.vision_capture_first, Toast.LENGTH_SHORT).show();
                return;
            }
            speakText(text);
        });

        binding.btnStop.setOnClickListener(v -> {
            if (ttsManager != null) {
                ttsManager.stop();
            }
        });

        binding.btnCopy.setOnClickListener(v -> {
            String text = viewModel.getRecognizedText().getValue();
            if (text == null || text.trim().isEmpty()) {
                return;
            }
            ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard != null) {
                clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.vision_title), text));
                Toast.makeText(this, R.string.vision_copied, Toast.LENGTH_SHORT).show();
            }
        });

        binding.btnSave.setOnClickListener(v -> {
            if (activeUid == null) {
                Toast.makeText(this, R.string.auth_error_generic, Toast.LENGTH_SHORT).show();
                return;
            }
            viewModel.saveCurrentScan(activeUid, () ->
                    Toast.makeText(this, R.string.vision_status_saved, Toast.LENGTH_SHORT).show());
        });
    }

    private void observeState() {
        viewModel.getPreviewBitmap().observe(this, bitmap -> {
            if (bitmap != null) {
                binding.imagePreview.setImageBitmap(bitmap);
            }
        });

        viewModel.getRecognizedText().observe(this, text -> {
            boolean hasText = text != null && !text.trim().isEmpty();
            if (hasText) {
                binding.textResult.setText(text);
            }
            binding.btnCopy.setEnabled(hasText);
            binding.btnSave.setEnabled(hasText && activeUid != null);
        });

        viewModel.getIsProcessing().observe(this, processing -> {
            boolean busy = Boolean.TRUE.equals(processing);
            binding.progressBar.setVisibility(busy ? View.VISIBLE : View.GONE);
            binding.btnCapture.setEnabled(!busy);
            if (busy) {
                binding.textResult.setText(R.string.vision_status_recognizing);
            }
        });

        if (activeUid != null) {
            profileRepository.observeAccessibilityProfile(activeUid).observe(this, profile -> {
                if (profile == null) {
                    return;
                }
                bindingAutoRead = true;
                autoReadEnabled = profile.autoReadOcr;
                binding.switchAutoRead.setChecked(profile.autoReadOcr);
                bindingAutoRead = false;
                if (ttsManager != null) {
                    ttsManager.setSpeechRate(profile.speechRate);
                    ttsManager.setPreferredLanguage(
                            PreferredLanguage.fromCode(profile.preferredLanguage));
                }
            });
        }
    }

    private void requestCameraAndCapture() {
        if (!authRepository.hasCapability(AccessControlManager.Capability.CAMERA_OCR)) {
            new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.rbac_denied_title)
                    .setMessage(R.string.rbac_denied_camera)
                    .setPositiveButton(R.string.action_close, null)
                    .show();
            return;
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED) {
            launchFullResCamera();
        } else if (ActivityCompat.shouldShowRequestPermissionRationale(
                this, Manifest.permission.CAMERA)) {
            new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.permission_camera_rationale_title)
                    .setMessage(R.string.permission_camera_rationale_message)
                    .setNegativeButton(R.string.action_cancel, null)
                    .setPositiveButton(R.string.action_retry,
                            (dialog, which) -> permissionLauncher.launch(Manifest.permission.CAMERA))
                    .show();
        } else {
            permissionLauncher.launch(Manifest.permission.CAMERA);
        }
    }

    private void showOpenSettingsDialog() {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.permission_camera_denied_title)
                .setMessage(R.string.permission_camera_denied_message)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.action_open_settings, (dialog, which) -> {
                    Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                    intent.setData(Uri.fromParts("package", getPackageName(), null));
                    startActivity(intent);
                })
                .show();
    }

    private void launchFullResCamera() {
        try {
            File visionDir = new File(getCacheDir(), "vision");
            if (!visionDir.exists() && !visionDir.mkdirs()) {
                Toast.makeText(this, R.string.vision_status_camera_error, Toast.LENGTH_SHORT).show();
                return;
            }
            File photoFile = new File(visionDir, "capture_" + System.currentTimeMillis() + ".jpg");
            pendingPhotoUri = FileProvider.getUriForFile(
                    this,
                    getPackageName() + ".fileprovider",
                    photoFile
            );
            takePictureLauncher.launch(pendingPhotoUri);
        } catch (Exception e) {
            Toast.makeText(this, R.string.vision_status_camera_error, Toast.LENGTH_SHORT).show();
        }
    }

    private void decodeAndRecognize(Uri uri) {
        viewModel.setProcessing(true);
        AppExecutors.getInstance().diskIO().execute(() -> {
            Bitmap bitmap = decodeScaledOrientedBitmap(uri);
            AppExecutors.getInstance().runOnMainThread(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                if (bitmap == null) {
                    viewModel.setProcessing(false);
                    viewModel.setRecognizedText("");
                    binding.textResult.setText(R.string.vision_status_failed);
                    return;
                }
                viewModel.setPreviewBitmap(bitmap);
                recognizeText(bitmap);
            });
        });
    }

    @Nullable
    private Bitmap decodeScaledOrientedBitmap(Uri uri) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream is = getContentResolver().openInputStream(uri)) {
                if (is == null) {
                    return null;
                }
                BitmapFactory.decodeStream(is, null, bounds);
            }

            int sampleSize = 1;
            int maxDim = Math.max(bounds.outWidth, bounds.outHeight);
            while (maxDim / sampleSize > MAX_IMAGE_DIMENSION) {
                sampleSize *= 2;
            }

            BitmapFactory.Options decodeOpts = new BitmapFactory.Options();
            decodeOpts.inSampleSize = sampleSize;
            Bitmap decoded;
            try (InputStream is = getContentResolver().openInputStream(uri)) {
                if (is == null) {
                    return null;
                }
                decoded = BitmapFactory.decodeStream(is, null, decodeOpts);
            }
            if (decoded == null) {
                return null;
            }

            int rotationDegrees = readExifRotation(uri);
            if (rotationDegrees == 0) {
                return decoded;
            }
            Matrix matrix = new Matrix();
            matrix.postRotate(rotationDegrees);
            Bitmap rotated = Bitmap.createBitmap(
                    decoded, 0, 0, decoded.getWidth(), decoded.getHeight(), matrix, true);
            if (rotated != decoded) {
                decoded.recycle();
            }
            return rotated;
        } catch (IOException e) {
            return null;
        }
    }

    private int readExifRotation(Uri uri) {
        try (InputStream is = getContentResolver().openInputStream(uri)) {
            if (is == null) {
                return 0;
            }
            ExifInterface exif = new ExifInterface(is);
            int orientation = exif.getAttributeInt(
                    ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            switch (orientation) {
                case ExifInterface.ORIENTATION_ROTATE_90:
                    return 90;
                case ExifInterface.ORIENTATION_ROTATE_180:
                    return 180;
                case ExifInterface.ORIENTATION_ROTATE_270:
                    return 270;
                default:
                    return 0;
            }
        } catch (IOException e) {
            return 0;
        }
    }

    private void recognizeText(Bitmap bitmap) {
        InputImage image = InputImage.fromBitmap(bitmap, 0);
        textRecognizer.process(image)
                .addOnSuccessListener(result -> {
                    viewModel.setProcessing(false);
                    String text = result.getText() == null ? "" : result.getText().trim();
                    if (text.isEmpty()) {
                        viewModel.setRecognizedText("");
                        binding.textResult.setText(R.string.vision_status_no_text);
                    } else {
                        viewModel.setRecognizedText(text);
                        if (autoReadEnabled) {
                            speakText(text);
                        }
                    }
                })
                .addOnFailureListener(e -> {
                    viewModel.setProcessing(false);
                    viewModel.setRecognizedText("");
                    binding.textResult.setText(R.string.vision_status_failed);
                });
    }

    private void speakText(String text) {
        if (ttsManager == null) {
            return;
        }
        TtsManager.Status status = ttsManager.getStatus();
        if (status == TtsManager.Status.INITIALIZING) {
            Toast.makeText(this, R.string.vision_tts_initializing, Toast.LENGTH_SHORT).show();
        } else if (status == TtsManager.Status.LANGUAGE_MISSING) {
            Toast.makeText(this, R.string.vision_tts_language_missing, Toast.LENGTH_LONG).show();
        } else if (status == TtsManager.Status.UNAVAILABLE) {
            Toast.makeText(this, R.string.vision_tts_unavailable, Toast.LENGTH_LONG).show();
        } else {
            ttsManager.speak(text, UTTERANCE_VISION_READ);
        }
    }

    @Override
    protected void onDestroy() {
        cleanupTempCaptures();
        if (ttsManager != null) {
            ttsManager.shutdown();
            ttsManager = null;
        }
        if (textRecognizer != null) {
            textRecognizer.close();
            textRecognizer = null;
        }
        super.onDestroy();
    }

    private void cleanupTempCaptures() {
        File visionDir = new File(getCacheDir(), "vision");
        if (visionDir.exists() && visionDir.isDirectory()) {
            File[] files = visionDir.listFiles();
            if (files != null) {
                for (File f : files) {
                    //noinspection ResultOfMethodCallIgnored
                    f.delete();
                }
            }
        }
    }
}
