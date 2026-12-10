package io.saaaveit.app.domain.usecase

import io.saaaveit.app.data.repository.HistoryRepository
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/**
 * Library "Clear history" action. Returns how many rows were removed so the
 * confirmation sheet can narrate the result. The UI owns the typed-confirmation
 * dialog; the destructive operation lives here.
 */
class ClearHistory
    @Inject
    constructor(
        private val history: HistoryRepository,
    ) {
        suspend operator fun invoke(): Int {
            val count = history.observeAll().first().size
            history.clear()
            return count
        }
    }
