package com.senseconnect.app.ui.auth;

import android.content.Context;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.inputmethod.EditorInfo;

import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.senseconnect.app.R;
import com.senseconnect.app.core.accessibility.ThemeHelper;
import com.senseconnect.app.core.accessibility.WindowInsetsHelper;
import com.senseconnect.app.core.firebase.FirebaseStatusHelper;
import com.senseconnect.app.core.utils.ValidationUtils;
import com.senseconnect.app.data.repository.AuthResult;
import com.senseconnect.app.databinding.ActivityForgotPasswordBinding;

public class ForgotPasswordActivity extends AppCompatActivity {

    public static final String EXTRA_EMAIL = "extra_email";

    private ActivityForgotPasswordBinding binding;
    private AuthViewModel viewModel;
    private String lastSubmittedEmail = "";

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(ThemeHelper.wrapContextWithFontScale(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ThemeHelper.applyUnauthenticatedEnglishLocale();
        ThemeHelper.applyUserTheme(this);
        WindowInsetsHelper.enableEdgeToEdge(this);
        super.onCreate(savedInstanceState);

        binding = ActivityForgotPasswordBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        WindowInsetsHelper.applySystemBarPadding(binding.rootScroll);

        viewModel = new ViewModelProvider(this).get(AuthViewModel.class);

        String prefill = getIntent().getStringExtra(EXTRA_EMAIL);
        if (prefill != null && !prefill.trim().isEmpty()) {
            binding.etEmail.setText(prefill.trim());
        }

        setupListeners();
        observeResetState();
    }

    private void setupListeners() {
        binding.btnBack.setOnClickListener(v -> finish());
        binding.btnBackToLogin.setOnClickListener(v -> finish());

        binding.etEmail.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                binding.tilEmail.setError(null);
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        binding.etEmail.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                attemptSendReset();
                return true;
            }
            return false;
        });

        binding.btnSendReset.setOnClickListener(v -> attemptSendReset());
    }

    private void observeResetState() {
        viewModel.getResetState().observe(this, result -> {
            if (result == null) {
                return;
            }
            if (result.getStatus() == AuthResult.Status.LOADING) {
                setLoading(true);
                binding.tvErrorBanner.setVisibility(View.GONE);
                binding.tvSuccessBanner.setVisibility(View.GONE);
            } else if (result.getStatus() == AuthResult.Status.SUCCESS) {
                setLoading(false);
                binding.tvSuccessBanner.setText(
                        getString(R.string.auth_reset_success, lastSubmittedEmail)
                );
                binding.tvSuccessBanner.setVisibility(View.VISIBLE);
            } else {
                setLoading(false);
                int msgRes = result.getErrorMessageRes() != null
                        ? result.getErrorMessageRes()
                        : R.string.auth_error_generic;
                binding.tvErrorBanner.setText(msgRes);
                binding.tvErrorBanner.setVisibility(View.VISIBLE);
            }
        });
    }

    private void attemptSendReset() {
        binding.tvErrorBanner.setVisibility(View.GONE);
        binding.tvSuccessBanner.setVisibility(View.GONE);

        if (!viewModel.isFirebaseConfigured()) {
            FirebaseStatusHelper.showSetupDialog(this);
            return;
        }

        String email = binding.etEmail.getText() == null
                ? ""
                : binding.etEmail.getText().toString().trim();

        Integer emailError = ValidationUtils.validateEmail(email);
        binding.tilEmail.setError(emailError != null ? getString(emailError) : null);
        if (emailError != null) {
            binding.etEmail.requestFocus();
            return;
        }

        lastSubmittedEmail = email;
        viewModel.sendPasswordReset(email);
    }

    private void setLoading(boolean loading) {
        binding.progressBar.setVisibility(loading ? View.VISIBLE : View.GONE);
        binding.btnSendReset.setEnabled(!loading);
        binding.btnSendReset.setText(
                loading ? R.string.action_sending_reset : R.string.action_send_reset_link
        );
        binding.etEmail.setEnabled(!loading);
    }
}
