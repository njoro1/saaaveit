package io.saaaveit.app.ui.library

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Local Hilt bindings for the Library's platform ports. */
@Module
@InstallIn(SingletonComponent::class)
abstract class LibraryModule {
    @Binds
    @Singleton
    abstract fun bindLibraryActions(implementation: AndroidLibraryActions): LibraryActions
}
