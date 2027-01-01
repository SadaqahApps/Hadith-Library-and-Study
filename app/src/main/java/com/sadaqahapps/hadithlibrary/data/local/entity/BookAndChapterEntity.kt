package com.sadaqahapps.hadithlibrary.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "books",
    foreignKeys = [
        ForeignKey(
            entity = CollectionEntity::class,
            parentColumns = ["id"],
            childColumns = ["collectionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["collectionId", "bookNumber"])
    ]
)
data class BookEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val collectionId: Long,
    val bookNumber: String,
    val titleEnglish: String,
    val titleArabic: String?,
    val sortOrder: Int = 0,
    val hadithStartNumber: Int? = null,
    val hadithEndNumber: Int? = null,
    val numberOfHadith: Int? = null
)

@Entity(
    tableName = "chapters",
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
        )
    ],
    indices = [
        Index(value = ["collectionId"]),
        Index(value = ["bookId", "sortOrder"]),
        Index(value = ["collectionId", "bookId", "sourceChapterId"])
    ]
)
data class ChapterEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val collectionId: Long,
    val bookId: Long,
    val chapterNumber: String?,
    val titleEnglish: String,
    val titleArabic: String?,
    val sortOrder: Int = 0,
    val sourceChapterId: String? = null,
    val chapterNumberEnglish: String? = null,
    val chapterNumberArabic: String? = null,
    val introEnglish: String? = null,
    val introArabic: String? = null,
    val endingEnglish: String? = null,
    val endingArabic: String? = null
)
