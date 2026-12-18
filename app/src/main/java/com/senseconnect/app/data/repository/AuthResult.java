package com.senseconnect.app.data.repository;

import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

/**
 * Immutable result wrapper for asynchronous auth and data operations.
 */
public final class AuthResult<T> {

    public enum Status {
        LOADING,
        SUCCESS,
        ERROR
    }

    private final Status status;
    @Nullable
    private final T data;
    @Nullable
    @StringRes
    private final Integer errorMessageRes;
    @Nullable
    private final String errorDetail;

    private AuthResult(
            Status status,
            @Nullable T data,
            @Nullable @StringRes Integer errorMessageRes,
            @Nullable String errorDetail
    ) {
        this.status = status;
        this.data = data;
        this.errorMessageRes = errorMessageRes;
        this.errorDetail = errorDetail;
    }

    public static <T> AuthResult<T> loading() {
        return new AuthResult<>(Status.LOADING, null, null, null);
    }

    public static <T> AuthResult<T> success(@Nullable T data) {
        return new AuthResult<>(Status.SUCCESS, data, null, null);
    }

    public static <T> AuthResult<T> error(@StringRes int messageRes) {
        return new AuthResult<>(Status.ERROR, null, messageRes, null);
    }

    public static <T> AuthResult<T> error(@StringRes int messageRes, @Nullable String detail) {
        return new AuthResult<>(Status.ERROR, null, messageRes, detail);
    }

    public Status getStatus() {
        return status;
    }

    @Nullable
    public T getData() {
        return data;
    }

    @Nullable
    @StringRes
    public Integer getErrorMessageRes() {
        return errorMessageRes;
    }

    @Nullable
    public String getErrorDetail() {
        return errorDetail;
    }
}
