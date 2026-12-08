package com.opentune.app.playback.source

import javax.inject.Qualifier

/** The data source factory [SongStreamDataSource] reads resolved stream URLs through. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class StreamUpstream
