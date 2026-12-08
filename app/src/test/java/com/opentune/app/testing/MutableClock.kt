package com.opentune.app.testing

import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.time.Duration
import kotlin.time.toJavaDuration

/** A clock tests move by hand. */
class MutableClock(var now: Instant = Instant.parse("2026-12-08T10:00:00Z")) : Clock() {
    fun advance(by: Duration) {
        now = now.plus(by.toJavaDuration())
    }

    override fun instant(): Instant = now

    override fun getZone(): ZoneId = ZoneOffset.UTC

    override fun withZone(zone: ZoneId): Clock = this
}
