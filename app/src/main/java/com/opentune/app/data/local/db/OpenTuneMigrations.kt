package com.opentune.app.data.local.db

import androidx.room.migration.Migration

/**
 * All schema migrations, in version order. Empty while the database is at version 1.
 * Add `Migration(n, n + 1)` here together with a test in `OpenTuneDatabaseMigrationTest`.
 */
object OpenTuneMigrations {
    val ALL: Array<Migration> = emptyArray()
}
