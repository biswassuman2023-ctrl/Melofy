package com.opentune.app.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.opentune.app.ui.navigation.OpenTuneBottomBar
import com.opentune.app.ui.navigation.OpenTuneNavHost
import com.opentune.app.ui.navigation.TopLevelDestination
import com.opentune.app.ui.theme.OpenTuneTheme

/** Root composable: app scaffold with bottom navigation around the navigation graph. */
@Composable
fun OpenTuneApp(modifier: Modifier = Modifier) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()

    Scaffold(
        modifier = modifier.fillMaxSize(),
        bottomBar = {
            OpenTuneBottomBar(
                selected = backStackEntry?.destination?.toTopLevelDestination(),
                onSelect = navController::navigateToTopLevel,
            )
        },
    ) { innerPadding ->
        OpenTuneNavHost(
            navController = navController,
            modifier = Modifier.padding(innerPadding),
        )
    }
}

private fun NavDestination.toTopLevelDestination(): TopLevelDestination? =
    TopLevelDestination.entries.firstOrNull { destination ->
        hierarchy.any { it.hasRoute(destination.route::class) }
    }

/** Switches tabs while keeping one back stack per tab and avoiding duplicate copies. */
private fun NavHostController.navigateToTopLevel(destination: TopLevelDestination) {
    navigate(destination.route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Preview(showSystemUi = true)
@Composable
private fun OpenTuneAppPreview() {
    OpenTuneTheme { OpenTuneApp() }
}
