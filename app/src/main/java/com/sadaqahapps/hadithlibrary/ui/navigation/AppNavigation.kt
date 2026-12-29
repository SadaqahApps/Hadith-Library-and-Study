package com.sadaqahapps.hadithlibrary.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.sadaqahapps.hadithlibrary.data.importexport.HadithDatasetImporter
import com.sadaqahapps.hadithlibrary.data.local.entity.UserPreferencesEntity
import com.sadaqahapps.hadithlibrary.data.local.model.LibraryProgressStats
import com.sadaqahapps.hadithlibrary.data.repository.HadithRepository
import com.sadaqahapps.hadithlibrary.ui.components.SadaqahBottomNavBar
import com.sadaqahapps.hadithlibrary.ui.components.TopLevelTab
import com.sadaqahapps.hadithlibrary.ui.screens.collections.BookChaptersAndHadithsScreen
import com.sadaqahapps.hadithlibrary.ui.screens.collections.CollectionDetailScreen
import com.sadaqahapps.hadithlibrary.ui.screens.collections.CollectionsScreen
import com.sadaqahapps.hadithlibrary.ui.screens.home.HomeScreen
import com.sadaqahapps.hadithlibrary.ui.screens.progress.MoreScreen
import com.sadaqahapps.hadithlibrary.ui.screens.progress.ProgressScreen
import com.sadaqahapps.hadithlibrary.ui.screens.reader.HadithDetailScreen
import com.sadaqahapps.hadithlibrary.ui.screens.search.SearchScreen
import com.sadaqahapps.hadithlibrary.ui.screens.settings.AboutSadaqahAppsScreen
import com.sadaqahapps.hadithlibrary.ui.screens.settings.SettingsScreen
import com.sadaqahapps.hadithlibrary.ui.screens.study.BookmarksAndNotesScreen
import com.sadaqahapps.hadithlibrary.ui.screens.study.FoldersScreen
import com.sadaqahapps.hadithlibrary.ui.screens.study.MemorisationScreen
import com.sadaqahapps.hadithlibrary.ui.screens.study.QuizScreen
import java.net.URLDecoder
import java.net.URLEncoder

object AppRoutes {
    const val HOME = "home"
    const val COLLECTIONS = "collections"
    const val FOLDERS = "folders"
    const val PROGRESS = "progress"
    const val MORE = "more"
    const val BOOKMARKS = "bookmarks"
    const val QUIZ = "quiz"
    const val SETTINGS = "settings"
    const val ABOUT = "about"

    const val SEARCH = "search?query={query}&advanced={advanced}"
    fun search(query: String = "", advanced: Boolean = false): String {
        val encoded = URLEncoder.encode(query, "UTF-8")
        return "search?query=$encoded&advanced=$advanced"
    }

    const val COLLECTION_DETAIL = "collection/{collectionId}"
    fun collectionDetail(collectionId: Long): String = "collection/$collectionId"

    const val BOOK_CHAPTERS = "book/{bookId}"
    fun bookChapters(bookId: Long): String = "book/$bookId"

    const val HADITH_DETAIL = "hadith/{hadithId}"
    fun hadithDetail(hadithId: Long): String = "hadith/$hadithId"

    const val MEMORISE = "memorise?hadithId={hadithId}"
    fun memorise(hadithId: Long? = null): String =
        if (hadithId != null) "memorise?hadithId=$hadithId" else "memorise?hadithId=-1"
}

@Composable
fun HadithLibraryNavHost(
    repository: HadithRepository,
    importer: HadithDatasetImporter,
    preferences: UserPreferencesEntity
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    val collections by repository.observeCollections().collectAsState(initial = emptyList())
    val progressStats by repository.observeLibraryProgressStats().collectAsState(initial = LibraryProgressStats())

    var homeSearchQuery by remember { mutableStateOf("") }
    var dailyHadithId by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(progressStats.totalHadithsInstalled) {
        dailyHadithId = repository.getHadithOfTheDayId()
    }

    val dailyHadithFlow = remember(dailyHadithId) {
        dailyHadithId?.let { repository.observeHadith(it) }
    }
    val hadithOfTheDay = dailyHadithFlow?.collectAsState(initial = null)?.value

    val topLevelRoutes = setOf(
        AppRoutes.HOME,
        AppRoutes.COLLECTIONS,
        AppRoutes.FOLDERS,
        AppRoutes.PROGRESS,
        AppRoutes.MORE
    )

    val selectedTab = when (currentRoute) {
        AppRoutes.HOME -> TopLevelTab.HOME
        AppRoutes.COLLECTIONS -> TopLevelTab.COLLECTIONS
        AppRoutes.FOLDERS -> TopLevelTab.FOLDERS
        AppRoutes.PROGRESS -> TopLevelTab.PROGRESS
        AppRoutes.MORE -> TopLevelTab.MORE
        else -> TopLevelTab.HOME
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (currentRoute in topLevelRoutes) {
                SadaqahBottomNavBar(
                    selectedTab = selectedTab,
                    onTabSelected = { tab ->
                        val target = when (tab) {
                            TopLevelTab.HOME -> AppRoutes.HOME
                            TopLevelTab.COLLECTIONS -> AppRoutes.COLLECTIONS
                            TopLevelTab.FOLDERS -> AppRoutes.FOLDERS
                            TopLevelTab.PROGRESS -> AppRoutes.PROGRESS
                            TopLevelTab.MORE -> AppRoutes.MORE
                        }
                        navController.navigate(target) {
                            popUpTo(AppRoutes.HOME) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPadding.calculateBottomPadding())
        ) {
            NavHost(
                navController = navController,
                startDestination = AppRoutes.HOME
            ) {
                composable(AppRoutes.HOME) {
                    HomeScreen(
                        searchQuery = homeSearchQuery,
                        onSearchQueryChange = { homeSearchQuery = it },
                        onSearchSubmit = {
                            navController.navigate(AppRoutes.search(homeSearchQuery, advanced = false))
                        },
                        onAdvancedFilterClick = {
                            navController.navigate(AppRoutes.search(homeSearchQuery, advanced = true))
                        },
                        onSettingsClick = { navController.navigate(AppRoutes.SETTINGS) },
                        hadithOfTheDay = hadithOfTheDay,
                        collections = collections,
                        progressStats = progressStats,
                        preferences = preferences,
                        onReadHadithClick = { id -> navController.navigate(AppRoutes.hadithDetail(id)) },
                        onSeeAllCollectionsClick = { navController.navigate(AppRoutes.COLLECTIONS) },
                        onCollectionClick = { id -> navController.navigate(AppRoutes.collectionDetail(id)) },
                        onImportDatasetClick = { navController.navigate(AppRoutes.COLLECTIONS) },
                        onBookmarksClick = { navController.navigate(AppRoutes.BOOKMARKS) },
                        onFoldersClick = { navController.navigate(AppRoutes.FOLDERS) },
                        onMemoriseClick = { navController.navigate(AppRoutes.memorise(dailyHadithId)) },
                        onQuizClick = { navController.navigate(AppRoutes.QUIZ) },
                        onProgressDetailClick = { navController.navigate(AppRoutes.PROGRESS) }
                    )
                }

                composable(AppRoutes.COLLECTIONS) {
                    CollectionsScreen(
                        collections = collections,
                        importer = importer,
                        repository = repository,
                        onCollectionClick = { id -> navController.navigate(AppRoutes.collectionDetail(id)) }
                    )
                }

                composable(AppRoutes.FOLDERS) {
                    FoldersScreen(
                        repository = repository,
                        onHadithClick = { id -> navController.navigate(AppRoutes.hadithDetail(id)) }
                    )
                }

                composable(AppRoutes.PROGRESS) {
                    ProgressScreen(
                        stats = progressStats,
                        repository = repository
                    )
                }

                composable(AppRoutes.MORE) {
                    MoreScreen(
                        onBookmarksClick = { navController.navigate(AppRoutes.BOOKMARKS) },
                        onMemoriseClick = { navController.navigate(AppRoutes.memorise()) },
                        onQuizClick = { navController.navigate(AppRoutes.QUIZ) },
                        onAdvancedSearchClick = { navController.navigate(AppRoutes.search("", advanced = true)) },
                        onCollectionsClick = { navController.navigate(AppRoutes.COLLECTIONS) },
                        onSettingsClick = { navController.navigate(AppRoutes.SETTINGS) },
                        onAboutClick = { navController.navigate(AppRoutes.ABOUT) }
                    )
                }

                composable(
                    route = AppRoutes.SEARCH,
                    arguments = listOf(
                        navArgument("query") { type = NavType.StringType; defaultValue = "" },
                        navArgument("advanced") { type = NavType.BoolType; defaultValue = false }
                    )
                ) { entry ->
                    val rawEncoded = entry.arguments?.getString("query").orEmpty()
                    val decoded = runCatching { URLDecoder.decode(rawEncoded, "UTF-8") }.getOrDefault(rawEncoded)
                    val advanced = entry.arguments?.getBoolean("advanced") ?: false
                    SearchScreen(
                        initialQuery = decoded,
                        openAdvancedInitially = advanced,
                        collections = collections,
                        repository = repository,
                        onBackClick = { navController.popBackStack() },
                        onHadithClick = { id -> navController.navigate(AppRoutes.hadithDetail(id)) }
                    )
                }

                composable(
                    route = AppRoutes.COLLECTION_DETAIL,
                    arguments = listOf(navArgument("collectionId") { type = NavType.LongType })
                ) { entry ->
                    val collectionId = entry.arguments?.getLong("collectionId") ?: return@composable
                    CollectionDetailScreen(
                        collectionId = collectionId,
                        repository = repository,
                        onBackClick = { navController.popBackStack() },
                        onBookClick = { bookId -> navController.navigate(AppRoutes.bookChapters(bookId)) }
                    )
                }

                composable(
                    route = AppRoutes.BOOK_CHAPTERS,
                    arguments = listOf(navArgument("bookId") { type = NavType.LongType })
                ) { entry ->
                    val bookId = entry.arguments?.getLong("bookId") ?: return@composable
                    BookChaptersAndHadithsScreen(
                        bookId = bookId,
                        repository = repository,
                        onBackClick = { navController.popBackStack() },
                        onHadithClick = { id -> navController.navigate(AppRoutes.hadithDetail(id)) }
                    )
                }

                composable(
                    route = AppRoutes.HADITH_DETAIL,
                    arguments = listOf(navArgument("hadithId") { type = NavType.LongType })
                ) { entry ->
                    val hadithId = entry.arguments?.getLong("hadithId") ?: return@composable
                    HadithDetailScreen(
                        hadithId = hadithId,
                        repository = repository,
                        preferences = preferences,
                        onBackClick = { navController.popBackStack() },
                        onMemoriseClick = { id -> navController.navigate(AppRoutes.memorise(id)) }
                    )
                }

                composable(AppRoutes.BOOKMARKS) {
                    BookmarksAndNotesScreen(
                        repository = repository,
                        onBackClick = { navController.popBackStack() },
                        onHadithClick = { id -> navController.navigate(AppRoutes.hadithDetail(id)) }
                    )
                }

                composable(
                    route = AppRoutes.MEMORISE,
                    arguments = listOf(navArgument("hadithId") { type = NavType.LongType; defaultValue = -1L })
                ) { entry ->
                    val idArg = entry.arguments?.getLong("hadithId") ?: -1L
                    MemorisationScreen(
                        initialHadithId = idArg.takeIf { it > 0L },
                        repository = repository,
                        onBackClick = { navController.popBackStack() },
                        onPickFromBookmarksClick = { navController.navigate(AppRoutes.BOOKMARKS) }
                    )
                }

                composable(AppRoutes.QUIZ) {
                    QuizScreen(
                        collections = collections,
                        repository = repository,
                        onBackClick = { navController.popBackStack() }
                    )
                }

                composable(AppRoutes.SETTINGS) {
                    SettingsScreen(
                        preferences = preferences,
                        repository = repository,
                        onBackClick = { navController.popBackStack() },
                        onManageDatasetsClick = { navController.navigate(AppRoutes.COLLECTIONS) },
                        onAboutClick = { navController.navigate(AppRoutes.ABOUT) }
                    )
                }

                composable(AppRoutes.ABOUT) {
                    AboutSadaqahAppsScreen(
                        collections = collections,
                        onBackClick = { navController.popBackStack() }
                    )
                }
            }
        }
    }
}
