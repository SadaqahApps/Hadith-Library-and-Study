package com.sadaqahapps.hadithlibrary.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "collections",
    indices = [Index(value = ["slug"], unique = true)]
)
data class CollectionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val slug: String,
    val nameEnglish: String,
    val nameArabic: String?,
    val compiler: String?,
    val description: String?,
    val sourceAttribution: String,
    val licenseInfo: String,
    val totalHadithCount: Int = 0,
    val importedAtEpochMs: Long = System.currentTimeMillis(),
    val sourceSlug: String? = null,
    val sourceVersion: String? = null,
    val shortIntroEnglish: String? = null,
    val shortIntroArabic: String? = null,
    val lastSyncedAtEpochMs: Long? = null,
    val hasBooks: Boolean? = null,
    val hasChapters: Boolean? = null,
    val totalAvailableHadith: Int? = null
)
