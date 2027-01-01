package com.sadaqahapps.hadithlibrary.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "hadiths",
    foreignKeys = [
        ForeignKey(
            entity = CollectionEntity::class,
            parentColumns = ["id"],
            childColumns = ["collectionId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = ChapterEntity::class,
            parentColumns = ["id"],
            childColumns = ["chapterId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["collectionId", "sortOrder"]),
        Index(value = ["bookId", "sortOrder"]),
        Index(value = ["chapterId"]),
        Index(value = ["hadithNumber"]),
        Index(value = ["narrator"]),
        Index(value = ["collectionId", "bookId", "hadithNumber"]),
        Index(value = ["englishUrn"]),
        Index(value = ["arabicUrn"])
    ]
)
data class HadithEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val collectionId: Long,
    val bookId: Long,
    val chapterId: Long?,
    val hadithNumber: String,
    val collectionReference: String?,
    val arabicText: String?,
    val arabicTextNormalized: String?,
    val englishText: String?,
    val narrator: String?,
    val topics: String?,
    val grading: String?,
    val gradingScholar: String?,
    val sourceProvenance: String?,
    val sortOrder: Int = 0,
    val englishUrn: Long? = null,
    val arabicUrn: Long? = null,
    val sourceChapterId: String? = null,
    val rawArabicBody: String? = null,
    val rawEnglishBody: String? = null,
    val lastSyncedAtEpochMs: Long? = null,
    val sourceUrl: String? = null
)

@Fts4(contentEntity = HadithEntity::class)
@Entity(tableName = "hadiths_fts")
data class HadithFtsEntity(
    @PrimaryKey
    @ColumnInfo(name = "rowid")
    val rowId: Long,
    val hadithNumber: String,
    val collectionReference: String?,
    val arabicText: String?,
    val arabicTextNormalized: String?,
    val englishText: String?,
    val narrator: String?,
    val topics: String?
)
