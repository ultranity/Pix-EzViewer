package com.perol.asdpl.pixivez.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Required
import kotlinx.serialization.Serializable

// TODO: fix duplicate
@Serializable
@Entity(tableName = "blockUser")
class BlockUserEntity(
    @PrimaryKey
    var uid: Int,
    @Required
    val createdAt: Long = System.currentTimeMillis(),
)
