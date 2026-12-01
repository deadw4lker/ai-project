package com.voiceguard.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
  entities = [AnalysisRecordEntity::class, ProcessedRecordingEntity::class],
  version = 3,
  exportSchema = false
)
abstract class VoiceGuardDatabase : RoomDatabase() {
  abstract fun analysisHistoryDao(): AnalysisHistoryDao
  abstract fun processedRecordingDao(): ProcessedRecordingDao

  companion object {
    val MIGRATION_1_2 = object : Migration(1, 2) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
          "ALTER TABLE analysis_history ADD COLUMN senderId TEXT NOT NULL DEFAULT ''"
        )
        db.execSQL(
          "ALTER TABLE analysis_history ADD COLUMN expandedUrl TEXT NOT NULL DEFAULT ''"
        )
      }
    }

    val MIGRATION_2_3 = object : Migration(2, 3) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
          "ALTER TABLE analysis_history ADD COLUMN reasonsCsv TEXT NOT NULL DEFAULT ''"
        )
        db.execSQL(
          "ALTER TABLE analysis_history ADD COLUMN isExperimental INTEGER NOT NULL DEFAULT 1"
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS processed_recordings (
            uriString TEXT NOT NULL PRIMARY KEY,
            displayName TEXT NOT NULL,
            sizeBytes INTEGER NOT NULL,
            lastModifiedMillis INTEGER NOT NULL,
            processedAtMillis INTEGER NOT NULL,
            status TEXT NOT NULL
          )
          """.trimIndent()
        )
      }
    }

    fun build(context: Context): VoiceGuardDatabase =
      Room.databaseBuilder(
        context.applicationContext,
        VoiceGuardDatabase::class.java,
        "voiceguard.db"
      )
        .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
        .build()
  }
}
