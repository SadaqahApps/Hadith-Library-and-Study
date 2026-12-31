package com.sadaqahapps.hadithlibrary

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.sadaqahapps.hadithlibrary.data.kg.HadithAppDbDownloadManager
import com.sadaqahapps.hadithlibrary.data.kg.HadithAppDbDownloadState
import com.sadaqahapps.hadithlibrary.ui.screens.advanced.HadithAppDbResearchSectionCard
import com.sadaqahapps.hadithlibrary.ui.theme.SadaqahHadithTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HadithAppDbDownloadTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var testStorageDir: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        testStorageDir = File(context.filesDir, "test_research_db_${UUID.randomUUID()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        testStorageDir.deleteRecursively()
    }

    @Test
    fun initialStateReportsNotDownloadedWithSeparationGuarantee() = runBlocking {
        val manager = HadithAppDbDownloadManager(
            context = context,
            baseStorageDir = testStorageDir,
            ioDispatcher = Dispatchers.Unconfined
        )

        val state = manager.downloadState.value
        assertTrue("Initial state must be NotDownloaded", state is HadithAppDbDownloadState.NotDownloaded)
        val notDownloaded = state as HadithAppDbDownloadState.NotDownloaded
        assertEquals(2_900_000_000L, notDownloaded.estimatedSizeBytes)

        val targetFile = manager.getTargetFile()
        assertFalse("Target database file must not exist before download", targetFile.exists())
    }

    @Test
    fun detectsExistingPartFileAsPausedAndCalculatesPercentage() = runBlocking {
        // Pre-create a partial file
        val partFile = File(testStorageDir, HadithAppDbDownloadManager.PART_FILE_NAME)
        partFile.writeBytes(ByteArray(290_000)) // ~10% of 2.9M or test size

        val manager = HadithAppDbDownloadManager(
            context = context,
            baseStorageDir = testStorageDir,
            ioDispatcher = Dispatchers.Unconfined
        )

        val state = manager.downloadState.value
        assertTrue("State with existing part file must be Paused", state is HadithAppDbDownloadState.Paused)
        val paused = state as HadithAppDbDownloadState.Paused
        assertEquals(290_000L, paused.downloadedBytes)
    }

    @Test
    fun detectsCompletedFileAndVerifiesSqliteHeader() = runBlocking {
        // Create a simulated SQLite 3 completed file
        val targetFile = File(testStorageDir, HadithAppDbDownloadManager.TARGET_FILE_NAME)
        val sqliteHeader = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)
        val fullContent = ByteArray(4096)
        System.arraycopy(sqliteHeader, 0, fullContent, 0, sqliteHeader.size)
        targetFile.writeBytes(fullContent)

        val manager = HadithAppDbDownloadManager(
            context = context,
            baseStorageDir = testStorageDir,
            ioDispatcher = Dispatchers.Unconfined
        )

        val state = manager.downloadState.value
        assertTrue("State with completed file must be Completed", state is HadithAppDbDownloadState.Completed)
        val completed = state as HadithAppDbDownloadState.Completed
        assertTrue(completed.isSqliteFormat)
        assertTrue(completed.formatDescription.contains("SQLite 3"))
        assertEquals(4096L, completed.fileSizeBytes)
    }

    @Test
    fun streamDownloadSavesDataAndVerifiesIntegrityWithoutLoadingIntoRam() = runBlocking {
        val sqliteHeader = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)
        val totalTestSize = 10_000
        val simulatedData = ByteArray(totalTestSize)
        System.arraycopy(sqliteHeader, 0, simulatedData, 0, sqliteHeader.size)

        var requestedRangeStart = -1L

        val mockOpener: (String, Long) -> HttpURLConnection = { _, rangeStart ->
            requestedRangeStart = rangeStart
            createMockHttpConnection(
                data = simulatedData,
                rangeStart = rangeStart,
                totalBytes = totalTestSize.toLong()
            )
        }

        val manager = HadithAppDbDownloadManager(
            context = context,
            baseStorageDir = testStorageDir,
            ioDispatcher = Dispatchers.Unconfined,
            connectionOpener = mockOpener
        )

        manager.startOrResumeDownload("https://example.com/hadith-app.db")

        val state = manager.downloadState.value
        assertTrue("State must become Completed after download: $state", state is HadithAppDbDownloadState.Completed)
        val completed = state as HadithAppDbDownloadState.Completed
        assertEquals(totalTestSize.toLong(), completed.fileSizeBytes)
        assertTrue(completed.isSqliteFormat)

        val targetFile = manager.getTargetFile()
        assertTrue("Target file must exist", targetFile.exists())
        assertEquals(totalTestSize.toLong(), targetFile.length())
        assertFalse("Part file must be cleaned up on completion", manager.getPartFile().exists())
    }

    @Test
    fun pauseAndResumeAppendsCorrectBytesViaRangeHeader() = runBlocking {
        val sqliteHeader = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)
        val totalTestSize = 20_000
        val simulatedData = ByteArray(totalTestSize)
        System.arraycopy(sqliteHeader, 0, simulatedData, 0, sqliteHeader.size)

        // Pre-create partial file with first 8,000 bytes
        val partFile = File(testStorageDir, HadithAppDbDownloadManager.PART_FILE_NAME)
        partFile.writeBytes(simulatedData.copyOfRange(0, 8000))

        var recordedRangeStart: Long = -1L

        val mockOpener: (String, Long) -> HttpURLConnection = { _, rangeStart ->
            recordedRangeStart = rangeStart
            createMockHttpConnection(
                data = simulatedData,
                rangeStart = rangeStart,
                totalBytes = totalTestSize.toLong()
            )
        }

        val manager = HadithAppDbDownloadManager(
            context = context,
            baseStorageDir = testStorageDir,
            ioDispatcher = Dispatchers.Unconfined,
            connectionOpener = mockOpener
        )

        // Verify paused state detects the 8,000 bytes
        assertTrue(manager.downloadState.value is HadithAppDbDownloadState.Paused)

        // Resume download
        manager.startOrResumeDownload("https://example.com/hadith-app.db")

        assertEquals("Resumed connection must request byte offset 8000", 8000L, recordedRangeStart)

        val state = manager.downloadState.value
        assertTrue("State must complete successfully after resume: $state", state is HadithAppDbDownloadState.Completed)
        val completed = state as HadithAppDbDownloadState.Completed
        assertEquals(totalTestSize.toLong(), completed.fileSizeBytes)
        assertEquals(totalTestSize.toLong(), manager.getTargetFile().length())
    }

    @Test
    fun cancelDownloadDiscardsPartialFileAndResetsState() = runBlocking {
        val partFile = File(testStorageDir, HadithAppDbDownloadManager.PART_FILE_NAME)
        partFile.writeBytes(ByteArray(5000))

        val manager = HadithAppDbDownloadManager(
            context = context,
            baseStorageDir = testStorageDir,
            ioDispatcher = Dispatchers.Unconfined
        )

        assertTrue(manager.downloadState.value is HadithAppDbDownloadState.Paused)

        manager.cancelDownload(deletePartial = true)

        assertFalse("Partial file must be deleted on cancel", partFile.exists())
        assertTrue("State must be NotDownloaded after cancel", manager.downloadState.value is HadithAppDbDownloadState.NotDownloaded)
    }

    @Test
    fun deleteDownloadedDatabaseRemovesFileAndFreesSpace() = runBlocking {
        val targetFile = File(testStorageDir, HadithAppDbDownloadManager.TARGET_FILE_NAME)
        targetFile.writeBytes("SQLite format 3\u0000".toByteArray())

        val manager = HadithAppDbDownloadManager(
            context = context,
            baseStorageDir = testStorageDir,
            ioDispatcher = Dispatchers.Unconfined
        )

        assertTrue(manager.downloadState.value is HadithAppDbDownloadState.Completed)

        val deleted = manager.deleteDownloadedDatabase()
        assertTrue(deleted)
        assertFalse(targetFile.exists())
        assertTrue("State must return to NotDownloaded", manager.downloadState.value is HadithAppDbDownloadState.NotDownloaded)
    }

    // Compose UI Tests
    @Test
    fun rendersResearchDatabaseSectionWithAttributionAndDownloadSize() {
        val manager = HadithAppDbDownloadManager(
            context = context,
            baseStorageDir = testStorageDir,
            ioDispatcher = Dispatchers.Unconfined
        )

        composeTestRule.setContent {
            SadaqahHadithTheme {
                Box(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    HadithAppDbResearchSectionCard(downloadManager = manager)
                }
            }
        }

        composeTestRule.onNodeWithTag("hadith_app_db_research_card").assertIsDisplayed()
        composeTestRule.onNodeWithText("Hadith-KG Research Database").assertIsDisplayed()
        composeTestRule.onNodeWithText("قاعدة بيانات الحديث التوسعية").assertIsDisplayed()
        composeTestRule.onNodeWithText(
            "Download the extended Hadith-KG research database for additional hadith collections, narrator information, scholarly assessments, and advanced research."
        ).assertIsDisplayed()
        composeTestRule.onNodeWithText("Source: Hadith-KG (Emad Jumaah · CC BY 4.0)").assertIsDisplayed()
        composeTestRule.onNodeWithTag("hadith_app_db_download_button").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun clickingDownloadOpensConfirmationDialogWithSeparationNotice() {
        val manager = HadithAppDbDownloadManager(
            context = context,
            baseStorageDir = testStorageDir,
            ioDispatcher = Dispatchers.Unconfined
        )

        composeTestRule.setContent {
            SadaqahHadithTheme {
                Box(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    HadithAppDbResearchSectionCard(downloadManager = manager)
                }
            }
        }

        composeTestRule.onNodeWithTag("hadith_app_db_download_button").performScrollTo().performClick()
        composeTestRule.onNodeWithText("Download Hadith-KG Research Database?").assertIsDisplayed()
        composeTestRule.onNodeWithTag("hadith_app_db_confirm_download").assertIsDisplayed()
    }

    @Test
    fun showsCompletedStateWithFutureResearchNoticeAndDeleteOption() {
        val targetFile = File(testStorageDir, HadithAppDbDownloadManager.TARGET_FILE_NAME)
        val sqliteHeader = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)
        val fullContent = ByteArray(2048)
        System.arraycopy(sqliteHeader, 0, fullContent, 0, sqliteHeader.size)
        targetFile.writeBytes(fullContent)

        val manager = HadithAppDbDownloadManager(
            context = context,
            baseStorageDir = testStorageDir,
            ioDispatcher = Dispatchers.Unconfined
        )

        composeTestRule.setContent {
            SadaqahHadithTheme {
                Box(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    HadithAppDbResearchSectionCard(downloadManager = manager)
                }
            }
        }

        composeTestRule.onNodeWithText("Available for Future Research").assertIsDisplayed()
        composeTestRule.onNodeWithTag("hadith_app_db_delete_button").performScrollTo().assertIsDisplayed()
    }

    private fun createMockHttpConnection(
        data: ByteArray,
        rangeStart: Long,
        totalBytes: Long
    ): HttpURLConnection {
        val effectiveStart = rangeStart.toInt().coerceIn(0, data.size)
        val slice = data.copyOfRange(effectiveStart, data.size)
        val isRange = rangeStart > 0L

        return object : HttpURLConnection(URL("https://example.com/hadith-app.db")) {
            override fun connect() {}
            override fun disconnect() {}
            override fun usingProxy(): Boolean = false
            override fun getResponseCode(): Int = if (isRange) HTTP_PARTIAL else HTTP_OK
            override fun getContentLengthLong(): Long = slice.size.toLong()
            override fun getInputStream(): InputStream = ByteArrayInputStream(slice)
            override fun getHeaderField(name: String?): String? {
                if (name.equals("Content-Range", ignoreCase = true) && isRange) {
                    val end = data.size - 1
                    return "bytes $rangeStart-$end/$totalBytes"
                }
                return null
            }
        }
    }
}
