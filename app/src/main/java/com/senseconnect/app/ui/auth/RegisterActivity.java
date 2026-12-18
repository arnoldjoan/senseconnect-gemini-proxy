package com.senseconnect.app.ui.auth;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.senseconnect.app.R;
import com.senseconnect.app.core.accessibility.ThemeHelper;
import com.senseconnect.app.core.accessibility.WindowInsetsHelper;
import com.senseconnect.app.core.firebase.FirebaseStatusHelper;
import com.senseconnect.app.core.utils.ValidationUtils;
import com.senseconnect.app.data.repository.AuthResult;
import com.senseconnect.app.databinding.ActivityRegisterBinding;
import com.senseconnect.app.ui.onboarding.DisabilityOnboardingActivity;

public class RegisterActivity extends AppCompatActivity {

    private ActivityRegisterBinding binding;
    private AuthViewModel viewModel;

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

        binding = ActivityRegisterBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        WindowInsetsHelper.applySystemBarPadding(binding.rootScroll);

        viewModel = new ViewModelProvider(this).get(AuthViewModel.class);

        configureFirebaseBanner();
        setupListeners();
        observeAuthState();
    }

    private void configureFirebaseBanner() {
        boolean configured = viewModel.isFirebaseConfigured();
        binding.cardFirebaseBanner.setVisibility(configured ? View.GONE : View.VISIBLE);
        binding.btnFirebaseSetup.setOnClickListener(v -> FirebaseStatusHelper.showSetupDialog(this));
    }

    private void setupListeners() {
        binding.btnBack.setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        binding.btnGoToLogin.setOnClickListener(v -> finish());

        clearErrorOnType(binding.etFullName, () -> binding.tilFullName.setError(null));
        clearErrorOnType(binding.etEmail, () -> binding.tilEmail.setError(null));
        clearErrorOnType(binding.etPassword, () -> binding.tilPassword.setError(null));
        clearErrorOnType(binding.etConfirmPassword, () -> binding.tilConfirmPassword.setError(null));

        binding.etConfirmPassword.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                attemptRegister();
                return true;
            }
            return false;
        });

        binding.btnCreateAccount.setOnClickListener(v -> attemptRegister());
    }

    private void observeAuthState() {
        viewModel.getAuthState().observe(this, result -> {
            if (result == null) {
                return;
            }
            if (result.getStatus() == AuthResult.Status.LOADING) {
                setLoading(true);
                hideError();
            } else if (result.getStatus() == AuthResult.Status.SUCCESS) {
                setLoading(false);
                Toast.makeText(this, R.string.auth_register_success, Toast.LENGTH_LONG).show();
                Intent intent = new Intent(this, DisabilityOnboardingActivity.class);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                startActivity(intent);
                finish();
            } else {
                setLoading(false);
                int msgRes = result.getErrorMessageRes() != null
                        ? result.getErrorMessageRes()
                        : R.string.auth_error_generic;
                showError(getString(msgRes));
            }
        });
    }

    private void attemptRegister() {
        hideError();
        if (!viewModel.isFirebaseConfigured()) {
            FirebaseStatusHelper.showSetupDialog(this);
            return;
        }

        String name = textOf(binding.etFullName);
        String email = textOf(binding.etEmail);
        String password = textOf(binding.etPassword);
        String confirmPassword = textOf(binding.etConfirmPassword);

        Integer nameError = ValidationUtils.validateFullName(name);
        Integer emailError = ValidationUtils.validateEmail(email);
        Integer passwordError = ValidationUtils.validateNewPassword(password);
        Integer confirmError = ValidationUtils.validateConfirmPassword(password, confirmPassword);

        binding.tilFullName.setError(nameError != null ? getString(nameError) : null);
        binding.tilEmail.setError(emailError != null ? getString(emailError) : null);
        binding.tilPassword.setError(passwordError != null ? getString(passwordError) : null);
        binding.tilConfirmPassword.setError(confirmError != null ? getString(confirmError) : null);

        if (nameError != null) {
            binding.etFullName.requestFocus();
            return;
        }
        if (emailError != null) {
            binding.etEmail.requestFocus();
            return;
        }
        if (passwordError != null) {
            binding.etPassword.requestFocus();
            return;
        }
        if (confirmError != null) {
            binding.etConfirmPassword.requestFocus();
            return;
        }

        viewModel.register(name, email, password);
    }

    private void setLoading(boolean loading) {
        binding.progressBar.setVisibility(loading ? View.VISIBLE : View.GONE);
        binding.btnCreateAccount.setEnabled(!loading);
        binding.btnCreateAccount.setText(
                loading ? R.string.action_creating_account : R.string.action_create_account
        );
        binding.btnGoToLogin.setEnabled(!loading);
        binding.etFullName.setEnabled(!loading);
        binding.etEmail.setEnabled(!loading);
        binding.etPassword.setEnabled(!loading);
        binding.etConfirmPassword.setEnabled(!loading);
    }

    private void showError(String message) {
        binding.tvErrorBanner.setText(message);
        binding.tvErrorBanner.setVisibility(View.VISIBLE);
    }

    private void hideError() {
        binding.tvErrorBanner.setVisibility(View.GONE);
    }

    private static String textOf(android.widget.EditText editText) {
        return editText.getText() == null ? "" : editText.getText().toString();
    }

    private static void clearErrorOnType(android.widget.EditText editText, Runnable clearAction) {
        editText.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                clearAction.run();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
    }
}
