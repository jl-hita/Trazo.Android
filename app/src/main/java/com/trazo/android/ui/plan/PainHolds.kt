package com.trazo.android.ui.plan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.trazo.android.R
import com.trazo.android.data.model.PainHoldView
import com.trazo.android.data.net.ApiError
import com.trazo.android.data.net.ApiResult
import com.trazo.android.data.repo.PlanRepository
import com.trazo.android.diagnostics.launchGuarded
import com.trazo.android.ui.common.MinTouch
import com.trazo.android.ui.theme.TrazoButton
import com.trazo.android.ui.common.TrazoCard
import com.trazo.android.ui.theme.TrazoLink
import com.trazo.android.ui.common.apiErrorText
import com.trazo.android.ui.theme.TrazoPalette
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class PainHoldsUiState(
    val holds: List<PainHoldView> = emptyList(),
    /** The hold whose confirmation is being sent. */
    val sending: String? = null,
    val error: ApiError? = null,
    /** Every hold the server has open, shown or not; null until it has been read. */
    val open: Set<String>? = null
) {
    /** Only a reading with nothing open says so: unknown or "still hurts" never does. */
    val nothingHeld: Boolean get() = open?.isEmpty() == true
}

/**
 * What pain is holding back. Only "it no longer hurts" lifts a hold, and only once the server has it: saying that it still hurts,
 * not answering or having no connection leaves everything held.
 */
class PainHoldsViewModel(private val plans: PlanRepository) : ViewModel() {
    private val _state = MutableStateFlow(PainHoldsUiState())
    val state: StateFlow<PainHoldsUiState> = _state.asStateFlow()

    /** The ones the person said still hurt: not asked again until the app is opened anew. Nothing is sent about them. */
    private val stillHurts = mutableSetOf<String>()

    fun load() {
        viewModelScope.launchGuarded(R.string.feature_workout, onFailure = { }) {
            // A failure (no connection, an older server) keeps what was shown: it never reads as "nothing is held".
            val result = plans.painHolds()
            if (result is ApiResult.Success) _state.update {
                it.copy(holds = result.value.filterNot { h -> h.id in stillHurts }, open = result.value.map { h -> h.id }.toSet())
            }
        }
    }

    fun stillHurts(id: String) {
        stillHurts += id
        _state.update { it.copy(holds = it.holds.filterNot { h -> h.id == id }, error = null) }
    }

    fun gone(id: String, onLifted: () -> Unit = {}) {
        if (_state.value.sending != null) return
        _state.update { it.copy(sending = id, error = null) }
        viewModelScope.launchGuarded(R.string.feature_workout, onFailure = { _state.update { it.copy(sending = null) } }) {
            when (val result = plans.resolvePainHold(id)) {
                is ApiResult.Success -> {
                    _state.update { it.copy(holds = it.holds.filterNot { h -> h.id == id }, sending = null, open = it.open?.minus(id)) }
                    onLifted()
                }
                is ApiResult.Failure -> _state.update { it.copy(sending = null, error = result.error) }
            }
        }
    }
}

@Composable
fun PainHoldsCard(viewModel: PainHoldsViewModel, version: Any? = null, onLifted: () -> Unit = {}) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Read again when the screen comes back and when a workout reaches the server.
    LaunchedEffect(version) { viewModel.load() }
    if (state.holds.isEmpty()) return
    TrazoCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.pain_hold_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.pain_hold_text), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
            state.holds.forEach { hold ->
                Text(
                    stringResource(R.string.pain_hold_question, hold.exerciseName ?: stringResource(R.string.pain_hold_whole)),
                    style = MaterialTheme.typography.bodyMedium
                )
                TrazoButton(
                    onClick = { viewModel.gone(hold.id, onLifted) }, enabled = state.sending == null,
                    modifier = Modifier.heightIn(min = MinTouch)
                ) { Text(stringResource(R.string.pain_hold_gone)) }
                TrazoLink(onClick = { viewModel.stillHurts(hold.id) }, modifier = Modifier.heightIn(min = MinTouch)) {
                    Text(stringResource(R.string.pain_hold_still))
                }
            }
            state.error?.let { Text(apiErrorText(it), color = MaterialTheme.colorScheme.error) }
        }
    }
}
