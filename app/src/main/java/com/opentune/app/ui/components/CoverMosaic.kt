package com.opentune.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.opentune.app.domain.model.CoverOf

/**
 * Up to five covers as one wide picture, twice as wide as high: the first is a large square, the
 * others share the square beside it. The caller gives its size and corners. TalkBack passes over it.
 */
@Composable
internal fun CoverMosaic(covers: List<CoverOf>, modifier: Modifier = Modifier) {
    val rest = covers.drop(1).take(MOST_BESIDE)
    Row(modifier.clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(Seam)) {
        Tile(covers.firstOrNull(), Modifier.weight(1f).fillMaxHeight())
        if (rest.isNotEmpty()) {
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(Seam)) {
                rest.inLines().forEach { line ->
                    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Seam)) {
                        line.forEach { Tile(it, Modifier.weight(1f).fillMaxHeight()) }
                    }
                }
            }
        }
    }
}

/** A playlist's picture: one cover, or four as a square when it has that many. */
@Composable
internal fun SquareMosaic(covers: List<CoverOf>, modifier: Modifier = Modifier) {
    if (covers.size < FOUR) {
        Tile(covers.firstOrNull(), modifier.clearAndSetSemantics { })
        return
    }
    Column(modifier.clearAndSetSemantics { }, verticalArrangement = Arrangement.spacedBy(Seam)) {
        covers.take(FOUR).chunked(2).forEach { line ->
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Seam)) {
                line.forEach { Tile(it, Modifier.weight(1f).fillMaxHeight()) }
            }
        }
    }
}

@Composable
private fun Tile(cover: CoverOf?, modifier: Modifier) = Box(modifier.clipToBounds()) {
    Artwork(cover?.url, cover?.name.orEmpty(), Modifier.fillMaxSize())
}

/** One cover: a square. Two: one over the other. Three: one over two. Four: two over two. */
private fun <T> List<T>.inLines(): List<List<T>> = when (size) {
    0, 1 -> listOf(this)
    2 -> listOf(take(1), drop(1))
    else -> listOf(dropLast(2), takeLast(2))
}

private val Seam = 2.dp
private const val MOST_BESIDE = 4
private const val FOUR = 4
