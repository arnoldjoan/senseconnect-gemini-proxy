package com.senseconnect.app.data.repository;

import android.content.Context;

import androidx.lifecycle.LiveData;

import com.senseconnect.app.core.utils.AppExecutors;
import com.senseconnect.app.data.local.SenseConnectDatabase;
import com.senseconnect.app.data.local.entity.OcrScanEntity;

import java.util.List;

/**
 * Persists Vision Assist OCR scan results locally in Room for offline review.
 */
public class ScanHistoryRepository {

    private final SenseConnectDatabase database;
    private final AppExecutors executors;

    public ScanHistoryRepository(Context context) {
        this.database = SenseConnectDatabase.getInstance(context.getApplicationContext());
        this.executors = AppExecutors.getInstance();
    }

    public LiveData<List<OcrScanEntity>> observeRecentScans(String uid) {
        return database.ocrScanDao().observeRecentByUid(uid);
    }

    public LiveData<Integer> observeScanCount(String uid) {
        return database.ocrScanDao().observeCountByUid(uid);
    }

    public void saveScan(String uid, String text, Runnable onSaved) {
        String cleaned = text == null ? "" : text.trim();
        if (cleaned.isEmpty()) {
            return;
        }
        executors.diskIO().execute(() -> {
            database.ocrScanDao().insert(
                    new OcrScanEntity(uid, cleaned, System.currentTimeMillis())
            );
            if (onSaved != null) {
                executors.runOnMainThread(onSaved);
            }
        });
    }
}
