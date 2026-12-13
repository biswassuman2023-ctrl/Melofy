package com.opentune.app.ui.glass

import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.ui.assertNear
import com.opentune.app.ui.colorAt
import com.opentune.app.ui.theme.EffectsPolicy
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.openTuneColors
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** What a glass panel really looks like on this version of Android. */
@RunWith(AndroidJUnit4::class)
class GlassFallbackTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val colors = openTuneColors(isDark = true)
    private val panel get() = composeRule.onNodeWithTag(PANEL)

    @Test
    fun askedForSolidPanelsNothingShowsThrough() {
        show(EffectsPolicy(solidPanels = true)) { Panel(halfRedHalfBlue()) }
        assertNear(colors.solid, panel.colorAt(0.25f, 0.5f), within = 0.01f)
        assertNear(colors.solid, panel.colorAt(0.75f, 0.5f), within = 0.01f)
    }

    @Test
    fun turningSolidPanelsOnTakesEffectAtOnce() {
        var effects by mutableStateOf(EffectsPolicy())
        composeRule.setContent { OpenTuneTheme(darkTheme = true, effects = effects) { Panel(halfRedHalfBlue()) } }
        composeRule.waitForIdle()
        effects = EffectsPolicy(solidPanels = true)
        assertNear(colors.solid, panel.colorAt(0.25f, 0.5f), within = 0.01f)
    }

    @Test
    fun frostShowsTheCoversLightThatLiesBehindIt() {
        show { Panel(halfRedHalfBlue()) }
        val left = panel.colorAt(0.25f, 0.6f)
        val right = panel.colorAt(0.75f, 0.6f)
        assertTrue("$left isn't red", left.red > left.blue + 0.08f)
        assertTrue("$right isn't blue", right.blue > right.red + 0.08f)
    }

    @Test
    fun aWhiteCoverIsDimmedBehindDarkGlass() {
        show { Panel(StillBackdrop { size, _ -> drawRect(Color.White, size = size) }) }
        val seen = panel.colorAt(0.5f, 0.6f)
        assertTrue("$seen is too bright for white text", maxOf(seen.red, seen.green, seen.blue) < 0.35f)
    }

    @Test
    fun overMovingContentOldAndroidGetsAStrongTint() {
        if (blursLive) return
        show { PanelOverList(LazyListState()) }
        val seen = panel.colorAt(0.5f, 0.5f)
        assertNear(colors.solid.copy(alpha = 0.92f).compositeOver(Color.Red), seen, within = 0.04f)
    }

    @Test
    fun overMovingContentNewAndroidBlursIt() {
        if (!blursLive) return
        show { PanelOver { Stripes() } }
        val across = (40..60).map { panel.colorAt(it / 100f, 0.5f).red }
        assertTrue("stripes can still be seen: $across", across.max() - across.min() < 0.06f)
    }

    @Test
    fun theBlurKeepsUpWithScrolling() {
        if (!blursLive) return
        val list = LazyListState()
        show { PanelOverList(list) }
        val before = panel.colorAt(0.5f, 0.5f)
        assertTrue("$before isn't red", before.red > before.green + 0.08f)
        composeRule.runOnIdle { runBlocking { list.scrollToItem(1) } }
        val jumped = panel.colorAt(0.5f, 0.5f)
        assertTrue("$jumped isn't green", jumped.green > jumped.red + 0.08f)
        // A few pixels at a time: the rows are moved, not drawn again.
        repeat(30) {
            composeRule.runOnIdle { list.dispatchRawDelta(-ROW_PIXELS / 30f) }
            composeRule.waitForIdle()
        }
        val scrolled = panel.colorAt(0.5f, 0.5f)
        assertTrue("$scrolled isn't red again", scrolled.red > scrolled.green + 0.08f)
    }

    @Test
    fun theLightThemesPanelsAreLight() {
        composeRule.setContent { OpenTuneTheme(darkTheme = false) { Panel(halfRedHalfBlue()) } }
        val seen = panel.colorAt(0.25f, 0.5f)
        assertTrue("$seen", minOf(seen.red, seen.green, seen.blue) > 0.6f)
    }

    @Test
    fun theShadowOfAPanelInAListIsNotCutOffAtItsRow() {
        composeRule.setContent {
            OpenTuneTheme(darkTheme = false) {
                Box(Modifier.size(300.dp).background(Color.White).testTag(PANEL)) {
                    LazyColumn(Modifier.fillMaxSize()) {
                        item { GlassSurface(GlassKind.SLAB, Shape, Modifier.size(300.dp, 150.dp)) { } }
                    }
                }
            }
        }
        val below = panel.colorAt(0.5f, 0.56f)
        val farBelow = panel.colorAt(0.5f, 0.98f)
        assertTrue("$below isn't in shadow ($farBelow isn't either)", below.green < farBelow.green - 0.03f)
    }

    private val blursLive get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    private fun show(effects: EffectsPolicy = EffectsPolicy(), content: @Composable () -> Unit) {
        composeRule.setContent { OpenTuneTheme(darkTheme = true, effects = effects, content = content) }
        composeRule.waitForIdle()
    }

    /** As wide as the panel and lying exactly behind it. */
    private fun halfRedHalfBlue() = StillBackdrop { _, _ ->
        val width = 300.dp.toPx()
        drawRect(Color.Red, size = Size(width / 2, width))
        drawRect(Color.Blue, topLeft = Offset(width / 2, 0f), size = Size(width / 2, width))
    }

    @Composable
    private fun Panel(backdrop: Backdrop) = Box(Modifier.fillMaxSize().background(Color.Black), Alignment.Center) {
        Box(Modifier.onGloballyPositioned { backdrop.place = it }.size(300.dp, 150.dp)) {
            GlassSurface(GlassKind.FROST, Shape, Modifier.fillMaxSize().testTag(PANEL), backdrop) { }
        }
    }

    @Composable
    private fun PanelOver(content: @Composable () -> Unit) {
        val backdrop = rememberLiveBackdrop()
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().liveBackdrop(backdrop)) { content() }
            Box(Modifier.align(Alignment.Center).size(300.dp, 150.dp)) {
                GlassSurface(GlassKind.FROST, Shape, Modifier.fillMaxSize().testTag(PANEL), backdrop) { }
            }
        }
    }

    @Composable
    private fun PanelOverList(list: LazyListState) = PanelOver {
        LazyColumn(Modifier.fillMaxSize(), list, userScrollEnabled = false) {
            items(20) { row ->
                val height = with(LocalDensity.current) { ROW_PIXELS.toDp() }
                Box(Modifier.fillMaxWidth().height(height).background(if (row % 2 == 0) Color.Red else Color.Green))
            }
        }
    }

    @Composable
    private fun Stripes() = Canvas(Modifier.fillMaxSize()) {
        val stripe = 2.dp.toPx()
        drawRect(Color.Black)
        for (index in 0 until (size.width / stripe).toInt() step 2) {
            drawRect(Color.White, Offset(index * stripe, 0f), Size(stripe, size.height))
        }
    }

    private companion object {
        const val PANEL = "panel"
        const val ROW_PIXELS = 4000
        val Shape = RoundedCornerShape(38.dp)
    }
}
