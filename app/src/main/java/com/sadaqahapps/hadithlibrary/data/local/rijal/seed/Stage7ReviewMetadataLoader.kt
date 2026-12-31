package com.sadaqahapps.hadithlibrary.data.local.rijal.seed

import android.content.Context
import com.sadaqahapps.hadithlibrary.data.local.model.ClassicalReviewTier
import com.sadaqahapps.hadithlibrary.data.local.model.UrwaContinuationAddendumDto
import org.json.JSONObject

data class Stage7EntryMetadata(
    val entryKey: String,
    val tier: ClassicalReviewTier,
    val matchCategory: String,
    val proposedRawiId: Long?,
    val entryHeadingArabic: String,
    val printedPage: String,
    val wellcomeIiifUrl: String?,
    val sha256Utf8: String,
    val kunya: String?,
    val nasab: String?,
    val deathInfo: String?,
    val independentIdentifyingEvidence: String?,
    val conflictingEvidence: String?,
    val notes: String?,
    val scholarDecision: String,
    val urwaAddendum: UrwaContinuationAddendumDto?
)

data class Stage7ReviewMetadataBundle(
    val packageVersion: String,
    val entriesBySha256: Map<String, Stage7EntryMetadata>,
    val entriesByRawiId: Map<Long, List<Stage7EntryMetadata>>,
    val urwaCompletionAddendum: UrwaContinuationAddendumDto?
)

object Stage7ReviewMetadataLoader {
    const val ASSET_PATH = "rijal/stage7_review_metadata_v1.json"

    @Volatile
    private var cachedBundle: Stage7ReviewMetadataBundle? = null

    fun loadFromAssets(context: Context): Stage7ReviewMetadataBundle? {
        cachedBundle?.let { return it }
        return runCatching {
            val json = context.assets.open(ASSET_PATH).bufferedReader(Charsets.UTF_8).use { it.readText() }
            parseJson(json).also { cachedBundle = it }
        }.getOrNull()
    }

    fun parseJson(jsonText: String): Stage7ReviewMetadataBundle {
        val root = JSONObject(jsonText)
        val packageVersion = root.optString("packageVersion", "stage7-human-review-v1")
        val globalUrwa = root.optJSONObject("urwaCompletionAddendum")?.let(::parseUrwaAddendum)

        val entriesArray = root.getJSONArray("entries")
        val bySha = LinkedHashMap<String, Stage7EntryMetadata>(entriesArray.length())
        val byRawi = LinkedHashMap<Long, MutableList<Stage7EntryMetadata>>()

        for (i in 0 until entriesArray.length()) {
            val obj = entriesArray.getJSONObject(i)
            val sha = obj.getString("sha256Utf8").lowercase()
            val rawiId = if (obj.isNull("proposedRawiId")) null else obj.getLong("proposedRawiId")
            val meta = Stage7EntryMetadata(
                entryKey = obj.getString("entryKey"),
                tier = ClassicalReviewTier.fromWire(obj.optString("tier")),
                matchCategory = obj.optString("matchCategory"),
                proposedRawiId = rawiId,
                entryHeadingArabic = obj.optString("entryHeadingArabic"),
                printedPage = obj.optString("printedPage"),
                wellcomeIiifUrl = obj.optStringOrNull("wellcomeIiifUrl"),
                sha256Utf8 = sha,
                kunya = obj.optStringOrNull("kunya"),
                nasab = obj.optStringOrNull("nasab"),
                deathInfo = obj.optStringOrNull("deathInfo"),
                independentIdentifyingEvidence = obj.optStringOrNull("independentIdentifyingEvidence"),
                conflictingEvidence = obj.optStringOrNull("conflictingEvidence"),
                notes = obj.optStringOrNull("notes"),
                scholarDecision = obj.optString("scholarDecision", "PENDING_HUMAN_SCHOLAR"),
                urwaAddendum = obj.optJSONObject("urwaCompletionAddendum")?.let(::parseUrwaAddendum)
            )
            bySha[sha] = meta
            if (rawiId != null) {
                byRawi.getOrPut(rawiId) { mutableListOf() }.add(meta)
            }
        }

        return Stage7ReviewMetadataBundle(
            packageVersion = packageVersion,
            entriesBySha256 = bySha,
            entriesByRawiId = byRawi,
            urwaCompletionAddendum = globalUrwa
        )
    }

    private fun parseUrwaAddendum(obj: JSONObject): UrwaContinuationAddendumDto {
        val scanArr = obj.optJSONArray("scanIdx")
        val scans = buildList {
            if (scanArr != null) {
                for (i in 0 until scanArr.length()) add(scanArr.getInt(i))
            }
        }
        val urlArr = obj.optJSONArray("iiifUrls")
        val urls = buildList {
            if (urlArr != null) {
                for (i in 0 until urlArr.length()) add(urlArr.getString(i))
            }
        }
        return UrwaContinuationAddendumDto(
            pagesInspected = obj.optString("pagesInspected"),
            scanIndices = scans,
            iiifUrls = urls,
            biographyComplete = obj.optBoolean("biographyComplete", false),
            nextBiographyOnPage135 = obj.optString("nextBiographyOnPage135"),
            deathReportArabicExcerpt = obj.optString("deathReportArabicExcerpt"),
            deathReportNote = obj.optString("deathReportNote"),
            humanVerificationStatus = obj.optString("humanVerificationStatus", "UNVERIFIED"),
            approvalStatus = obj.optString("approvalStatus", "PENDING")
        )
    }

    private fun JSONObject.optStringOrNull(key: String): String? =
        if (!has(key) || isNull(key)) null else getString(key).takeIf { it.isNotBlank() }
}
