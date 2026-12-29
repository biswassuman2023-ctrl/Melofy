package com.opentune.app

import android.app.SearchManager
import android.app.UiModeManager
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.MediaStore
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import coil3.ImageLoader
import com.opentune.app.domain.model.Appearance
import com.opentune.app.domain.model.ThemeChoice
import com.opentune.app.domain.repository.AppIconRepository
import com.opentune.app.ui.AppViewModel
import com.opentune.app.ui.OpenTuneApp
import com.opentune.app.ui.components.LocalImageLoader
import com.opentune.app.ui.feature.importing.FileImportViewModel
import com.opentune.app.ui.feature.importing.ImportViewModel
import com.opentune.app.ui.feature.library.LibraryActionsViewModel
import com.opentune.app.ui.feature.lyrics.LyricsViewModel
import com.opentune.app.ui.feature.player.PlayerViewModel
import com.opentune.app.ui.feature.search.SearchViewModel
import com.opentune.app.ui.feature.update.UpdateViewModel
import com.opentune.app.ui.launch.BehindLaunchGlass
import com.opentune.app.ui.launch.LaunchGlass
import com.opentune.app.ui.mascot.LocalPlayingCover
import com.opentune.app.ui.mascot.LocalSettingsColour
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.effectsPolicy
import com.opentune.app.ui.theme.rememberDeviceEffects
import dagger.Lazy
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var images: Lazy<ImageLoader>

    private val viewModel: AppViewModel by viewModels()
    private val player: PlayerViewModel by viewModels()
    private val search: SearchViewModel by viewModels()
    private val library: LibraryActionsViewModel by viewModels()
    private val lyrics: LyricsViewModel by viewModels()
    private val imports: ImportViewModel by viewModels()
    private val files: FileImportViewModel by viewModels()
    private val updates: UpdateViewModel by viewModels()
    private var hasContent = false

    /** Only when Melofy itself starts: not when its screen is made anew or opened again, or was asked for something. */
    private var glass: LaunchGlass? = null

    /** What somebody asked the phone to play in Melofy, until Search has been opened with it. */
    private var spoken by mutableStateOf<String?>(null)

    /** A link shared from another app, until its import has been opened. */
    private var shared by mutableStateOf<String?>(null)

    @Inject lateinit var appIcon: AppIconRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Not again when the activity is made anew for the same request.
        if (savedInstanceState == null) take(intent)
        if (savedInstanceState == null && !hasStarted && spoken == null && shared == null) {
            glass = LaunchGlass().also { glass -> fullyDrawnReporter.addOnReportDrawnListener { glass.isReady = true } }
        }
        hasStarted = true
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.keepLibraryFresh() } }
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { updates.keepLooking() } }
        enableEdgeToEdge()
        setContent {
            val appearance by viewModel.appearance.collectAsStateWithLifecycle()
            appearance?.let {
                ThemedApp(it)
                SideEffect { hasContent = true }
            }
        }
        waitForContent()
    }

    override fun onStop() {
        super.onStop()
        // An app icon chosen in Settings takes effect now, because doing it earlier would close this screen.
        if (!isChangingConfigurations) appIcon.onLeft()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        take(intent)
    }

    private fun take(intent: Intent) {
        spoken = intent.spokenWords()
        // Opened again from the recent apps, Android repeats the intent it was first opened with.
        val old = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        shared = intent.takeIf { it.action == Intent.ACTION_SEND && !old }?.getStringExtra(Intent.EXTRA_TEXT)?.take(ShareActivity.LONGEST)
    }

    private fun Intent.spokenWords(): String? =
        takeIf { action == MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH }
            ?.getStringExtra(SearchManager.QUERY)?.trim()?.take(LONGEST_WORDS)?.ifEmpty { null }

    /**
     * Draws nothing until the saved look is read (a few milliseconds), so no wrong theme flashes.
     * If that fails to come, the app opens anyway.
     */
    private fun waitForContent() {
        val content = findViewById<View>(android.R.id.content)
        val latest = SystemClock.uptimeMillis() + LONGEST_WAIT_MILLIS
        content.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                val ready = hasContent || SystemClock.uptimeMillis() >= latest
                if (ready) content.viewTreeObserver.removeOnPreDrawListener(this)
                return ready
            }
        })
    }

    @Composable
    private fun ThemedApp(appearance: Appearance) {
        val dark = when (appearance.theme) {
            ThemeChoice.SYSTEM -> isSystemInDarkTheme()
            ThemeChoice.DARK -> true
            ThemeChoice.LIGHT -> false
        }
        DisposableEffect(dark) {
            showSystemBars(dark)
            onDispose { }
        }
        LaunchedEffect(appearance.theme) { matchLaunchScreen(appearance.theme) }
        val light by player.light.collectAsStateWithLifecycle()
        OpenTuneTheme(
            darkTheme = dark,
            effects = effectsPolicy(appearance, rememberDeviceEffects()),
            cover = light?.colours,
        ) {
            CompositionLocalProvider(
                LocalImageLoader provides images.get(),
                LocalSettingsColour provides appearance.settingsColour,
                LocalPlayingCover provides light?.colours,
            ) {
                val app = @Composable {
                    OpenTuneApp(
                        player, search, library, lyrics, imports, files, updates,
                        spoken = spoken, onSpokenSearched = { spoken = null },
                        shared = shared, onSharedOpened = { shared = null },
                    )
                }
                glass?.let { BehindLaunchGlass(it, app) } ?: app()
            }
        }
    }

    /** Status and navigation bar icons that can be read on the app's own theme, not the phone's. */
    private fun showSystemBars(dark: Boolean) = enableEdgeToEdge(
        statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
        navigationBarStyle = SystemBarStyle.auto(NAVIGATION_SCRIM_LIGHT, NAVIGATION_SCRIM_DARK) { dark },
    )

    /**
     * Tells Android 12 and later which theme the user chose, so the next launch screen already has
     * it. Android 10 and 11 always launch in the phone's own theme.
     */
    private fun matchLaunchScreen(theme: ThemeChoice) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        getSystemService(UiModeManager::class.java).setApplicationNightMode(
            when (theme) {
                ThemeChoice.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
                ThemeChoice.DARK -> UiModeManager.MODE_NIGHT_YES
                ThemeChoice.LIGHT -> UiModeManager.MODE_NIGHT_NO
            },
        )
    }

    private companion object {
        /** Whether this process has shown a screen before. */
        var hasStarted = false

        const val LONGEST_WAIT_MILLIS = 1_000L
        const val LONGEST_WORDS = 200

        /** Android's own scrims behind the three-button navigation bar. */
        val NAVIGATION_SCRIM_LIGHT = Color.argb(0xe6, 0xFF, 0xFF, 0xFF)
        val NAVIGATION_SCRIM_DARK = Color.argb(0x80, 0x1b, 0x1b, 0x1b)
    }
}
