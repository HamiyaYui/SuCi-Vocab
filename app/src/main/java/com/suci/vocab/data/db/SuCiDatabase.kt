package com.suci.vocab.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        UserProfileEntity::class,
        WordbookEntity::class,
        WordEntity::class,
        WordProgressEntity::class,
        StudyLogEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class SuCiDatabase : RoomDatabase() {
    abstract fun profileDao(): ProfileDao
    abstract fun wordbookDao(): WordbookDao
    abstract fun wordDao(): WordDao
    abstract fun progressDao(): ProgressDao
    abstract fun studyLogDao(): StudyLogDao

    companion object {
        @Volatile
        private var INSTANCE: SuCiDatabase? = null

        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val now = System.currentTimeMillis()
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `profiles` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `note` TEXT NOT NULL,
                        `activeWordbookId` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `profiles` (`id`, `name`, `note`, `activeWordbookId`, `createdAt`)
                    VALUES (1, '默认用户', '', -1, $now)
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `word_progress_new` (
                        `profileId` INTEGER NOT NULL,
                        `wordId` INTEGER NOT NULL,
                        `status` TEXT NOT NULL,
                        `easeFactor` REAL NOT NULL,
                        `intervalDays` INTEGER NOT NULL,
                        `repetitions` INTEGER NOT NULL,
                        `nextReviewAt` INTEGER NOT NULL,
                        `lastReviewedAt` INTEGER,
                        `mistakeCount` INTEGER NOT NULL,
                        `consecutiveCorrectInMistake` INTEGER NOT NULL,
                        `isInMistakeBook` INTEGER NOT NULL,
                        `lastMistakeAt` INTEGER,
                        PRIMARY KEY(`profileId`, `wordId`),
                        FOREIGN KEY(`profileId`) REFERENCES `profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`wordId`) REFERENCES `words`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `word_progress_new` (
                        `profileId`, `wordId`, `status`, `easeFactor`, `intervalDays`,
                        `repetitions`, `nextReviewAt`, `lastReviewedAt`, `mistakeCount`,
                        `consecutiveCorrectInMistake`, `isInMistakeBook`, `lastMistakeAt`
                    )
                    SELECT
                        1, `wordId`, `status`, `easeFactor`, `intervalDays`,
                        `repetitions`, `nextReviewAt`, `lastReviewedAt`, `mistakeCount`,
                        `consecutiveCorrectInMistake`, `isInMistakeBook`, `lastMistakeAt`
                    FROM `word_progress`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `word_progress`")
                db.execSQL("ALTER TABLE `word_progress_new` RENAME TO `word_progress`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_word_progress_wordId` ON `word_progress` (`wordId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_word_progress_profileId_status` ON `word_progress` (`profileId`, `status`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_word_progress_profileId_isInMistakeBook` ON `word_progress` (`profileId`, `isInMistakeBook`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_word_progress_profileId_nextReviewAt` ON `word_progress` (`profileId`, `nextReviewAt`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `study_logs_new` (
                        `profileId` INTEGER NOT NULL,
                        `dateKey` TEXT NOT NULL,
                        `newWordsCount` INTEGER NOT NULL,
                        `reviewedWordsCount` INTEGER NOT NULL,
                        `mistakeReviewedCount` INTEGER NOT NULL,
                        PRIMARY KEY(`profileId`, `dateKey`),
                        FOREIGN KEY(`profileId`) REFERENCES `profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `study_logs_new` (
                        `profileId`, `dateKey`, `newWordsCount`, `reviewedWordsCount`, `mistakeReviewedCount`
                    )
                    SELECT
                        1, `dateKey`, `newWordsCount`, `reviewedWordsCount`, `mistakeReviewedCount`
                    FROM `study_logs`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `study_logs`")
                db.execSQL("ALTER TABLE `study_logs_new` RENAME TO `study_logs`")
            }
        }

        fun getInstance(context: Context): SuCiDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    SuCiDatabase::class.java,
                    "suci_vocab.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
