package com.sadaqahapps.hadithlibrary

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahBundleBook
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahBundleChapter
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahBundleCollection
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahBundleCounts
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahBundleHadith
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahBundleInstaller
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahBundlePayload
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahRecoveryManifest
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahRecoveryPatchEntry
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahRecoverySignatureVerifier
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahRecoveryUpdateScheduler
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahRecoveryUpdateWorker
import com.sadaqahapps.hadithlibrary.data.local.HadithDatabase
import com.sadaqahapps.hadithlibrary.data.local.entity.CollectionEntity
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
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
class SunnahRecoveryUpdateWorkerTest {
    private lateinit var context: Context
    private lateinit var db: HadithDatabase
    private lateinit var workManager: WorkManager
    private lateinit var keyPair: KeyPair
    private lateinit var verifier: SunnahRecoverySignatureVerifier
    private var malikId: Long = 0L

    private val json = Json { encodeDefaults = true }
    private val manifestUrl = SunnahRecoveryUpdateWorker.RECOVERY_MANIFEST_URL
    private val sigUrl = manifestUrl.substringBeforeLast('/') + "/manifest.json.sig"
    private val patchFileName = "recovery_malik_2027.01.02.json.gzbin"
    private val patchUrl = manifestUrl.substringBeforeLast('/') + "/$patchFileName"

    @Before
    fun setUp() = runTest {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("sunnah_bundle_installer", Context.MODE_PRIVATE)
            .edit().clear().commit()

        val config = Configuration.Builder()
            .setExecutor(SynchronousExecutor())
            .setTaskExecutor(SynchronousExecutor())
            .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, config)
        workManager = WorkManager.getInstance(context)

        db = Room.inMemoryDatabaseBuilder(context, HadithDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        keyPair = KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp256r1"))
        }.generateKeyPair()
        val spkiB64 = Base64.getEncoder().encodeToString(keyPair.public.encoded)
        verifier = SunnahRecoverySignatureVerifier(spkiB64)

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

    private fun createPatchBytes(): ByteArray {
        val payload = SunnahBundlePayload(
            format = "sunnah_bundle",
            schemaVersion = 1,
            source = "sunnah.com",
            sourceVersion = "2027.01.02-recovery",
            collections = listOf(
                SunnahBundleCollection(
                    slug = "malik",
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
                                    rawArabicBody = "<p>أخر الصلاة يوما</p>",
                                    rawEnglishBody = "<p>Delayed the prayer one day.</p>",
                                    sortOrder = 0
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
        shaOverride: String? = null,
        schemaVersion: Int = 1
    ): Pair<ByteArray, ByteArray> {
        val manifest = SunnahRecoveryManifest(
            schemaVersion = schemaVersion,
            source = "sunnah.com",
            patches = listOf(
                SunnahRecoveryPatchEntry(
                    patchId = "malik-2027.01.02",
                    targetCollection = "malik",
                    sourceVersion = "2027.01.02-recovery",
                    generatedAtUtc = "2027-01-02T00:00:00Z",
                    bundleFile = patchFileName,
                    bundleSha256 = shaOverride ?: sha256Hex(patchBytes),
                    bundleSizeBytes = patchBytes.size.toLong(),
                    counts = SunnahBundleCounts(collections = 1, books = 1, chapters = 1, hadiths = 1)
                )
            )
        )
        val manifestBytes = json.encodeToString(manifest).toByteArray(Charsets.UTF_8)
        return manifestBytes to signBytes(manifestBytes)
    }

    private fun buildWorker(installer: SunnahBundleInstaller): SunnahRecoveryUpdateWorker {
        val factory = object : WorkerFactory() {
            override fun createWorker(
                appContext: Context,
                workerClassName: String,
                workerParameters: WorkerParameters
            ): ListenableWorker = object : SunnahRecoveryUpdateWorker(appContext, workerParameters) {
                override fun resolveInstaller(): SunnahBundleInstaller = installer
            }
        }
        return TestListenableWorkerBuilder<SunnahRecoveryUpdateWorker>(context)
            .setWorkerFactory(factory)
            .build()
    }

    @Test
    fun configuredManifestUrl_passesTrustedUrlValidation() {
        val validated = SunnahBundleInstaller.validateTrustedRecoveryManifestUrl(manifestUrl)
        assertEquals(
            "https://github.com/SadaqahApps/Hadith-Library-and-Study/releases/download/sunnah-recovery-latest/manifest.json",
            validated
        )
    }

    @Test
    fun scheduler_enqueuesUniqueDailyAndStartupConnectedJobs_withoutDuplicates() {
        SunnahRecoveryUpdateScheduler.schedule(workManager)
        val periodicFirst = workManager
            .getWorkInfosForUniqueWork(SunnahRecoveryUpdateScheduler.UNIQUE_PERIODIC_WORK_NAME)
            .get()
        val startupFirst = workManager
            .getWorkInfosForUniqueWork(SunnahRecoveryUpdateScheduler.UNIQUE_STARTUP_WORK_NAME)
            .get()

        assertEquals(1, periodicFirst.size)
        assertEquals(WorkInfo.State.ENQUEUED, periodicFirst.single().state)
        assertEquals(NetworkType.CONNECTED, periodicFirst.single().constraints.requiredNetworkType)
        assertEquals(
            24L * 60L * 60L * 1000L,
            periodicFirst.single().periodicityInfo?.repeatIntervalMillis
        )

        assertEquals(1, startupFirst.size)
        assertEquals(WorkInfo.State.ENQUEUED, startupFirst.single().state)
        assertEquals(NetworkType.CONNECTED, startupFirst.single().constraints.requiredNetworkType)

        // Repeated calls on subsequent launches must KEEP existing jobs without creating duplicates.
        SunnahRecoveryUpdateScheduler.schedule(workManager)
        val periodicSecond = workManager
            .getWorkInfosForUniqueWork(SunnahRecoveryUpdateScheduler.UNIQUE_PERIODIC_WORK_NAME)
            .get()
        val startupSecond = workManager
            .getWorkInfosForUniqueWork(SunnahRecoveryUpdateScheduler.UNIQUE_STARTUP_WORK_NAME)
            .get()

        assertEquals(1, periodicSecond.size)
        assertEquals(periodicFirst.single().id, periodicSecond.single().id)
        assertEquals(1, startupSecond.size)
        assertEquals(startupFirst.single().id, startupSecond.single().id)
    }

    @Test
    fun worker_succeedsOnValidSignedPatch_andSkipsDuplicateOnSubsequentRun() = runTest {
        val patchBytes = createPatchBytes()
        val (manifestBytes, sigBytes) = createSignedManifest(patchBytes)
        var downloadCalls = 0
        val installer = SunnahBundleInstaller(
            context = context,
            database = db,
            fetchBytes = { url ->
                when (url) {
                    manifestUrl -> manifestBytes
                    sigUrl -> sigBytes
                    else -> throw IOException("Unexpected URL: $url")
                }
            },
            downloadToFile = { url, target, _ ->
                assertEquals(patchUrl, url)
                downloadCalls++
                target.writeBytes(patchBytes)
            },
            recoverySignatureVerifier = verifier
        )

        val firstResult = buildWorker(installer).doWork()
        assertEquals(ListenableWorker.Result.success(), firstResult)
        assertEquals(1, downloadCalls)
        assertEquals(1, db.hadithDao().getHadithsForCollectionSnapshot(malikId).size)

        // Second run succeeds without re-downloading or duplicating records.
        val secondResult = buildWorker(installer).doWork()
        assertEquals(ListenableWorker.Result.success(), secondResult)
        assertEquals(1, downloadCalls)
        assertEquals(1, db.hadithDao().getHadithsForCollectionSnapshot(malikId).size)
    }

    @Test
    fun worker_retriesTransientNetworkAndHttp5xxFailures() = runTest {
        val ioInstaller = SunnahBundleInstaller(
            context = context,
            database = db,
            fetchBytes = { throw IOException("Network unreachable") },
            recoverySignatureVerifier = verifier
        )
        assertEquals(ListenableWorker.Result.retry(), buildWorker(ioInstaller).doWork())

        val http503Installer = SunnahBundleInstaller(
            context = context,
            database = db,
            fetchBytes = { throw IllegalStateException("HTTP 503 while fetching recovery metadata.") },
            recoverySignatureVerifier = verifier
        )
        assertEquals(ListenableWorker.Result.retry(), buildWorker(http503Installer).doWork())

        val http429Installer = SunnahBundleInstaller(
            context = context,
            database = db,
            fetchBytes = { throw IllegalStateException("HTTP 429 while fetching recovery metadata.") },
            recoverySignatureVerifier = verifier
        )
        assertEquals(ListenableWorker.Result.retry(), buildWorker(http429Installer).doWork())
        assertEquals(0, db.hadithDao().getHadithsForCollectionSnapshot(malikId).size)
    }

    @Test
    fun worker_doesNotRetryPermanentSignatureChecksumOrInvalidManifestFailures() = runTest {
        val patchBytes = createPatchBytes()

        // 1. Invalid signature (wrong key)
        val (validManifest, validSig) = createSignedManifest(patchBytes)
        val otherPair = KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp256r1"))
        }.generateKeyPair()
        val badSigInstaller = SunnahBundleInstaller(
            context = context,
            database = db,
            fetchBytes = { url -> if (url == manifestUrl) validManifest else signBytes(validManifest, otherPair) },
            recoverySignatureVerifier = verifier
        )
        assertEquals(ListenableWorker.Result.failure(), buildWorker(badSigInstaller).doWork())

        // 2. Checksum mismatch
        val (badShaManifest, badShaSig) = createSignedManifest(patchBytes, shaOverride = "0".repeat(64))
        val badShaInstaller = SunnahBundleInstaller(
            context = context,
            database = db,
            fetchBytes = { url -> if (url == manifestUrl) badShaManifest else badShaSig },
            downloadToFile = { _, target, _ -> target.writeBytes(patchBytes) },
            recoverySignatureVerifier = verifier
        )
        assertEquals(ListenableWorker.Result.failure(), buildWorker(badShaInstaller).doWork())

        // 3. Invalid manifest schemaVersion
        val (badSchemaManifest, badSchemaSig) = createSignedManifest(patchBytes, schemaVersion = 99)
        val badSchemaInstaller = SunnahBundleInstaller(
            context = context,
            database = db,
            fetchBytes = { url -> if (url == manifestUrl) badSchemaManifest else badSchemaSig },
            recoverySignatureVerifier = verifier
        )
        assertEquals(ListenableWorker.Result.failure(), buildWorker(badSchemaInstaller).doWork())

        // 4. Malformed JSON manifest
        val malformed = "{not valid json".toByteArray(Charsets.UTF_8)
        val malformedSig = signBytes(malformed)
        val malformedInstaller = SunnahBundleInstaller(
            context = context,
            database = db,
            fetchBytes = { url -> if (url == manifestUrl) malformed else malformedSig },
            recoverySignatureVerifier = verifier
        )
        assertEquals(ListenableWorker.Result.failure(), buildWorker(malformedInstaller).doWork())

        assertEquals(0, db.hadithDao().getHadithsForCollectionSnapshot(malikId).size)
        // Sanity check that the valid fixture wasn't accidentally altered.
        assertTrue(validSig.isNotEmpty())
    }

    @Test
    fun worker_treatsUnpublishedManifest404AsSuccessNoOp_butFailsOnMissingSignature404() = runTest {
        val noManifestInstaller = SunnahBundleInstaller(
            context = context,
            database = db,
            fetchBytes = { throw IllegalStateException("HTTP 404 while fetching recovery metadata.") },
            recoverySignatureVerifier = verifier
        )
        assertEquals(ListenableWorker.Result.success(), buildWorker(noManifestInstaller).doWork())
        assertEquals(0, db.hadithDao().getHadithsForCollectionSnapshot(malikId).size)

        // When manifest.json exists but manifest.json.sig is 404, must fail closed without retrying.
        val (validManifest, _) = createSignedManifest(createPatchBytes())
        val missingSigInstaller = SunnahBundleInstaller(
            context = context,
            database = db,
            fetchBytes = { url ->
                if (url == manifestUrl) validManifest
                else throw IllegalStateException("HTTP 404 while fetching recovery metadata.")
            },
            recoverySignatureVerifier = verifier
        )
        assertEquals(ListenableWorker.Result.failure(), buildWorker(missingSigInstaller).doWork())
        assertEquals(0, db.hadithDao().getHadithsForCollectionSnapshot(malikId).size)
    }
}
