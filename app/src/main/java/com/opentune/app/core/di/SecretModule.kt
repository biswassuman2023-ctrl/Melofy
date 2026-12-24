package com.opentune.app.core.di

import com.opentune.app.core.secret.KeystoreSecretBox
import com.opentune.app.core.secret.SecretBox
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** What locks sign-ins on disk: the user's music server's and their Melofy account's. */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class SecretModule {

    @Binds
    abstract fun bindSecretBox(box: KeystoreSecretBox): SecretBox
}
