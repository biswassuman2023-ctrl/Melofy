package com.opentune.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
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
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.SongText
import com.opentune.app.ui.theme.Space

/** Loads covers. Null in previews and most tests, where every cover counts as missing. */
val LocalImageLoader = staticCompositionLocalOf<ImageLoader?> { null }

/**
 * A square cover, filling the space it is given; the caller clips it. While it loads, the cover at
 * [smallUrl] shows if it is already in memory, otherwise plain colour. A cover that is missing, or
 * can't be loaded, becomes [name] on colour. TalkBack passes over it: the song's name is beside it.
 */
@Composable
fun Artwork(url: String?, name: String, modifier: Modifier = Modifier, smallUrl: String? = null) {
    val images = LocalImageLoader.current
    var loading by remember(url, images) { mutableStateOf(if (url == null || images == null) Loading.FAILED else Loading.STARTED) }
    val colors = OpenTuneTheme.colors
    val colour = remember(colors) { Brush.linearGradient(listOf(lerp(colors.solid, colors.light, 0.25f), colors.solid)) }
    BoxWithConstraints(
        modifier = modifier
            .then(if (loading == Loading.DONE) Modifier else Modifier.background(colour))
            .clearAndSetSemantics { },
        contentAlignment = Alignment.BottomStart,
    ) {
        if (loading == Loading.FAILED) CoverName(name, maxWidth)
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

/** The whole name on a big cover, or its first letter on a small one. */
@Composable
private fun CoverName(name: String, width: Dp) {
    val color = OpenTuneTheme.colors.text
    val start = name.trim()
    if (width < SmallCover) {
        val letter = if (start.isEmpty()) "" else start.substring(0, start.offsetByCodePoints(0, 1))
        Box(Modifier.fillMaxSize(), Alignment.Center) {
            SongText(letter.uppercase(), OpenTuneType.Section, color = color)
        }
    } else {
        val style = if (width < BigCover) OpenTuneType.Section else OpenTuneType.Hero
        SongText(start, style, Modifier.padding(if (width < BigCover) Space.Medium else Space.XLarge), color, maxLines = 3)
    }
}

private val SmallCover = 88.dp
private val BigCover = 240.dp

@Preview
@Composable
private fun MissingArtworkPreview() {
    OpenTuneTheme { Artwork(url = null, name = "Low Signal", modifier = Modifier.fillMaxSize()) }
}
