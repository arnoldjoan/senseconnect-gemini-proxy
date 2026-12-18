package com.senseconnect.app.data.repository;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;

import com.senseconnect.app.core.utils.AppExecutors;
import com.senseconnect.app.data.local.SenseConnectDatabase;
import com.senseconnect.app.data.local.entity.EmergencyContactEntity;

import java.util.List;

/**
 * Manages trusted emergency contacts in Room for the SOS workflow.
 */
public class SosRepository {

    public interface ContactsCallback {
        void onLoaded(List<EmergencyContactEntity> contacts);
    }

    private final SenseConnectDatabase database;
    private final AppExecutors executors;

    public SosRepository(Context context) {
        this.database = SenseConnectDatabase.getInstance(context.getApplicationContext());
        this.executors = AppExecutors.getInstance();
    }

    public LiveData<List<EmergencyContactEntity>> observeContacts(String uid) {
        return database.emergencyContactDao().observeByUid(uid);
    }

    public void getContactsSync(String uid, @NonNull ContactsCallback callback) {
        executors.diskIO().execute(() -> {
            List<EmergencyContactEntity> list = database.emergencyContactDao().getByUidSync(uid);
            executors.runOnMainThread(() -> callback.onLoaded(list));
        });
    }

    public void addContact(
            @NonNull String uid,
            @NonNull String name,
            @NonNull String phoneNumber,
            @NonNull String relationship,
            boolean isPrimary,
            @Nullable Runnable onComplete
    ) {
        executors.diskIO().execute(() -> {
            if (isPrimary) {
                database.emergencyContactDao().clearPrimaryForUid(uid);
            }
            database.emergencyContactDao().insert(new EmergencyContactEntity(
                    uid,
                    name.trim(),
                    phoneNumber.trim(),
                    relationship.trim(),
                    isPrimary,
                    System.currentTimeMillis()
            ));
            if (onComplete != null) {
                executors.runOnMainThread(onComplete);
            }
        });
    }

    public void setPrimaryContact(long id, @NonNull String uid) {
        executors.diskIO().execute(() -> {
            database.emergencyContactDao().clearPrimaryForUid(uid);
            database.emergencyContactDao().markPrimary(id, uid);
        });
    }

    public void deleteContact(long id, @NonNull String uid) {
        executors.diskIO().execute(() -> database.emergencyContactDao().deleteById(id, uid));
    }
}
