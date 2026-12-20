package com.litera.app

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.litera.app.data.local.PreferencesManager
import com.litera.app.data.remote.audiobookshelf.AudiobookshelfSyncManager
import com.litera.app.data.remote.drive.AppUpdateManager
import com.litera.app.domain.model.AppColorTheme
import com.litera.app.domain.model.AppFontStyle
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.MediaType
import com.litera.app.domain.model.ReadingStatus
import com.litera.app.domain.model.ThemeMode
import com.litera.app.ui.components.UpdatePromptSheet
import com.litera.app.ui.screens.addmedia.AddMediaHubScreen
import com.litera.app.ui.screens.bookdetail.BookDetailScreen
import com.litera.app.ui.screens.bookedit.BookEditScreen
import com.litera.app.ui.screens.library.LibraryScreen
import com.litera.app.ui.screens.onboarding.OnboardingScreen
import com.litera.app.ui.screens.pal.PalScreen
import com.litera.app.ui.screens.scanner.ScannerScreen
import com.litera.app.ui.screens.series.SagaDetailScreen
import com.litera.app.ui.screens.series.SeriesScreen
import com.litera.app.ui.screens.settings.KindleSyncScreen
import com.litera.app.ui.screens.settings.LibraryHealthScreen
import com.litera.app.ui.screens.settings.SettingsScreen
import com.litera.app.ui.screens.stats.StatsScreen
import com.litera.app.ui.theme.LiteraTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

private enum class TopTab(
    val route: String,
    @StringRes val labelRes: Int,
    val icon: ImageVector
) {
    LIBRARY("library", R.string.nav_library, Icons.Rounded.AutoStories),
    PAL("pal", R.string.nav_pal, Icons.Rounded.Bookmarks),
    SERIES("series", R.string.nav_series, Icons.Rounded.CollectionsBookmark),
    STATS("stats", R.string.nav_stats, Icons.Rounded.BarChart),
    SETTINGS("settings", R.string.nav_settings, Icons.Rounded.Settings)
}

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    @Inject
    lateinit var preferencesManager: PreferencesManager

    @Inject
    lateinit var appUpdateManager: AppUpdateManager

    @Inject
    lateinit var audiobookshelfSyncManager: AudiobookshelfSyncManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        lifecycleScope.launch {
            appUpdateManager.cleanupOldApks()
            appUpdateManager.checkForUpdates(isManual = false)
        }
        audiobookshelfSyncManager.syncOnAppLaunch(lifecycleScope)
        setContent {
            val themeMode by preferencesManager.themeMode
                .collectAsStateWithLifecycle(initialValue = ThemeMode.SYSTEM)
            val colorTheme by preferencesManager.colorTheme
                .collectAsStateWithLifecycle(initialValue = AppColorTheme.ANTHRACITE_AMBER)
            val fontStyle by preferencesManager.fontStyle
                .collectAsStateWithLifecycle(initialValue = AppFontStyle.MODERN)
            val onboardingCompleted by preferencesManager.onboardingCompleted
                .collectAsStateWithLifecycle(initialValue = null)
            val availableUpdateVersion by preferencesManager.availableUpdateVersion
                .collectAsStateWithLifecycle(initialValue = null)

            LiteraTheme(
                themeMode = themeMode,
                colorTheme = colorTheme,
                fontStyle = fontStyle
            ) {
                val done = onboardingCompleted
                if (done != null) {
                    LiteraAppShell(
                        startDestination = if (done) TopTab.LIBRARY.route else "onboarding",
                        hasPendingUpdateBadge = !availableUpdateVersion.isNullOrBlank()
                    )
                }
                UpdatePromptSheet(appUpdateManager = appUpdateManager)
            }
        }
    }
}

@Composable
private fun LiteraAppShell(
    startDestination: String,
    hasPendingUpdateBadge: Boolean
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route?.substringBefore('?')
    val showMainChrome = currentRoute in TopTab.entries.map { it.route }
    val showFab = currentRoute == TopTab.LIBRARY.route || currentRoute == TopTab.PAL.route
    var isFabExpanded by remember { mutableStateOf(true) }

    LaunchedEffect(currentRoute) {
        isFabExpanded = true
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        bottomBar = {
            if (showMainChrome) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest) {
                    TopTab.entries.forEach { tab ->
                        val selected = currentRoute == tab.route
                        val tabLabel = stringResource(tab.labelRes)
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                if (!selected) {
                                    navController.navigate(tab.route) {
                                        popUpTo(TopTab.LIBRARY.route) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                            },
                            icon = {
                                if (tab == TopTab.SETTINGS && hasPendingUpdateBadge) {
                                    BadgedBox(badge = { Badge() }) {
                                        Icon(tab.icon, contentDescription = tabLabel)
                                    }
                                } else {
                                    Icon(tab.icon, contentDescription = tabLabel)
                                }
                            },
                            label = {
                                val density = androidx.compose.ui.platform.LocalDensity.current
                                androidx.compose.runtime.CompositionLocalProvider(
                                    androidx.compose.ui.platform.LocalDensity provides
                                        androidx.compose.ui.unit.Density(density.density, density.fontScale.coerceAtMost(1.20f))
                                ) {
                                    Text(tabLabel, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                }
                            },
                            colors = NavigationBarItemDefaults.colors(
                                indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
                                selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                selectedTextColor = MaterialTheme.colorScheme.onSurface,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        )
                    }
                }
            }
        },
        floatingActionButton = {
            if (showFab) {
                ExtendedFloatingActionButton(
                    onClick = { navController.navigate("add_media?defaultStatus=${ReadingStatus.TO_READ.name}") },
                    expanded = isFabExpanded,
                    icon = { Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.action_add)) },
                    text = { Text(stringResource(R.string.action_add), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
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
                startDestination = startDestination
            ) {
                composable("onboarding") {
                    OnboardingScreen(
                        onFinished = {
                            navController.navigate(TopTab.LIBRARY.route) {
                                popUpTo("onboarding") { inclusive = true }
                            }
                        },
                        onScanFirstIsbn = {
                            navController.navigate("scanner?defaultStatus=${ReadingStatus.TO_READ.name}") {
                                popUpTo("onboarding") { inclusive = true }
                            }
                        }
                    )
                }
                composable(TopTab.LIBRARY.route) {
                    LibraryScreen(
                        onOpenWishlist = { navController.navigate("pal?tab=wishlist") },
                        onOpenBook = { bookId -> navController.navigate("book_detail/$bookId") },
                        onOpenManualAdd = {
                            navController.navigate("add_media?defaultStatus=${ReadingStatus.TO_READ.name}")
                        },
                        onOpenScanner = {
                            navController.navigate("scanner?defaultStatus=${ReadingStatus.TO_READ.name}")
                        },
                        onScrollingDownChanged = { scrollingDown -> isFabExpanded = !scrollingDown }
                    )
                }
                composable(
                    "pal?tab={tab}",
                    arguments = listOf(navArgument("tab") { type = NavType.StringType; defaultValue = "to_read" })
                ) { entry ->
                    PalScreen(
                        initialTab = entry.arguments?.getString("tab") ?: "to_read",
                        onOpenBook = { bookId -> navController.navigate("book_detail/$bookId") },
                        onScanWishlist = {
                            navController.navigate("scanner?defaultStatus=${ReadingStatus.WISHLIST.name}")
                        },
                        onManualAddWishlist = {
                            navController.navigate("add_media?defaultStatus=${ReadingStatus.WISHLIST.name}")
                        },
                        onScrollingDownChanged = { scrollingDown -> isFabExpanded = !scrollingDown }
                    )
                }
                composable(TopTab.SERIES.route) {
                    SeriesScreen(
                        onOpenBook = { bookId -> navController.navigate("book_detail/$bookId") },
                        onOpenSaga = { sagaId -> navController.navigate("saga_detail/$sagaId") }
                    )
                }
                composable(
                    route = "saga_detail/{sagaId}",
                    arguments = listOf(navArgument("sagaId") { type = NavType.LongType })
                ) {
                    SagaDetailScreen(
                        onBack = { navController.popBackStack() },
                        onOpenBook = { bookId -> navController.navigate("book_detail/$bookId") }
                    )
                }
                composable(TopTab.STATS.route) {
                    StatsScreen()
                }
                composable(TopTab.SETTINGS.route) {
                    SettingsScreen(
                        onOpenKindleSync = { navController.navigate("kindle_sync") },
                        onOpenLibraryHealth = { navController.navigate("library_health") }
                    )
                }
                composable("library_health") {
                    LibraryHealthScreen(
                        onBack = { navController.popBackStack() },
                        onOpenBook = { bookId -> navController.navigate("book_detail/$bookId") }
                    )
                }
                composable("kindle_sync") {
                    KindleSyncScreen(
                        onBack = { navController.popBackStack() }
                    )
                }
                composable(
                    route = "add_media?defaultStatus={defaultStatus}",
                    arguments = listOf(
                        navArgument("defaultStatus") {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = ReadingStatus.TO_READ.name
                        }
                    )
                ) {
                    AddMediaHubScreen(
                        onBack = { navController.popBackStack() },
                        onOpenScanner = { category, status ->
                            navController.navigate("scanner?defaultStatus=${status.name}&category=${category.name}")
                        },
                        onOpenManualEdit = { category, mediaType, status ->
                            navController.navigate("book_edit?mediaType=${mediaType.name}&defaultStatus=${status.name}&category=${category.name}")
                        },
                        onOpenBookDetail = { bookId ->
                            navController.navigate("book_detail/$bookId") {
                                popUpTo("add_media?defaultStatus={defaultStatus}") { inclusive = true }
                            }
                        }
                    )
                }
                composable(
                    route = "scanner?defaultStatus={defaultStatus}&category={category}",
                    arguments = listOf(
                        navArgument("defaultStatus") {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = ReadingStatus.TO_READ.name
                        },
                        navArgument("category") {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        }
                    )
                ) { entry ->
                    val defStatus = entry.arguments?.getString("defaultStatus") ?: ReadingStatus.TO_READ.name
                    val defCategory = entry.arguments?.getString("category")?.takeIf { it.isNotBlank() }
                    val catQuery = defCategory?.let { "&category=$it" } ?: ""
                    ScannerScreen(
                        onBack = { navController.popBackStack() },
                        onOpenManualAdd = { mediaType ->
                            navController.navigate("book_edit?mediaType=${mediaType.name}&defaultStatus=$defStatus$catQuery") {
                                popUpTo("scanner?defaultStatus={defaultStatus}&category={category}") { inclusive = true }
                            }
                        },
                        onOpenEditWithIsbn = { isbn ->
                            navController.navigate("book_edit?isbn=$isbn&defaultStatus=$defStatus$catQuery") {
                                popUpTo("scanner?defaultStatus={defaultStatus}&category={category}") { inclusive = true }
                            }
                        },
                        onOpenBookDetail = { bookId ->
                            navController.navigate("book_detail/$bookId") {
                                popUpTo("scanner?defaultStatus={defaultStatus}&category={category}") { inclusive = true }
                            }
                        },
                        onOpenEditWithPendingCandidate = { chosenCategory, chosenMediaType, chosenStatus ->
                            navController.navigate(
                                "book_edit?mediaType=${chosenMediaType.name}&defaultStatus=${chosenStatus.name}&category=${chosenCategory.name}"
                            ) {
                                popUpTo("scanner?defaultStatus={defaultStatus}&category={category}") { inclusive = true }
                            }
                        }
                    )
                }
                composable(
                    route = "book_detail/{bookId}",
                    arguments = listOf(navArgument("bookId") { type = NavType.StringType })
                ) {
                    BookDetailScreen(
                        onBack = { navController.popBackStack() },
                        onEdit = { bookId -> navController.navigate("book_edit?bookId=$bookId") },
                        onOpenSaga = { sagaId -> navController.navigate("saga_detail/$sagaId") }
                    )
                }
                composable(
                    route = "book_edit?bookId={bookId}&isbn={isbn}&mediaType={mediaType}&defaultStatus={defaultStatus}&category={category}",
                    arguments = listOf(
                        navArgument("bookId") { type = NavType.StringType; nullable = true; defaultValue = null },
                        navArgument("isbn") { type = NavType.StringType; nullable = true; defaultValue = null },
                        navArgument("mediaType") { type = NavType.StringType; nullable = true; defaultValue = MediaType.PHYSICAL.name },
                        navArgument("defaultStatus") { type = NavType.StringType; nullable = true; defaultValue = ReadingStatus.TO_READ.name },
                        navArgument("category") { type = NavType.StringType; nullable = true; defaultValue = null }
                    )
                ) {
                    BookEditScreen(
                        onBack = { navController.popBackStack() },
                        onSaved = { savedId ->
                            navController.navigate("book_detail/$savedId") {
                                popUpTo(TopTab.LIBRARY.route)
                            }
                        },
                        onOpenDuplicate = { dupId ->
                            navController.navigate("book_detail/$dupId")
                        }
                    )
                }
            }
        }
    }
}
