package com.opentune.app.playback.service

import android.content.Context
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.session.CacheBitmapLoader
import com.opentune.app.domain.repository.CoverAddresses
import java.io.IOException
import kotlinx.coroutines.runBlocking

/**
 * Loads the cover for the notification and the lock screen as Media3 does by itself, except that a
 * cover on the user's own server gets its real address just before it is loaded.
 */
@OptIn(UnstableApi::class)
internal fun sessionCovers(context: Context, covers: CoverAddresses): BitmapLoader {
    val source = ResolvingDataSource.Factory(DefaultDataSource.Factory(context)) { spec ->
        val address = runBlocking { covers.resolve(spec.uri.toString()) } ?: throw IOException("This cover can't be reached now")
        spec.withUri(address.toUri())
    }
    return CacheBitmapLoader(DataSourceBitmapLoader.Builder(context).setDataSourceFactory(source).build())
}
