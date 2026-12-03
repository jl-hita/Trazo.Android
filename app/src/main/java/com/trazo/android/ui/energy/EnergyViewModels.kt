package com.trazo.android.ui.energy

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.trazo.android.R
import com.trazo.android.data.api.EnergyApi
import com.trazo.android.data.model.ActivityRequest
import com.trazo.android.data.model.BodyData
import com.trazo.android.data.model.CardioActivity
import com.trazo.android.data.net.ApiError
import com.trazo.android.data.net.ApiResult
import com.trazo.android.data.net.ErrorKind
import com.trazo.android.data.net.apiCall
import com.trazo.android.data.repo.HealthConsentRepository
import com.trazo.android.diagnostics.launchGuarded
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.LocalDate
import java.util.UUID

data class BodyState(
    val loading: Boolean = true,
    val weight: String = "", val height: String = "", val sex: String? = null, val birthYear: String = "",
    /** The consent for health data is already given. */
    val consented: Boolean = false,
    /** The box ticked now, when it was not. */
    val agreed: Boolean = false,
    val stored: Boolean = false, val busy: Boolean = false, val saved: Boolean = false, val error: ApiError? = null
) {
    // Storing body data for the first time always asks, also somebody who gave the health consent before it covered it.
    val canSave: Boolean get() = !busy && !loading && weight.replace(',', '.').toDoubleOrNull() != null && (stored || agreed)
}

class BodyDataViewModel(private val api: EnergyApi, private val consent: HealthConsentRepository) : ViewModel() {
    private val _state = MutableStateFlow(BodyState())
    val state: StateFlow<BodyState> = _state.asStateFlow()

    init { load() }

    fun load() = run {
        consent.refresh()
        _state.value = when (val r = apiCall { api.body() }) {
            is ApiResult.Success -> stateOf(r.value).copy(consented = consent.granted())
            is ApiResult.Failure -> BodyState(loading = false, consented = consent.granted(), error = r.error)
        }
    }

    fun weight(value: String) = _state.update { it.copy(weight = value.take(6), saved = false) }
    fun height(value: String) = _state.update { it.copy(height = value.filter(Char::isDigit).take(3), saved = false) }
    fun sex(value: String?) = _state.update { it.copy(sex = value, saved = false) }
    fun birthYear(value: String) = _state.update { it.copy(birthYear = value.filter(Char::isDigit).take(4), saved = false) }
    fun agree(value: Boolean) = _state.update { it.copy(agreed = value) }

    fun save() {
        val s = _state.value
        if (!s.canSave) return
        _state.update { it.copy(busy = true, error = null) }
        run {
            if (!s.consented) { consent.grant(); consent.sync() }
            val data = BodyData(s.weight.replace(',', '.').toDouble(), s.height.toIntOrNull(), s.sex, s.birthYear.toIntOrNull())
            when (val r = apiCall { api.saveBody(data) }) {
                is ApiResult.Success -> _state.value = stateOf(r.value).copy(consented = true, saved = true)
                is ApiResult.Failure -> _state.update { it.copy(busy = false, error = r.error) }
            }
        }
    }

    fun delete() {
        _state.update { it.copy(busy = true, error = null) }
        run {
            when (val r = apiCall { api.deleteBody() }) {
                is ApiResult.Success -> _state.value = BodyState(loading = false, consented = consent.granted())
                is ApiResult.Failure -> _state.update { it.copy(busy = false, error = r.error) }
            }
        }
    }

    private fun stateOf(b: BodyData) = BodyState(
        loading = false, weight = b.weightKg?.let { if (it % 1.0 == 0.0) it.toInt().toString() else it.toString() }.orEmpty(),
        height = b.heightCm?.toString().orEmpty(), sex = b.sex, birthYear = b.birthYear?.toString().orEmpty(), stored = b.weightKg != null
    )

    private fun run(block: suspend () -> Unit) {
        viewModelScope.launchGuarded(R.string.feature_energy, onFailure = {
            _state.update { it.copy(loading = false, busy = false, error = ApiError(ErrorKind.Unknown)) }
        }) { block() }
    }
}

data class ActivitiesState(
    val date: LocalDate = LocalDate.now(), val kind: String = "run", val minutes: String = "", val distance: String = "",
    val watts: String = "", val stroke: String = "crawl", val hard: Boolean = false, val bikeType: String = "road", val editingId: String? = null,
    val items: List<CardioActivity> = emptyList(), val busy: Boolean = false, val error: ApiError? = null,
    /** The id the activity being written is sent with: the same one if it has to be sent again. */
    val requestId: String = UUID.randomUUID().toString()
) {
    val canAdd: Boolean get() = !busy && (minutes.toIntOrNull() ?: 0) in 1..1440
}

class ActivitiesViewModel(private val api: EnergyApi) : ViewModel() {
    private val _state = MutableStateFlow(ActivitiesState())
    val state: StateFlow<ActivitiesState> = _state.asStateFlow()

    init { run { reload() } }

    fun change(transform: (ActivitiesState) -> ActivitiesState) = _state.update(transform)

    private suspend fun reload() {
        when (val r = apiCall { api.activities("2000-01-01", LocalDate.now().toString()) }) {
            is ApiResult.Success -> _state.update { it.copy(items = r.value, busy = false) }
            is ApiResult.Failure -> _state.update { it.copy(busy = false, error = r.error) }
        }
    }

    fun add() {
        val s = _state.value
        if (!s.canAdd) return
        _state.update { it.copy(busy = true, error = null) }
        run {
            val request = ActivityRequest(
                date = s.date.toString(),
                kind = s.kind,
                minutes = s.minutes.toInt(),
                distanceMeters = s.distance.toIntOrNull().takeIf { s.kind != "bike" },
                averageWatts = s.watts.toIntOrNull().takeIf { s.kind == "bike" },
                stroke = s.stroke.takeIf { s.kind == "swim" },
                hard = s.hard,
                clientRequestId = s.requestId,
                bikeType = s.bikeType.takeIf { s.kind == "bike" },
                averageSpeedKmh = s.distance.replace(',', '.').toDoubleOrNull().takeIf { s.kind == "bike" && s.bikeType != "stationary" }
            )
            val result = if (s.editingId == null) apiCall { api.addActivity(request) } else apiCall { api.updateActivity(s.editingId, request) }
            when (val r = result) {
                is ApiResult.Success -> {
                    _state.update { it.copy(date = LocalDate.now(), minutes = "", distance = "", watts = "", editingId = null, requestId = UUID.randomUUID().toString()) }
                    reload()
                }
                is ApiResult.Failure -> _state.update { it.copy(busy = false, error = r.error) }
            }
        }
    }

    fun edit(item: CardioActivity) {
        _state.update { it.copy(
            date = LocalDate.parse(item.date), kind = item.kind, minutes = item.minutes.toString(),
            distance = if (item.kind == "bike") item.averageSpeedKmh?.toString().orEmpty() else item.distanceMeters?.toString().orEmpty(), watts = item.averageWatts?.toString().orEmpty(),
            stroke = item.stroke ?: "crawl", hard = item.hard, bikeType = item.bikeType ?: "road", editingId = item.id, error = null
        ) }
    }

    fun cancelEdit() {
        _state.update { it.copy(date = LocalDate.now(), minutes = "", distance = "", watts = "", editingId = null, requestId = UUID.randomUUID().toString()) }
    }

    fun delete(id: String) {
        _state.update { it.copy(busy = true, error = null) }
        run {
            when (val r = apiCall { api.deleteActivity(id) }) {
                is ApiResult.Success -> reload()
                is ApiResult.Failure -> _state.update { it.copy(busy = false, error = r.error) }
            }
        }
    }

    private fun run(block: suspend () -> Unit) {
        viewModelScope.launchGuarded(R.string.feature_energy, onFailure = {
            _state.update { it.copy(busy = false, error = ApiError(ErrorKind.Unknown)) }
        }) { block() }
    }
}
