package com.senseconnect.app.ui.auth;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.inputmethod.EditorInfo;

import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.senseconnect.app.MainActivity;
import com.senseconnect.app.R;
import com.senseconnect.app.core.accessibility.ThemeHelper;
import com.senseconnect.app.core.accessibility.WindowInsetsHelper;
import com.senseconnect.app.core.firebase.FirebaseStatusHelper;
import com.senseconnect.app.core.utils.ValidationUtils;
import com.senseconnect.app.data.repository.AuthRepository;
import com.senseconnect.app.data.repository.AuthResult;
import com.senseconnect.app.data.repository.ProfileRepository;
import com.senseconnect.app.databinding.ActivityLoginBinding;
import com.senseconnect.app.ui.onboarding.DisabilityOnboardingActivity;

public class LoginActivity extends AppCompatActivity {

    private ActivityLoginBinding binding;
    private AuthViewModel viewModel;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(ThemeHelper.wrapContextWithFontScale(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        AuthRepository quickAuth = new AuthRepository(this);
        if (!quickAuth.hasActiveSession()) {
            ThemeHelper.applyUnauthenticatedEnglishLocale();
        }
        ThemeHelper.applyUserTheme(this);
        WindowInsetsHelper.enableEdgeToEdge(this);
        super.onCreate(savedInstanceState);

        binding = ActivityLoginBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        WindowInsetsHelper.applySystemBarPadding(binding.rootScroll);

        viewModel = new ViewModelProvider(this).get(AuthViewModel.class);

        if (viewModel.hasActiveSession()) {
            navigateAfterAuth();
            return;
        }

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
        clearErrorOnType(binding.etEmail, () -> binding.tilEmail.setError(null));
        clearErrorOnType(binding.etPassword, () -> binding.tilPassword.setError(null));

        binding.etPassword.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                attemptSignIn();
                return true;
            }
            return false;
        });

        binding.btnSignIn.setOnClickListener(v -> attemptSignIn());

        binding.btnGoToRegister.setOnClickListener(v ->
                startActivity(new Intent(this, RegisterActivity.class)));

        binding.btnForgotPassword.setOnClickListener(v -> {
            Intent intent = new Intent(this, ForgotPasswordActivity.class);
            String currentEmail = textOf(binding.etEmail);
            if (!currentEmail.isEmpty()) {
                intent.putExtra(ForgotPasswordActivity.EXTRA_EMAIL, currentEmail);
            }
            startActivity(intent);
        });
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
                navigateAfterAuth();
            } else {
                setLoading(false);
                int msgRes = result.getErrorMessageRes() != null
                        ? result.getErrorMessageRes()
                        : R.string.auth_error_generic;
                showError(getString(msgRes));
            }
        });
    }

    private void attemptSignIn() {
        hideError();
        if (!viewModel.isFirebaseConfigured()) {
            FirebaseStatusHelper.showSetupDialog(this);
            return;
        }

        String email = textOf(binding.etEmail);
        String password = textOf(binding.etPassword);

        Integer emailError = ValidationUtils.validateEmail(email);
        Integer passwordError = ValidationUtils.validateLoginPassword(password);

        binding.tilEmail.setError(emailError != null ? getString(emailError) : null);
        binding.tilPassword.setError(passwordError != null ? getString(passwordError) : null);

        if (emailError != null) {
            binding.etEmail.requestFocus();
            return;
        }
        if (passwordError != null) {
            binding.etPassword.requestFocus();
            return;
        }

        viewModel.signIn(email, password);
    }

    private void setLoading(boolean loading) {
        binding.progressBar.setVisibility(loading ? View.VISIBLE : View.GONE);
        binding.btnSignIn.setEnabled(!loading);
        binding.btnSignIn.setText(loading ? R.string.action_signing_in : R.string.action_sign_in);
        binding.btnGoToRegister.setEnabled(!loading);
        binding.btnForgotPassword.setEnabled(!loading);
        binding.etEmail.setEnabled(!loading);
        binding.etPassword.setEnabled(!loading);
    }

    private void showError(String message) {
        binding.tvErrorBanner.setText(message);
        binding.tvErrorBanner.setVisibility(View.VISIBLE);
    }

    private void hideError() {
        binding.tvErrorBanner.setVisibility(View.GONE);
    }

    private void navigateAfterAuth() {
        String uid = viewModel.getRepository().getActiveUid();
        if (uid == null) {
            navigateTo(DisabilityOnboardingActivity.class);
            return;
        }
        new ProfileRepository(this).loadAccessibilityProfile(uid, profile -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            ThemeHelper.applyLocaleForAuthenticatedUser(profile.preferredLanguage);
            navigateTo(profile.onboardingCompleted ? MainActivity.class : DisabilityOnboardingActivity.class);
        });
    }

    private void navigateTo(Class<?> target) {
        Intent intent = new Intent(this, target);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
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
