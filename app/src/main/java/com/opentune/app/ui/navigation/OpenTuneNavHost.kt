package com.opentune.app.ui.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.opentune.app.R
import com.opentune.app.ui.feature.home.HomeLinks
import com.opentune.app.ui.feature.home.HomeScreen
import com.opentune.app.ui.feature.library.LibraryActionsViewModel
import com.opentune.app.ui.feature.search.SearchScreen
import com.opentune.app.ui.feature.search.SearchViewModel
import com.opentune.app.ui.feature.settings.DownloadSettingsScreen
import com.opentune.app.ui.feature.settings.LibraryFilesScreen
import com.opentune.app.ui.feature.settings.LicenceScreen
import com.opentune.app.ui.feature.settings.MusicServerScreen
import com.opentune.app.ui.feature.settings.SettingsScreen
import com.opentune.app.ui.feature.settings.SettingsSection
import com.opentune.app.ui.feature.settings.SettingsSectionScreen
import com.opentune.app.ui.feature.settings.SoundSettingsScreen
import com.opentune.app.ui.theme.Motion
import com.opentune.app.ui.theme.OpenTuneTheme

/** What the screens can reach outside the navigation graph: the tabs and the queue, which lives in the player. */
@Immutable
class ScreenLinks(val onTab: (TopLevelDestination) -> Unit, val onOpenQueue: () -> Unit)

/**
 * The tabs' screens, and Settings. [padding] is the room the status bar, the dock and the like take
 * up; each screen leaves it itself, so what scrolls can pass beneath the dock. Search and what can
 * be done to the library belong to the activity, like the player.
 */
@Composable
fun OpenTuneNavHost(
    navController: NavHostController,
    search: SearchViewModel,
    library: LibraryActionsViewModel,
    padding: PaddingValues,
    links: ScreenLinks,
    modifier: Modifier = Modifier,
) {
    val lessMotion = OpenTuneTheme.effects.lessMotion
    val enter = if (lessMotion) EnterTransition.None else fadeIn(tween(Motion.TAB_FADE))
    val exit = if (lessMotion) ExitTransition.None else fadeOut(tween(Motion.TAB_FADE))
    val openSettings = remember(navController) { { navController.navigate(SettingsRoute) { launchSingleTop = true } } }
    val openSection: (SettingsSection) -> Unit = remember(navController) {
        { section -> navController.navigate(SettingsSectionRoute(section.name)) { launchSingleTop = true } }
    }
    val openLicence = remember(navController) { { navController.navigate(LicenceRoute) { launchSingleTop = true } } }
    val openServer = remember(navController) { { navController.navigate(MusicServerRoute) { launchSingleTop = true } } }
    val back = remember(navController) { { navController.popBackStack(); Unit } }
    NavHost(
        navController = navController,
        startDestination = HomeRoute,
        modifier = modifier.fillMaxSize(),
        enterTransition = { enter },
        exitTransition = { exit },
    ) {
        composable<HomeRoute> {
            Screen(stringResource(TopLevelDestination.HOME.labelRes)) {
                val homeLinks = remember(links, search, library, openSettings) {
                    HomeLinks(
                        onSearch = {
                            search.startTyping()
                            links.onTab(TopLevelDestination.SEARCH)
                        },
                        onSettings = openSettings,
                        onOpenQueue = links.onOpenQueue,
                        onFindSong = { links.onTab(TopLevelDestination.SEARCH) },
                        onPlayNow = library::playNow,
                        songs = library.songListActions(),
                    )
                }
                HomeScreen(hiltViewModel(), padding, homeLinks)
            }
        }
        composable<SearchRoute> {
            Screen(stringResource(TopLevelDestination.SEARCH.labelRes)) { SearchScreen(search, padding, { openSection(SettingsSection.SOURCES) }, library) }
        }
        libraryPages(navController, library, { padding }, onFindSong = { links.onTab(TopLevelDestination.SEARCH) })
        composable<SettingsRoute> {
            Screen(stringResource(R.string.settings_title)) {
                SettingsScreen(hiltViewModel(), padding, onBack = back, onOpen = openSection)
            }
        }
        composable<SettingsSectionRoute> { entry ->
            val name = entry.toRoute<SettingsSectionRoute>().section
            val section = SettingsSection.entries.firstOrNull { it.name == name } ?: SettingsSection.ABOUT
            Screen(stringResource(section.title)) {
                when (section) {
                    SettingsSection.SOUND -> SoundSettingsScreen(hiltViewModel(), padding, onBack = back)
                    SettingsSection.LIBRARY -> LibraryFilesScreen(hiltViewModel(), padding, onBack = back)
                    SettingsSection.DOWNLOADS -> DownloadSettingsScreen(hiltViewModel(), padding, onBack = back)
                    else -> SettingsSectionScreen(section, hiltViewModel(), padding, onBack = back, onLicence = openLicence, onServer = openServer)
                }
            }
        }
        composable<MusicServerRoute> {
            Screen(stringResource(R.string.server_title)) { MusicServerScreen(hiltViewModel(), padding, onBack = back) }
        }
        composable<LicenceRoute> {
            Screen(stringResource(R.string.settings_licence)) { LicenceScreen(hiltViewModel(), padding, onBack = back) }
        }
    }
}

/** A screen, whose name TalkBack says when it opens. */
@Composable
internal fun Screen(name: String, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().semantics { paneTitle = name }) { content() }
}

/** Whether [route] is one of the pages without the dock: Settings and what opens from it. */
fun isPageWithoutDock(route: NavDestination?): Boolean =
    route != null &&
        listOf(SettingsRoute::class, SettingsSectionRoute::class, MusicServerRoute::class, LicenceRoute::class).any { route.hasRoute(it) }
