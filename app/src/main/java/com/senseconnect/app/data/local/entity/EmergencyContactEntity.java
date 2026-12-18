package com.senseconnect.app.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "emergency_contacts")
public class EmergencyContactEntity {

    @PrimaryKey(autoGenerate = true)
    public long id;

    @NonNull
    public String uid;

    @NonNull
    public String name;

    @NonNull
    public String phoneNumber;

    @NonNull
    public String relationship;

    public boolean isPrimary;
    public long createdAt;

    public EmergencyContactEntity(
            @NonNull String uid,
            @NonNull String name,
            @NonNull String phoneNumber,
            @NonNull String relationship,
            boolean isPrimary,
            long createdAt
    ) {
        this.uid = uid;
        this.name = name;
        this.phoneNumber = phoneNumber;
        this.relationship = relationship;
        this.isPrimary = isPrimary;
        this.createdAt = createdAt;
    }
}
