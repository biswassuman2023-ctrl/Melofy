package com.opentune.app.ui.feature.nowplaying

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Velocity
import com.opentune.app.ui.theme.EffectsPolicy

/**
 * Below the rod the player scrolls when it must. Pulled down further than it scrolls, the player
 * follows the finger toward the dock, as it does when the cover is dragged. A pull that starts on
 * the control glass never closes it: that is where fingers press buttons.
 */
internal class PullToClose(private val sheet: PlayerSheetState, private val effects: EffectsPolicy) : NestedScrollConnection {

    /** Whether the gesture under way began on the control glass. */
    var onControls = false

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput || !sheet.isDragged) return Offset.Zero
        // While the player is being pulled, every movement moves it, back up included.
        sheet.dragBy(-available.y)
        return available
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput || available.y <= 0f || onControls) return Offset.Zero
        sheet.startDrag()
        sheet.dragBy(-available.y)
        return available
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (!sheet.isDragged) return Velocity.Zero
        sheet.release(-available.y, effects)
        return available
    }
}

/** Marks gestures that start here, so that [PullToClose] leaves them to scroll alone. */
internal fun Modifier.startsNoClose(pull: PullToClose): Modifier = pointerInput(pull) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        pull.onControls = true
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
        } while (event.changes.any { it.pressed })
        pull.onControls = false
    }
}
