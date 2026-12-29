package com.trazo.android.ui.journal

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.trazo.android.R
import com.trazo.android.data.model.Achievements
import com.trazo.android.data.model.JournalCard
import com.trazo.android.data.model.JournalDetail
import com.trazo.android.data.model.JournalMemory
import com.trazo.android.data.model.PeriodStats
import com.trazo.android.data.net.ApiError
import com.trazo.android.data.net.ApiResult
import com.trazo.android.data.net.ErrorKind
import com.trazo.android.data.repo.JournalRepository
import com.trazo.android.diagnostics.launchGuarded
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.LocalDate
import java.time.YearMonth

/** One read from the server: what is on screen stays while it is refreshed. */
data class Loaded<T>(val loading: Boolean = true, val value: T? = null, val error: ApiError? = null, val unsupported: Boolean = false)

private fun <T> Loaded<T>.after(result: ApiResult<T>): Loaded<T> = when (result) {
    is ApiResult.Success -> Loaded(false, result.value)
    is ApiResult.Failure -> Loaded(false, value, result.error, result.error.isMissingRoute())
}

data class JournalUiState(
    val loading: Boolean = true,
    val items: List<JournalCard> = emptyList(),
    val nextCursor: String? = null,
    val memory: JournalMemory? = null,
    val loadingMore: Boolean = false,
    val error: ApiError? = null,
    val unsupported: Boolean = false,
    val month: YearMonth = YearMonth.now(),
    /** The workouts of [month]; null while they are not known, so no day is shown as rest by mistake. */
    val monthItems: List<JournalCard>? = null,
    val selectedDay: LocalDate? = null
) {
    val trainedDays: Set<LocalDate> get() = monthItems.orEmpty().mapNotNull { runCatching { LocalDate.parse(it.date) }.getOrNull() }.toSet()

    /** The workouts listed: those of the chosen day, else the history as far as it has been asked for. */
    val shown: List<JournalCard> get() = selectedDay?.let { day -> monthItems.orEmpty().filter { it.date == day.toString() } } ?: items
}

class JournalViewModel(private val journal: JournalRepository, today: LocalDate = LocalDate.now()) : ViewModel() {
    private val _state = MutableStateFlow(JournalUiState(month = YearMonth.from(today)))
    val state: StateFlow<JournalUiState> = _state.asStateFlow()
    private var monthJob: Job? = null

    fun load(): Job {
        _state.update { it.copy(loading = it.items.isEmpty(), error = null) }
        return viewModelScope.launchGuarded(R.string.feature_progress, onFailure = { _state.update { it.copy(loading = false, error = ApiError(ErrorKind.Unknown)) } }) {
            when (val result = journal.page()) {
                is ApiResult.Success -> {
                    val page = result.value
                    _state.update { it.copy(loading = false, items = page.items, nextCursor = page.nextCursor, memory = page.memory, unsupported = false) }
                    loadMonth(_state.value.month)
                }
                is ApiResult.Failure -> _state.update { it.copy(loading = false, error = result.error, unsupported = result.error.isMissingRoute()) }
            }
        }
    }

    fun more() {
        val cursor = _state.value.nextCursor ?: return
        if (_state.value.loadingMore) return
        _state.update { it.copy(loadingMore = true, error = null) }
        viewModelScope.launchGuarded(R.string.feature_progress, onFailure = { _state.update { it.copy(loadingMore = false) } }) {
            when (val result = journal.page(cursor)) {
                is ApiResult.Success -> _state.update { s ->
                    // A workout logged meanwhile can move the pages: nothing is listed twice.
                    s.copy(loadingMore = false, items = (s.items + result.value.items).distinctBy { it.id }, nextCursor = result.value.nextCursor)
                }
                is ApiResult.Failure -> _state.update { it.copy(loadingMore = false, error = result.error) }
            }
        }
    }

    fun showMonth(month: YearMonth) {
        _state.update { it.copy(month = month, monthItems = null, selectedDay = null) }
        loadMonth(month)
    }

    fun select(day: LocalDate?) = _state.update { it.copy(selectedDay = if (it.selectedDay == day) null else day) }

    private fun loadMonth(month: YearMonth) {
        monthJob?.cancel()
        monthJob = viewModelScope.launchGuarded(R.string.feature_progress) {
            when (val result = journal.month(month)) {
                is ApiResult.Success -> _state.update { if (it.month == month) it.copy(monthItems = result.value.items) else it }
                is ApiResult.Failure -> _state.update { it.copy(error = result.error) }
            }
        }
    }
}

class WorkoutDetailViewModel(private val journal: JournalRepository, private val id: String) : ViewModel() {
    private val _state = MutableStateFlow(Loaded<JournalDetail>())
    val state: StateFlow<Loaded<JournalDetail>> = _state.asStateFlow()

    fun load() {
        _state.update { it.copy(loading = it.value == null, error = null) }
        viewModelScope.launchGuarded(R.string.feature_progress, onFailure = { _state.value = Loaded(false, error = ApiError(ErrorKind.Unknown)) }) {
            val result = journal.workout(id)
            // Here a 404 is a workout that is not there (any more), not a missing route.
            _state.update { it.after(result).copy(unsupported = false) }
        }
    }
}

data class AnalysisUiState(val period: String = "30d", val stats: Loaded<PeriodStats> = Loaded())

class AnalysisViewModel(private val journal: JournalRepository) : ViewModel() {
    private val _state = MutableStateFlow(AnalysisUiState())
    val state: StateFlow<AnalysisUiState> = _state.asStateFlow()
    private var job: Job? = null

    fun load(): Job = show(_state.value.period)

    fun show(period: String): Job {
        // Figures of another period are never left under the new title.
        _state.update {
            AnalysisUiState(period, if (it.period == period) it.stats.copy(loading = it.stats.value == null, error = null) else Loaded())
        }
        job?.cancel()
        return viewModelScope.launchGuarded(R.string.feature_progress, onFailure = { _state.update { it.copy(stats = Loaded(false, error = ApiError(ErrorKind.Unknown))) } }) {
            val result = journal.statistics(period)
            _state.update { if (it.period == period) it.copy(stats = it.stats.after(result)) else it }
        }.also { job = it }
    }

    companion object {
        val ROLLING = listOf("30d", "90d", "6m", "12m", "all")
        val SUMMARIES = listOf("week", "month", "year")
    }
}

class ProfileViewModel(private val journal: JournalRepository) : ViewModel() {
    private val _state = MutableStateFlow(Loaded<Achievements>())
    val state: StateFlow<Loaded<Achievements>> = _state.asStateFlow()

    fun load(): Job {
        _state.update { it.copy(loading = it.value == null, error = null) }
        return viewModelScope.launchGuarded(R.string.feature_progress, onFailure = { _state.value = Loaded(false, error = ApiError(ErrorKind.Unknown)) }) {
            val result = journal.achievements()
            _state.update { it.after(result) }
        }
    }
}

/** The week so far, on the home screen. It only ever adds: without it (old server, no connection) nothing is shown. */
class RecapViewModel(private val journal: JournalRepository) : ViewModel() {
    private val _state = MutableStateFlow<PeriodStats?>(null)
    val state: StateFlow<PeriodStats?> = _state.asStateFlow()

    fun load() {
        viewModelScope.launchGuarded(R.string.feature_progress) {
            val result = journal.statistics("week")
            if (result is ApiResult.Success) _state.value = result.value
        }
    }
}
