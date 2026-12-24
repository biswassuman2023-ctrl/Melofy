package com.opentune.app.ui.feature.browse

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import com.opentune.app.R
import com.opentune.app.domain.model.MoodCategory
import com.opentune.app.ui.components.LocalImageLoader
import com.opentune.app.ui.light.Oklch
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.Space

/** The colours of one mood's card, all of the source's own hue for it. */
internal data class MoodTint(
    /** The solid panel, a little deeper at its top, where the name is. */
    val panelTop: Color,
    val panelFoot: Color,
    /** What white becomes in the photograph; black stays black. */
    val photo: Color,
    /** Behind the photograph, and over its top for the name. */
    val deep: Color,
)

/** The hue of the source's own colour, or one from the name when it gives none (or a grey). */
internal fun moodHue(argb: Long?, title: String): Float {
    val given = argb?.let { Oklch.from(Color(it.toInt())) }?.takeIf { it.chroma >= GREY }
    return given?.hue ?: Math.floorMod(title.hashCode(), 360).toFloat()
}

internal fun moodTintOf(argb: Long?, title: String): MoodTint {
    // A yellow this deep turns olive, so yellows lean to gold; their order stays.
    val hue = moodHue(argb, title).let { if (it in GOLD..LIME) GOLD + (it - GOLD) * 0.45f else it }
    val given = argb?.let { Oklch.from(Color(it.toInt())).chroma } ?: 0f
    val chroma = if (given < GREY) UsualChroma else given.coerceIn(0.10f, 0.19f)
    return MoodTint(
        panelTop = Oklch(0.55f, chroma, hue).toColor(),
        panelFoot = Oklch(0.72f, chroma, hue).toColor(),
        photo = Oklch(0.89f, chroma * 0.75f, hue).toColor(),
        deep = Oklch(0.24f, chroma * 0.45f, hue).toColor(),
    )
}

/**
 * A mood, on Home and in Explore: a panel in the mood's colour beside a photograph printed in the same
 * colour, the mood's name across the top of both. The photograph ([picture]) is the cover of a
 * playlist of that mood, so any words in it are the playlist's own. Until it is there, and for a
 * mood without one, the same card stands in its colours with a quiet note.
 */
@Composable
internal fun MoodCard(mood: MoodCategory, picture: String?, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val tint = remember(mood.colour, mood.title) { moodTintOf(mood.colour, mood.title) }
    BoxWithConstraints(
        modifier
            .clickable(interactionSource = null, indication = TilePress, role = Role.Button, onClick = onOpen)
            .clip(TileShape)
            .background(Brush.verticalGradient(listOf(tint.panelTop, tint.panelFoot)))
            .border(1.dp, Rim, TileShape),
    ) {
        // On a wide card the photograph keeps its shape and the panel takes the rest.
        val photo = min(maxWidth * PHOTO_WIDTH, maxHeight * WIDEST_PHOTO)
        Photo(picture, tint, Modifier.align(Alignment.CenterEnd).width(photo).fillMaxHeight())
        Text(
            mood.title,
            style = OpenTuneType.Song,
            color = OnPicture,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.TopStart).padding(horizontal = Space.Medium, vertical = 10.dp),
        )
    }
}

@Composable
private fun Photo(picture: String?, tint: MoodTint, modifier: Modifier) {
    val images = LocalImageLoader.current
    var shown by remember(picture) { mutableStateOf(false) }
    val print = remember(tint) { printedIn(tint.photo) }
    val alpha by animateFloatAsState(
        if (shown) 1f else 0f,
        if (OpenTuneTheme.effects.lessMotion) snap() else tween(FADE_MILLIS),
        label = "mood picture",
    )
    Box(modifier.background(tint.deep), contentAlignment = Alignment.Center) {
        Icon(
            painterResource(R.drawable.ic_cover_missing),
            contentDescription = null,
            tint = tint.panelTop,
            modifier = Modifier.size(34.dp).graphicsLayer { this.alpha = 1f - alpha },
        )
        if (picture != null && images != null) {
            AsyncImage(
                model = picture,
                contentDescription = null,
                imageLoader = images,
                modifier = Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha },
                contentScale = ContentScale.Crop,
                alignment = PhotoCrop,
                colorFilter = print,
                onState = { shown = it is AsyncImagePainter.State.Success },
            )
        }
        Box(Modifier.fillMaxSize().background(remember(tint) { Brush.verticalGradient(0f to tint.deep.copy(alpha = 0.66f), 0.52f to tint.deep.copy(alpha = 0f)) }))
    }
}

/** One ink on black: how light each part is, a little firmer in contrast, times [ink]. */
private fun printedIn(ink: Color): ColorFilter {
    fun row(part: Float) = floatArrayOf(0.299f * PUNCH * part, 0.587f * PUNCH * part, 0.114f * PUNCH * part, 0f, -10f * part)
    return ColorFilter.colorMatrix(ColorMatrix(row(ink.red) + row(ink.green) + row(ink.blue) + floatArrayOf(0f, 0f, 0f, 1f, 0f)))
}

private const val GREY = 0.02f
private const val GOLD = 68f
private const val LIME = 118f
private const val UsualChroma = 0.13f
private const val PHOTO_WIDTH = 0.72f
private const val WIDEST_PHOTO = 1.9f
private const val PUNCH = 1.2f
private const val FADE_MILLIS = 260

/** A little below the middle: a cover's words are at its foot, its publisher's mark at its top. */
private val PhotoCrop = BiasAlignment(0f, 0.3f)
private val Rim = Color.White.copy(alpha = 0.10f)
