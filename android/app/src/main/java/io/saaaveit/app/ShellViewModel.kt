package io.saaaveit.app

import android.content.Context
import android.provider.Settings
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.saaaveit.app.data.repository.PreferencesRepository
import io.saaaveit.app.domain.model.AccentName
import io.saaaveit.app.domain.model.AppTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/**
 * Shell-only view of the persisted appearance settings. SettingsScreen owns its
 * own ViewModel and writes the same DataStore, so the shell re-themes on every
 * change without sharing a ViewModel instance with the page.
 *
 * Comfortable spacing is no longer user-configurable: the compact default
 * type/spacing scale is used unconditionally. Reduced motion follows the
 * system "remove animations" setting (`ANIMATOR_DURATION_SCALE == 0`), which
 * is the platform best practice.
 */
@HiltViewModel
class ShellViewModel
    @Inject
    constructor(
        @ApplicationContext context: Context,
        preferences: PreferencesRepository,
    ) : ViewModel() {
        val theme: StateFlow<AppTheme> =
            preferences.theme.stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5_000),
                AppTheme.DARK,
            )
        val accent: StateFlow<AccentName> =
            preferences.accent.stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5_000),
                AccentName.COBALT,
            )
        val comfortable: StateFlow<Boolean> = MutableStateFlow(false)
        val reducedMotion: StateFlow<Boolean> = MutableStateFlow(systemReducedMotion(context))

        private fun systemReducedMotion(context: Context): Boolean =
            runCatching {
                Settings.Global.getFloat(
                    context.contentResolver,
                    Settings.Global.ANIMATOR_DURATION_SCALE,
                    1f,
                ) == 0f
            }.getOrDefault(false)
    }
