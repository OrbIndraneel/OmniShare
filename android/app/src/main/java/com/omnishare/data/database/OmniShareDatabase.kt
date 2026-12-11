package com.omnishare.data.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [TransferManifestEntity::class, ChunkRecordEntity::class],
    version = 1,
    exportSchema = true
)
abstract class OmniShareDatabase : RoomDatabase() {
    abstract fun transferManifestDao(): TransferManifestDao

    companion object {
        @Volatile
        private var instance: OmniShareDatabase? = null

        fun getInstance(context: Context): OmniShareDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    OmniShareDatabase::class.java,
                    "omnishare_db"
                ).build().also { instance = it }
            }
        }
    }
}
