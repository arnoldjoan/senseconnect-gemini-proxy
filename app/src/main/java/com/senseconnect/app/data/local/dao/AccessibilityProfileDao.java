package com.senseconnect.app.data.local.dao;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import com.senseconnect.app.data.local.entity.AccessibilityProfileEntity;

@Dao
public interface AccessibilityProfileDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsert(AccessibilityProfileEntity profile);

    @Query("SELECT * FROM accessibility_profiles WHERE uid = :uid LIMIT 1")
    AccessibilityProfileEntity getByUidSync(String uid);

    @Query("SELECT * FROM accessibility_profiles WHERE uid = :uid LIMIT 1")
    LiveData<AccessibilityProfileEntity> observeByUid(String uid);

    @Query("SELECT onboardingCompleted FROM accessibility_profiles WHERE uid = :uid LIMIT 1")
    Boolean isOnboardingCompletedSync(String uid);
}
