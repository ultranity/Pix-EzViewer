package com.perol.asdpl.pixivez.data.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Required
import kotlinx.serialization.Serializable

// TODO: fix duplicate
@Serializable
@Entity(tableName = "blockTag", indices = [Index(value = ["name"], unique = true)])
class BlockTagEntity(
    // @PrimaryKey
    var name: String,
    var translateName: String,
    @PrimaryKey(autoGenerate = true)
    @Required
    var Id: Int = 0,
)
