package com.sadaqahapps.hadithlibrary.data.local.rijal

import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Database-level SQLite triggers that guard against direct raw-SQL writes bypassing
 * [com.sadaqahapps.hadithlibrary.data.local.rijal.repository.RijalSupplementRepository].
 *
 * Important scope note:
 * - These triggers enforce structural presence, status consistency, foreign-key matching,
 *   64-character transcription review hash presence, and unambiguous CLEARED rights.
 * - SQLite cannot run SHA-256 over text natively or confirm a human physically inspected a scan;
 *   exact UTF-8 SHA-256 matching and Hadith-KG `rawi_id` validation remain enforced in the
 *   repository layer on both insertion and authoritative retrieval.
 */
object RijalDatabaseTriggers {

    fun installTriggers(db: SupportSQLiteDatabase) {
        // --- Biographies ---
        installBiographyTrigger(db, "trg_bio_verify_insert", "INSERT")
        installBiographyTrigger(db, "trg_bio_verify_update", "UPDATE")

        // --- Evaluations ---
        installEvaluationTrigger(db, "trg_eval_verify_insert", "INSERT")
        installEvaluationTrigger(db, "trg_eval_verify_update", "UPDATE")

        // --- Relationships ---
        installRelationshipTrigger(db, "trg_rel_verify_insert", "INSERT")
        installRelationshipTrigger(db, "trg_rel_verify_update", "UPDATE")

        // --- Passage text alteration invalidation ---
        db.execSQL(
            """
            CREATE TRIGGER IF NOT EXISTS `trg_passage_text_change_invalidates_review`
            AFTER UPDATE OF `transcribedTextArabic` ON `rijal_source_passages`
            WHEN NEW.`transcribedTextArabic` != OLD.`transcribedTextArabic`
            BEGIN
                UPDATE `rijal_source_passages`
                SET `humanVerificationStatus` = 'UNVERIFIED'
                WHERE `id` = NEW.`id` AND `humanVerificationStatus` = 'VERIFIED';

                UPDATE `rijal_transcription_reviews`
                SET `approvalStatus` = 'REVISION_REQUIRED'
                WHERE `sourcePassageId` = NEW.`id` AND `approvalStatus` = 'APPROVED';

                UPDATE `rijal_biographies`
                SET `verificationStatus` = 'UNDER_REVIEW'
                WHERE `sourcePassageId` = NEW.`id` AND `verificationStatus` = 'VERIFIED';

                UPDATE `rijal_evaluations`
                SET `verificationStatus` = 'UNDER_REVIEW'
                WHERE `sourcePassageId` = NEW.`id` AND `verificationStatus` = 'VERIFIED';

                UPDATE `rijal_relationships`
                SET `verificationStatus` = 'UNDER_REVIEW'
                WHERE `sourcePassageId` = NEW.`id` AND `verificationStatus` = 'VERIFIED';
            END
            """.trimIndent()
        )
    }

    private fun installBiographyTrigger(
        db: SupportSQLiteDatabase,
        name: String,
        event: String
    ) {
        db.execSQL(
            """
            CREATE TRIGGER IF NOT EXISTS `$name`
            BEFORE $event ON `rijal_biographies`
            WHEN NEW.`verificationStatus` = 'VERIFIED'
            BEGIN
                SELECT RAISE(ABORT, 'VERIFIED biography requires non-blank Arabic text.')
                WHERE LENGTH(TRIM(NEW.`biographyArabic`)) = 0;

                SELECT RAISE(ABORT, 'VERIFIED biography requires sourcePassageId, identityReviewId, and transcriptionReviewId.')
                WHERE NEW.`sourcePassageId` IS NULL
                   OR NEW.`identityReviewId` IS NULL
                   OR NEW.`transcriptionReviewId` IS NULL;

                SELECT RAISE(ABORT, 'VERIFIED biography requires a VERIFIED identity review matching rawiId.')
                WHERE NOT EXISTS (
                    SELECT 1 FROM `rijal_identity_reviews` ir
                    WHERE ir.`id` = NEW.`identityReviewId`
                      AND ir.`rawiId` = NEW.`rawiId`
                      AND ir.`reviewOutcome` = 'VERIFIED'
                      AND LENGTH(TRIM(ir.`reviewer`)) > 0
                );

                SELECT RAISE(ABORT, 'VERIFIED biography requires a human-VERIFIED source passage with CLEARED rights.')
                WHERE NOT EXISTS (
                    SELECT 1 FROM `rijal_source_passages` p
                    INNER JOIN `rijal_rights` r ON r.`sourceId` = p.`sourceId`
                    WHERE p.`id` = NEW.`sourcePassageId`
                      AND p.`humanVerificationStatus` = 'VERIFIED'
                      AND r.`apkRedistributionPermission` = 'CLEARED'
                      AND NOT EXISTS (
                          SELECT 1 FROM `rijal_rights` r2
                          WHERE r2.`sourceId` = p.`sourceId`
                            AND r2.`apkRedistributionPermission` != 'CLEARED'
                      )
                );

                SELECT RAISE(ABORT, 'VERIFIED biography requires an APPROVED transcription review with a 64-char SHA-256 hash.')
                WHERE NOT EXISTS (
                    SELECT 1 FROM `rijal_transcription_reviews` tr
                    WHERE tr.`id` = NEW.`transcriptionReviewId`
                      AND tr.`sourcePassageId` = NEW.`sourcePassageId`
                      AND tr.`approvalStatus` = 'APPROVED'
                      AND LENGTH(TRIM(tr.`reviewer`)) > 0
                      AND tr.`reviewedTextSha256` IS NOT NULL
                      AND LENGTH(tr.`reviewedTextSha256`) = 64
                      AND tr.`reviewedTextSha256` NOT GLOB '*[^0-9a-fA-F]*'
                );
            END
            """.trimIndent()
        )
    }

    private fun installEvaluationTrigger(
        db: SupportSQLiteDatabase,
        name: String,
        event: String
    ) {
        db.execSQL(
            """
            CREATE TRIGGER IF NOT EXISTS `$name`
            BEFORE $event ON `rijal_evaluations`
            WHEN NEW.`verificationStatus` = 'VERIFIED'
            BEGIN
                SELECT RAISE(ABORT, 'VERIFIED evaluation requires non-blank Arabic text.')
                WHERE LENGTH(TRIM(NEW.`evaluationArabic`)) = 0;

                SELECT RAISE(ABORT, 'VERIFIED evaluation requires criticId, identityReviewId, and transcriptionReviewId.')
                WHERE NEW.`criticId` IS NULL
                   OR NEW.`identityReviewId` IS NULL
                   OR NEW.`transcriptionReviewId` IS NULL;

                SELECT RAISE(ABORT, 'VERIFIED evaluation requires a VERIFIED critic attribution.')
                WHERE NOT EXISTS (
                    SELECT 1 FROM `rijal_critics` c
                    WHERE c.`id` = NEW.`criticId`
                      AND c.`identityVerificationStatus` = 'VERIFIED'
                      AND LENGTH(TRIM(c.`nameArabic`)) > 0
                );

                SELECT RAISE(ABORT, 'VERIFIED evaluation requires a VERIFIED identity review matching rawiId.')
                WHERE NOT EXISTS (
                    SELECT 1 FROM `rijal_identity_reviews` ir
                    WHERE ir.`id` = NEW.`identityReviewId`
                      AND ir.`rawiId` = NEW.`rawiId`
                      AND ir.`reviewOutcome` = 'VERIFIED'
                      AND LENGTH(TRIM(ir.`reviewer`)) > 0
                );

                SELECT RAISE(ABORT, 'VERIFIED evaluation requires a human-VERIFIED source passage with CLEARED rights.')
                WHERE NOT EXISTS (
                    SELECT 1 FROM `rijal_source_passages` p
                    INNER JOIN `rijal_rights` r ON r.`sourceId` = p.`sourceId`
                    WHERE p.`id` = NEW.`sourcePassageId`
                      AND p.`humanVerificationStatus` = 'VERIFIED'
                      AND r.`apkRedistributionPermission` = 'CLEARED'
                      AND NOT EXISTS (
                          SELECT 1 FROM `rijal_rights` r2
                          WHERE r2.`sourceId` = p.`sourceId`
                            AND r2.`apkRedistributionPermission` != 'CLEARED'
                      )
                );

                SELECT RAISE(ABORT, 'VERIFIED evaluation requires an APPROVED transcription review with a 64-char SHA-256 hash.')
                WHERE NOT EXISTS (
                    SELECT 1 FROM `rijal_transcription_reviews` tr
                    WHERE tr.`id` = NEW.`transcriptionReviewId`
                      AND tr.`sourcePassageId` = NEW.`sourcePassageId`
                      AND tr.`approvalStatus` = 'APPROVED'
                      AND LENGTH(TRIM(tr.`reviewer`)) > 0
                      AND tr.`reviewedTextSha256` IS NOT NULL
                      AND LENGTH(tr.`reviewedTextSha256`) = 64
                      AND tr.`reviewedTextSha256` NOT GLOB '*[^0-9a-fA-F]*'
                );
            END
            """.trimIndent()
        )
    }

    private fun installRelationshipTrigger(
        db: SupportSQLiteDatabase,
        name: String,
        event: String
    ) {
        db.execSQL(
            """
            CREATE TRIGGER IF NOT EXISTS `$name`
            BEFORE $event ON `rijal_relationships`
            WHEN NEW.`verificationStatus` = 'VERIFIED'
            BEGIN
                SELECT RAISE(ABORT, 'VERIFIED relationship requires two distinct valid narrator IDs and non-blank Arabic wording.')
                WHERE NEW.`firstRawiId` <= 0
                   OR NEW.`secondRawiId` <= 0
                   OR NEW.`firstRawiId` = NEW.`secondRawiId`
                   OR LENGTH(TRIM(NEW.`exactArabicWording`)) = 0;

                SELECT RAISE(ABORT, 'VERIFIED relationship requires identity reviews for both narrators and transcriptionReviewId.')
                WHERE NEW.`firstIdentityReviewId` IS NULL
                   OR NEW.`secondIdentityReviewId` IS NULL
                   OR NEW.`transcriptionReviewId` IS NULL;

                SELECT RAISE(ABORT, 'VERIFIED relationship requires a VERIFIED identity review for firstRawiId.')
                WHERE NOT EXISTS (
                    SELECT 1 FROM `rijal_identity_reviews` ir
                    WHERE ir.`id` = NEW.`firstIdentityReviewId`
                      AND ir.`rawiId` = NEW.`firstRawiId`
                      AND ir.`reviewOutcome` = 'VERIFIED'
                      AND LENGTH(TRIM(ir.`reviewer`)) > 0
                );

                SELECT RAISE(ABORT, 'VERIFIED relationship requires a VERIFIED identity review for secondRawiId.')
                WHERE NOT EXISTS (
                    SELECT 1 FROM `rijal_identity_reviews` ir
                    WHERE ir.`id` = NEW.`secondIdentityReviewId`
                      AND ir.`rawiId` = NEW.`secondRawiId`
                      AND ir.`reviewOutcome` = 'VERIFIED'
                      AND LENGTH(TRIM(ir.`reviewer`)) > 0
                );

                SELECT RAISE(ABORT, 'VERIFIED relationship requires a human-VERIFIED source passage with CLEARED rights.')
                WHERE NOT EXISTS (
                    SELECT 1 FROM `rijal_source_passages` p
                    INNER JOIN `rijal_rights` r ON r.`sourceId` = p.`sourceId`
                    WHERE p.`id` = NEW.`sourcePassageId`
                      AND p.`humanVerificationStatus` = 'VERIFIED'
                      AND r.`apkRedistributionPermission` = 'CLEARED'
                      AND NOT EXISTS (
                          SELECT 1 FROM `rijal_rights` r2
                          WHERE r2.`sourceId` = p.`sourceId`
                            AND r2.`apkRedistributionPermission` != 'CLEARED'
                      )
                );

                SELECT RAISE(ABORT, 'VERIFIED relationship requires an APPROVED transcription review with a 64-char SHA-256 hash.')
                WHERE NOT EXISTS (
                    SELECT 1 FROM `rijal_transcription_reviews` tr
                    WHERE tr.`id` = NEW.`transcriptionReviewId`
                      AND tr.`sourcePassageId` = NEW.`sourcePassageId`
                      AND tr.`approvalStatus` = 'APPROVED'
                      AND LENGTH(TRIM(tr.`reviewer`)) > 0
                      AND tr.`reviewedTextSha256` IS NOT NULL
                      AND LENGTH(tr.`reviewedTextSha256`) = 64
                      AND tr.`reviewedTextSha256` NOT GLOB '*[^0-9a-fA-F]*'
                );
            END
            """.trimIndent()
        )
    }
}
