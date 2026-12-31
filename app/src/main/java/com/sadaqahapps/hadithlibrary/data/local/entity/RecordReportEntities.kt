package com.sadaqahapps.hadithlibrary.data.local.entity

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * Isolated user issue reports submitted from Hadith, Narrator, or Sanad records.
 * Stored strictly separately from scholarly knowledge-graph and Rijāl tables so
 * primary classical texts, chains, and source identifiers are never altered.
 */
@Entity(
    tableName = "record_issue_reports",
    indices = [
        Index(value = ["targetType"]),
        Index(value = ["targetExternalId"])
    ]
)
data class RecordIssueReportEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val targetType: String, // "HADITH", "NARRATOR", "SANAD"
    val databaseId: Long,
    val targetExternalId: String,
    val secondaryExternalId: String? = null,
    val recordTitle: String,
    val issueCategory: String,
    val description: String,
    val submittedAtEpochMs: Long = System.currentTimeMillis()
)

@Dao
interface RecordIssueReportDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReport(report: RecordIssueReportEntity): Long

    @Query("SELECT * FROM record_issue_reports ORDER BY submittedAtEpochMs DESC")
    fun observeAllReports(): Flow<List<RecordIssueReportEntity>>

    @Query(
        """
        SELECT * FROM record_issue_reports
        WHERE targetType = :targetType AND targetExternalId = :targetExternalId
        ORDER BY submittedAtEpochMs DESC
        """
    )
    suspend fun getReportsForRecord(
        targetType: String,
        targetExternalId: String
    ): List<RecordIssueReportEntity>
}
