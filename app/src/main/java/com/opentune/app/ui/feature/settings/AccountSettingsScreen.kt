package com.opentune.app.ui.feature.settings

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.opentune.app.R
import com.opentune.app.domain.model.AccountState
import com.opentune.app.ui.feature.account.AccountActions
import com.opentune.app.ui.feature.account.AccountCard
import com.opentune.app.ui.feature.account.AccountPage
import com.opentune.app.ui.feature.account.AccountTask
import com.opentune.app.ui.feature.account.AccountUi
import com.opentune.app.ui.feature.account.AccountViewModel
import com.opentune.app.ui.feature.account.DeletePage
import com.opentune.app.ui.mascot.CheerWhen
import com.opentune.app.ui.theme.Space

/** The account as Your Melofy shows it on Home, as a page of Settings. */
@Composable
fun AccountSettingsScreen(viewModel: AccountViewModel, padding: PaddingValues, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val activity = LocalActivity.current
    val actions = remember(viewModel, activity) {
        AccountActions(
            onSignIn = { activity?.let(viewModel::signIn) },
            onSignOut = viewModel::signOut,
            onDelete = viewModel::deleteAccount,
            onSync = viewModel::syncNow,
            onKeepSettings = viewModel::keepSettings,
            onKeepHistory = viewModel::keepHistory,
        )
    }
    LaunchedEffect(viewModel) { viewModel.opened() }
    AccountSettingsContent(ui, actions, padding, onBack, modifier)
}

@Composable
fun AccountSettingsContent(ui: AccountUi, actions: AccountActions, padding: PaddingValues, onBack: () -> Unit, modifier: Modifier = Modifier) {
    var deleting by rememberSaveable { mutableStateOf(false) }
    val signedIn = ui.state as? AccountState.SignedIn
    // Signing out or deleting leads back by itself.
    LaunchedEffect(signedIn == null) { if (signedIn == null) deleting = false }
    val asksToDelete = deleting && signedIn != null
    // While something is deleted there is no way back, so that its outcome is always seen.
    val back = { if (ui.task != AccountTask.DELETING) deleting = false }
    BackHandler(enabled = asksToDelete, onBack = back)
    val title = stringResource(if (asksToDelete) R.string.account_delete_title else R.string.account_heading)
    SettingsPage(title, padding, onBack = if (asksToDelete) back else onBack, modifier) {
        if (ui.state != AccountState.Loading) CheerWhen(signedIn != null)
        Box(Modifier.padding(top = Space.Medium)) {
            when {
                signedIn == null -> AccountCard(ui, actions, onOpen = {})
                asksToDelete -> DeletePage(ui, signedIn.account, actions, onKeep = back)
                else -> AccountPage(ui, signedIn, actions) { deleting = true }
            }
        }
    }
}
