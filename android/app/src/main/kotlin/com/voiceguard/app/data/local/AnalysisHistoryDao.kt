package com.voiceguard.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AnalysisHistoryDao {
  @Query("SELECT * FROM analysis_history ORDER BY timestampMillis DESC")
  fun observeAll(): Flow<List<AnalysisRecordEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insert(record: AnalysisRecordEntity): Long

  @Query("UPDATE analysis_history SET callerNumber = :callerNumber WHERE id = :id")
  suspend fun updateCallerNumber(id: Long, callerNumber: String)

  @Query("DELETE FROM analysis_history WHERE id = :id")
  suspend fun deleteById(id: Long)

  @Query("DELETE FROM analysis_history")
  suspend fun deleteAll()
}
