package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [ProjectEntity::class, ClipEntity::class, TextOverlayEntity::class],
    version = 2,
    exportSchema = false
)
abstract class CutLiteDatabase : RoomDatabase() {
    abstract fun editorDao(): EditorDao

    companion object {
        @Volatile
        private var INSTANCE: CutLiteDatabase? = null

        fun getInstance(context: Context): CutLiteDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    CutLiteDatabase::class.java,
                    "cutlite_studio.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
