package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        MessageEntity::class,
        MessageRevisionEntity::class,
        DownloadQueueEntity::class,
        AnnotationEntity::class,
        SyncLogEntity::class,
        SyncStatusEntity::class,
        SavedAiQaEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun messageDao(): MessageDao
    abstract fun revisionDao(): MessageRevisionDao
    abstract fun downloadQueueDao(): DownloadQueueDao
    abstract fun annotationDao(): AnnotationDao
    abstract fun syncDao(): SyncDao
    abstract fun savedAiQaDao(): SavedAiQaDao

    companion object {
        const val DATABASE_NAME = "goftarkhani_local.db"

        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN customTitle TEXT")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS saved_ai_qa (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        question TEXT NOT NULL,
                        answerText TEXT NOT NULL,
                        modelLabel TEXT NOT NULL,
                        sourcesJson TEXT NOT NULL DEFAULT '[]',
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_saved_ai_qa_createdAt ON saved_ai_qa (createdAt)")
            }
        }

        /**
         * Future schema migrations MUST be registered here without destructive wipe
         * so personal notes, highlights, bookmarks, and reading positions are preserved.
         */
        val ALL_MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_1_2)

        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                DATABASE_NAME
            )
                .addMigrations(*ALL_MIGRATIONS)
                .build()

        fun createInMemory(context: Context): AppDatabase =
            Room.inMemoryDatabaseBuilder(
                context.applicationContext,
                AppDatabase::class.java
            )
                .allowMainThreadQueries()
                .build()
    }
}
