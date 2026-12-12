package com.serena.lumora.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface CaptureDao {
    @Insert
    suspend fun insert(c: CaptureEntity): Long

    @Update
    suspend fun update(c: CaptureEntity)

    @Delete
    suspend fun delete(c: CaptureEntity)

    @Query("SELECT * FROM captures ORDER BY timestamp DESC")
    fun all(): Flow<List<CaptureEntity>>

    @Query("SELECT * FROM captures WHERE id = :id")
    suspend fun byId(id: Long): CaptureEntity?

    @Query("UPDATE captures SET favorite = :fav WHERE id = :id")
    suspend fun setFavorite(id: Long, fav: Boolean)

    @Query("UPDATE captures SET editedUri = :uri WHERE id = :id")
    suspend fun setEdited(id: Long, uri: String?)
}

@Dao
interface ProfileDao {
    @Insert
    suspend fun insert(p: ProfileEntity): Long

    @Update
    suspend fun update(p: ProfileEntity)

    @Delete
    suspend fun delete(p: ProfileEntity)

    @Query("SELECT * FROM profiles ORDER BY builtIn ASC, updatedAt DESC")
    fun all(): Flow<List<ProfileEntity>>

    @Query("SELECT * FROM profiles WHERE id = :id")
    suspend fun byId(id: Long): ProfileEntity?

    @Query("SELECT COUNT(*) FROM profiles")
    suspend fun count(): Int

    @Query("UPDATE profiles SET favorite = :fav WHERE id = :id")
    suspend fun setFavorite(id: Long, fav: Boolean)
}
