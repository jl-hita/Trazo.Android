package com.trazo.android.ui.plan

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.trazo.android.R
import com.trazo.android.data.model.AcceptLoadRequest
import com.trazo.android.data.model.DismissLoadRequest
import com.trazo.android.data.model.LoadMode
import com.trazo.android.data.model.LoadRecommendationView
import com.trazo.android.data.net.ApiError
import com.trazo.android.data.net.ApiResult
import com.trazo.android.data.net.ErrorKind
import com.trazo.android.data.repo.PlanRepository
import com.trazo.android.diagnostics.launchGuarded
import com.trazo.android.ui.common.InlineError
import com.trazo.android.ui.common.MinTouch
import com.trazo.android.ui.common.Notice
import com.trazo.android.ui.theme.TrazoButton
import com.trazo.android.ui.theme.TrazoField
import com.trazo.android.ui.theme.TrazoLink
import com.trazo.android.ui.theme.TrazoPalette
import com.trazo.android.ui.workout.WorkoutViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID

/** What the sheet has to tell besides the numbers. */
enum class LoadNotice {
    /** The answer did not arrive: nothing is taken as done. */
    Unconfirmed,
    /** The data changed: these are the new values, and nothing was saved. */
    Outdated,
    /** It no longer applies at all. */
    Gone
}

data class LoadSheet(
    val recommendation: LoadRecommendationView,
    val value: String,
    val sending: Boolean = false,
    val notice: LoadNotice? = null,
    val error: ApiError? = null
) {
    val assisted: Boolean get() = LoadMode.of(recommendation.loadMode) == LoadMode.Assisted

    /** The value typed, when it is a load that may be saved: 0 to 1000 kg, two decimals, and within the limit when there is one. */
    val load: Double?
        get() {
            val text = value.trim().replace(',', '.')
            if (!Regex("^\\d{1,4}(\\.\\d{1,2})?$").matches(text)) return null
            val kg = text.toDoubleOrNull()?.takeIf { it > 0.0 && it <= 1000.0 } ?: return null
            val limit = recommendation.limitKg ?: return kg
            return kg.takeIf { if (assisted) it >= limit else it <= limit }
        }

    val canSave: Boolean get() = !sending && notice != LoadNotice.Gone && load != null && load != recommendation.currentTargetKg
}

data class LoadAdviceState(
    val items: List<LoadRecommendationView> = emptyList(),
    val sheet: LoadSheet? = null,
    /** The loads saved from this screen, by [key]: only what the server confirmed. */
    val saved: Map<String, Double> = emptyMap()
) {
    fun forExercise(exerciseId: String, sessionId: String? = null): LoadRecommendationView? =
        items.firstOrNull { it.exerciseId == exerciseId && (sessionId == null || it.sessionId == sessionId) }

    companion object {
        fun key(sessionId: String?, exerciseId: String) = "${sessionId.orEmpty()}|$exerciseId"
    }
}

/**
 * The load recommendations of a plan the user wrote: seen, edited, saved or left for later. Nothing is queued without a connection,
 * and a load counts as saved only when the server says so.
 */
class LoadAdviceViewModel(
    private val plans: PlanRepository,
    private val newId: () -> String = { UUID.randomUUID().toString() }
) : ViewModel() {
    private val _state = MutableStateFlow(LoadAdviceState())
    val state: StateFlow<LoadAdviceState> = _state.asStateFlow()

    /** The identifier of each thing asked to be saved: asking the same again, after a lost answer, is the same request. */
    private val requestIds = mutableMapOf<String, String>()

    /** Reads them from the server; without an answer none is offered. */
    fun refresh() {
        viewModelScope.launchGuarded(R.string.feature_workout, onFailure = { _state.update { it.copy(items = emptyList()) } }) {
            val items = (plans.loadRecommendations() as? ApiResult.Success)?.value?.items.orEmpty()
            _state.update { it.copy(items = items) }
        }
    }

    fun open(recommendation: LoadRecommendationView) =
        _state.update { it.copy(sheet = LoadSheet(recommendation, WorkoutViewModel.formatKg(recommendation.proposedKg))) }

    fun type(value: String) = _state.update { it.copy(sheet = it.sheet?.copy(value = value.take(8), error = null)) }

    /** Closing is cancelling: nothing is sent. */
    fun close() = _state.update { if (it.sheet?.sending == true) it else it.copy(sheet = null) }

    fun save() {
        val sheet = _state.value.sheet ?: return
        val kg = sheet.load ?: return
        if (!sheet.canSave) return
        val recommendation = sheet.recommendation
        val key = "${recommendation.id}|$kg"
        val request = AcceptLoadRequest(requestIds.getOrPut(key, newId), recommendation.sessionId, recommendation.exerciseId, kg)
        sending()
        viewModelScope.launchGuarded(R.string.feature_workout, onFailure = { unconfirmed() }) {
            when (val result = plans.acceptLoad(recommendation.id, request)) {
                is ApiResult.Success -> {
                    val applied = result.value.appliedKg
                    _state.update {
                        it.copy(
                            sheet = null,
                            items = it.items.filterNot { item -> item.id == recommendation.id },
                            saved = it.saved + mapOf(
                                LoadAdviceState.key(recommendation.sessionId, recommendation.exerciseId) to applied,
                                LoadAdviceState.key(null, recommendation.exerciseId) to applied
                            )
                        )
                    }
                }
                is ApiResult.Failure -> {
                    if (result.error.code == REQUEST_ID_REUSED) requestIds.remove(key)
                    failed(result.error)
                }
            }
        }
    }

    fun notNow() {
        val sheet = _state.value.sheet ?: return
        if (sheet.sending) return
        val recommendation = sheet.recommendation
        // Nothing to answer any more: the button only closes.
        if (sheet.notice == LoadNotice.Gone) return close()
        sending()
        viewModelScope.launchGuarded(R.string.feature_workout, onFailure = { unconfirmed() }) {
            when (val result = plans.dismissLoad(recommendation.id, DismissLoadRequest(recommendation.sessionId, recommendation.exerciseId))) {
                is ApiResult.Success -> _state.update { it.copy(sheet = null, items = it.items.filterNot { item -> item.id == recommendation.id }) }
                is ApiResult.Failure -> failed(result.error)
            }
        }
    }

    private fun sending() = _state.update { it.copy(sheet = it.sheet?.copy(sending = true, notice = null, error = null)) }

    /** Something broke on the way: the request may or may not have arrived. */
    private fun unconfirmed() = _state.update { it.copy(sheet = it.sheet?.copy(sending = false, notice = LoadNotice.Unconfirmed)) }

    private suspend fun failed(error: ApiError) {
        val sheet = _state.value.sheet ?: return
        when {
            error.code == OUTDATED || error.code == CONCURRENT || error.code == NOT_FOUND_SESSION -> {
                val items = (plans.loadRecommendations() as? ApiResult.Success)?.value?.items.orEmpty()
                val fresh = items.firstOrNull {
                    it.sessionId == sheet.recommendation.sessionId && it.exerciseId == sheet.recommendation.exerciseId
                }
                _state.update {
                    it.copy(
                        items = items,
                        sheet = if (fresh != null) LoadSheet(fresh, WorkoutViewModel.formatKg(fresh.proposedKg), notice = LoadNotice.Outdated)
                        else sheet.copy(sending = false, notice = LoadNotice.Gone)
                    )
                }
            }
            // The request may or may not have arrived.
            error.retryable || error.kind == ErrorKind.Unknown ->
                _state.update { it.copy(sheet = sheet.copy(sending = false, notice = LoadNotice.Unconfirmed)) }
            else -> _state.update { it.copy(sheet = sheet.copy(sending = false, error = error)) }
        }
    }

    private companion object {
        const val OUTDATED = "recommendation_outdated"
        const val CONCURRENT = "concurrent_modification"
        const val NOT_FOUND_SESSION = "session_not_found"
        const val REQUEST_ID_REUSED = "request_id_reused"
    }
}

/** Under an exercise: what is proposed and the way to review it, or what was just saved. Nothing when there is neither. */
@Composable
fun LoadAdviceLine(viewModel: LoadAdviceViewModel, exerciseId: String, sessionId: String? = null, name: String? = null) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val recommendation = state.forExercise(exerciseId, sessionId)
    val saved = state.saved[LoadAdviceState.key(sessionId, exerciseId)]
    if (recommendation == null) {
        if (saved != null) Text(
            stringResource(R.string.load_advice_saved, WorkoutViewModel.formatKg(saved)),
            color = TrazoPalette.Ok, style = MaterialTheme.typography.bodySmall
        )
        return
    }
    val proposed = WorkoutViewModel.formatKg(recommendation.proposedKg)
    val assisted = LoadMode.of(recommendation.loadMode) == LoadMode.Assisted
    val text = stringResource(if (assisted) R.string.load_advice_link_assisted else R.string.load_advice_link, proposed)
    Text(name?.let { "$it · $text" } ?: text, color = TrazoPalette.Link, style = MaterialTheme.typography.bodySmall)
    TrazoLink(onClick = { viewModel.open(recommendation) }, modifier = Modifier.heightIn(min = MinTouch)) {
        Text(stringResource(R.string.load_advice_review))
    }
}

/** The one place where a recommendation is confirmed: what is there, what is proposed and the value that will be saved. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoadAdviceSheet(viewModel: LoadAdviceViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val sheet = state.sheet ?: return
    val recommendation = sheet.recommendation
    val mode = LoadMode.of(recommendation.loadMode)
    @Composable
    fun kg(value: Double?) = value?.let { WorkoutViewModel.formatKg(it) + " kg" } ?: stringResource(R.string.load_advice_none)
    ModalBottomSheet(onDismissRequest = viewModel::close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(stringResource(R.string.load_advice_title), style = MaterialTheme.typography.titleLarge)
            Text(recommendation.name, style = MaterialTheme.typography.titleMedium)
            Text(
                listOfNotNull(recommendation.sessionTitle, recommendation.date?.let { formatDate(it) }).joinToString(" · "),
                color = TrazoPalette.TextSecondary
            )
            Text(stringResource(R.string.load_advice_current, kg(recommendation.currentTargetKg)))
            Text(stringResource(R.string.load_advice_last, kg(recommendation.lastUsedKg)))
            Text(stringResource(R.string.load_advice_proposed, kg(recommendation.proposedKg)), color = TrazoPalette.Link)
            Text(recommendation.explanation, color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
            TrazoField(
                value = sheet.value, onValueChange = viewModel::type, modifier = Modifier.fillMaxWidth(),
                label = {
                    Text(
                        stringResource(
                            when (mode) {
                                LoadMode.Assisted -> R.string.load_advice_field_assisted
                                LoadMode.BodyweightLoadable -> R.string.load_advice_field_added
                                else -> R.string.load_advice_field
                            }
                        )
                    )
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
            )
            recommendation.limitKg?.let {
                Text(
                    stringResource(if (sheet.assisted) R.string.load_advice_limit_assisted else R.string.load_advice_limit, WorkoutViewModel.formatKg(it)),
                    color = TrazoPalette.Muted, style = MaterialTheme.typography.bodySmall
                )
            }
            Text(stringResource(R.string.load_advice_control), color = TrazoPalette.Muted, style = MaterialTheme.typography.bodySmall)
            sheet.notice?.let {
                Notice(
                    stringResource(
                        when (it) {
                            LoadNotice.Unconfirmed -> R.string.load_advice_unconfirmed
                            LoadNotice.Outdated -> R.string.load_advice_outdated
                            LoadNotice.Gone -> R.string.load_advice_gone
                        }
                    )
                )
            }
            sheet.error?.let { InlineError(it) }
            TrazoButton(onClick = viewModel::save, enabled = sheet.canSave, modifier = Modifier.fillMaxWidth().heightIn(min = MinTouch)) {
                Text(stringResource(R.string.load_advice_save))
            }
            TrazoLink(onClick = viewModel::notNow, enabled = !sheet.sending, modifier = Modifier.fillMaxWidth().heightIn(min = MinTouch)) {
                Text(stringResource(R.string.load_advice_not_now))
            }
        }
    }
}
