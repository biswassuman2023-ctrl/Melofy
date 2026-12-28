package com.opentune.app.ui.feature.about

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.toRoute
import com.opentune.app.R
import com.opentune.app.core.common.dispatcher.IoDispatcher
import com.opentune.app.ui.feature.settings.LinkRow
import com.opentune.app.ui.feature.settings.Note
import com.opentune.app.ui.feature.settings.SectionTitle
import com.opentune.app.ui.feature.settings.SettingsPage
import com.opentune.app.ui.navigation.LicenceTextRoute
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.Space
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

/** What others made and Melofy uses, each with its licence. */
@Composable
fun LicencesScreen(padding: PaddingValues, onBack: () -> Unit, onOpen: (OpenSourcePart) -> Unit, modifier: Modifier = Modifier) =
    SettingsPage(stringResource(R.string.about_licences), padding, onBack, modifier) {
        Note(stringResource(R.string.parts_note))
        PartGroup.entries.forEachIndexed { index, group ->
            SectionTitle(stringResource(group.title), first = index == 0)
            OpenSourceParts.filter { it.group == group }.forEachIndexed { row, part ->
                LinkRow(part.name, "${part.licence.title}\n${part.by}", { onOpen(part) }, divided = row > 0, chevron = true)
            }
        }
    }

/** The words of one part's licence, read from the copy that ships inside Melofy. */
@HiltViewModel
class LicenceViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:IoDispatcher private val io: CoroutineDispatcher,
    saved: SavedStateHandle,
) : ViewModel() {
    val part: OpenSourcePart = saved.toRoute<LicenceTextRoute>().part.let { id -> OpenSourceParts.firstOrNull { it.id == id } ?: OpenSourceParts.first() }

    /** Null when it can't be read. */
    val text: Flow<String?> = flow {
        val file = part.licence.file ?: return@flow emit("")
        emit(
            try {
                context.assets.open("licences/$file").bufferedReader().use { it.readText() }
            } catch (_: IOException) {
                null
            },
        )
    }.flowOn(io)
}

@Composable
fun LicenceScreen(viewModel: LicenceViewModel, padding: PaddingValues, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val text by viewModel.text.collectAsStateWithLifecycle(initialValue = "")
    val context = LocalContext.current
    val apps = remember(context) { AndroidOtherApps(context) }
    LicenceContent(viewModel.part, text, padding, onBack, apps, modifier)
}

/** [text] is empty while it is read or when it is only online, null if it couldn't be read. */
@Composable
fun LicenceContent(part: OpenSourcePart, text: String?, padding: PaddingValues, onBack: () -> Unit, apps: OtherApps, modifier: Modifier = Modifier) =
    AboutMessages(modifier) { say ->
        val cannotOpen = stringResource(R.string.about_cannot_open)
        fun open(page: String) {
            if (!apps.open(page)) say(cannotOpen)
        }
        SettingsPage(part.name, padding, onBack) {
            Note(stringResource(R.string.parts_by, part.by, part.licence.title))
            LinkRow(stringResource(R.string.parts_project), part.page.substringAfter("://"), { open(part.page) }, divided = false)
            part.licence.page?.let { page -> LinkRow(stringResource(R.string.parts_terms), page.substringAfter("://"), { open(page) }) }
            if (text == null) {
                Text(stringResource(R.string.licence_unreadable), style = OpenTuneType.Artist, color = OpenTuneTheme.colors.error, modifier = Modifier.padding(vertical = Space.Large))
            } else {
                val paragraphs = remember(text) { paragraphsOf(text) }
                // Some licences are very long: the page opens with their beginning, and the rest follows a little with each frame.
                var shown by remember(text) { mutableIntStateOf(AT_ONCE) }
                LaunchedEffect(paragraphs) {
                    while (shown < paragraphs.size) withFrameNanos { shown += AT_ONCE }
                }
                SelectionContainer(Modifier.padding(vertical = Space.Large)) {
                    Column(verticalArrangement = Arrangement.spacedBy(Space.Medium)) {
                        paragraphs.take(shown).forEach { Text(it, style = OpenTuneType.Artist, color = OpenTuneTheme.colors.textSecondary) }
                    }
                }
            }
        }
    }

private const val AT_ONCE = 30

/** A licence's own words, with the line breaks of an 80-letter page taken out inside each paragraph. */
internal fun paragraphsOf(text: String): List<String> =
    text.replace("\r\n", "\n").split(Regex("\n[ \t]*\n")).map { it.trim().split(Regex("\\s+")).joinToString(" ") }.filter { it.any(Char::isLetterOrDigit) }
