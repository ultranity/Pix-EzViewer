package com.perol.asdpl.pixivez.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/** One downloaded work; see `feature/download/DownloadHistoryTable` for the meaning of [pages] and [partial]. */
@Entity(tableName = "download_history")
class DownloadHistoryEntity(
    @PrimaryKey val pid: Int,
    val pages: Int,
    /** Little-endian page bitset; null when pages 0 until [pages] are all downloaded. */
    val partial: ByteArray?,
)
