package com.sadaqahapps.hadithlibrary.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "hadith_grades",
    foreignKeys = [
        ForeignKey(
            entity = HadithEntity::class,
            parentColumns = ["id"],
            childColumns = ["hadithId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["hadithId"]),
        Index(value = ["hadithId", "lang", "gradedBy", "grade"], unique = true)
    ]
)
data class HadithGradeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val hadithId: Long,
    val lang: String,
    val gradedBy: String,
    val grade: String,
    val sourceProvenance: String? = null,
    val sortOrder: Int = 0
)
