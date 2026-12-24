package com.opentune.app.ui.di

import com.opentune.app.ui.feature.account.CredentialManagerGoogleSignIn
import com.opentune.app.ui.feature.account.GoogleSignIn
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Google's sign-in sheet. Device tests replace it, so none opens it. */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class AccountUiModule {

    @Binds
    abstract fun bindGoogleSignIn(google: CredentialManagerGoogleSignIn): GoogleSignIn
}
