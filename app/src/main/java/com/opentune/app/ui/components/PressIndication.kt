package com.opentune.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.Interaction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.unit.dp
import com.opentune.app.ui.theme.LocalEffectsPolicy
import com.opentune.app.ui.theme.Motion
import kotlinx.coroutines.launch

/**
 * How things answer the finger: a faint patch of [shape] at once and, when [shrinks], becoming a
 * little smaller. A thing chosen with a keyboard gets a line round it.
 */
data class PressIndication(private val shape: Shape, private val shrinks: Boolean = false) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = PressNode(interactionSource, shape, shrinks)
}

private class PressNode(
    private val interactions: InteractionSource,
    private val shape: Shape,
    private val shrinks: Boolean,
) : Modifier.Node(), DrawModifierNode, CompositionLocalConsumerModifierNode {

    private val pressed = Animatable(0f)
    private var presses by mutableIntStateOf(0)
    private var hovers by mutableIntStateOf(0)
    private var focuses by mutableIntStateOf(0)

    override fun onAttach() {
        coroutineScope.launch { interactions.interactions.collect(::take) }
    }

    private fun take(interaction: Interaction) {
        when (interaction) {
            is PressInteraction.Press -> press(+1)
            is PressInteraction.Release, is PressInteraction.Cancel -> press(-1)
            is HoverInteraction.Enter -> hovers++
            is HoverInteraction.Exit -> hovers--
            is FocusInteraction.Focus -> focuses++
            is FocusInteraction.Unfocus -> focuses--
        }
    }

    private fun press(change: Int) {
        presses += change
        coroutineScope.launch { pressed.animateTo(if (presses > 0) 1f else 0f, tween(Motion.PRESS)) }
    }

    override fun ContentDrawScope.draw() {
        val color = currentValueOf(LocalContentColor)
        val still = !shrinks || currentValueOf(LocalEffectsPolicy).lessMotion
        val outline = shape.createOutline(size, layoutDirection, this)
        scale(if (still) 1f else 1f - (1f - Motion.PRESS_SCALE) * pressed.value) {
            this@draw.drawContent()
            val tint = PRESSED * pressed.value + if (hovers > 0) HOVERED else 0f
            if (tint > 0f) drawOutline(outline, color.copy(alpha = tint))
            if (focuses > 0) drawOutline(outline, color, style = Stroke(2.dp.toPx()))
        }
    }

    private companion object {
        const val PRESSED = 0.08f
        const val HOVERED = 0.05f
    }
}
