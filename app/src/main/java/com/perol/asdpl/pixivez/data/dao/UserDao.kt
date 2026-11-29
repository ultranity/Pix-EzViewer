package com.perol.asdpl.pixivez.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.perol.asdpl.pixivez.data.entity.UserEntity

@Dao
interface UserDao {
    @Query("SELECT * FROM user ORDER BY Id")
    suspend fun getUsers(): List<UserEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(query: UserEntity): Long

    @Delete
    suspend fun deleteUser(query: UserEntity)

    @Update(onConflict = OnConflictStrategy.REPLACE)
    suspend fun updateUser(query: UserEntity)

    @Query("UPDATE user SET Authorization = '', Refresh_token = '' WHERE Id = :id AND Refresh_token = :refreshToken")
    suspend fun clearCredentials(
        id: Int,
        refreshToken: String,
    ): Int

    @Query("DELETE FROM user")
    suspend fun deleteUsers()
}
