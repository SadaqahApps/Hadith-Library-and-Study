package com.sadaqahapps.hadithlibrary.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "memorisation_progress",
    foreignKeys = [
        ForeignKey(
            entity = HadithEntity::class,
            parentColumns = ["id"],
            childColumns = ["hadithId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["hadithId"], unique = true)]
)
data class MemorisationProgressEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val hadithId: Long,
    val studyLanguageMode: String = "BOTH",
    val difficultyPercent: Int = 35,
    val repetitionsCompleted: Int = 0,
    val isMastered: Boolean = false,
    val lastPractisedEpochMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "quiz_attempts")
data class QuizAttemptEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val scopeTitle: String,
    val totalQuestions: Int,
    val correctAnswers: Int,
    val completedAtEpochMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "user_preferences")
data class UserPreferencesEntity(
    @PrimaryKey val id: Int = 1,
    val arabicFontSizeSp: Float = 22f,
    val englishFontSizeSp: Float = 15.5f,
    val arabicFontChoice: String = "CLASSIC_NASKH",
    val themePreference: String = "LIGHT",
    val showArabicDiacritics: Boolean = true,
    val readingLayout: String = "STACKED",
    val hasAcknowledgedScholarlyDisclaimer: Boolean = false,
    val scholarlyDisclaimerAcknowledgedAtEpochMs: Long? = null
)
