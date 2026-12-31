package com.sadaqahapps.hadithlibrary.data.local.rijal.model

/**
 * Permitted outcomes for narrator identity reviews.
 * In accordance with scholarly standards:
 * - Only VERIFIED identities may be connected to authoritative supplementary biographical records.
 * - PROBABLE and AMBIGUOUS records must remain distinguishable.
 * - Name similarity alone must never establish identity.
 */
enum class IdentityReviewOutcome {
    VERIFIED,
    PROBABLE,
    AMBIGUOUS,
    UNMATCHED,
    REJECTED
}

/**
 * Explicit statuses for intellectual property, scanning, and redistribution rights.
 * In accordance with legal and ethical standards:
 * - Public accessibility or public domain status does NOT imply APK redistribution permission.
 * - Only CLEARED records can be bundled or distributed.
 */
enum class RightsStatus {
    CLEARED,
    NOT_CLEARED,
    PROHIBITED,
    PENDING,
    RESTRICTED,
    UNKNOWN
}

/**
 * Verification status for supplementary biographical records.
 */
enum class BiographyVerificationStatus {
    VERIFIED,
    UNDER_REVIEW,
    QUARANTINED,
    REJECTED
}

/**
 * Verification status for critics, evaluations (Jarh wa Ta'dil), and narrator relationships.
 * Defaults must always be non-authoritative (PENDING / UNDER_REVIEW); VERIFIED requires
 * an explicit documented review decision.
 */
enum class RecordVerificationStatus {
    PENDING,
    UNDER_REVIEW,
    VERIFIED,
    DISPUTED,
    REJECTED
}

/**
 * Types of documented relationships between narrators.
 * Note: Never inferred from sanad co-occurrence.
 */
enum class RelationshipType {
    TEACHER,
    STUDENT,
    FAMILY,
    PEER,
    OTHER
}

/**
 * Standard scholarly qualifications for transmission relationships.
 * Preserved verbatim in Arabic so scholarly nuances are never lost.
 */
object RelationshipQualifications {
    const val ROWA_AN = "روى عن"
    const val ROWA_ANHU = "روى عنه"
    const val LAM_YASMA_MINHU = "لم يسمع منه"
    const val LAM_YUDRIK = "لم يدركه"
    const val YURWA_MURSALAN = "يروى مرسلاً"
    const val QILA_MURSAL = "قيل مرسل"
    const val SAMIA_MINHU = "سمع منه"
    const val IJAZAH = "إجازة"
    const val MUKATABAH = "مكاتبة"
}

/**
 * Status of transcription quality control.
 * OCR output is never treated as authoritative text without human approval.
 */
enum class TranscriptionApprovalStatus {
    PENDING,
    APPROVED,
    REVISION_REQUIRED,
    REJECTED
}

/**
 * Status of human verification of a source passage.
 */
enum class PassageVerificationStatus {
    UNVERIFIED,
    IN_REVIEW,
    VERIFIED,
    FLAGGED
}
