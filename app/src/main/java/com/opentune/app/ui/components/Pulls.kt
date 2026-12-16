package com.opentune.app.ui.components

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/** Pulling this up opens something, as the specification's "tap or pull up" says: the queue, the lyrics. */
@Composable
internal fun Modifier.opensWhenPulledUp(onOpen: () -> Unit): Modifier {
    val far = with(LocalDensity.current) { PullUp.toPx() }
    return pulled { distance, speed -> if (distance < -far || speed < -OPEN_FLING) onOpen() }
}

/** Pulling this down closes the sheet it is the head of. */
@Composable
internal fun Modifier.closesWhenPulledDown(onClose: () -> Unit): Modifier {
    val far = with(LocalDensity.current) { PullDown.toPx() }
    return pulled { distance, speed -> if (distance > far || speed > CLOSE_FLING) onClose() }
}

@Composable
private fun Modifier.pulled(onLetGo: (distance: Float, speed: Float) -> Unit): Modifier {
    var distance by remember { mutableFloatStateOf(0f) }
    return draggable(
        state = rememberDraggableState { distance += it },
        orientation = Orientation.Vertical,
        onDragStarted = { distance = 0f },
        onDragStopped = { speed -> onLetGo(distance, speed) },
    )
}

private val PullUp = 40.dp
private val PullDown = 72.dp
private const val OPEN_FLING = 800f
private const val CLOSE_FLING = 1_200f
