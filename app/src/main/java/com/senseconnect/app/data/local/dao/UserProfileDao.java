package com.senseconnect.app.data.local.dao;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import com.senseconnect.app.data.local.entity.UserProfileEntity;

@Dao
public interface UserProfileDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsert(UserProfileEntity profile);

    @Query("SELECT * FROM user_profiles WHERE uid = :uid LIMIT 1")
    UserProfileEntity getByUidSync(String uid);

    @Query("SELECT * FROM user_profiles WHERE uid = :uid LIMIT 1")
    LiveData<UserProfileEntity> observeByUid(String uid);

    @Query("UPDATE user_profiles SET fullName = :fullName WHERE uid = :uid")
    void updateFullName(String uid, String fullName);

    @Query("UPDATE user_profiles SET emailVerified = :verified WHERE uid = :uid")
    void updateEmailVerified(String uid, boolean verified);
}
