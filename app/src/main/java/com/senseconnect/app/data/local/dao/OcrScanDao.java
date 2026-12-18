package com.senseconnect.app.data.local.dao;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;

import com.senseconnect.app.data.local.entity.OcrScanEntity;

import java.util.List;

@Dao
public interface OcrScanDao {

    @Insert
    long insert(OcrScanEntity scan);

    @Query("SELECT * FROM ocr_scans WHERE uid = :uid ORDER BY createdAt DESC LIMIT 50")
    LiveData<List<OcrScanEntity>> observeRecentByUid(String uid);

    @Query("SELECT COUNT(*) FROM ocr_scans WHERE uid = :uid")
    LiveData<Integer> observeCountByUid(String uid);

    @Query("DELETE FROM ocr_scans WHERE id = :id")
    void deleteById(long id);
}
