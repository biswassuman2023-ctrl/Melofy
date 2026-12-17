package com.opentune.app.testing

import android.content.Context
import com.opentune.app.provider.opensubsonic.ServerAccountFile
import com.opentune.app.provider.opensubsonic.ServerAccountModule
import dagger.Module
import dagger.Provides
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import java.io.File
import java.util.UUID
import javax.inject.Singleton

/** Every test starts with no music server, and leaves none behind for the next. */
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [ServerAccountModule::class])
internal object TestServerAccountModule {

    @Provides
    @Singleton
    @ServerAccountFile
    fun provideAccountFile(@ApplicationContext context: Context) = File(context.cacheDir, "test-server/${UUID.randomUUID()}")
}
