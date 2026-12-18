package com.senseconnect.app.ui.vision;

import android.app.Application;
import android.graphics.Bitmap;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.senseconnect.app.data.repository.ScanHistoryRepository;

/**
 * Retains Vision Assist OCR results and preview bitmap across configuration changes
 * (screen rotation, high-contrast theme switch, etc.).
 */
public class VisionViewModel extends AndroidViewModel {

    private final ScanHistoryRepository scanHistoryRepository;

    private final MutableLiveData<Bitmap> previewBitmap = new MutableLiveData<>();
    private final MutableLiveData<String> recognizedText = new MutableLiveData<>("");
    private final MutableLiveData<Boolean> isProcessing = new MutableLiveData<>(false);

    public VisionViewModel(@NonNull Application application) {
        super(application);
        this.scanHistoryRepository = new ScanHistoryRepository(application);
    }

    public LiveData<Bitmap> getPreviewBitmap() {
        return previewBitmap;
    }

    public LiveData<String> getRecognizedText() {
        return recognizedText;
    }

    public LiveData<Boolean> getIsProcessing() {
        return isProcessing;
    }

    public void setPreviewBitmap(@Nullable Bitmap bitmap) {
        previewBitmap.setValue(bitmap);
    }

    public void setRecognizedText(String text) {
        recognizedText.setValue(text != null ? text : "");
    }

    public void setProcessing(boolean processing) {
        isProcessing.setValue(processing);
    }

    public void saveCurrentScan(String uid, Runnable onSaved) {
        String text = recognizedText.getValue();
        if (uid != null && text != null && !text.trim().isEmpty()) {
            scanHistoryRepository.saveScan(uid, text, onSaved);
        }
    }
}
