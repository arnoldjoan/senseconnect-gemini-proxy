package com.senseconnect.app.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Ignore;
import androidx.room.PrimaryKey;

import com.senseconnect.app.core.security.UserRole;

@Entity(tableName = "user_profiles")
public class UserProfileEntity {

    @PrimaryKey
    @NonNull
    public String uid;

    @NonNull
    public String fullName;

    @NonNull
    public String email;

    public boolean emailVerified;
    public long createdAt;
    public long lastLoginAt;

    @NonNull
    @ColumnInfo(defaultValue = "'primary_user'")
    public String role;

    public UserProfileEntity(
            @NonNull String uid,
            @NonNull String fullName,
            @NonNull String email,
            boolean emailVerified,
            long createdAt,
            long lastLoginAt,
            @NonNull String role
    ) {
        this.uid = uid;
        this.fullName = fullName;
        this.email = email;
        this.emailVerified = emailVerified;
        this.createdAt = createdAt;
        this.lastLoginAt = lastLoginAt;
        this.role = role;
    }

    @Ignore
    public UserProfileEntity(
            @NonNull String uid,
            @NonNull String fullName,
            @NonNull String email,
            boolean emailVerified,
            long createdAt,
            long lastLoginAt
    ) {
        this(uid, fullName, email, emailVerified, createdAt, lastLoginAt, UserRole.PRIMARY_USER.getKey());
    }
}
