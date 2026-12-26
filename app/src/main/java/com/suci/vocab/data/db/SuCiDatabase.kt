package com.suci.vocab.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        WordbookEntity::class,
        WordEntity::class,
        WordProgressEntity::class,
        StudyLogEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class SuCiDatabase : RoomDatabase() {
    abstract fun wordbookDao(): WordbookDao
    abstract fun wordDao(): WordDao
    abstract fun progressDao(): ProgressDao
    abstract fun studyLogDao(): StudyLogDao

    companion object {
        @Volatile
        private var INSTANCE: SuCiDatabase? = null

        fun getInstance(context: Context): SuCiDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    SuCiDatabase::class.java,
                    "suci_vocab.db"
                )
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
