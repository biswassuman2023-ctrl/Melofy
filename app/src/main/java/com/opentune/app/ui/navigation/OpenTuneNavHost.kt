package com.opentune.app.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.opentune.app.ui.feature.home.HomeScreen
import com.opentune.app.ui.feature.library.LibraryScreen
import com.opentune.app.ui.feature.search.SearchScreen

@Composable
fun OpenTuneNavHost(
    navController: NavHostController,
    modifier: Modifier = Modifier,
) {
    NavHost(
        navController = navController,
        startDestination = HomeRoute,
        modifier = modifier,
    ) {
        composable<HomeRoute> { HomeScreen() }
        composable<SearchRoute> { SearchScreen() }
        composable<LibraryRoute> { LibraryScreen() }
    }
}
