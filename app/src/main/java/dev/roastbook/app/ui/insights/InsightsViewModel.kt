package dev.roastbook.app.ui.insights

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.roastbook.app.data.db.HistoryFilter
import dev.roastbook.app.data.repo.CoffeeRepository
import dev.roastbook.app.reminders.PendingActions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** The averages, recomputed as ratings change, and the way from one of them to its coffees. */
@HiltViewModel
class InsightsViewModel @Inject constructor(repo: CoffeeRepository, private val pending: PendingActions) : ViewModel() {
    /** Null until the first read; then [Loaded.insights] is null while nothing has been rated. */
    data class Loaded(val insights: Insights?)

    // Off the main thread: this follows every change to the journal, not only a visit to Insights.
    val state: StateFlow<Loaded?> = repo.rated().map { Loaded(Insights.from(it)) }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** Asks the journal to show only the coffees that share [value], rated or not. */
    fun show(trait: Trait, value: String) {
        pending.journalFilter.value = when (trait) {
            Trait.ORIGIN -> HistoryFilter(originCountry = value)
            Trait.PROCESS -> HistoryFilter(process = value)
            Trait.ROASTER -> HistoryFilter(roaster = value)
            Trait.ROAST_LEVEL -> HistoryFilter(roastLevel = value)
        }
    }
}
