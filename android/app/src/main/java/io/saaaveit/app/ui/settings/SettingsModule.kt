package io.saaaveit.app.ui.settings

import dagger.Binds
import dagger.BindsOptionalOf
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.saaaveit.app.engine.MediaEngine
import javax.inject.Singleton

/** Local Hilt bindings for the Settings platform ports. */
@Module
@InstallIn(SingletonComponent::class)
abstract class SettingsModule {
    @Binds
    @Singleton
    abstract fun bindSettingsSystem(implementation: AndroidSettingsSystem): SettingsSystem

    /**
     * The engine binding belongs to workstream A. Declaring it optional here
     * keeps Settings compilable before A lands and picks the binding up
     * automatically once A installs it.
     */
    @BindsOptionalOf
    abstract fun optionalMediaEngine(): MediaEngine
}
