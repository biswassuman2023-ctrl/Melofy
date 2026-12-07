package com.opentune.app.ui.navigation

import kotlinx.serialization.Serializable

/** Type-safe navigation routes. Add arguments as constructor parameters when a route needs them. */
@Serializable
data object HomeRoute

@Serializable
data object SearchRoute

@Serializable
data object LibraryRoute
