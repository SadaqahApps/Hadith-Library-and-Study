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
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.sadaqahapps.hadithlibrary.data.importexport.HadithDatasetImporter
import com.sadaqahapps.hadithlibrary.data.importexport.SunnahBundleInstaller
import com.sadaqahapps.hadithlibrary.data.kg.HadithAppDbDownloadManager
import com.sadaqahapps.hadithlibrary.data.kg.HadithKgImporter
import com.sadaqahapps.hadithlibrary.data.local.entity.UserPreferencesEntity
import com.sadaqahapps.hadithlibrary.data.local.model.LibraryProgressStats
import com.sadaqahapps.hadithlibrary.data.repository.AdvancedStudiesRepository
import com.sadaqahapps.hadithlibrary.data.repository.HadithRepository
import com.sadaqahapps.hadithlibrary.ui.components.SadaqahBottomNavBar
import com.sadaqahapps.hadithlibrary.ui.components.TopLevelTab
import com.sadaqahapps.hadithlibrary.ui.screens.advanced.AdvancedStudiesHomeScreen
import com.sadaqahapps.hadithlibrary.ui.screens.advanced.HadithDatabasesScreen
import com.sadaqahapps.hadithlibrary.ui.screens.advanced.NarratorProfileScreen
import com.sadaqahapps.hadithlibrary.ui.screens.advanced.SanadExplorerScreen
import com.sadaqahapps.hadithlibrary.ui.screens.advanced.SearchHadithsScreen
import com.sadaqahapps.hadithlibrary.ui.screens.advanced.SearchNarratorsScreen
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
import android.net.Uri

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
        val encoded = Uri.encode(query)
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

    const val ADVANCED_STUDIES = "advanced_studies"
    const val HADITH_DATABASES = "advanced_studies/databases"
    const val SEARCH_HADITHS = "advanced_studies/search_hadiths?startOnline={startOnline}"
    fun searchHadiths(startOnline: Boolean = false): String =
        "advanced_studies/search_hadiths?startOnline=$startOnline"

    const val SEARCH_NARRATORS = "advanced_studies/search_narrators?startOnline={startOnline}"
    fun searchNarrators(startOnline: Boolean = false): String =
        "advanced_studies/search_narrators?startOnline=$startOnline"

    const val SANAD_EXPLORER =
        "advanced_studies/sanad_explorer?startOnline={startOnline}&databaseId={databaseId}&hadithId={hadithId}&sanadId={sanadId}"
    fun sanadExplorer(
        startOnline: Boolean = false,
        databaseId: Long = -1L,
        hadithId: String = "",
        sanadId: String = ""
    ): String {
        val encHadith = Uri.encode(hadithId)
        val encSanad = Uri.encode(sanadId)
        return "advanced_studies/sanad_explorer?startOnline=$startOnline&databaseId=$databaseId&hadithId=$encHadith&sanadId=$encSanad"
    }

    const val NARRATOR_PROFILE = "advanced_studies/narrator/{databaseId}?rawiId={rawiId}&fallbackName={fallbackName}"
    fun narratorProfile(databaseId: Long, rawiExternalId: String, fallbackNameArabic: String): String {
        val encId = Uri.encode(rawiExternalId)
        val encName = Uri.encode(fallbackNameArabic)
        return "advanced_studies/narrator/$databaseId?rawiId=$encId&fallbackName=$encName"
    }
}

@Composable
fun HadithLibraryNavHost(
    repository: HadithRepository,
    importer: HadithDatasetImporter,
    advancedRepository: AdvancedStudiesRepository,
    hadithKgImporter: HadithKgImporter,
    researchDbManager: HadithAppDbDownloadManager? = null,
    sunnahBundleInstaller: SunnahBundleInstaller? = null,
    preferences: UserPreferencesEntity
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    val collections by repository.observeCollections().collectAsState(initial = emptyList())
    val progressStats by repository.observeLibraryProgressStats().collectAsState(initial = LibraryProgressStats())
    val kgDatabases by advancedRepository.observeDatabases().collectAsState(initial = emptyList())
    val installerState by (sunnahBundleInstaller?.state?.collectAsState()
        ?: remember { mutableStateOf(com.sadaqahapps.hadithlibrary.data.importexport.SunnahInstallState.Idle) })

    var dailyHadithId by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(progressStats.totalHadithsInstalled) {
        dailyHadithId = repository.getHadithOfTheDayId()
    }

    val dailyHadithFlow = remember(dailyHadithId) {
        dailyHadithId?.let { repository.observeHadith(it) }
    }
    val hadithOfTheDay = dailyHadithFlow?.collectAsState(initial = null)?.value

    val topLevelTabRoutes = listOf(
        AppRoutes.COLLECTIONS,
        AppRoutes.FOLDERS,
        AppRoutes.PROGRESS,
        AppRoutes.MORE
    )

    fun navigateHome() {
        val popped = navController.popBackStack(AppRoutes.HOME, inclusive = false)
        if (!popped && navController.currentDestination?.route != AppRoutes.HOME) {
            navController.navigate(AppRoutes.HOME) {
                popUpTo(navController.graph.findStartDestination().id) {
                    inclusive = true
                }
                launchSingleTop = true
            }
        }
        topLevelTabRoutes.forEach { tabRoute ->
            navController.clearBackStack(tabRoute)
        }
    }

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
                        if (tab == TopLevelTab.HOME) {
                            navigateHome()
                        } else {
                            val target = when (tab) {
                                TopLevelTab.HOME -> AppRoutes.HOME
                                TopLevelTab.COLLECTIONS -> AppRoutes.COLLECTIONS
                                TopLevelTab.FOLDERS -> AppRoutes.FOLDERS
                                TopLevelTab.PROGRESS -> AppRoutes.PROGRESS
                                TopLevelTab.MORE -> AppRoutes.MORE
                            }
                            navController.navigate(target) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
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
                        onSettingsClick = { navController.navigate(AppRoutes.SETTINGS) },
                        hadithOfTheDay = hadithOfTheDay,
                        collections = collections,
                        progressStats = progressStats,
                        preferences = preferences,
                        onReadHadithClick = { id -> navController.navigate(AppRoutes.hadithDetail(id)) },
                        onSeeAllCollectionsClick = {
                            navController.navigate(AppRoutes.COLLECTIONS) { launchSingleTop = true }
                        },
                        onCollectionClick = { id -> navController.navigate(AppRoutes.collectionDetail(id)) },
                        onImportDatasetClick = {
                            navController.navigate(AppRoutes.COLLECTIONS) { launchSingleTop = true }
                        },
                        onBookmarksClick = { navController.navigate(AppRoutes.BOOKMARKS) },
                        onFoldersClick = {
                            navController.navigate(AppRoutes.FOLDERS) { launchSingleTop = true }
                        },
                        onMemoriseClick = { navController.navigate(AppRoutes.memorise(dailyHadithId)) },
                        onQuizClick = { navController.navigate(AppRoutes.QUIZ) },
                        onProgressDetailClick = {
                            navController.navigate(AppRoutes.PROGRESS) { launchSingleTop = true }
                        },
                        onOpenLibraryClick = {
                            navController.navigate(AppRoutes.COLLECTIONS) { launchSingleTop = true }
                        },
                        onSearchClick = { navController.navigate(AppRoutes.search("", advanced = false)) },
                        installerState = installerState
                    )
                }

                composable(AppRoutes.COLLECTIONS) {
                    CollectionsScreen(
                        collections = collections,
                        importer = importer,
                        repository = repository,
                        onCollectionClick = { id -> navController.navigate(AppRoutes.collectionDetail(id)) },
                        sunnahBundleInstaller = sunnahBundleInstaller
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
                        onAdvancedStudiesClick = { navController.navigate(AppRoutes.ADVANCED_STUDIES) },
                        onBookmarksClick = { navController.navigate(AppRoutes.BOOKMARKS) },
                        onMemoriseClick = { navController.navigate(AppRoutes.memorise()) },
                        onQuizClick = { navController.navigate(AppRoutes.QUIZ) },
                        onAdvancedSearchClick = { navController.navigate(AppRoutes.search("", advanced = true)) },
                        onCollectionsClick = {
                            navController.navigate(AppRoutes.COLLECTIONS) { launchSingleTop = true }
                        },
                        onSettingsClick = { navController.navigate(AppRoutes.SETTINGS) },
                        onAboutClick = { navController.navigate(AppRoutes.ABOUT) }
                    )
                }

                composable(AppRoutes.ADVANCED_STUDIES) {
                    val hasOffline = kgDatabases.any { it.isInstalled }
                    AdvancedStudiesHomeScreen(
                        databases = kgDatabases,
                        researchDbManager = researchDbManager,
                        onBackClick = { navController.popBackStack() },
                        onSearchHadithsClick = {
                            navController.navigate(AppRoutes.searchHadiths(startOnline = !hasOffline))
                        },
                        onSearchNarratorsClick = {
                            navController.navigate(AppRoutes.searchNarrators(startOnline = !hasOffline))
                        },
                        onExploreSanadsClick = {
                            navController.navigate(AppRoutes.sanadExplorer(startOnline = !hasOffline))
                        },
                        onHadithDatabasesClick = { navController.navigate(AppRoutes.HADITH_DATABASES) },
                        onHomeClick = ::navigateHome
                    )
                }

                composable(AppRoutes.HADITH_DATABASES) {
                    HadithDatabasesScreen(
                        databases = kgDatabases,
                        repository = advancedRepository,
                        importer = hadithKgImporter,
                        researchDbManager = researchDbManager,
                        onBackClick = { navController.popBackStack() },
                        onOpenSanadExplorer = { navController.navigate(AppRoutes.searchHadiths(startOnline = false)) },
                        onBrowseOnlineClick = { navController.navigate(AppRoutes.searchHadiths(startOnline = true)) },
                        onHomeClick = ::navigateHome
                    )
                }

                composable(
                    route = AppRoutes.SEARCH_HADITHS,
                    arguments = listOf(
                        navArgument("startOnline") { type = NavType.BoolType; defaultValue = false }
                    )
                ) { entry ->
                    val startOnline = entry.arguments?.getBoolean("startOnline") ?: false
                    SearchHadithsScreen(
                        databases = kgDatabases,
                        repository = advancedRepository,
                        preferences = preferences,
                        initialOnlineMode = startOnline,
                        onBackClick = { navController.popBackStack() },
                        onOpenDatabasesClick = { navController.navigate(AppRoutes.HADITH_DATABASES) },
                        onNarratorClick = { dbId, rawiExtId, fallbackName ->
                            navController.navigate(AppRoutes.narratorProfile(dbId, rawiExtId, fallbackName))
                        },
                        onHomeClick = ::navigateHome
                    )
                }

                composable(
                    route = AppRoutes.SEARCH_NARRATORS,
                    arguments = listOf(
                        navArgument("startOnline") { type = NavType.BoolType; defaultValue = false }
                    )
                ) { entry ->
                    val startOnline = entry.arguments?.getBoolean("startOnline") ?: false
                    SearchNarratorsScreen(
                        databases = kgDatabases,
                        repository = advancedRepository,
                        initialOnlineMode = startOnline,
                        onBackClick = { navController.popBackStack() },
                        onOpenDatabasesClick = { navController.navigate(AppRoutes.HADITH_DATABASES) },
                        onNarratorClick = { dbId, rawiExtId, fallbackName ->
                            navController.navigate(AppRoutes.narratorProfile(dbId, rawiExtId, fallbackName))
                        },
                        onHomeClick = ::navigateHome
                    )
                }

                composable(
                    route = AppRoutes.SANAD_EXPLORER,
                    arguments = listOf(
                        navArgument("startOnline") { type = NavType.BoolType; defaultValue = false },
                        navArgument("databaseId") { type = NavType.LongType; defaultValue = -1L },
                        navArgument("hadithId") { type = NavType.StringType; defaultValue = "" },
                        navArgument("sanadId") { type = NavType.StringType; defaultValue = "" }
                    )
                ) { entry ->
                    val startOnline = entry.arguments?.getBoolean("startOnline") ?: false
                    val databaseId = entry.arguments?.getLong("databaseId") ?: -1L
                    val hadithId = entry.arguments?.getString("hadithId").orEmpty()
                    val sanadId = entry.arguments?.getString("sanadId").orEmpty()
                    SanadExplorerScreen(
                        databases = kgDatabases,
                        repository = advancedRepository,
                        preferences = preferences,
                        initialOnlineMode = startOnline,
                        initialDatabaseId = databaseId,
                        initialHadithId = hadithId,
                        initialSanadId = sanadId,
                        onBackClick = { navController.popBackStack() },
                        onOpenDatabasesClick = { navController.navigate(AppRoutes.HADITH_DATABASES) },
                        onNarratorClick = { dbId, rawiExtId, fallbackName ->
                            navController.navigate(AppRoutes.narratorProfile(dbId, rawiExtId, fallbackName))
                        },
                        onHomeClick = ::navigateHome
                    )
                }

                composable(
                    route = AppRoutes.NARRATOR_PROFILE,
                    arguments = listOf(
                        navArgument("databaseId") { type = NavType.LongType },
                        navArgument("rawiId") { type = NavType.StringType; defaultValue = "" },
                        navArgument("fallbackName") { type = NavType.StringType; defaultValue = "" }
                    )
                ) { entry ->
                    val dbId = entry.arguments?.getLong("databaseId") ?: return@composable
                    val rawiId = entry.arguments?.getString("rawiId").orEmpty()
                    val fallbackName = entry.arguments?.getString("fallbackName").orEmpty()

                    NarratorProfileScreen(
                        databaseId = dbId,
                        rawiExternalId = rawiId,
                        fallbackNameArabic = fallbackName,
                        repository = advancedRepository,
                        onBackClick = { navController.popBackStack() },
                        onRelatedNarratorClick = { relDbId, relRawiId, relName ->
                            navController.navigate(AppRoutes.narratorProfile(relDbId, relRawiId, relName))
                        },
                        onAssociatedSanadClick = { assocDbId, assocHadithId, assocSanadId ->
                            navController.navigate(
                                AppRoutes.sanadExplorer(
                                    startOnline = advancedRepository.isOnlineDatabaseId(assocDbId),
                                    databaseId = assocDbId,
                                    hadithId = assocHadithId,
                                    sanadId = assocSanadId
                                )
                            )
                        },
                        onHomeClick = ::navigateHome
                    )
                }

                composable(
                    route = AppRoutes.SEARCH,
                    arguments = listOf(
                        navArgument("query") { type = NavType.StringType; defaultValue = "" },
                        navArgument("advanced") { type = NavType.BoolType; defaultValue = false }
                    )
                ) { entry ->
                    val decoded = entry.arguments?.getString("query").orEmpty()
                    val advanced = entry.arguments?.getBoolean("advanced") ?: false
                    SearchScreen(
                        initialQuery = decoded,
                        openAdvancedInitially = advanced,
                        collections = collections,
                        repository = repository,
                        onBackClick = { navController.popBackStack() },
                        onHadithClick = { id -> navController.navigate(AppRoutes.hadithDetail(id)) },
                        onHomeClick = ::navigateHome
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
                        onBookClick = { bookId -> navController.navigate(AppRoutes.bookChapters(bookId)) },
                        onHomeClick = ::navigateHome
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
                        onHadithClick = { id -> navController.navigate(AppRoutes.hadithDetail(id)) },
                        onHomeClick = ::navigateHome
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
                        onMemoriseClick = { id -> navController.navigate(AppRoutes.memorise(id)) },
                        onHomeClick = ::navigateHome
                    )
                }

                composable(AppRoutes.BOOKMARKS) {
                    BookmarksAndNotesScreen(
                        repository = repository,
                        onBackClick = { navController.popBackStack() },
                        onHadithClick = { id -> navController.navigate(AppRoutes.hadithDetail(id)) },
                        onHomeClick = ::navigateHome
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
                        onPickFromBookmarksClick = { navController.navigate(AppRoutes.BOOKMARKS) },
                        onHomeClick = ::navigateHome
                    )
                }

                composable(AppRoutes.QUIZ) {
                    QuizScreen(
                        collections = collections,
                        repository = repository,
                        onBackClick = { navController.popBackStack() },
                        onHomeClick = ::navigateHome
                    )
                }

                composable(AppRoutes.SETTINGS) {
                    SettingsScreen(
                        preferences = preferences,
                        repository = repository,
                        onBackClick = { navController.popBackStack() },
                        onManageDatasetsClick = {
                            navController.navigate(AppRoutes.COLLECTIONS) { launchSingleTop = true }
                        },
                        onAboutClick = { navController.navigate(AppRoutes.ABOUT) },
                        onHomeClick = ::navigateHome
                    )
                }

                composable(AppRoutes.ABOUT) {
                    AboutSadaqahAppsScreen(
                        collections = collections,
                        onBackClick = { navController.popBackStack() },
                        onHomeClick = ::navigateHome
                    )
                }
            }
        }
    }
}
