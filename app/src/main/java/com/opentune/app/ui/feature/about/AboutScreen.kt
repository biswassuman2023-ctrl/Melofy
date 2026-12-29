package com.opentune.app.ui.feature.about

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.ui.components.MessageHost
import com.opentune.app.ui.feature.settings.SettingsPage
import com.opentune.app.ui.feature.update.UpdateViewModel
import com.opentune.app.ui.mascot.InMascotLight
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.Space
import kotlinx.coroutines.launch

/** What Melofy is, who makes it and how to reach them. */
@Composable
fun AboutScreen(updates: UpdateViewModel, padding: PaddingValues, onBack: () -> Unit, onLicences: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val apps = remember(context) { AndroidOtherApps(context) }
    AboutContent(MelofyBuild(), padding, onBack, onLicences, apps, modifier, updates = updatesUi(updates))
}

@Composable
fun AboutContent(
    build: MelofyBuild,
    padding: PaddingValues,
    onBack: () -> Unit,
    onLicences: () -> Unit,
    apps: OtherApps,
    modifier: Modifier = Modifier,
    notes: ReleaseNotes? = ReleaseNotes.of(build.number),
    updates: UpdatesUi? = null,
) = AboutMessages(modifier) { say ->
    val cannotOpen = stringResource(R.string.about_cannot_open)
    val open: (String) -> Unit = { if (!apps.open(it)) say(cannotOpen) }
    SettingsPage(stringResource(R.string.settings_about), padding, onBack, underBand = { Identity() }) {
        BuildFacts(build)
        updates?.let { Updates(it) }
        notes?.let { WhatsNew(it) }
        Credits()
        Community(open)
        SupportMelofy(apps, open, say)
        Contact(build, apps, say)
        Project(apps, open, say)
        Legal(open, onLicences)
        Farewell()
    }
}

/** [content] with a place at its foot for a short message, in the page's own light. */
@Composable
internal fun AboutMessages(modifier: Modifier = Modifier, content: @Composable (say: (String) -> Unit) -> Unit) {
    val messages = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    Box(modifier.fillMaxSize()) {
        content { words ->
            messages.currentSnackbarData?.dismiss()
            scope.launch { messages.showSnackbar(words) }
        }
        InMascotLight {
            MessageHost(messages, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(Space.Large).widthIn(max = 560.dp))
        }
    }
}

@Preview(heightDp = 2600)
@Composable
private fun AboutPreview() = OpenTuneTheme {
    val nothing = object : OtherApps {
        override fun open(address: String) = true
        override fun write(subject: String, body: String) = true
        override fun pay() = true
        override fun share(title: String, text: String) = true
    }
    AboutContent(MelofyBuild("1.0", 1, "Preview"), PaddingValues(top = 24.dp), {}, {}, nothing)
}
