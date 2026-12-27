package com.trazo.android.ui.plan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.trazo.android.R
import com.trazo.android.data.local.WorkoutDraftStore
import com.trazo.android.data.model.ExplanationResult
import com.trazo.android.data.model.SessionView
import com.trazo.android.data.net.ApiError
import com.trazo.android.data.net.ApiResult
import com.trazo.android.data.net.ErrorKind
import com.trazo.android.data.repo.ExerciseRepository
import com.trazo.android.data.repo.PlanRepository
import com.trazo.android.diagnostics.launchGuarded
import com.trazo.android.ui.workout.AlternativesState
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

data class SessionUiState(
    /** A session the cached week does not hold (a past one): found in the block, with what was logged in it. */
    val found: SessionView? = null,
    val searching: Boolean = false,
    /** The session as it is after a swap made from this screen. */
    val swapped: SessionView? = null,
    val alternatives: AlternativesState? = null,
    val swapError: ApiError? = null,
    /** A generated plan: its pending sessions can be edited. */
    val generated: Boolean = false,
    /** Something of this session was noted and not sent yet: the workout can be taken up where it was left. */
    val started: Boolean = false,
    /** The log of this session is being undone. */
    val undoing: Boolean = false,
    val undoError: ApiError? = null,
    /** The explanation of an exercise, while its sheet is open. */
    val explanation: ExplanationUiState? = null,
    /** False once the server answered that it has no such route (an older server): the entry link is then not offered again. */
    val explanationSupported: Boolean = true
)

/** What the explanation sheet shows: loading, an error, or the answer with the names of the exercises it mentions. */
data class ExplanationUiState(
    val exerciseId: String,
    val loading: Boolean = true,
    val result: ExplanationResult? = null,
    val names: Map<String, String> = emptyMap(),
    val error: ApiError? = null,
    /** The plan is the user's own: nothing was asked of the server. */
    val manual: Boolean = false,
    /** The server has no explanation route (404 with no problem code): not an error to retry, a capability it does not offer yet. */
    val unsupported: Boolean = false
)

/** What the session screen does besides showing the prescription: finds past sessions and swaps an exercise before the workout starts. */
class SessionViewModel(
    private val plans: PlanRepository,
    val catalog: ExerciseRepository,
    private val sessionId: String,
    private val drafts: WorkoutDraftStore? = null,
    private val io: CoroutineDispatcher = Dispatchers.IO
) : ViewModel() {
    val queuedSessions: StateFlow<Set<String>> = plans.queuedSessions

    private val _state = MutableStateFlow(SessionUiState())
    val state: StateFlow<SessionUiState> = _state.asStateFlow()

    init {
        if (plans.session(sessionId) == null) findElsewhere()
        viewModelScope.launchGuarded(R.string.feature_workout, onFailure = { }) {
            val plan = (plans.currentPlan() as? ApiResult.Success)?.value?.value
            _state.update { it.copy(generated = plan?.origin == "Generated") }
        }
    }

    /** Read every time the screen is shown: the user may be coming back from the workout. */
    fun checkDraft() {
        val store = drafts ?: return
        viewModelScope.launchGuarded(R.string.feature_workout, onFailure = { }) {
            val started = withContext(io) {
                store.load(sessionId)?.started == true
            }
            _state.update { it.copy(started = started) }
        }
    }

    /** Before leaving to edit: what a swap left on screen would hide what the edit changes. */
    fun forgetSwapped() = _state.update { it.copy(swapped = null) }

    /** Not in what is loaded: the copy on the phone, the unfinished workout and, with a connection, the block. */
    private fun findElsewhere() {
        _state.update { it.copy(searching = true) }
        viewModelScope.launchGuarded(R.string.feature_workout, onFailure = { _state.update { it.copy(searching = false) } }) {
            val found = plans.recall(sessionId)
                ?: withContext(io) { drafts?.load(sessionId)?.session }
                ?: (plans.block() as? ApiResult.Success)?.value?.weeks?.flatMap { it.sessions }?.firstOrNull { it.id == sessionId }
            _state.update { it.copy(found = found, searching = false) }
        }
    }

    /** Deletes the log of [session] so it can be corrected; the server refuses when later work rests on it. */
    fun undo(session: SessionView) {
        if (_state.value.undoing) return
        _state.update { it.copy(undoing = true, undoError = null) }
        viewModelScope.launchGuarded(R.string.feature_workout, onFailure = { _state.update { it.copy(undoing = false, undoError = ApiError(ErrorKind.Unknown)) } }) {
            when (val r = plans.undoLog(session)) {
                is ApiResult.Success -> _state.update { it.copy(undoing = false, swapped = r.value, found = null, started = true) }
                is ApiResult.Failure -> _state.update { it.copy(undoing = false, undoError = r.error) }
            }
        }
    }

    fun showAlternatives(exerciseId: String) {
        _state.update { it.copy(alternatives = AlternativesState(exerciseId), swapError = null) }
        viewModelScope.launchGuarded(R.string.feature_workout, onFailure = { _state.update { it.copy(alternatives = it.alternatives?.copy(loading = false, error = ApiError(ErrorKind.Unknown))) } }) {
            val next = when (val r = plans.alternatives(sessionId, exerciseId)) {
                is ApiResult.Success -> AlternativesState(exerciseId, false, r.value.alternatives, r.value.message)
                is ApiResult.Failure -> AlternativesState(exerciseId, false, error = r.error)
            }
            _state.update { if (it.alternatives?.exerciseId == exerciseId) it.copy(alternatives = next) else it }
        }
    }

    /**
     * Opens the reasons behind [exerciseId]. A plan written by the user has none, so the server is not asked; otherwise what comes back is
     * shown as it is, with the catalog names of the exercises it mentions. Nothing is rebuilt on the phone.
     */
    fun explain(exerciseId: String, manual: Boolean) {
        if (manual) { _state.update { it.copy(explanation = ExplanationUiState(exerciseId, loading = false, manual = true)) }; return }
        _state.update { it.copy(explanation = ExplanationUiState(exerciseId)) }
        viewModelScope.launchGuarded(R.string.feature_workout, onFailure = { _state.update { s -> s.copy(explanation = s.explanation?.copy(loading = false, error = ApiError(ErrorKind.Unknown))) } }) {
            var supported = true
            val next = when (val r = plans.explanation(sessionId, exerciseId)) {
                is ApiResult.Success -> ExplanationUiState(exerciseId, false, r.value, namesIn(r.value))
                // The only refusal the server gives for a plan it did not generate is a 400: it is the manual-plan state, not a failure.
                is ApiResult.Failure ->
                    if (r.error.kind == ErrorKind.Validation) ExplanationUiState(exerciseId, false, manual = true)
                    // A route the server does not have answers 404 with no problem code; a session it does not know answers 404 with one (session_not_found).
                    else if (r.error.kind == ErrorKind.NotFound && r.error.code.isNullOrBlank()) { supported = false; ExplanationUiState(exerciseId, false, unsupported = true) }
                    else ExplanationUiState(exerciseId, false, error = r.error)
            }
            _state.update { if (it.explanation?.exerciseId == exerciseId) it.copy(explanation = next, explanationSupported = it.explanationSupported && supported) else it }
        }
    }

    fun dismissExplanation() = _state.update { it.copy(explanation = null) }

    /** The catalog name of every exercise the answer mentions (ids come in several values, one of them a comma-separated list). */
    private suspend fun namesIn(result: ExplanationResult): Map<String, String> {
        val ids = buildSet {
            result.explanation?.exerciseId?.let(::add)
            result.explanation?.sections.orEmpty().flatMap { it.facts.orEmpty() }.forEach { f ->
                f.values.orEmpty().forEach { (key, value) ->
                    if (key in EXERCISE_VALUES) add(value)
                    if (key == "previousUsed" || key == "responsible") addAll(value.split(',').map(String::trim))
                }
            }
        }.filter { it.isNotBlank() }
        return ids.mapNotNull { id -> catalog.cataloged(id)?.let { id to (it.localizedName?.takeIf(String::isNotBlank) ?: com.trazo.android.ui.common.Labels.localName(it.nameEs, it.nameEn)) } }.toMap()
    }

    fun dismissAlternatives() = _state.update { it.copy(alternatives = null, swapError = null) }

    fun swap(exerciseId: String, replacementId: String, remainingBlock: Boolean) {
        if (_state.value.alternatives?.swapping == true) return
        _state.update { it.copy(alternatives = it.alternatives?.copy(swapping = true), swapError = null) }
        viewModelScope.launchGuarded(R.string.feature_workout, onFailure = { _state.update { it.copy(alternatives = it.alternatives?.copy(swapping = false), swapError = ApiError(ErrorKind.Unknown)) } }) {
            when (val r = plans.swap(sessionId, exerciseId, replacementId, remainingBlock)) {
                is ApiResult.Success -> _state.update { it.copy(swapped = r.value, alternatives = null, swapError = null) }
                is ApiResult.Failure -> _state.update { it.copy(alternatives = it.alternatives?.copy(swapping = false), swapError = r.error) }
            }
        }
    }

    private companion object { val EXERCISE_VALUES = setOf("exerciseId", "from", "to", "replaced") }
}
