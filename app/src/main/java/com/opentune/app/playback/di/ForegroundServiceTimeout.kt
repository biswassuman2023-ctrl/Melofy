package com.opentune.app.playback.di

import javax.inject.Qualifier

/**
 * How long (ms) the playback service stays in the foreground after playback pauses, stops or
 * fails. Production uses Media3's default (and maximum), 10 minutes; tests inject a short value.
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ForegroundServiceTimeout
