package com.sadaqahapps.hadithlibrary.data.local.model

import androidx.room.Embedded
import androidx.room.Relation
import com.sadaqahapps.hadithlibrary.data.local.entity.JamiiBiographyEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.JamiiJarhTadilEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.JamiiNarratorAltNameEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.JamiiNarratorAttributeEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.JamiiNarratorEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.JamiiRelationEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.JamiiTransmissionEvidenceEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.JamiiVitalReportEntity
import java.security.MessageDigest

object JamiiVitalReportType {
    const val BIRTH = "BIRTH"
    const val DEATH = "DEATH"
}

object JamiiRelationType {
    const val TEACHER = "TEACHER"
    const val STUDENT = "STUDENT"
}

object JamiiNameFormType {
    const val FULL_NAME = "FULL_NAME"
    const val KUNYAH = "KUNYAH"
    const val LAQAB = "LAQAB"
    const val NISBAH = "NISBAH"
    const val NASAB = "NASAB"
    const val ALIAS = "ALIAS"
    const val VARIANT_SPELLING = "VARIANT_SPELLING"
    const val OTHER = "OTHER"
}

object JamiiAttributeType {
    const val CLASSIFICATION = "CLASSIFICATION"
    const val GENERATION = "GENERATION"
    const val LOCATION = "LOCATION"
}

object JamiiImportStatus {
    const val IN_PROGRESS = "IN_PROGRESS"
    const val COMPLETED = "COMPLETED"
    const val PARTIAL = "PARTIAL"
    const val FAILED = "FAILED"
}

/**
 * Deterministic SHA-256 content-key helper for duplicate detection across incremental imports.
 * Preserves verbatim Arabic inputs (never mutates stored Arabic strings).
 */
object JamiiContentHasher {
    private const val UNIT_SEPARATOR = "\u001F"

    fun sha256Hex(vararg parts: String?): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val payload = parts.joinToString(separator = UNIT_SEPARATOR) { it ?: "\u0000" }
        val bytes = digest.digest(payload.toByteArray(Charsets.UTF_8))
        val chars = CharArray(bytes.size * 2)
        val hex = "0123456789abcdef"
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            chars[i * 2] = hex[v ushr 4]
            chars[i * 2 + 1] = hex[v and 0x0F]
        }
        return String(chars)
    }

    fun sourceKey(
        jamiiSourceId: String?,
        titleArabic: String,
        authorArabic: String,
        editionNote: String?
    ): String = sha256Hex("SOURCE", jamiiSourceId, titleArabic, authorArabic, editionNote)

    fun criticKey(
        jamiiCriticId: String?,
        nameArabic: String,
        deathYearRaw: String?
    ): String = sha256Hex("CRITIC", jamiiCriticId, nameArabic, deathYearRaw)
}

/**
 * Complete offline aggregate for a single Al-Jāmiʿ narrator with all multi-source records intact.
 */
data class JamiiNarratorFullRecord(
    @Embedded val narrator: JamiiNarratorEntity,
    @Relation(parentColumn = "id", entityColumn = "narratorInternalId")
    val alternativeNames: List<JamiiNarratorAltNameEntity>,
    @Relation(parentColumn = "id", entityColumn = "narratorInternalId")
    val attributes: List<JamiiNarratorAttributeEntity>,
    @Relation(parentColumn = "id", entityColumn = "narratorInternalId")
    val biographies: List<JamiiBiographyEntity>,
    @Relation(parentColumn = "id", entityColumn = "narratorInternalId")
    val vitalReports: List<JamiiVitalReportEntity>,
    @Relation(parentColumn = "id", entityColumn = "narratorInternalId")
    val jarhTadilStatements: List<JamiiJarhTadilEntity>,
    @Relation(parentColumn = "id", entityColumn = "narratorInternalId")
    val relations: List<JamiiRelationEntity>,
    @Relation(parentColumn = "id", entityColumn = "narratorInternalId")
    val transmissionEvidence: List<JamiiTransmissionEvidenceEntity>
)
