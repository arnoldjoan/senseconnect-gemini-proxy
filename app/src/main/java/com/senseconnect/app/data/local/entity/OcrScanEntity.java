package com.senseconnect.app.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "ocr_scans")
public class OcrScanEntity {

    @PrimaryKey(autoGenerate = true)
    public long id;

    @NonNull
    public String uid;

    @NonNull
    public String recognizedText;

    public long createdAt;

    public OcrScanEntity(@NonNull String uid, @NonNull String recognizedText, long createdAt) {
        this.uid = uid;
        this.recognizedText = recognizedText;
        this.createdAt = createdAt;
    }
}
