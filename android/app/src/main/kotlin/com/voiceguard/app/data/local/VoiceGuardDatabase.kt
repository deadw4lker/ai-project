package com.voiceguard.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
  entities = [AnalysisRecordEntity::class],
  version = 1,
  exportSchema = false
)
abstract class VoiceGuardDatabase : RoomDatabase() {
  abstract fun analysisHistoryDao(): AnalysisHistoryDao

  companion object {
    fun build(context: Context): VoiceGuardDatabase =
      Room.databaseBuilder(
        context.applicationContext,
        VoiceGuardDatabase::class.java,
        "voiceguard.db"
      ).build()
  }
}
