package com.dozelix.flotador.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [ReadingEntity::class, CommandLogEntity::class],
    version = 1,
    exportSchema = false
)
abstract class FlotadorDatabase : RoomDatabase() {
    abstract fun flotadorDao(): FlotadorDao

    companion object {
        @Volatile
        private var instance: FlotadorDatabase? = null

        fun getInstance(context: Context): FlotadorDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    FlotadorDatabase::class.java,
                    "flotador_offline.db"
                ).build().also { instance = it }
            }
        }
    }
}
