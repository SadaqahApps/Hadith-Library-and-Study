package com.sadaqahapps.hadithlibrary.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.sadaqahapps.hadithlibrary.data.local.dao.HadithDao
import com.sadaqahapps.hadithlibrary.data.local.dao.StudyDao
import com.sadaqahapps.hadithlibrary.data.local.entity.BookEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.BookmarkEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.ChapterEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.CollectionEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.FolderHadithCrossRef
import com.sadaqahapps.hadithlibrary.data.local.entity.HadithEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.HadithFtsEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.MemorisationProgressEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.NoteEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.QuizAttemptEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.StudyFolderEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.UserPreferencesEntity

@Database(
    entities = [
        CollectionEntity::class,
        BookEntity::class,
        ChapterEntity::class,
        HadithEntity::class,
        HadithFtsEntity::class,
        BookmarkEntity::class,
        NoteEntity::class,
        StudyFolderEntity::class,
        FolderHadithCrossRef::class,
        MemorisationProgressEntity::class,
        QuizAttemptEntity::class,
        UserPreferencesEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class HadithDatabase : RoomDatabase() {
    abstract fun hadithDao(): HadithDao
    abstract fun studyDao(): StudyDao

    companion object {
        @Volatile
        private var INSTANCE: HadithDatabase? = null

        private val MIGRATIONS = emptyArray<Migration>()

        fun getInstance(context: Context): HadithDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    HadithDatabase::class.java,
                    "sadaqahapps_hadith_library.db"
                )
                    .addMigrations(*MIGRATIONS)
                    .addCallback(object : Callback() {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            super.onCreate(db)
                            db.execSQL(
                                """
                                INSERT OR IGNORE INTO user_preferences
                                (id, arabicFontSizeSp, englishFontSizeSp, arabicFontChoice, themePreference, showArabicDiacritics, readingLayout)
                                VALUES (1, 22.0, 15.5, 'CLASSIC_NASKH', 'LIGHT', 1, 'STACKED')
                                """.trimIndent()
                            )
                        }
                    })
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
