package com.opentune.app.data.di

import com.opentune.app.data.browse.CatalogBrowseRepository
import com.opentune.app.domain.repository.BrowseRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Browsing the catalogue (Home's and Explore's sections). Device tests replace it with a fake. */
@Module
@InstallIn(SingletonComponent::class)
abstract class BrowseModule {
    @Binds
    abstract fun bindBrowse(impl: CatalogBrowseRepository): BrowseRepository
}
