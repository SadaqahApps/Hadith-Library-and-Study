package com.sadaqahapps.hadithlibrary

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahBundleBook
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahBundleChapter
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahBundleCollection
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahBundleCounts
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahBundleGrade
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahBundleHadith
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahBundleInstaller
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahBundlePayload
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahRecoveryManifest
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahRecoveryPatchEntry
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahRecoverySignatureVerifier
import com.sadaqahapps.hadithlibrary.data.local.HadithDatabase
import com.sadaqahapps.hadithlibrary.data.local.entity.BookEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.CollectionEntity
import com.sadaqahapps.hadithlibrary.data.local.entity.HadithEntity
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import java.util.zip.GZIPOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SunnahRemoteRecoveryConsumerTest {
    private lateinit var context: Context
    private lateinit var db: HadithDatabase
    private lateinit var keyPair: KeyPair
    private lateinit var verifier: SunnahRecoverySignatureVerifier
    private var bukhariId: Long = 0L
    private var bukhariHadithId: Long = 0L
    private var malikId: Long = 0L

    private val json = Json { encodeDefaults = true }
    private val manifestUrl =
        "https://github.com/example-org/hadith-library/releases/download/sunnah-recovery-latest/manifest.json"
    private val sigUrl =
        "https://github.com/example-org/hadith-library/releases/download/sunnah-recovery-latest/manifest.json.sig"

    @Before
    fun setUp() = runTest {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("sunnah_bundle_installer", Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.cacheDir.listFiles()?.filter { it.name.startsWith("sunnah_recovery_") }
            ?.forEach { it.delete() }

        db = Room.inMemoryDatabaseBuilder(context, HadithDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        keyPair = KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp256r1"))
        }.generateKeyPair()
        val spkiB64 = Base64.getEncoder().encodeToString(keyPair.public.encoded)
        verifier = SunnahRecoverySignatureVerifier(spkiB64)

        // Seed existing 2027.01.01 snapshot state: Bukhari with 1 existing hadith + Malik header only.
        bukhariId = db.hadithDao().insertCollectionIgnore(
            CollectionEntity(
                slug = "bukhari",
                nameEnglish = "Sahih al-Bukhari",
                nameArabic = "صحيح البخاري",
                compiler = null,
                description = null,
                sourceAttribution = "Sunnah.com API v1",
                licenseInfo = "Sunnah.com",
                totalHadithCount = 7291,
                totalAvailableHadith = 7277
            )
        )
        val bukhariBookId = db.hadithDao().insertBookIgnore(
            BookEntity(
                collectionId = bukhariId,
                bookNumber = "1",
                titleEnglish = "Revelation",
                titleArabic = "كتاب بدء الوحي",
                sortOrder = 0
            )
        )
        bukhariHadithId = db.hadithDao().insertHadithIgnore(
            HadithEntity(
                collectionId = bukhariId,
                bookId = bukhariBookId,
                chapterId = null,
                hadithNumber = "1",
                collectionReference = "Sahih al-Bukhari 1",
                arabicText = "إنما الأعمال بالنيات",
                arabicTextNormalized = "انما الاعمال بالنيات",
                englishText = "Actions are but by intentions.",
                narrator = null,
                topics = null,
                grading = "Sahih",
                gradingScholar = null,
                sourceProvenance = "Sunnah.com API v1",
                sourceUrl = "https://sunnah.com/bukhari:1",
                sortOrder = 0,
                englishUrn = 1001L,
                arabicUrn = 2001L
            )
        )
        malikId = db.hadithDao().insertCollectionIgnore(
            CollectionEntity(
                slug = "malik",
                nameEnglish = "Muwatta Malik",
                nameArabic = "موطأ مالك",
                compiler = null,
                description = null,
                sourceAttribution = "Sunnah.com API v1",
                licenseInfo = "Sunnah.com",
                totalHadithCount = 1973,
                totalAvailableHadith = 1973
            )
        )
    }

    @After
    fun tearDown() {
        db.close()
        context.cacheDir.listFiles()?.filter { it.name.startsWith("sunnah_recovery_") }
            ?.forEach { it.delete() }
    }

    private fun signBytes(data: ByteArray, pair: KeyPair = keyPair): ByteArray {
        val sig = Signature.getInstance("SHA256withECDSA").apply {
            initSign(pair.private)
            update(data)
        }.sign()
        return (Base64.getEncoder().encodeToString(sig) + "\n").toByteArray(Charsets.UTF_8)
    }

    private fun gzip(bytes: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(bytes) }
        return out.toByteArray()
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun createPatchPayload(
        slug: String = "malik",
        sourceVersion: String = "2027.01.02-recovery"
    ): ByteArray {
        val payload = SunnahBundlePayload(
            format = "sunnah_bundle",
            schemaVersion = 1,
            source = "sunnah.com",
            sourceVersion = sourceVersion,
            collections = listOf(
                SunnahBundleCollection(
                    slug = slug,
                    nameEnglish = "Muwatta Malik",
                    nameArabic = "موطأ مالك",
                    hasBooks = true,
                    hasChapters = true,
                    totalHadithCount = 1973,
                    totalAvailableHadith = 1973,
                    books = listOf(
                        SunnahBundleBook(
                            bookNumber = "1",
                            titleEnglish = "The Times of Prayer",
                            titleArabic = "كتاب وقوت الصلاة",
                            hadithStartNumber = 1,
                            hadithEndNumber = 1,
                            numberOfHadith = 1,
                            sortOrder = 0,
                            chapters = listOf(
                                SunnahBundleChapter(
                                    sourceChapterId = "1.00",
                                    chapterNumberEnglish = "1",
                                    chapterNumberArabic = "1",
                                    titleEnglish = "Times of Prayer",
                                    titleArabic = "باب وقوت الصلاة",
                                    sortOrder = 0
                                )
                            ),
                            hadiths = listOf(
                                SunnahBundleHadith(
                                    hadithNumber = "1",
                                    sourceChapterId = "1.00",
                                    englishUrn = 500010L,
                                    arabicUrn = 400010L,
                                    rawArabicBody = "<p>أخر الصلاة يوما فدخل عليه عروة بن الزبير</p>",
                                    rawEnglishBody = "<p>Urwa spoke regarding Mawqit prayer timing.</p>",
                                    sortOrder = 0,
                                    grades = listOf(
                                        SunnahBundleGrade(
                                            lang = "en",
                                            gradedBy = "Sample Verifier",
                                            grade = "Sahih",
                                            sortOrder = 0
                                        )
                                    )
                                )
                            )
                        )
                    )
                )
            )
        )
        return gzip(json.encodeToString(payload).toByteArray(Charsets.UTF_8))
    }

    private fun createSignedManifest(
        patchBytes: ByteArray,
        patchId: String = "malik-2027.01.02",
        targetCollection: String = "malik",
        sourceVersion: String = "2027.01.02-recovery",
        bundleFile: String = "recovery_malik_2027.01.02.json.gzbin",
        shaOverride: String? = null,
        sizeOverride: Long? = null,
        schemaVersion: Int = 1,
        source: String = "sunnah.com",
        duplicatePatchEntry: Boolean = false
    ): Pair<ByteArray, ByteArray> {
        val entry = SunnahRecoveryPatchEntry(
            patchId = patchId,
            targetCollection = targetCollection,
            sourceVersion = sourceVersion,
            generatedAtUtc = "2027-01-02T00:00:00Z",
            bundleFile = bundleFile,
            bundleSha256 = shaOverride ?: sha256Hex(patchBytes),
            bundleSizeBytes = sizeOverride ?: patchBytes.size.toLong(),
            counts = SunnahBundleCounts(collections = 1, books = 1, chapters = 1, hadiths = 1, grades = 1)
        )
        val manifest = SunnahRecoveryManifest(
            schemaVersion = schemaVersion,
            source = source,
            patches = if (duplicatePatchEntry) listOf(entry, entry) else listOf(entry)
        )
        val manifestBytes = json.encodeToString(manifest).toByteArray(Charsets.UTF_8)
        return manifestBytes to signBytes(manifestBytes)
    }

    private fun buildInstaller(
        bytesMap: Map<String, ByteArray>,
        fileBytesMap: Map<String, ByteArray>,
        sigVerifier: SunnahRecoverySignatureVerifier = verifier,
        onDownload: ((String) -> Unit)? = null
    ): SunnahBundleInstaller = SunnahBundleInstaller(
        context = context,
        database = db,
        fetchBytes = { url -> bytesMap[url] ?: throw IOException("Unexpected or missing URL: $url") },
        downloadToFile = { url, target, _ ->
            onDownload?.invoke(url)
            val data = fileBytesMap[url] ?: throw IOException("Download failed for URL: $url")
            target.writeBytes(data)
        },
        recoverySignatureVerifier = sigVerifier
    )

    private fun assertExistingRecordsIntact(expectedMalikCount: Int) = runTest {
        assertEquals(bukhariId, db.hadithDao().getCollectionBySlug("bukhari")?.id)
        assertEquals(malikId, db.hadithDao().getCollectionBySlug("malik")?.id)
        val bukhariHadiths = db.hadithDao().getHadithsForCollectionSnapshot(bukhariId)
        assertEquals(1, bukhariHadiths.size)
        assertEquals(bukhariHadithId, bukhariHadiths[0].id)
        assertEquals("Actions are but by intentions.", bukhariHadiths[0].englishText)
        assertEquals(expectedMalikCount, db.hadithDao().getHadithsForCollectionSnapshot(malikId).size)
    }

    private fun assertNoTempFilesLeft() {
        val leftover = context.cacheDir.listFiles()?.filter { it.name.startsWith("sunnah_recovery_") }.orEmpty()
        assertTrue("Expected no leftover temp files, found $leftover", leftover.isEmpty())
    }

    @Test
    fun signedRemotePatch_appliesAtomically_updatesFts_preservesIds_andSkipsDuplicate() = runTest {
        val patchBytes = createPatchPayload()
        val (manifestBytes, sigBytes) = createSignedManifest(patchBytes)
        val patchUrl =
            "https://github.com/example-org/hadith-library/releases/download/sunnah-recovery-latest/recovery_malik_2027.01.02.json.gzbin"
        var downloadCalls = 0
        val installer = buildInstaller(
            bytesMap = mapOf(manifestUrl to manifestBytes, sigUrl to sigBytes),
            fileBytesMap = mapOf(patchUrl to patchBytes),
            onDownload = { downloadCalls++ }
        )

        val first = installer.downloadAndApplyRecoveryPatchesFromManifestUrl(manifestUrl).getOrThrow()
        assertEquals(listOf("malik-2027.01.02"), first.appliedPatches)
        assertTrue(first.skippedPatches.isEmpty())
        assertEquals(1, first.totalBooksInserted)
        assertEquals(1, first.totalChaptersInserted)
        assertEquals(1, first.totalHadithsInserted)
        assertEquals(1, first.totalGradesWritten)
        assertEquals(1, downloadCalls)
        assertNoTempFilesLeft()
        assertExistingRecordsIntact(expectedMalikCount = 1)

        val malikHadith = db.hadithDao().getHadithsForCollectionSnapshot(malikId).single()
        assertNotNull(malikHadith.chapterId)
        assertEquals(500010L, malikHadith.englishUrn)
        assertEquals(400010L, malikHadith.arabicUrn)

        val ftsHits = db.hadithDao().searchFtsMatches(
            ftsMatchQuery = "Mawqit",
            collectionId = malikId,
            bookId = null,
            chapterId = null,
            narrator = "",
            topic = "",
            limit = 10,
            offset = 0
        )
        assertTrue(ftsHits.any { it.id == malikHadith.id })

        // Repeat sync skips the already-applied patch without re-downloading.
        val second = installer.downloadAndApplyRecoveryPatchesFromManifestUrl(manifestUrl).getOrThrow()
        assertTrue(second.appliedPatches.isEmpty())
        assertEquals(listOf("malik-2027.01.02"), second.skippedPatches)
        assertEquals(0, second.totalHadithsInserted)
        assertEquals(1, downloadCalls)
        assertExistingRecordsIntact(expectedMalikCount = 1)
    }

    @Test
    fun unconfiguredPublicKey_failsClosedWithoutTouchingNetworkOrDb() = runTest {
        var fetchCalled = false
        val installer = SunnahBundleInstaller(
            context = context,
            database = db,
            fetchBytes = {
                fetchCalled = true
                ByteArray(0)
            },
            recoverySignatureVerifier = SunnahRecoverySignatureVerifier("")
        )

        val result = installer.downloadAndApplyRecoveryPatchesFromManifestUrl(manifestUrl)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is SecurityException)
        assertTrue(!fetchCalled)
        assertExistingRecordsIntact(expectedMalikCount = 0)
    }

    @Test
    fun invalidOrTamperedSignature_failsWithoutDownloadingPatch() = runTest {
        val patchBytes = createPatchPayload()
        val (manifestBytes, validSig) = createSignedManifest(patchBytes)
        val otherPair = KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp256r1"))
        }.generateKeyPair()
        val wrongKeySig = signBytes(manifestBytes, otherPair)
        val tamperedManifest = manifestBytes + " ".toByteArray(Charsets.UTF_8)

        val cases = listOf(
            tamperedManifest to validSig,
            manifestBytes to wrongKeySig,
            manifestBytes to "invalid-sig".toByteArray(Charsets.UTF_8)
        )
        for ((mBytes, sBytes) in cases) {
            var downloaded = false
            val installer = buildInstaller(
                bytesMap = mapOf(manifestUrl to mBytes, sigUrl to sBytes),
                fileBytesMap = emptyMap(),
                onDownload = { downloaded = true }
            )
            val result = installer.downloadAndApplyRecoveryPatchesFromManifestUrl(manifestUrl)
            assertTrue(result.isFailure)
            assertTrue(result.exceptionOrNull() is SecurityException)
            assertTrue(!downloaded)
            assertExistingRecordsIntact(expectedMalikCount = 0)
        }
    }

    @Test
    fun checksumOrSizeMismatch_rejectsPatch_cleansTempFile_andPreservesDb() = runTest {
        val patchBytes = createPatchPayload()
        val patchUrl =
            "https://github.com/example-org/hadith-library/releases/download/sunnah-recovery-latest/recovery_malik_2027.01.02.json.gzbin"

        val badSha = createSignedManifest(patchBytes, shaOverride = "0".repeat(64))
        val badSize = createSignedManifest(patchBytes, sizeOverride = patchBytes.size.toLong() + 5L)

        for ((mBytes, sBytes) in listOf(badSha, badSize)) {
            val installer = buildInstaller(
                bytesMap = mapOf(manifestUrl to mBytes, sigUrl to sBytes),
                fileBytesMap = mapOf(patchUrl to patchBytes)
            )
            val result = installer.downloadAndApplyRecoveryPatchesFromManifestUrl(manifestUrl)
            assertTrue(result.isFailure)
            assertTrue(result.exceptionOrNull() is SecurityException)
            assertNoTempFilesLeft()
            assertExistingRecordsIntact(expectedMalikCount = 0)
        }
    }

    @Test
    fun invalidManifestUrls_areRejected() = runTest {
        val installer = buildInstaller(emptyMap(), emptyMap())
        val badUrls = listOf(
            "http://github.com/example-org/hadith-library/releases/download/sunnah-recovery-latest/manifest.json",
            "https://evil.example.com/example-org/hadith-library/releases/download/sunnah-recovery-latest/manifest.json",
            "https://user:pass@github.com/example-org/hadith-library/releases/download/sunnah-recovery-latest/manifest.json",
            "https://github.com/example-org/hadith-library/releases/download/sunnah-recovery-latest/manifest.json?foo=bar",
            "https://github.com/example-org/hadith-library/releases/download/sunnah-recovery-latest/manifest.json#frag",
            "https://github.com/example-org/hadith-library/releases/download/wrong-tag/manifest.json",
            "https://github.com/example-org/hadith-library/releases/download/sunnah-recovery-latest/../manifest.json"
        )
        for (url in badUrls) {
            val result = installer.downloadAndApplyRecoveryPatchesFromManifestUrl(url)
            assertTrue("Expected failure for URL: $url", result.isFailure)
        }
    }

    @Test
    fun invalidManifestStructureAndMismatchedPayload_areRejected() = runTest {
        val patchBytes = createPatchPayload(slug = "malik", sourceVersion = "2027.01.02-recovery")
        val patchUrl =
            "https://github.com/example-org/hadith-library/releases/download/sunnah-recovery-latest/recovery_malik_2027.01.02.json.gzbin"

        val invalidManifests = listOf(
            createSignedManifest(patchBytes, schemaVersion = 2),
            createSignedManifest(patchBytes, source = "other.source"),
            createSignedManifest(patchBytes, duplicatePatchEntry = true),
            createSignedManifest(patchBytes, bundleFile = "../escape.json.gzbin"),
            createSignedManifest(patchBytes, targetCollection = "bulugh"),
            createSignedManifest(patchBytes, sourceVersion = "2099.01.01-wrong")
        )
        for ((mBytes, sBytes) in invalidManifests) {
            val installer = buildInstaller(
                bytesMap = mapOf(manifestUrl to mBytes, sigUrl to sBytes),
                fileBytesMap = mapOf(patchUrl to patchBytes)
            )
            val result = installer.downloadAndApplyRecoveryPatchesFromManifestUrl(manifestUrl)
            assertTrue(result.isFailure)
            assertNoTempFilesLeft()
            assertExistingRecordsIntact(expectedMalikCount = 0)
        }
    }

    @Test
    fun networkFailures_leaveExistingDatabaseIntact_andAllowRetry() = runTest {
        val patchBytes = createPatchPayload()
        val (manifestBytes, sigBytes) = createSignedManifest(patchBytes)
        val patchUrl =
            "https://github.com/example-org/hadith-library/releases/download/sunnah-recovery-latest/recovery_malik_2027.01.02.json.gzbin"

        // Fail on manifest fetch
        val failManifest = buildInstaller(emptyMap(), emptyMap())
        assertTrue(failManifest.downloadAndApplyRecoveryPatchesFromManifestUrl(manifestUrl).isFailure)
        assertExistingRecordsIntact(expectedMalikCount = 0)

        // Fail on signature fetch
        val failSig = buildInstaller(mapOf(manifestUrl to manifestBytes), emptyMap())
        assertTrue(failSig.downloadAndApplyRecoveryPatchesFromManifestUrl(manifestUrl).isFailure)
        assertExistingRecordsIntact(expectedMalikCount = 0)

        // Fail on patch download
        val failPatch = buildInstaller(
            bytesMap = mapOf(manifestUrl to manifestBytes, sigUrl to sigBytes),
            fileBytesMap = emptyMap()
        )
        assertTrue(failPatch.downloadAndApplyRecoveryPatchesFromManifestUrl(manifestUrl).isFailure)
        assertNoTempFilesLeft()
        assertExistingRecordsIntact(expectedMalikCount = 0)

        // Subsequent retry succeeds cleanly because failed patch was never marked applied.
        val retry = buildInstaller(
            bytesMap = mapOf(manifestUrl to manifestBytes, sigUrl to sigBytes),
            fileBytesMap = mapOf(patchUrl to patchBytes)
        )
        val ok = retry.downloadAndApplyRecoveryPatchesFromManifestUrl(manifestUrl).getOrThrow()
        assertEquals(listOf("malik-2027.01.02"), ok.appliedPatches)
        assertExistingRecordsIntact(expectedMalikCount = 1)
    }

    @Test
    fun defaultVerifier_isConfiguredWithValidP256PublicKey_andRejectsUntrustedSignature() = runTest {
        val defaultVerifier = SunnahRecoverySignatureVerifier()
        assertTrue(defaultVerifier.isConfigured())

        // Verify the embedded SPKI Base64 decodes as a valid EC public key.
        val keyBytes = Base64.getDecoder().decode(SunnahRecoverySignatureVerifier.TRUSTED_PUBLIC_KEY_SPKI_BASE64)
        val ecPublicKey = java.security.KeyFactory.getInstance("EC")
            .generatePublic(java.security.spec.X509EncodedKeySpec(keyBytes)) as java.security.interfaces.ECPublicKey
        assertEquals(256, ecPublicKey.params.order.bitLength())

        // Confirm default verifier rejects a signature produced by an unrelated ephemeral key.
        val patchBytes = createPatchPayload()
        val (manifestBytes, untrustedSig) = createSignedManifest(patchBytes)
        val installer = buildInstaller(
            bytesMap = mapOf(manifestUrl to manifestBytes, sigUrl to untrustedSig),
            fileBytesMap = emptyMap(),
            sigVerifier = defaultVerifier
        )
        val result = installer.downloadAndApplyRecoveryPatchesFromManifestUrl(manifestUrl)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is SecurityException)
        assertExistingRecordsIntact(expectedMalikCount = 0)
    }
}
