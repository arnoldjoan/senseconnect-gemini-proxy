package com.senseconnect.app.data.local.dao;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;

import com.senseconnect.app.data.local.entity.EmergencyContactEntity;

import java.util.List;

@Dao
public interface EmergencyContactDao {

    @Insert
    long insert(EmergencyContactEntity contact);

    @Query("SELECT * FROM emergency_contacts WHERE uid = :uid ORDER BY isPrimary DESC, createdAt ASC")
    LiveData<List<EmergencyContactEntity>> observeByUid(String uid);

    @Query("SELECT * FROM emergency_contacts WHERE uid = :uid ORDER BY isPrimary DESC, createdAt ASC")
    List<EmergencyContactEntity> getByUidSync(String uid);

    @Query("UPDATE emergency_contacts SET isPrimary = 0 WHERE uid = :uid")
    void clearPrimaryForUid(String uid);

    @Query("UPDATE emergency_contacts SET isPrimary = 1 WHERE id = :id AND uid = :uid")
    void markPrimary(long id, String uid);

    @Query("DELETE FROM emergency_contacts WHERE id = :id AND uid = :uid")
    void deleteById(long id, String uid);
}
