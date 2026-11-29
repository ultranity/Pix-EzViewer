package com.perol.asdpl.pixivez.data.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.perol.asdpl.pixivez.data.entity.DownloadHistoryEntity

@Dao
interface DownloadHistoryDao {
    @Query("SELECT * FROM download_history ORDER BY pid")
    suspend fun getAll(): List<DownloadHistoryEntity>

    @Upsert
    suspend fun upsert(rows: List<DownloadHistoryEntity>)

    @Query("DELETE FROM download_history WHERE pid = :pid")
    suspend fun delete(pid: Int)

    @Query("DELETE FROM download_history")
    suspend fun clear()
}
