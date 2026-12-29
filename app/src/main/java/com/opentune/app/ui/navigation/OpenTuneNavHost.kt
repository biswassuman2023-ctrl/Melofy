package com.opentune.app.ui.navigation

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.toRoute
import com.opentune.app.R
import com.opentune.app.ui.feature.about.AboutScreen
import com.opentune.app.ui.feature.about.LicenceScreen
import com.opentune.app.ui.feature.about.LicenceViewModel
import com.opentune.app.ui.feature.about.LicencesScreen
import com.opentune.app.ui.feature.browse.BrowseLinks
import com.opentune.app.ui.feature.browse.BrowseViewModel
import com.opentune.app.ui.feature.browse.CollectionScreen
import com.opentune.app.ui.feature.browse.CollectionViewModel
import com.opentune.app.ui.feature.browse.ExploreScreen
import com.opentune.app.ui.feature.browse.MoodScreen
import com.opentune.app.ui.feature.browse.MoodViewModel
import com.opentune.app.ui.feature.browse.route
import com.opentune.app.ui.feature.home.HomeLinks
import com.opentune.app.ui.feature.home.HomeScreen
import com.opentune.app.ui.feature.importing.FileImportViewModel
import com.opentune.app.ui.feature.importing.ImportRoute
import com.opentune.app.ui.feature.importing.ImportViewModel
import com.opentune.app.ui.feature.library.LibraryActionsViewModel
import com.opentune.app.ui.feature.library.RowMenu
import com.opentune.app.ui.feature.library.RowMenuState
import com.opentune.app.ui.feature.library.rememberRowMenu
import com.opentune.app.ui.feature.player.PlayingFrom
import com.opentune.app.ui.feature.search.SearchScreen
import com.opentune.app.ui.feature.search.SearchViewModel
import com.opentune.app.ui.feature.settings.AccountSettingsScreen
import com.opentune.app.ui.feature.settings.DownloadSettingsScreen
import com.opentune.app.ui.feature.settings.LibraryFilesScreen
import com.opentune.app.ui.feature.settings.MusicServerScreen
import com.opentune.app.ui.feature.settings.SettingsScreen
import com.opentune.app.ui.feature.settings.SettingsSection
import com.opentune.app.ui.feature.settings.SettingsSectionScreen
import com.opentune.app.ui.feature.settings.SoundSettingsScreen
import com.opentune.app.ui.feature.update.UpdateViewModel
import com.opentune.app.ui.theme.OpenTuneTheme

/** What the screens can reach outside the navigation graph: the tabs, Search, and the queue, which lives in the player. */
@Immutable
class ScreenLinks(
    val onTab: (TopLevelDestination) -> Unit,
    val onOpenQueue: () -> Unit,
    /** Search as it was left. */
    val onSearch: () -> Unit,
    /** The whole of Recently played, on the Library's tab. */
    val onRecentlyPlayed: () -> Unit,
)

/**
 * The tabs' screens, Search, and the pages Settings opens. [padding] is the room the status bar, the dock and the like take
 * up; each screen leaves it itself, so what scrolls can pass beneath the dock. Search and what can
 * be done to the library belong to the activity, like the player.
 */
@Composable
fun OpenTuneNavHost(
    navController: NavHostController,
    search: SearchViewModel,
    library: LibraryActionsViewModel,
    imports: ImportViewModel,
    files: FileImportViewModel,
    updates: UpdateViewModel,
    padding: PaddingValues,
    links: ScreenLinks,
    modifier: Modifier = Modifier,
    motion: NavMotion = remember { NavMotion() },
    /** The room on pages without the dock: the ones Settings opens. */
    pagePadding: PaddingValues = padding,
) {
    val effects = OpenTuneTheme.effects
    motion.rightToLeft = LocalLayoutDirection.current == LayoutDirection.Rtl
    val openSection: (SettingsSection) -> Unit = remember(navController) {
        { section -> navController.navigate(SettingsSectionRoute(section.name)) { launchSingleTop = true } }
    }
    val openLicences = remember(navController) { { navController.navigate(LicencesRoute) { launchSingleTop = true } } }
    val openServer = remember(navController) { { navController.navigate(MusicServerRoute) { launchSingleTop = true } } }
    // From one page of Settings to another. A single-top navigation would replace the page it starts from.
    val sourcesFromSound: () -> Unit = remember(navController) {
        {
            val here = navController.currentBackStackEntry
            if (here?.lifecycle?.currentState == Lifecycle.State.RESUMED) navController.navigate(SettingsSectionRoute(SettingsSection.SOURCES.name))
        }
    }
    // Back to Sound when that is where the server's page was opened from.
    val soundFromServer: () -> Unit = remember(navController) {
        {
            val before = navController.previousBackStackEntry?.takeIf { it.destination.hasRoute(SettingsSectionRoute::class) }
            if (before?.toRoute<SettingsSectionRoute>()?.section == SettingsSection.SOUND.name) navController.popBackStack() else openSection(SettingsSection.SOUND)
        }
    }
    val back = remember(navController) { { navController.popBackStack(); Unit } }
    val current by navController.currentBackStackEntryAsState()
    LaunchedEffect(current?.id) { motion.arrived() }
    CompositionLocalProvider(LocalNavMotion provides motion) {
        NavHost(
            navController = navController,
            startDestination = HomeRoute,
            modifier = modifier.fillMaxSize(),
            enterTransition = { motion.forwards(this); arriving(effects) },
            exitTransition = { motion.forwards(this); leaving(effects) },
            popEnterTransition = { motion.back(this); arriving(effects) },
            popExitTransition = { motion.back(this); leaving(effects) },
            // Without these two the Back gesture would use the library's own movement, not Melofy's.
            predictivePopEnterTransition = { motion.backByGesture(this); arriving(effects) },
            predictivePopExitTransition = { motion.backByGesture(this); leaving(effects) },
        ) {
            composable<HomeRoute> {
                Screen(stringResource(TopLevelDestination.HOME.labelRes)) {
                    val browse = hiltViewModel<BrowseViewModel>()
                    val videoMenu = rememberRowMenu()
                    val browseLinks = rememberBrowseLinks(navController, library, browse, PlayingFrom.Home, links, videoMenu)
                    val homeLinks = remember(links, library, openSection) {
                        HomeLinks(
                            onFindSong = links.onSearch,
                            onRecentlyPlayed = links.onRecentlyPlayed,
                            onLibraryFiles = { openSection(SettingsSection.LIBRARY) },
                            onLibrary = { links.onTab(TopLevelDestination.LIBRARY) },
                            onSettings = { links.onTab(TopLevelDestination.SETTINGS) },
                            onSources = { openSection(SettingsSection.SOURCES) },
                            onStartFrom = { all, song, shuffled -> library.startFrom(all, song, shuffled, PlayingFrom.Home) },
                            onPlayNow = { library.playNow(it, PlayingFrom.Home) },
                            onPlayAll = { library.playAll(it, PlayingFrom.Home) },
                            songs = library.songListActions(),
                        )
                    }
                    HomeScreen(hiltViewModel(), padding, homeLinks, browse, browseLinks)
                    RowMenu(videoMenu, remember(library) { library.songListActions() })
                }
            }
            composable<ExploreRoute> {
                Screen(stringResource(TopLevelDestination.EXPLORE.labelRes)) {
                    val browse = hiltViewModel<BrowseViewModel>()
                    val videoMenu = rememberRowMenu()
                    val browseLinks = rememberBrowseLinks(navController, library, browse, PlayingFrom.Explore, links, videoMenu)
                    ExploreScreen(browse, padding, browseLinks, onSearch = { search.startTyping(); links.onSearch() })
                    RowMenu(videoMenu, remember(library) { library.songListActions() })
                }
            }
            composable<MoodRoute> {
                val viewModel = hiltViewModel<MoodViewModel>()
                Screen(viewModel.title) {
                    val browse = hiltViewModel<BrowseViewModel>()
                    val videoMenu = rememberRowMenu()
                    val browseLinks = rememberBrowseLinks(navController, library, browse, PlayingFrom.Explore, links, videoMenu)
                    MoodScreen(viewModel, padding, browseLinks, onBack = back)
                }
            }
            composable<CollectionRoute> {
                val viewModel = hiltViewModel<CollectionViewModel>()
                Screen(viewModel.title) {
                    val play = remember(library, viewModel) { library.collectionPlay(viewModel.title) }
                    CollectionScreen(viewModel, padding, play, onBack = back)
                }
            }
            composable<SearchRoute> {
                Screen(stringResource(R.string.destination_search)) { SearchScreen(search, padding, { openSection(SettingsSection.SOURCES) }, library) }
            }
            libraryPages(navController, library, imports, files, { padding }, onFindSong = links.onSearch, onSources = { openSection(SettingsSection.SOURCES) }, onServer = openServer)
            composable<SettingsRoute> {
                Screen(stringResource(R.string.settings_title)) {
                    SettingsScreen(hiltViewModel(), padding, onBack = null, onOpen = openSection, account = hiltViewModel())
                }
            }
            composable<SettingsSectionRoute> { entry ->
                val name = entry.toRoute<SettingsSectionRoute>().section
                val section = SettingsSection.entries.firstOrNull { it.name == name } ?: SettingsSection.ABOUT
                Screen(stringResource(section.title)) {
                    when (section) {
                        SettingsSection.ACCOUNT -> AccountSettingsScreen(hiltViewModel(), pagePadding, onBack = back)
                        SettingsSection.SOUND -> SoundSettingsScreen(hiltViewModel(), pagePadding, onBack = back, onServer = openServer, onSources = sourcesFromSound)
                        SettingsSection.LIBRARY -> LibraryFilesScreen(
                            hiltViewModel(),
                            pagePadding,
                            onSpotify = {
                                files.setRoute(ImportRoute.FILE)
                                navController.navigate(ImportPlaylistRoute) { launchSingleTop = true }
                            },
                            onBack = back,
                        )
                        SettingsSection.DOWNLOADS -> DownloadSettingsScreen(hiltViewModel(), pagePadding, onBack = back)
                        SettingsSection.ABOUT -> AboutScreen(updates, pagePadding, onBack = back, onLicences = openLicences)
                        else -> SettingsSectionScreen(section, hiltViewModel(), pagePadding, onBack = back, onServer = openServer)
                    }
                }
            }
            composable<MusicServerRoute> {
                Screen(stringResource(R.string.server_title)) { MusicServerScreen(hiltViewModel(), pagePadding, onBack = back, onSound = soundFromServer) }
            }
            composable<LicencesRoute> {
                Screen(stringResource(R.string.about_licences)) {
                    LicencesScreen(pagePadding, onBack = back, onOpen = { navController.navigate(LicenceTextRoute(it.id)) { launchSingleTop = true } })
                }
            }
            composable<LicenceTextRoute> {
                val viewModel = hiltViewModel<LicenceViewModel>()
                Screen(viewModel.part.name) { LicenceScreen(viewModel, pagePadding, onBack = back) }
            }
        }
    }
}

/** Whether [route] is one of the pages without the dock: the ones Settings opens. */
fun isPageWithoutDock(route: NavDestination?): Boolean =
    route != null &&
        listOf(SettingsSectionRoute::class, MusicServerRoute::class, LicencesRoute::class, LicenceTextRoute::class).any { route.hasRoute(it) }

/**
 * Where the catalogue's tiles lead from a screen: a mood or an album opens on this tab's stack, a
 * video plays its sound as a song (started from [from]), and its menu opens in [videoMenu].
 */
@Composable
private fun rememberBrowseLinks(
    navController: NavHostController,
    library: LibraryActionsViewModel,
    browse: BrowseViewModel,
    from: PlayingFrom,
    links: ScreenLinks,
    videoMenu: RowMenuState,
): BrowseLinks = remember(navController, library, browse, from, links, videoMenu) {
    BrowseLinks(
        onMood = { navController.navigate(it.route()) { launchSingleTop = true } },
        onCollection = { navController.navigate(it.route()) { launchSingleTop = true } },
        onPlayVideo = { library.playNow(it, from) },
        onVideoMore = { videoMenu.open(it, null) },
        onExplore = { links.onTab(TopLevelDestination.EXPLORE) },
        onRetry = browse::retry,
    )
}

