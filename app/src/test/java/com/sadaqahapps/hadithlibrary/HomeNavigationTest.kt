package com.sadaqahapps.hadithlibrary

import android.content.Context
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.sadaqahapps.hadithlibrary.data.importexport.HadithDatasetImporter
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahBundleBook
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahBundleChapter
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahBundleCollection
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahBundleHadith
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahBundlePayload
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahRefreshImporter
import com.sadaqahapps.hadithlibrary.data.kg.HadithKgImporter
import com.sadaqahapps.hadithlibrary.data.local.HadithDatabase
import com.sadaqahapps.hadithlibrary.data.local.entity.UserPreferencesEntity
import com.sadaqahapps.hadithlibrary.data.local.rijal.RijalDatabase
import com.sadaqahapps.hadithlibrary.data.local.rijal.repository.RawiLookupResult
import com.sadaqahapps.hadithlibrary.data.local.rijal.repository.RijalSupplementRepository
import com.sadaqahapps.hadithlibrary.data.repository.AdvancedStudiesRepository
import com.sadaqahapps.hadithlibrary.data.repository.HadithRepository
import com.sadaqahapps.hadithlibrary.ui.navigation.HadithLibraryNavHost
import com.sadaqahapps.hadithlibrary.ui.theme.SadaqahHadithTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HomeNavigationTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: HadithDatabase
    private lateinit var rijalDb: RijalDatabase
    private val tempDbFiles = mutableListOf<File>()
    private var backDispatcher: OnBackPressedDispatcher? = null

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val name = "nav_test_${UUID.randomUUID()}.db"
        val dbFile = context.getDatabasePath(name)
        dbFile.parentFile?.mkdirs()
        tempDbFiles.add(dbFile)
        db = Room.databaseBuilder(context, HadithDatabase::class.java, name)
            .allowMainThreadQueries()
            .build()
        val rijalName = "nav_rijal_test_${UUID.randomUUID()}.db"
        val rijalFile = context.getDatabasePath(rijalName)
        tempDbFiles.add(rijalFile)
        rijalDb = Room.databaseBuilder(context, RijalDatabase::class.java, rijalName)
            .allowMainThreadQueries()
            .build()

        runBlocking {
            SunnahRefreshImporter(db).importBundle(
                SunnahBundlePayload(
                    format = "sunnah_bundle",
                    schemaVersion = 1,
                    source = "sunnah.com",
                    sourceVersion = "2027.01.01",
                    generatedAtUtc = "2027-01-01T00:00:00Z",
                    generatedAtEpochMs = 1_700_000_000_000L,
                    collections = listOf(
                        SunnahBundleCollection(
                            slug = "bukhari",
                            nameEnglish = "Sahih al-Bukhari",
                            nameArabic = "صحيح البخاري",
                            hasBooks = true,
                            hasChapters = true,
                            totalHadithCount = 1,
                            books = listOf(
                                SunnahBundleBook(
                                    bookNumber = "1",
                                    titleEnglish = "Revelation",
                                    sortOrder = 0,
                                    chapters = listOf(
                                        SunnahBundleChapter(
                                            sourceChapterId = "1.00",
                                            chapterNumberEnglish = "1",
                                            titleEnglish = "How Revelation Began",
                                            sortOrder = 0
                                        )
                                    ),
                                    hadiths = listOf(
                                        SunnahBundleHadith(
                                            hadithNumber = "1",
                                            sourceChapterId = "1.00",
                                            englishUrn = 10L,
                                            arabicUrn = 100010L,
                                            rawArabicBody = "<p>إنما الأعمال بالنيات</p>",
                                            rawEnglishBody = "<p>Actions are by intentions.</p>",
                                            sortOrder = 0
                                        )
                                    )
                                )
                            )
                        )
                    )
                )
            )
        }
    }

    @After
    fun tearDown() {
        db.close()
        rijalDb.close()
        tempDbFiles.forEach {
            it.delete()
            File("${it.path}-wal").delete()
            File("${it.path}-shm").delete()
        }
    }

    private fun setContent() {
        val repo = HadithRepository(db)
        val importer = HadithDatasetImporter(context, db)
        val advRepo = AdvancedStudiesRepository(
            database = db,
            rijalSupplementRepository = RijalSupplementRepository(
                rijalDao = rijalDb.rijalDao(),
                rawiLookup = { RawiLookupResult.NotFound("test") }
            )
        )
        val kgImporter = HadithKgImporter(context, db)
        composeTestRule.setContent {
            backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            SadaqahHadithTheme {
                HadithLibraryNavHost(
                    repository = repo,
                    importer = importer,
                    advancedRepository = advRepo,
                    hadithKgImporter = kgImporter,
                    preferences = UserPreferencesEntity(hasAcknowledgedScholarlyDisclaimer = true)
                )
            }
        }
        composeTestRule.waitForIdle()
    }

    private fun assertAtCleanHome() {
        val homeNodes = composeTestRule.onAllNodesWithTag("home_hadith_library_card").fetchSemanticsNodes()
        assertTrue("Expected Home screen to be visible", homeNodes.isNotEmpty())
        val collectionsVisible = composeTestRule.onAllNodesWithText("Hadith Collections").fetchSemanticsNodes().isNotEmpty()
        assertFalse("Expected Collections screen to no longer be visible", collectionsVisible)
        val dispatcher = backDispatcher
        assertNotNull(dispatcher)
        assertFalse(
            "Expected empty back stack above Home (no library screen remaining on Back)",
            dispatcher!!.hasEnabledCallbacks()
        )
    }

    @Test
    fun browseCollectionsFromHomeCard_returnsHomeAndClearsBackStack() {
        setContent()
        composeTestRule.onNodeWithTag("home_hadith_library_card")
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Hadith Collections").assertExists()

        composeTestRule.onNodeWithTag("bottom_nav_home").performClick()
        composeTestRule.waitForIdle()
        assertAtCleanHome()
    }

    @Test
    fun browseCollectionsFromSeeAll_returnsHomeAndClearsBackStack() {
        setContent()
        composeTestRule.onNodeWithTag("home_see_all_collections_button")
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Hadith Collections").assertExists()

        composeTestRule.onNodeWithTag("bottom_nav_home").performClick()
        composeTestRule.waitForIdle()
        assertAtCleanHome()
    }

    @Test
    fun browseCollectionsFromBottomTab_returnsHomeAndClearsBackStack() {
        setContent()
        composeTestRule.onNodeWithTag("bottom_nav_collections").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Hadith Collections").assertExists()

        composeTestRule.onNodeWithTag("bottom_nav_home").performClick()
        composeTestRule.waitForIdle()
        assertAtCleanHome()
    }

    @Test
    fun browseCollectionsFromMoreTab_returnsHomeAndClearsBackStack() {
        setContent()
        composeTestRule.onNodeWithTag("bottom_nav_more").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("more_collections_row")
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Hadith Collections").assertExists()

        composeTestRule.onNodeWithTag("bottom_nav_home").performClick()
        composeTestRule.waitForIdle()
        assertAtCleanHome()
    }

    @Test
    fun booksScreen_homeButtonReturnsHomeAndClearsBackStack() {
        setContent()
        composeTestRule.onNodeWithTag("bottom_nav_collections").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("collection_card_bukhari").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("book_card_1").assertExists()

        composeTestRule.onNodeWithTag("top_bar_home_button").performClick()
        composeTestRule.waitForIdle()
        assertAtCleanHome()
    }

    @Test
    fun chaptersAndHadithListScreen_homeButtonReturnsHomeAndClearsBackStack() {
        setContent()
        composeTestRule.onNodeWithTag("bottom_nav_collections").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("collection_card_bukhari").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("book_card_1").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("book_chapter_all_chip").assertExists()

        composeTestRule.onNodeWithTag("top_bar_home_button").performClick()
        composeTestRule.waitForIdle()
        assertAtCleanHome()
    }

    @Test
    fun hadithReaderScreen_homeButtonReturnsHomeAndResetsTabState() {
        setContent()
        composeTestRule.onNodeWithTag("bottom_nav_collections").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("collection_card_bukhari").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("book_card_1").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Hadith 1").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("hadith_bookmark_button").assertExists()

        composeTestRule.onNodeWithContentDescription("Home").performClick()
        composeTestRule.waitForIdle()
        assertAtCleanHome()

        // Re-opening Collections tab should start at Collections, not the stale Hadith Reader.
        composeTestRule.onNodeWithTag("bottom_nav_collections").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Hadith Collections").assertExists()
        composeTestRule.onNodeWithTag("bottom_nav_home").performClick()
        composeTestRule.waitForIdle()
        assertAtCleanHome()
    }

    @Test
    fun searchAndStudyScreens_homeButtonReturnsHomeAndClearsBackStack() {
        setContent()
        composeTestRule.onNodeWithTag("home_search_library_button")
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("search_query_input").assertExists()

        composeTestRule.onNodeWithTag("top_bar_home_button").performClick()
        composeTestRule.waitForIdle()
        assertAtCleanHome()

        composeTestRule.onNodeWithTag("study_tool_bookmarks")
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Bookmarks & Study Notes").assertExists()

        composeTestRule.onNodeWithTag("top_bar_home_button").performClick()
        composeTestRule.waitForIdle()
        assertAtCleanHome()
    }
}
