package com.senseconnect.app.ui.auth;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.google.firebase.auth.FirebaseUser;
import com.senseconnect.app.data.repository.AuthRepository;
import com.senseconnect.app.data.repository.AuthResult;

public class AuthViewModel extends AndroidViewModel {

    private final AuthRepository authRepository;

    private final MutableLiveData<AuthResult<FirebaseUser>> authState = new MutableLiveData<>();
    private final MutableLiveData<AuthResult<Void>> resetState = new MutableLiveData<>();
    private final MutableLiveData<AuthResult<Void>> verificationSendState = new MutableLiveData<>();
    private final MutableLiveData<AuthResult<Boolean>> verificationCheckState = new MutableLiveData<>();
    private final MutableLiveData<AuthResult<Void>> updateNameState = new MutableLiveData<>();

    public AuthViewModel(@NonNull Application application) {
        super(application);
        this.authRepository = new AuthRepository(application);
    }

    public boolean isFirebaseConfigured() {
        return authRepository.isFirebaseConfigured();
    }

    public boolean hasActiveSession() {
        return authRepository.hasActiveSession();
    }

    public AuthRepository getRepository() {
        return authRepository;
    }

    public LiveData<AuthResult<FirebaseUser>> getAuthState() {
        return authState;
    }

    public LiveData<AuthResult<Void>> getResetState() {
        return resetState;
    }

    public LiveData<AuthResult<Void>> getVerificationSendState() {
        return verificationSendState;
    }

    public LiveData<AuthResult<Boolean>> getVerificationCheckState() {
        return verificationCheckState;
    }

    public LiveData<AuthResult<Void>> getUpdateNameState() {
        return updateNameState;
    }

    public void signIn(String email, String password) {
        authState.setValue(AuthResult.loading());
        authRepository.signIn(email, password, authState::postValue);
    }

    public void register(String fullName, String email, String password) {
        authState.setValue(AuthResult.loading());
        authRepository.register(fullName, email, password, authState::postValue);
    }

    public void sendPasswordReset(String email) {
        resetState.setValue(AuthResult.loading());
        authRepository.sendPasswordReset(email, resetState::postValue);
    }

    public void resendEmailVerification() {
        verificationSendState.setValue(AuthResult.loading());
        authRepository.resendEmailVerification(verificationSendState::postValue);
    }

    public void checkVerificationStatus() {
        verificationCheckState.setValue(AuthResult.loading());
        authRepository.reloadVerificationStatus(verificationCheckState::postValue);
    }

    public void updateDisplayName(String newName) {
        updateNameState.setValue(AuthResult.loading());
        authRepository.updateDisplayName(newName, updateNameState::postValue);
    }

    public void signOut() {
        authRepository.signOut();
    }
}
