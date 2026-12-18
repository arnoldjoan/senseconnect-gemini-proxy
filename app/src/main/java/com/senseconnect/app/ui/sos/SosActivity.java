package com.senseconnect.app.ui.sos;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.location.Location;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.CountDownTimer;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.senseconnect.app.R;
import com.senseconnect.app.core.accessibility.HapticManager;
import com.senseconnect.app.core.accessibility.PreferredLanguage;
import com.senseconnect.app.core.accessibility.ThemeHelper;
import com.senseconnect.app.core.accessibility.TtsManager;
import com.senseconnect.app.core.accessibility.WindowInsetsHelper;
import com.senseconnect.app.core.security.AccessControlManager;
import com.senseconnect.app.core.security.PermissionGuard;
import com.senseconnect.app.core.sos.SosWorkflowHelper;
import com.senseconnect.app.data.local.entity.EmergencyContactEntity;
import com.senseconnect.app.data.repository.AuthRepository;
import com.senseconnect.app.data.repository.ProfileRepository;
import com.senseconnect.app.data.repository.SosRepository;
import com.senseconnect.app.databinding.ActivitySosBinding;

import java.util.ArrayList;
import java.util.List;

/**
 * R3 — Accessible Emergency Help (SOS) Workflow.
 * - Room-persisted trusted emergency contacts
 * - Explicit opt-in + just-in-time GPS location fetching (never background-tracked)
 * - RBAC enforced: Caregiver role can view contacts but cannot trigger SOS or fetch GPS
 * - 5-second cancellable countdown with haptic & voice warnings
 * - Opens Android SMS (ACTION_SENDTO) and Dialer (ACTION_DIAL) with clear disclosure
 */
public class SosActivity extends AppCompatActivity {

    private ActivitySosBinding binding;
    private AuthRepository authRepository;
    private SosRepository sosRepository;
    private TtsManager ttsManager;
    private String activeUid;

    private final List<EmergencyContactEntity> contacts = new ArrayList<>();
    @Nullable
    private CountDownTimer countDownTimer;
    @Nullable
    private Double fetchedLat;
    @Nullable
    private Double fetchedLng;

    private ActivityResultLauncher<String[]> locationPermissionLauncher;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(ThemeHelper.wrapContextWithFontScale(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ThemeHelper.applyUserTheme(this);
        WindowInsetsHelper.enableEdgeToEdge(this);
        super.onCreate(savedInstanceState);

        binding = ActivitySosBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        WindowInsetsHelper.applySystemBarPadding(binding.rootScroll);

        authRepository = new AuthRepository(this);
        sosRepository = new SosRepository(this);
        activeUid = authRepository.getActiveUid();
        ttsManager = new TtsManager(this, null);

        registerLocationLauncher();
        loadVoicePreferences();
        setupActions();
        observeContacts();
    }

    private void registerLocationLauncher() {
        locationPermissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestMultiplePermissions(),
                results -> {
                    boolean granted = Boolean.TRUE.equals(results.get(Manifest.permission.ACCESS_FINE_LOCATION))
                            || Boolean.TRUE.equals(results.get(Manifest.permission.ACCESS_COARSE_LOCATION));
                    if (granted) {
                        fetchSingleLocation();
                    } else {
                        binding.tvLocationStatus.setText(R.string.sos_location_status_denied);
                    }
                }
        );
    }

    private void loadVoicePreferences() {
        if (activeUid == null) {
            return;
        }
        new ProfileRepository(this).observeAccessibilityProfile(activeUid).observe(this, profile -> {
            if (profile != null && ttsManager != null) {
                ttsManager.setSpeechRate(profile.speechRate);
                ttsManager.setPreferredLanguage(PreferredLanguage.fromCode(profile.preferredLanguage));
            }
        });
    }

    private void setupActions() {
        binding.btnBack.setOnClickListener(v -> finish());

        boolean canTriggerSos = authRepository.hasCapability(AccessControlManager.Capability.TRIGGER_SOS);
        boolean canEditContacts = authRepository.hasCapability(AccessControlManager.Capability.EDIT_EMERGENCY_CONTACTS);

        if (!canTriggerSos) {
            binding.tvSosBanner.setText(R.string.rbac_denied_location);
            binding.tvSosBanner.setVisibility(View.VISIBLE);
        }

        binding.switchIncludeLocation.setOnCheckedChangeListener((btn, isChecked) -> {
            if (!isChecked) {
                fetchedLat = null;
                fetchedLng = null;
                binding.tvLocationStatus.setText(R.string.sos_location_status_none);
                return;
            }
            if (!authRepository.hasCapability(AccessControlManager.Capability.LOCATION_SOS)) {
                btn.setChecked(false);
                showRbacDialog(R.string.rbac_denied_location);
                return;
            }
            if (PermissionGuard.hasLocationPermission(this)) {
                fetchSingleLocation();
            } else {
                locationPermissionLauncher.launch(new String[]{
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                });
            }
        });

        binding.btnAddContact.setOnClickListener(v -> {
            if (!canEditContacts) {
                showRbacDialog(R.string.rbac_denied_edit);
                return;
            }
            showAddContactDialog();
        });

        binding.btnTriggerSos.setOnClickListener(v -> {
            if (!canTriggerSos) {
                showRbacDialog(R.string.rbac_denied_location);
                return;
            }
            EmergencyContactEntity primary = SosWorkflowHelper.pickPrimaryContact(contacts);
            if (primary == null) {
                Toast.makeText(this, R.string.sos_no_contacts, Toast.LENGTH_LONG).show();
                showAddContactDialog();
                return;
            }
            confirmAndStartCountdown(primary);
        });

        binding.btnCancelSos.setOnClickListener(v -> cancelCountdown());
    }

    private void observeContacts() {
        if (activeUid == null) {
            return;
        }
        boolean canEdit = authRepository.hasCapability(AccessControlManager.Capability.EDIT_EMERGENCY_CONTACTS);
        sosRepository.observeContacts(activeUid).observe(this, list -> {
            contacts.clear();
            if (list != null) {
                contacts.addAll(list);
            }
            renderContacts(canEdit);
        });
    }

    private void renderContacts(boolean canEdit) {
        binding.containerContacts.removeAllViews();
        if (contacts.isEmpty()) {
            binding.tvEmptyContacts.setVisibility(View.VISIBLE);
            return;
        }
        binding.tvEmptyContacts.setVisibility(View.GONE);
        LayoutInflater inflater = LayoutInflater.from(this);

        for (EmergencyContactEntity contact : contacts) {
            View row = inflater.inflate(R.layout.item_emergency_contact, binding.containerContacts, false);
            TextView tvName = row.findViewById(R.id.tvContactName);
            TextView tvPhone = row.findViewById(R.id.tvContactPhone);
            TextView tvBadge = row.findViewById(R.id.tvPrimaryBadge);
            View actionsRow = row.findViewById(R.id.rowContactActions);
            View btnSetPrimary = row.findViewById(R.id.btnSetPrimary);
            View btnDelete = row.findViewById(R.id.btnDeleteContact);

            String title = contact.relationship.isEmpty()
                    ? contact.name
                    : contact.name + " (" + contact.relationship + ")";
            tvName.setText(title);
            tvPhone.setText(contact.phoneNumber);
            tvBadge.setVisibility(contact.isPrimary ? View.VISIBLE : View.GONE);

            if (!canEdit) {
                actionsRow.setVisibility(View.GONE);
            } else {
                btnSetPrimary.setVisibility(contact.isPrimary ? View.GONE : View.VISIBLE);
                btnSetPrimary.setOnClickListener(v -> sosRepository.setPrimaryContact(contact.id, activeUid));
                btnDelete.setOnClickListener(v -> {
                    sosRepository.deleteContact(contact.id, activeUid);
                    Toast.makeText(this, R.string.sos_contact_deleted, Toast.LENGTH_SHORT).show();
                });
            }
            binding.containerContacts.addView(row);
        }
    }

    private void showAddContactDialog() {
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_add_contact, null);
        TextInputEditText etName = view.findViewById(R.id.etContactName);
        TextInputEditText etPhone = view.findViewById(R.id.etContactPhone);
        TextInputEditText etRelation = view.findViewById(R.id.etContactRelation);
        MaterialCheckBox cbPrimary = view.findViewById(R.id.cbPrimaryContact);

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.sos_add_contact_btn)
                .setView(view)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.action_save, (dialog, which) -> {
                    String name = textOf(etName);
                    String phone = textOf(etPhone);
                    String relation = textOf(etRelation);

                    if (!SosWorkflowHelper.isValidContactName(name)) {
                        Toast.makeText(this, R.string.sos_contact_invalid_name, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (!SosWorkflowHelper.isValidPhoneNumber(phone)) {
                        Toast.makeText(this, R.string.sos_contact_invalid_phone, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (activeUid != null) {
                        sosRepository.addContact(
                                activeUid,
                                name,
                                SosWorkflowHelper.normalizePhoneNumber(phone),
                                relation,
                                cbPrimary.isChecked() || contacts.isEmpty(),
                                () -> Toast.makeText(this, R.string.sos_contact_saved, Toast.LENGTH_SHORT).show()
                        );
                    }
                })
                .show();
    }

    private void confirmAndStartCountdown(EmergencyContactEntity primary) {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.sos_confirm_dialog_title)
                .setMessage(getString(R.string.sos_confirm_dialog_msg, primary.name + " (" + primary.phoneNumber + ")"))
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.sos_trigger_btn, (dialog, which) -> startCountdown(primary))
                .show();
    }

    private void startCountdown(EmergencyContactEntity primary) {
        cancelCountdownInternal();
        binding.btnTriggerSos.setEnabled(false);
        binding.btnCancelSos.setVisibility(View.VISIBLE);
        binding.tvSosBanner.setVisibility(View.VISIBLE);

        if (binding.switchIncludeLocation.isChecked() && PermissionGuard.hasLocationPermission(this)) {
            fetchSingleLocation();
        }

        countDownTimer = new CountDownTimer(SosWorkflowHelper.COUNTDOWN_SECONDS * 1000L, 1000L) {
            @Override
            public void onTick(long millisUntilFinished) {
                int sec = (int) Math.ceil(millisUntilFinished / 1000.0);
                String msg = getString(R.string.sos_countdown_active, sec);
                binding.tvSosBanner.setText(msg);
                HapticManager.performConfirmation(SosActivity.this);
                if (ttsManager != null && ttsManager.getStatus() == TtsManager.Status.READY) {
                    ttsManager.speak(String.valueOf(sec), "SOS_TICK_" + sec);
                }
            }

            @Override
            public void onFinish() {
                binding.btnTriggerSos.setEnabled(true);
                binding.btnCancelSos.setVisibility(View.GONE);
                HapticManager.performAlertPattern(SosActivity.this);
                presentDispatchDialog(primary);
            }
        }.start();
    }

    private void cancelCountdown() {
        cancelCountdownInternal();
        binding.btnTriggerSos.setEnabled(true);
        binding.btnCancelSos.setVisibility(View.GONE);
        binding.tvSosBanner.setText(R.string.sos_cancelled_msg);
        binding.tvSosBanner.setVisibility(View.VISIBLE);
        if (ttsManager != null && ttsManager.getStatus() == TtsManager.Status.READY) {
            ttsManager.speak(getString(R.string.sos_cancelled_msg), "SOS_CANCEL");
        }
    }

    private void cancelCountdownInternal() {
        if (countDownTimer != null) {
            countDownTimer.cancel();
            countDownTimer = null;
        }
    }

    private void presentDispatchDialog(EmergencyContactEntity primary) {
        String senderName = authRepository.getCachedDisplayName();
        Double lat = binding.switchIncludeLocation.isChecked() ? fetchedLat : null;
        Double lng = binding.switchIncludeLocation.isChecked() ? fetchedLng : null;
        String sosMessage = SosWorkflowHelper.buildSosMessage(senderName, lat, lng);

        binding.tvSosBanner.setText(sosMessage);
        binding.tvSosBanner.setVisibility(View.VISIBLE);

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.sos_dispatch_ready_title)
                .setMessage(sosMessage + "\n\n" + getString(R.string.sos_dispatch_honest_note))
                .setPositiveButton(getString(R.string.sos_dispatch_open_sms, primary.name),
                        (d, w) -> launchSmsComposer(primary.phoneNumber, sosMessage))
                .setNeutralButton(getString(R.string.sos_dispatch_dial, primary.name),
                        (d, w) -> launchDialer(primary.phoneNumber))
                .setNegativeButton(R.string.action_close, null)
                .show();
    }

    private void launchSmsComposer(String phoneNumber, String body) {
        Intent smsIntent = new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(phoneNumber)));
        smsIntent.putExtra("sms_body", body);
        try {
            startActivity(smsIntent);
        } catch (ActivityNotFoundException e) {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText(getString(R.string.sos_title), body));
            }
            Toast.makeText(this, R.string.sos_no_sms_app, Toast.LENGTH_LONG).show();
        }
    }

    private void launchDialer(String phoneNumber) {
        Intent dialIntent = new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(phoneNumber)));
        try {
            startActivity(dialIntent);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, R.string.sos_no_dialer_app, Toast.LENGTH_LONG).show();
        }
    }

    @SuppressLint("MissingPermission")
    private void fetchSingleLocation() {
        if (!PermissionGuard.hasLocationPermission(this)) {
            binding.tvLocationStatus.setText(R.string.sos_location_status_denied);
            return;
        }
        LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        if (lm == null) {
            binding.tvLocationStatus.setText(R.string.sos_location_status_unavailable);
            return;
        }
        binding.tvLocationStatus.setText(R.string.sos_location_status_fetching);

        Location best = null;
        String[] providers = new String[]{
                LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER
        };
        for (String provider : providers) {
            try {
                if (lm.isProviderEnabled(provider)) {
                    Location loc = lm.getLastKnownLocation(provider);
                    if (loc != null && (best == null || loc.getTime() > best.getTime())) {
                        best = loc;
                    }
                }
            } catch (Exception ignored) {
            }
        }

        if (best != null) {
            fetchedLat = best.getLatitude();
            fetchedLng = best.getLongitude();
            binding.tvLocationStatus.setText(
                    getString(R.string.sos_location_status_ready, fetchedLat, fetchedLng));
            return;
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                String activeProvider = lm.isProviderEnabled(LocationManager.GPS_PROVIDER)
                        ? LocationManager.GPS_PROVIDER
                        : LocationManager.NETWORK_PROVIDER;
                lm.getCurrentLocation(activeProvider, null, getMainExecutor(), location -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    if (location != null) {
                        fetchedLat = location.getLatitude();
                        fetchedLng = location.getLongitude();
                        binding.tvLocationStatus.setText(
                                getString(R.string.sos_location_status_ready, fetchedLat, fetchedLng));
                    } else {
                        binding.tvLocationStatus.setText(R.string.sos_location_status_unavailable);
                    }
                });
                return;
            } catch (Exception ignored) {
            }
        }
        binding.tvLocationStatus.setText(R.string.sos_location_status_unavailable);
    }

    private void showRbacDialog(int msgRes) {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.rbac_denied_title)
                .setMessage(msgRes)
                .setPositiveButton(R.string.action_close, null)
                .show();
    }

    private static String textOf(android.widget.EditText et) {
        return et.getText() == null ? "" : et.getText().toString().trim();
    }

    @Override
    protected void onDestroy() {
        cancelCountdownInternal();
        if (ttsManager != null) {
            ttsManager.shutdown();
            ttsManager = null;
        }
        super.onDestroy();
    }
}
