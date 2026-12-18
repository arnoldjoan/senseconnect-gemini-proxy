package com.senseconnect.app.ui.account;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.senseconnect.app.R;
import com.senseconnect.app.core.accessibility.ThemeHelper;
import com.senseconnect.app.core.accessibility.WindowInsetsHelper;
import com.senseconnect.app.core.security.UserRole;
import com.senseconnect.app.core.utils.ValidationUtils;
import com.senseconnect.app.data.repository.AuthRepository;
import com.senseconnect.app.data.repository.AuthResult;
import com.senseconnect.app.databinding.ActivityAccountBinding;
import com.senseconnect.app.ui.auth.AuthViewModel;
import com.senseconnect.app.ui.auth.LoginActivity;

public class AccountActivity extends AppCompatActivity {

    private ActivityAccountBinding binding;
    private AuthViewModel viewModel;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(ThemeHelper.wrapContextWithFontScale(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ThemeHelper.applyUserTheme(this);
        WindowInsetsHelper.enableEdgeToEdge(this);
        super.onCreate(savedInstanceState);

        binding = ActivityAccountBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        WindowInsetsHelper.applySystemBarPadding(binding.rootScroll);

        viewModel = new ViewModelProvider(this).get(AuthViewModel.class);

        if (!viewModel.hasActiveSession()) {
            redirectToLogin();
            return;
        }

        refreshProfileUi();
        setupListeners();
        observeViewModel();
    }

    private void refreshProfileUi() {
        AuthRepository repo = viewModel.getRepository();
        String name = repo.getCachedDisplayName();
        String email = repo.getCachedEmail();
        boolean verified = repo.isCurrentEmailVerified();

        binding.tvUserName.setText(
                (name != null && !name.isEmpty()) ? name : getString(R.string.dashboard_greeting_default)
        );
        binding.tvUserEmail.setText(email != null ? email : "");

        if (verified) {
            binding.tvVerificationBadge.setText(R.string.account_verified_badge);
            binding.tvVerificationBadge.setBackgroundColor(
                    ContextCompat.getColor(this, R.color.sc_success_container));
            binding.tvVerificationBadge.setTextColor(
                    ContextCompat.getColor(this, R.color.sc_on_success_container));
            binding.btnResendVerification.setVisibility(View.GONE);
            binding.btnRefreshVerification.setVisibility(View.GONE);
        } else {
            binding.tvVerificationBadge.setText(R.string.account_unverified_badge);
            binding.tvVerificationBadge.setBackgroundColor(
                    ContextCompat.getColor(this, R.color.sc_warning_container));
            binding.tvVerificationBadge.setTextColor(
                    ContextCompat.getColor(this, R.color.sc_on_warning_container));
            binding.btnResendVerification.setVisibility(View.VISIBLE);
            binding.btnRefreshVerification.setVisibility(View.VISIBLE);
        }

        UserRole role = repo.getActiveUserRole();
        binding.tvActiveRoleTitle.setText(role.getTitleRes());
        binding.tvActiveRoleDesc.setText(role.getDescriptionRes());
    }

    private void setupListeners() {
        binding.btnBack.setOnClickListener(v -> finish());
        binding.btnSwitchRole.setOnClickListener(v -> showRoleSwitchDialog());
        binding.btnUpdateName.setOnClickListener(v -> showUpdateNameDialog());
        binding.btnResendVerification.setOnClickListener(v -> viewModel.resendEmailVerification());
        binding.btnRefreshVerification.setOnClickListener(v -> viewModel.checkVerificationStatus());
        binding.btnSendReset.setOnClickListener(v -> {
            String email = viewModel.getRepository().getCachedEmail();
            if (email != null && !email.isEmpty()) {
                viewModel.sendPasswordReset(email);
            }
        });
        binding.btnSignOut.setOnClickListener(v -> showSignOutDialog());
    }

    private void observeViewModel() {
        viewModel.getVerificationSendState().observe(this, result -> {
            if (result == null) {
                return;
            }
            if (result.getStatus() == AuthResult.Status.LOADING) {
                setBusy(true);
            } else if (result.getStatus() == AuthResult.Status.SUCCESS) {
                setBusy(false);
                String email = viewModel.getRepository().getCachedEmail();
                showBanner(getString(R.string.account_verification_sent, email != null ? email : ""), true);
            } else {
                setBusy(false);
                showBanner(getString(errorRes(result)), false);
            }
        });

        viewModel.getVerificationCheckState().observe(this, result -> {
            if (result == null) {
                return;
            }
            if (result.getStatus() == AuthResult.Status.LOADING) {
                setBusy(true);
            } else if (result.getStatus() == AuthResult.Status.SUCCESS) {
                setBusy(false);
                refreshProfileUi();
                boolean verified = Boolean.TRUE.equals(result.getData());
                showBanner(
                        getString(verified
                                ? R.string.account_verification_confirmed
                                : R.string.account_verification_still_pending),
                        verified
                );
            } else {
                setBusy(false);
                showBanner(getString(errorRes(result)), false);
            }
        });

        viewModel.getUpdateNameState().observe(this, result -> {
            if (result == null) {
                return;
            }
            if (result.getStatus() == AuthResult.Status.LOADING) {
                setBusy(true);
            } else if (result.getStatus() == AuthResult.Status.SUCCESS) {
                setBusy(false);
                refreshProfileUi();
                showBanner(getString(R.string.account_name_updated), true);
            } else {
                setBusy(false);
                showBanner(getString(errorRes(result)), false);
            }
        });

        viewModel.getResetState().observe(this, result -> {
            if (result == null) {
                return;
            }
            if (result.getStatus() == AuthResult.Status.LOADING) {
                setBusy(true);
            } else if (result.getStatus() == AuthResult.Status.SUCCESS) {
                setBusy(false);
                String email = viewModel.getRepository().getCachedEmail();
                showBanner(getString(R.string.auth_reset_success, email != null ? email : ""), true);
            } else {
                setBusy(false);
                showBanner(getString(errorRes(result)), false);
            }
        });
    }

    private void showRoleSwitchDialog() {
        UserRole current = viewModel.getRepository().getActiveUserRole();
        UserRole[] roles = UserRole.values();
        String[] labels = new String[roles.length];
        int checkedIndex = 0;
        for (int i = 0; i < roles.length; i++) {
            labels[i] = getString(roles[i].getTitleRes());
            if (roles[i] == current) {
                checkedIndex = i;
            }
        }
        final int[] selected = {checkedIndex};
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.role_section_title)
                .setSingleChoiceItems(labels, checkedIndex, (dialog, which) -> selected[0] = which)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.action_save, (dialog, which) -> {
                    UserRole chosen = roles[selected[0]];
                    viewModel.getRepository().updateActiveUserRole(chosen, () -> {
                        refreshProfileUi();
                        showBanner(getString(R.string.role_updated_message, getString(chosen.getTitleRes())), true);
                    });
                })
                .show();
    }

    private void showUpdateNameDialog() {
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        input.setHint(R.string.label_full_name);
        String current = viewModel.getRepository().getCachedDisplayName();
        if (current != null) {
            input.setText(current);
            input.setSelection(current.length());
        }

        FrameLayout container = new FrameLayout(this);
        int pad = getResources().getDimensionPixelSize(R.dimen.sc_screen_padding);
        container.setPadding(pad, pad / 2, pad, 0);
        container.addView(input);

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.action_update_name)
                .setView(container)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.action_save, (dialog, which) -> {
                    String newName = input.getText().toString();
                    Integer err = ValidationUtils.validateFullName(newName);
                    if (err != null) {
                        showBanner(getString(err), false);
                    } else {
                        viewModel.updateDisplayName(newName);
                    }
                })
                .show();
    }

    private void showSignOutDialog() {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.account_sign_out_title)
                .setMessage(R.string.account_sign_out_message)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.action_sign_out, (dialog, which) -> {
                    viewModel.signOut();
                    redirectToLogin();
                })
                .show();
    }

    private void setBusy(boolean busy) {
        binding.progressBar.setVisibility(busy ? View.VISIBLE : View.GONE);
        binding.btnUpdateName.setEnabled(!busy);
        binding.btnResendVerification.setEnabled(!busy);
        binding.btnRefreshVerification.setEnabled(!busy);
        binding.btnSendReset.setEnabled(!busy);
        binding.btnSignOut.setEnabled(!busy);
    }

    private void showBanner(String message, boolean success) {
        binding.tvStatusBanner.setText(message);
        binding.tvStatusBanner.setBackgroundColor(ContextCompat.getColor(
                this, success ? R.color.sc_success_container : R.color.sc_error_container));
        binding.tvStatusBanner.setTextColor(ContextCompat.getColor(
                this, success ? R.color.sc_on_success_container : R.color.sc_on_error_container));
        binding.tvStatusBanner.setVisibility(View.VISIBLE);
    }

    private void redirectToLogin() {
        ThemeHelper.applyUnauthenticatedEnglishLocale();
        Intent intent = new Intent(this, LoginActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private int errorRes(AuthResult<?> result) {
        return result.getErrorMessageRes() != null
                ? result.getErrorMessageRes()
                : R.string.auth_error_generic;
    }
}
