package com.sadaqahapps.hadithlibrary.data.local.rijal.seed

import android.content.Context
import androidx.room.withTransaction
import com.sadaqahapps.hadithlibrary.data.local.rijal.RijalDatabase
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalBiography
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalCritic
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalEvaluation
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalIdentityReview
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalRelationship
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalRights
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalSource
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalSourcePassage
import com.sadaqahapps.hadithlibrary.data.local.rijal.entity.RijalTranscriptionReview
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.BiographyVerificationStatus
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.IdentityReviewOutcome
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.PassageVerificationStatus
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.RecordVerificationStatus
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.RelationshipType
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.RightsStatus
import com.sadaqahapps.hadithlibrary.data.local.rijal.model.TranscriptionApprovalStatus
import com.sadaqahapps.hadithlibrary.data.local.rijal.util.TranscriptionHashUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Idempotently registers the two rights-cleared Wellcome Collection PDM 1.0 classical editions
 * and stages the visually transcribed Ibn Saʿd Vol. 5 pilot entries from
 * `assets/rijal/wellcome_pdm_pilot_v1.json`.
 *
 * CRITICAL INTEGRITY CONTRACT:
 * - Never modifies any of the 8 original canonical `NOT_CLEARED` sources.
 * - Never marks AI-inspected transcriptions as `VERIFIED` or `APPROVED`.
 * - Never fabricates a human reviewer name.
 * - Recomputes and verifies exact UTF-8 SHA-256 digests via [TranscriptionHashUtil] on import.
 * - Because every staged row uses non-authoritative statuses (`UNVERIFIED`, `PENDING`,
 *   `UNDER_REVIEW`, `PROBABLE`, `AMBIGUOUS`), all authoritative `getVerified*` queries and
 *   UI cards continue to exclude them until a human scholar independently promotes them.
 */
object WellcomePdmPilotSeeder {

    const val ASSET_PATH = "rijal/wellcome_pdm_pilot_v1.json"
    private const val REVIEWER_LABEL =
        "AI Visual Inspection of Wellcome IIIF Scan (Pending Human Scholarly Review)"
    private const val VERIFICATION_METHOD = "AI_IMAGE_INSPECTION_OF_IIIF_SCAN"

    private val mutex = Mutex()

    data class SeedSummary(
        val clearedSourcesInserted: Int,
        val passagesInserted: Int,
        val transcriptionReviewsInserted: Int,
        val identityReviewsInserted: Int,
        val criticsInserted: Int,
        val biographiesInserted: Int,
        val evaluationsInserted: Int,
        val relationshipsInserted: Int,
        val skippedAlreadySeeded: Boolean
    )

    suspend fun seedIfNeeded(
        context: Context,
        database: RijalDatabase
    ): SeedSummary = withContext(Dispatchers.IO) {
        val jsonText = context.assets.open(ASSET_PATH).bufferedReader(Charsets.UTF_8).use {
            it.readText()
        }
        seedFromJson(database, jsonText)
    }

    suspend fun seedFromJson(
        database: RijalDatabase,
        jsonText: String
    ): SeedSummary = mutex.withLock {
        val root = JSONObject(jsonText)
        val dao = database.rijalDao()

        val sourcesJson = root.getJSONArray("sources")
        val criticsJson = root.getJSONArray("critics")
        val entriesJson = root.getJSONArray("entries")

        var clearedSourcesInserted = 0
        var passagesInserted = 0
        var transcriptionReviewsInserted = 0
        var identityReviewsInserted = 0
        var criticsInserted = 0
        var biographiesInserted = 0
        var evaluationsInserted = 0
        var relationshipsInserted = 0

        val primarySourceTitle = if (sourcesJson.length() > 0) {
            sourcesJson.getJSONObject(0).getString("workTitleArabic")
        } else {
            ""
        }

        // Fast idempotency check: if primary Wellcome source already has passages, nothing to re-insert.
        val existingPrimarySources = if (primarySourceTitle.isNotBlank()) {
            dao.getSourcesByWorkTitle(primarySourceTitle)
        } else {
            emptyList()
        }
        if (existingPrimarySources.isNotEmpty() &&
            dao.getPassagesBySourceId(existingPrimarySources.first().id).isNotEmpty()
        ) {
            return@withLock SeedSummary(
                clearedSourcesInserted = 0,
                passagesInserted = 0,
                transcriptionReviewsInserted = 0,
                identityReviewsInserted = 0,
                criticsInserted = 0,
                biographiesInserted = 0,
                evaluationsInserted = 0,
                relationshipsInserted = 0,
                skippedAlreadySeeded = true
            )
        }

        database.withTransaction {
            val sourceIdByKey = mutableMapOf<String, Long>()

            // 1. Register cleared Wellcome PDM 1.0 sources + rights (leaves the 8 canonical sources untouched)
            for (i in 0 until sourcesJson.length()) {
                val sObj = sourcesJson.getJSONObject(i)
                val sourceKey = sObj.getString("sourceKey")
                val workTitleArabic = sObj.getString("workTitleArabic")

                val existing = dao.getSourcesByWorkTitle(workTitleArabic).firstOrNull()
                if (existing != null) {
                    sourceIdByKey[sourceKey] = existing.id
                    continue
                }

                val rObj = sObj.getJSONObject("rights")
                val sourceId = dao.insertSource(
                    RijalSource(
                        workTitleArabic = workTitleArabic,
                        workTitleTransliteration = sObj.getString("workTitleTransliteration"),
                        authorArabic = sObj.getString("authorArabic"),
                        authorDeathYear = sObj.optIntOrNull("authorDeathYear"),
                        publisher = sObj.optStringOrNull("publisher"),
                        publicationLocation = sObj.optStringOrNull("publicationLocation"),
                        edition = sObj.optStringOrNull("edition"),
                        publicationYear = sObj.optStringOrNull("publicationYear"),
                        volumeCount = sObj.optIntOrNull("volumeCount"),
                        sourceInstitution = sObj.optStringOrNull("sourceInstitution"),
                        catalogueUrl = sObj.optStringOrNull("catalogueUrl"),
                        digitalEditionUrl = sObj.optStringOrNull("digitalEditionUrl"),
                        copyrightStatus = sObj.getString("copyrightStatus"),
                        redistributionPermissionStatus = RightsStatus.CLEARED.name,
                        attributionRequirements = sObj.optStringOrNull("attributionRequirements"),
                        notes = sObj.optStringOrNull("notes")
                    )
                )
                dao.insertRights(
                    RijalRights(
                        sourceId = sourceId,
                        originalWorkCopyright = rObj.getString("originalWorkCopyright"),
                        editionCopyright = rObj.getString("editionCopyright"),
                        digitalScanReuse = rObj.getString("digitalScanReuse"),
                        transcriptionReuse = rObj.getString("transcriptionReuse"),
                        databaseStoragePermission = rObj.getString("databaseStoragePermission"),
                        apkRedistributionPermission = rObj.getString("apkRedistributionPermission"),
                        commercialDistributionPermission = rObj.getString("commercialDistributionPermission"),
                        attributionRequirements = rObj.optStringOrNull("attributionRequirements"),
                        permissionDocumentReference = rObj.optStringOrNull("permissionDocumentReference"),
                        rightsHolderOrInstitution = rObj.optStringOrNull("rightsHolderOrInstitution"),
                        verificationDate = rObj.optStringOrNull("verificationDate"),
                        restrictionsAndExpiry = rObj.optStringOrNull("restrictionsAndExpiry")
                    )
                )
                sourceIdByKey[sourceKey] = sourceId
                clearedSourcesInserted++
            }

            // 2. Register critics strictly as PENDING (not yet human-verified)
            val existingCritics = dao.getAllCritics().associateBy { it.nameArabic }
            val criticIdByKey = mutableMapOf<String, Long>()
            for (i in 0 until criticsJson.length()) {
                val cObj = criticsJson.getJSONObject(i)
                val criticKey = cObj.getString("criticKey")
                val nameArabic = cObj.getString("nameArabic")
                val existing = existingCritics[nameArabic]
                if (existing != null) {
                    criticIdByKey[criticKey] = existing.id
                    continue
                }
                val cid = dao.insertCritic(
                    RijalCritic(
                        nameArabic = nameArabic,
                        kunyaAndNisba = cObj.optStringOrNull("kunyaAndNisba"),
                        deathYear = cObj.optIntOrNull("deathYear"),
                        biographicalReference = cObj.optStringOrNull("biographicalReference"),
                        sourceReferences = cObj.optStringOrNull("sourceReferences"),
                        identityVerificationStatus = RecordVerificationStatus.PENDING.name
                    )
                )
                criticIdByKey[criticKey] = cid
                criticsInserted++
            }

            // 3. Stage entries (passages, transcription reviews, identity reviews, bios, evals, relationships)
            val supportingRef =
                "Wellcome Collection b31366272_0005 (PDM 1.0); Ibn Saʿd Vol. 5, ed. K. V. Zetterstéen (Leiden: Brill, 1905)"

            for (i in 0 until entriesJson.length()) {
                val eObj = entriesJson.getJSONObject(i)
                val sourceKey = eObj.getString("sourceKey")
                val sourceId = sourceIdByKey[sourceKey] ?: continue
                val matchCategory = eObj.getString("matchCategory")
                val rawiId: Long? = if (eObj.isNull("rawiId")) null else eObj.getLong("rawiId")
                val textArabic = eObj.getString("transcribedTextArabic")
                val expectedSha = eObj.getString("sha256Utf8")

                // Fail closed if asset text disagrees with its embedded UTF-8 SHA-256 digest
                val actualSha = TranscriptionHashUtil.computeSha256Hex(textArabic)
                require(actualSha.equals(expectedSha, ignoreCase = true)) {
                    "SHA-256 mismatch for staged entry '${eObj.optString("entryKey")}': expected $expectedSha, got $actualSha"
                }

                val passageId = dao.insertPassage(
                    RijalSourcePassage(
                        sourceId = sourceId,
                        rawiId = rawiId,
                        volume = eObj.optStringOrNull("volume"),
                        printedPage = eObj.optStringOrNull("printedPage"),
                        digitalPageOrLeaf = eObj.optStringOrNull("digitalPageOrLeaf"),
                        entryNumber = eObj.optStringOrNull("entryNumber"),
                        entryHeadingArabic = eObj.optStringOrNull("entryHeadingArabic"),
                        pageUrl = eObj.optStringOrNull("pageUrl"),
                        transcribedTextArabic = textArabic,
                        transcriptionStatus = "AI_VISUAL_INSPECTION_PENDING_HUMAN_REVIEW",
                        humanVerificationStatus = PassageVerificationStatus.UNVERIFIED.name
                    )
                )
                passagesInserted++

                val reviewId = dao.insertTranscriptionReview(
                    RijalTranscriptionReview(
                        sourcePassageId = passageId,
                        transcribedText = textArabic,
                        correctedText = null,
                        characterLevelCorrections = null,
                        verificationMethod = VERIFICATION_METHOD,
                        scanReference = "${eObj.optString("digitalPageOrLeaf")} · ${eObj.optString("pageUrl")}",
                        reviewer = REVIEWER_LABEL,
                        approvalStatus = TranscriptionApprovalStatus.PENDING.name,
                        reviewedTextSha256 = actualSha
                    )
                )
                transcriptionReviewsInserted++

                // UNMATCHED entries stay solely as rawiId=null source passages + transcription reviews.
                if (rawiId == null || matchCategory == "UNMATCHED") continue

                val outcome = when (matchCategory) {
                    "PROBABLE" -> IdentityReviewOutcome.PROBABLE.name
                    else -> IdentityReviewOutcome.AMBIGUOUS.name
                }
                val identityReviewId = dao.insertIdentityReview(
                    RijalIdentityReview(
                        rawiId = rawiId,
                        candidateSourceEntry = "${eObj.optString("entryHeadingArabic")} (Ibn Saʿd Vol. 5, p. ${eObj.optString("printedPage")})",
                        nameComparison = eObj.optStringOrNull("nameComparison") ?: eObj.optString("entryHeadingArabic"),
                        kunyaComparison = eObj.optStringOrNull("kunyaComparison"),
                        nasabComparison = eObj.optStringOrNull("nasabComparison"),
                        nisbaComparison = eObj.optStringOrNull("nisbaComparison"),
                        chronologicalComparison = eObj.optStringOrNull("chronologicalComparison"),
                        independentIdentifyingEvidence = eObj.optStringOrNull("independentIdentifyingEvidence"),
                        conflictingEvidence = eObj.optStringOrNull("conflictingEvidence"),
                        reviewOutcome = outcome,
                        reviewer = REVIEWER_LABEL,
                        supportingSourceReferences = supportingRef
                    )
                )
                identityReviewsInserted++

                // AMBIGUOUS candidates stop at the review record (never attach bio/eval/relationship rows).
                if (matchCategory != "PROBABLE") continue

                dao.insertBiography(
                    RijalBiography(
                        rawiId = rawiId,
                        sourcePassageId = passageId,
                        identityReviewId = identityReviewId,
                        transcriptionReviewId = reviewId,
                        biographyArabic = textArabic,
                        translationEnglish = null,
                        kunya = eObj.optStringOrNull("kunya"),
                        nasab = eObj.optStringOrNull("nasab"),
                        nisba = null,
                        laqab = null,
                        birthInfo = null,
                        deathInfo = eObj.optStringOrNull("deathInfo"),
                        generationTabaqa = null,
                        verificationStatus = BiographyVerificationStatus.UNDER_REVIEW.name,
                        reviewer = REVIEWER_LABEL,
                        reviewDateEpochMs = null
                    )
                )
                biographiesInserted++

                val evalsArray = eObj.optJSONArray("evaluations") ?: JSONArray()
                for (j in 0 until evalsArray.length()) {
                    val evObj = evalsArray.getJSONObject(j)
                    val criticId = criticIdByKey[evObj.getString("criticKey")]
                    dao.insertEvaluation(
                        RijalEvaluation(
                            rawiId = rawiId,
                            evaluationArabic = evObj.getString("text"),
                            criticId = criticId,
                            sourcePassageId = passageId,
                            identityReviewId = identityReviewId,
                            transcriptionReviewId = reviewId,
                            evaluationClassification = evObj.optStringOrNull("classification"),
                            verificationStatus = RecordVerificationStatus.PENDING.name
                        )
                    )
                    evaluationsInserted++
                }

                val relsArray = eObj.optJSONArray("relationships") ?: JSONArray()
                for (j in 0 until relsArray.length()) {
                    val relObj = relsArray.getJSONObject(j)
                    val teacherRawiId = relObj.getLong("teacherRawiId")
                    if (teacherRawiId <= 0 || teacherRawiId == rawiId) continue
                    dao.insertRelationship(
                        RijalRelationship(
                            firstRawiId = rawiId,
                            secondRawiId = teacherRawiId,
                            relationshipType = RelationshipType.TEACHER.name,
                            exactArabicWording = relObj.getString("exactWording"),
                            sourcePassageId = passageId,
                            firstIdentityReviewId = identityReviewId,
                            secondIdentityReviewId = null,
                            transcriptionReviewId = reviewId,
                            verificationStatus = RecordVerificationStatus.PENDING.name,
                            qualificationNotes = "Staged from Ibn Saʿd Vol. 5 p. ${eObj.optString("printedPage")}; teacher label: ${relObj.optString("teacherLabel")}. Pending human scholarly verification."
                        )
                    )
                    relationshipsInserted++
                }
            }
        }

        SeedSummary(
            clearedSourcesInserted = clearedSourcesInserted,
            passagesInserted = passagesInserted,
            transcriptionReviewsInserted = transcriptionReviewsInserted,
            identityReviewsInserted = identityReviewsInserted,
            criticsInserted = criticsInserted,
            biographiesInserted = biographiesInserted,
            evaluationsInserted = evaluationsInserted,
            relationshipsInserted = relationshipsInserted,
            skippedAlreadySeeded = false
        )
    }

    private fun JSONObject.optStringOrNull(key: String): String? =
        if (!has(key) || isNull(key)) null else getString(key).takeIf { it.isNotBlank() }

    private fun JSONObject.optIntOrNull(key: String): Int? =
        if (!has(key) || isNull(key)) null else getInt(key)
}
