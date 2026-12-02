package com.voiceguard.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface ProcessedRecordingDao {
  @Query("SELECT * FROM processed_recordings WHERE uriString = :uriString LIMIT 1")
  suspend fun getByUri(uriString: String): ProcessedRecordingEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(entity: ProcessedRecordingEntity)

  @Query("DELETE FROM processed_recordings")
  suspend fun deleteAll()
}
