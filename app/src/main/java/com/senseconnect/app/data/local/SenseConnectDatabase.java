package com.senseconnect.app.data.local;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

import com.senseconnect.app.data.local.dao.AccessibilityProfileDao;
import com.senseconnect.app.data.local.dao.EmergencyContactDao;
import com.senseconnect.app.data.local.dao.OcrScanDao;
import com.senseconnect.app.data.local.dao.UserProfileDao;
import com.senseconnect.app.data.local.entity.AccessibilityProfileEntity;
import com.senseconnect.app.data.local.entity.EmergencyContactEntity;
import com.senseconnect.app.data.local.entity.OcrScanEntity;
import com.senseconnect.app.data.local.entity.UserProfileEntity;

@Database(
        entities = {
                UserProfileEntity.class,
                AccessibilityProfileEntity.class,
                OcrScanEntity.class,
                EmergencyContactEntity.class
        },
        version = 3,
        exportSchema = true
)
public abstract class SenseConnectDatabase extends RoomDatabase {

    private static final String DB_NAME = "senseconnect_db";
    private static volatile SenseConnectDatabase instance;

    public static final Migration MIGRATION_1_2 = new Migration(1, 2) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("ALTER TABLE accessibility_profiles ADD COLUMN preferredLanguage TEXT NOT NULL DEFAULT 'system'");
            db.execSQL("ALTER TABLE accessibility_profiles ADD COLUMN interactionMode TEXT NOT NULL DEFAULT 'standard'");
            db.execSQL("ALTER TABLE accessibility_profiles ADD COLUMN voiceAssistanceEnabled INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE accessibility_profiles ADD COLUMN simplifiedUiEnabled INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE accessibility_profiles ADD COLUMN screenReaderCompatible INTEGER NOT NULL DEFAULT 1");
            db.execSQL("ALTER TABLE accessibility_profiles ADD COLUMN consentAccepted INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE accessibility_profiles ADD COLUMN consentTimestamp INTEGER NOT NULL DEFAULT 0");
        }
    };

    /**
     * Non-destructive migration from schema version 2 to version 3.
     * Adds RBAC user role column and the emergency_contacts table for SOS.
     */
    public static final Migration MIGRATION_2_3 = new Migration(2, 3) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("ALTER TABLE user_profiles ADD COLUMN role TEXT NOT NULL DEFAULT 'primary_user'");
            db.execSQL("CREATE TABLE IF NOT EXISTS `emergency_contacts` ("
                    + "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, "
                    + "`uid` TEXT NOT NULL, "
                    + "`name` TEXT NOT NULL, "
                    + "`phoneNumber` TEXT NOT NULL, "
                    + "`relationship` TEXT NOT NULL, "
                    + "`isPrimary` INTEGER NOT NULL, "
                    + "`createdAt` INTEGER NOT NULL)");
        }
    };

    public abstract UserProfileDao userProfileDao();
    public abstract AccessibilityProfileDao accessibilityProfileDao();
    public abstract OcrScanDao ocrScanDao();
    public abstract EmergencyContactDao emergencyContactDao();

    public static SenseConnectDatabase getInstance(Context context) {
        if (instance == null) {
            synchronized (SenseConnectDatabase.class) {
                if (instance == null) {
                    instance = Room.databaseBuilder(
                                    context.getApplicationContext(),
                                    SenseConnectDatabase.class,
                                    DB_NAME
                            )
                            .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                            .build();
                }
            }
        }
        return instance;
    }
}
