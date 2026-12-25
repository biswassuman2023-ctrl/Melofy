package com.opentune.app.ui.glass

import android.os.Build
import com.opentune.app.ui.theme.EffectsPolicy

/** The kinds of glass in Melofy. */
enum class GlassKind {
    /** Frosted: the player's controls, the queue, the search field. */
    FROST,

    /** Smoked: frost that is dark and quiet, for what floats over everything: the dock and the account switcher. */
    SMOKE,

    /** Clear and dark: round buttons over a cover. */
    LENS,

    /** Clear and pale: the seek bar. */
    ROD,

    /** Clear and thick, round a cover. */
    SLAB,
}

/** How a panel is really drawn on this phone, now. */
internal enum class GlassLook { STILL, LIVE, TINTED, CLEAR, SOLID }

internal fun glassLook(
    kind: GlassKind,
    backdrop: Backdrop?,
    effects: EffectsPolicy,
    androidVersion: Int = Build.VERSION.SDK_INT,
): GlassLook = when {
    effects.solidPanels -> GlassLook.SOLID
    kind != GlassKind.FROST && kind != GlassKind.SMOKE -> GlassLook.CLEAR
    backdrop is StillBackdrop -> GlassLook.STILL
    (backdrop is LiveBackdrop || backdrop is SharedBlur) && androidVersion >= Build.VERSION_CODES.S -> GlassLook.LIVE
    else -> GlassLook.TINTED
}
