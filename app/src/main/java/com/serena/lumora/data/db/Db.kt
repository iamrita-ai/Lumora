package com.serena.lumora.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [CaptureEntity::class, ProfileEntity::class], version = 1, exportSchema = false)
abstract class LumoraDb : RoomDatabase() {
    abstract fun captures(): CaptureDao
    abstract fun profiles(): ProfileDao

    companion object {
        fun build(ctx: Context): LumoraDb =
            Room.databaseBuilder(ctx, LumoraDb::class.java, "lumora.db").build()
    }
}
