package com.trazo.android.ui.plan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.trazo.android.R
import com.trazo.android.data.model.TrainingDaysPreview
import com.trazo.android.data.net.ApiError
import com.trazo.android.data.net.ApiResult
import com.trazo.android.data.net.ErrorKind
import com.trazo.android.data.repo.PlanRepository
import com.trazo.android.diagnostics.launchGuarded
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class TrainingDaysState(
    val loading: Boolean = true,
    /** Weekdays by name ("Monday"), as the server writes them. */
    val days: Set<String> = emptySet(),
    /** What the server says the choice on screen would do; null while it is not known. */
    val preview: TrainingDaysPreview? = null,
    val previewing: Boolean = false,
    val saving: Boolean = false,
    /** The change is stored: the screen closes. */
    val saved: Boolean = false,
    val error: ApiError? = null
) {
    val enoughDays: Boolean get() = days.size in TRAINING_DAYS
    val canSave: Boolean get() = preview?.changes == true && !previewing && !saving
}

val TRAINING_DAYS = 2..6

/**
 * Changes the training days and split of a generated plan. The server decides which splits the days allow and what changes: every
 * choice asks for a preview, and only what was previewed can be saved.
 */
class TrainingDaysViewModel(private val plans: PlanRepository) : ViewModel() {
    private val _state = MutableStateFlow(TrainingDaysState())
    val state: StateFlow<TrainingDaysState> = _state.asStateFlow()
    private var asking: Job? = null

    init { load() }

    fun load() {
        _state.value = TrainingDaysState()
        viewModelScope.launchGuarded(R.string.feature_plan, onFailure = { failed() }) {
            when (val result = plans.currentPlan()) {
                is ApiResult.Success -> {
                    _state.update { it.copy(loading = false, days = result.value.value.trainingDays.toSet()) }
                    ask(null)
                }
                is ApiResult.Failure -> _state.update { it.copy(loading = false, error = result.error) }
            }
        }
    }

    fun toggleDay(day: String) {
        if (_state.value.saving) return
        _state.update { it.copy(days = if (day in it.days) it.days - day else it.days + day) }
        // The split that was chosen may not allow the new days: the server proposes the one that does.
        ask(null)
    }

    fun chooseSplit(split: String) {
        if (_state.value.saving || split == _state.value.preview?.split) return
        ask(split)
    }

    private fun ask(split: String?) {
        asking?.cancel()
        val days = _state.value.days
        if (days.size !in TRAINING_DAYS) {
            _state.update { it.copy(preview = null, previewing = false, error = null) }
            return
        }
        _state.update { it.copy(previewing = true, error = null) }
        asking = viewModelScope.launchGuarded(R.string.feature_plan, onFailure = { failed() }) {
            when (val result = plans.previewTrainingDays(days.toList(), split)) {
                is ApiResult.Success -> _state.update { it.copy(previewing = false, preview = result.value) }
                is ApiResult.Failure -> _state.update { it.copy(previewing = false, preview = null, error = result.error) }
            }
        }
    }

    fun save() {
        val current = _state.value
        val preview = current.preview ?: return
        if (!current.canSave) return
        _state.update { it.copy(saving = true, error = null) }
        viewModelScope.launchGuarded(R.string.feature_plan, onFailure = { failed() }) {
            when (val result = plans.updateTrainingDays(preview.days, preview.split)) {
                is ApiResult.Success -> _state.update { it.copy(saving = false, saved = true) }
                is ApiResult.Failure -> _state.update { it.copy(saving = false, error = result.error) }
            }
        }
    }

    private fun failed() = _state.update { it.copy(loading = false, previewing = false, saving = false, error = ApiError(ErrorKind.Unknown)) }
}
