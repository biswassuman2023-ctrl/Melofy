package com.opentune.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.min
import com.opentune.app.R
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter.State
import coil3.request.ImageRequest
import com.opentune.app.ui.theme.OpenTuneTheme

/** Loads covers. Null in previews and most tests, where every cover counts as missing. */
val LocalImageLoader = staticCompositionLocalOf<ImageLoader?> { null }

/**
 * A square cover, filling the space it is given; the caller clips it. While it loads, the cover at
 * [smallUrl] shows if it is already in memory, otherwise plain colour. A cover that is missing, or
 * can't be loaded, becomes Melofy's own: the theme's colour, lit from one corner ([name] picks
 * which), with a quiet note. It never draws words, so nothing on top of it is doubled or crossed.
 * TalkBack passes over it: the song's name is beside it.
 */
@Composable
fun Artwork(url: String?, name: String, modifier: Modifier = Modifier, smallUrl: String? = null) {
    val images = LocalImageLoader.current
    var loading by remember(url, images) { mutableStateOf(if (url == null || images == null) Loading.FAILED else Loading.STARTED) }
    val colors = OpenTuneTheme.colors
    val corner = remember(name) { Math.floorMod(name.hashCode(), CORNERS) }
    val colour = remember(colors, corner) { missingColour(lerp(colors.solid, colors.light, LIT), colors.solid, corner) }
    // A plain box: only the name drawn for a missing cover needs the width, so only it is measured
    // first (a BoxWithConstraints round every cover cost a subcomposition per card and row).
    Box(
        modifier = modifier
            .then(if (loading == Loading.DONE) Modifier else Modifier.background(colour))
            .clearAndSetSemantics { },
        contentAlignment = Alignment.BottomStart,
    ) {
        if (loading == Loading.FAILED) {
            BoxWithConstraints(Modifier.matchParentSize()) { MissingNote(min(maxWidth, maxHeight), maxWidth >= BigCover) }
        }
        if (url != null && images != null) {
            AsyncImage(
                model = rememberRequest(url, smallUrl),
                contentDescription = null,
                imageLoader = images,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                onState = { loading = it.loading },
            )
        }
    }
}

private enum class Loading { STARTED, DONE, FAILED }

private val State.loading: Loading
    get() = when (this) {
        is State.Success -> Loading.DONE
        is State.Error -> Loading.FAILED
        is State.Loading, State.Empty -> Loading.STARTED
    }

@Composable
private fun rememberRequest(url: String, smallUrl: String?): ImageRequest {
    val context = LocalContext.current
    return remember(context, url, smallUrl) {
        ImageRequest.Builder(context).data(url).placeholderMemoryCacheKey(smallUrl).build()
    }
}

/** The note on a missing cover: about a quarter of its side, and higher on a big one, clear of words laid over its foot. */
@Composable
private fun BoxScope.MissingNote(side: Dp, big: Boolean) {
    Icon(
        painterResource(R.drawable.ic_cover_missing),
        contentDescription = null,
        tint = OpenTuneTheme.colors.textSecondary.copy(alpha = NOTE_ALPHA),
        modifier = Modifier
            .align(if (big) HighOnBig else Alignment.Center)
            .size((side * NOTE_SIZE).coerceIn(NoteLeast, NoteMost)),
    )
}

/** Light from one of four corners into the theme's solid colour. */
private fun missingColour(lit: Color, deep: Color, corner: Int): Brush {
    val (start, end) = when (corner) {
        0 -> Offset.Zero to Offset.Infinite
        1 -> Offset(Float.POSITIVE_INFINITY, 0f) to Offset(0f, Float.POSITIVE_INFINITY)
        2 -> Offset(0f, Float.POSITIVE_INFINITY) to Offset(Float.POSITIVE_INFINITY, 0f)
        else -> Offset.Infinite to Offset.Zero
    }
    return Brush.linearGradient(listOf(lit, deep), start, end)
}

private const val CORNERS = 4
private const val LIT = 0.35f
private const val NOTE_SIZE = 0.24f
private const val NOTE_ALPHA = 0.55f
private val NoteLeast = 14.dp
private val NoteMost = 64.dp
private val HighOnBig = BiasAlignment(0f, -0.36f)
private val BigCover = 240.dp

@Preview
@Composable
private fun MissingArtworkPreview() {
    OpenTuneTheme { Artwork(url = null, name = "Low Signal", modifier = Modifier.fillMaxSize()) }
}
