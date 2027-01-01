package com.trazo.android.ui.energy

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trazo.android.R
import com.trazo.android.data.api.EnergyApi
import com.trazo.android.data.model.CardioActivity
import com.trazo.android.data.model.EnergySummary
import com.trazo.android.data.model.SessionEnergy
import com.trazo.android.data.net.ApiResult
import com.trazo.android.data.net.apiCall
import com.trazo.android.diagnostics.guarded
import com.trazo.android.ui.common.ChipGroup
import com.trazo.android.ui.common.InlineError
import com.trazo.android.ui.common.LoadingBox
import com.trazo.android.ui.common.MinTouch
import com.trazo.android.ui.common.Notice
import com.trazo.android.ui.common.SectionTitle
import com.trazo.android.ui.common.TrazoCard
import com.trazo.android.ui.common.TrazoTopBar
import com.trazo.android.ui.plan.formatDate
import com.trazo.android.ui.theme.TrazoButton
import com.trazo.android.ui.theme.TrazoField
import com.trazo.android.ui.theme.TrazoLink
import com.trazo.android.ui.theme.TrazoPalette
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

private val Number = KeyboardOptions(keyboardType = KeyboardType.Number)

@Composable
private fun bikeTypeLabel(type: String) = stringResource(when (type) {
    "mountain" -> R.string.activity_bike_mountain
    "urban" -> R.string.activity_bike_urban
    "electric" -> R.string.activity_bike_electric
    "stationary" -> R.string.activity_bike_stationary
    else -> R.string.activity_bike_road
})

@Composable
private fun Hint(text: String) = Text(text, color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)

@Composable
fun BodyDataScreen(viewModel: BodyDataViewModel, onBack: () -> Unit, onActivities: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().imePadding()) {
        TrazoTopBar(stringResource(R.string.energy_title), onBack)
        if (state.loading) return@Column LoadingBox()
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.energy_intro), color = TrazoPalette.TextSecondary)
            TrazoField(
                state.weight, viewModel::weight, Modifier.fillMaxWidth(), { Text(stringResource(R.string.energy_weight)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
            )
            Hint(stringResource(R.string.energy_weight_why))
            TrazoField(state.height, viewModel::height, Modifier.fillMaxWidth(), { Text(stringResource(R.string.energy_height)) }, keyboardOptions = Number)
            Text(stringResource(R.string.energy_sex))
            val sexes = mapOf(
                "female" to stringResource(R.string.energy_female), "male" to stringResource(R.string.energy_male),
                "" to stringResource(R.string.energy_unspecified)
            )
            ChipGroup(sexes.keys.toList(), setOf(state.sex.orEmpty()), { sexes.getValue(it) }, { viewModel.sex(it.ifEmpty { null }) })
            TrazoField(state.birthYear, viewModel::birthYear, Modifier.fillMaxWidth(), { Text(stringResource(R.string.energy_birth)) }, keyboardOptions = Number)
            Hint(stringResource(R.string.energy_why_rest))
            // The consent is one for all health data: whoever has not given it reads all it covers before ticking.
            if (!state.consented) Hint(stringResource(R.string.health_text))
            if (!state.stored) Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(state.agreed, viewModel::agree)
                Text(stringResource(R.string.energy_consent), style = MaterialTheme.typography.bodyMedium)
            }
            state.error?.let { InlineError(it) }
            if (state.saved) Notice(stringResource(R.string.energy_saved))
            TrazoButton(onClick = viewModel::save, enabled = state.canSave, modifier = Modifier.fillMaxWidth().heightIn(min = MinTouch)) {
                Text(stringResource(R.string.energy_save))
            }
            if (state.stored) TrazoLink(onClick = viewModel::delete, enabled = !state.busy, modifier = Modifier.heightIn(min = MinTouch)) {
                Text(stringResource(R.string.energy_delete))
            }
            TrazoLink(onClick = onActivities, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.activity_title)) }
        }
    }
}

@Composable
private fun kindLabel(kind: String) = stringResource(
    when (kind) {
        "run" -> R.string.activity_run
        "walk" -> R.string.activity_walk
        "bike" -> R.string.activity_bike
        else -> R.string.activity_swim
    }
)

@Composable
fun ActivityCard(item: CardioActivity, showDate: Boolean = true, onEdit: (() -> Unit)? = null, onDelete: (() -> Unit)? = null) {
    TrazoCard {
        Text(kindLabel(item.kind) + if (showDate) " · " + formatDate(item.date) else "", style = MaterialTheme.typography.titleMedium)
        Hint(
            listOfNotNull(
                "${item.minutes} min",
                item.distanceMeters?.let { if (item.kind == "bike") String.format(Locale.getDefault(), "%.1f km", it / 1000.0) else "$it m" },
                item.averageSpeedKmh?.let { stringResource(R.string.activity_average_speed, it) },
                item.averageWatts?.let { "$it W" },
                item.bikeType?.let { bikeTypeLabel(it) }
            ).joinToString(" · ")
        )
        item.energy?.let { Text(stringResource(R.string.energy_burned, it.kcal, it.lowKcal, it.highKcal)) }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            if (onEdit != null) TrazoLink(onClick = onEdit, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.activity_edit)) }
            if (onDelete != null) TrazoLink(onClick = onDelete, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.activity_delete)) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActivitiesScreen(viewModel: ActivitiesViewModel, onBack: () -> Unit, onBodyData: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var picking by remember { mutableStateOf(false) }
    if (picking) {
        val picker = rememberDatePickerState(initialSelectedDateMillis = state.date.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    picking = false
                    picker.selectedDateMillis?.let { millis ->
                        viewModel.change { it.copy(date = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()) }
                    }
                }) { Text(stringResource(R.string.energy_save)) }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text(stringResource(R.string.cancel)) } }
        ) { DatePicker(picker) }
    }
    Column(Modifier.fillMaxSize().imePadding()) {
        TrazoTopBar(stringResource(R.string.activity_title), onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val kinds = listOf("run", "walk", "bike", "swim")
            val kindNames = kinds.associateWith { kindLabel(it) }
            ChipGroup(kinds, setOf(state.kind), { kindNames.getValue(it) }, { kind -> viewModel.change { it.copy(kind = kind, distance = "", watts = "") } })
            OutlinedButton(onClick = { picking = true }, modifier = Modifier.fillMaxWidth().heightIn(min = MinTouch)) {
                Text(stringResource(R.string.activity_date, formatDate(state.date.toString())))
            }
            TrazoField(
                state.minutes, { v -> viewModel.change { it.copy(minutes = v.filter(Char::isDigit).take(4)) } }, Modifier.fillMaxWidth(),
                { Text(stringResource(R.string.activity_minutes)) }, keyboardOptions = Number
            )
            if (state.kind != "bike") TrazoField(
                state.distance, { v -> viewModel.change { it.copy(distance = v.filter(Char::isDigit).take(7)) } }, Modifier.fillMaxWidth(),
                { Text(stringResource(R.string.activity_distance)) }, keyboardOptions = Number
            )
            if (state.kind == "bike") {
                Text(stringResource(R.string.activity_bike_type))
                val bikeTypeNames = mapOf(
                    "road" to stringResource(R.string.activity_bike_road),
                    "mountain" to stringResource(R.string.activity_bike_mountain),
                    "urban" to stringResource(R.string.activity_bike_urban),
                    "electric" to stringResource(R.string.activity_bike_electric),
                    "stationary" to stringResource(R.string.activity_bike_stationary)
                )
                val bikeTypes = bikeTypeNames.keys.toList()
                ChipGroup(bikeTypes, setOf(state.bikeType), { bikeTypeNames.getValue(it) }, { type -> viewModel.change { it.copy(bikeType = type, distance = if (type == "stationary") "" else it.distance) } })
                if (state.bikeType != "stationary") TrazoField(
                    state.distance, { v -> viewModel.change { it.copy(distance = v.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' }.take(6)) } },
                    Modifier.fillMaxWidth(), { Text(stringResource(R.string.activity_average_speed_input)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )
                TrazoField(
                    state.watts, { v -> viewModel.change { it.copy(watts = v.filter(Char::isDigit).take(4)) } }, Modifier.fillMaxWidth(),
                    { Text(stringResource(R.string.activity_watts)) }, keyboardOptions = Number
                )
            }
            if (state.kind == "swim") {
                val strokes = mapOf(
                    "crawl" to stringResource(R.string.activity_crawl), "breaststroke" to stringResource(R.string.activity_breaststroke),
                    "backstroke" to stringResource(R.string.activity_backstroke), "butterfly" to stringResource(R.string.activity_butterfly)
                )
                ChipGroup(strokes.keys.toList(), setOf(state.stroke), { strokes.getValue(it) }, { s -> viewModel.change { it.copy(stroke = s) } })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(state.hard, { v -> viewModel.change { it.copy(hard = v) } })
                Text(stringResource(R.string.activity_hard))
            }
            state.error?.let { InlineError(it) }
            TrazoButton(onClick = viewModel::add, enabled = state.canAdd, modifier = Modifier.fillMaxWidth().heightIn(min = MinTouch)) {
                Text(stringResource(if (state.editingId == null) R.string.activity_add else R.string.activity_save_changes))
            }
            if (state.editingId != null) TrazoLink(onClick = viewModel::cancelEdit, modifier = Modifier.heightIn(min = MinTouch)) {
                Text(stringResource(R.string.cancel))
            }
            if (state.items.any { it.energy == null }) TrazoLink(onClick = onBodyData, modifier = Modifier.heightIn(min = MinTouch)) {
                Text(stringResource(R.string.energy_offer))
            }
            SectionTitle(stringResource(R.string.activity_history))
            if (state.items.isEmpty()) Hint(stringResource(R.string.activity_history_empty))
            state.items.groupBy { it.date }.forEach { (day, activities) ->
                Text(formatDate(day), style = MaterialTheme.typography.titleSmall, color = TrazoPalette.TextSecondary)
                activities.forEach { item ->
                    ActivityCard(item, showDate = false, onEdit = { viewModel.edit(item) }, onDelete = { viewModel.delete(item.id) })
                }
            }
        }
    }
}

/** The calories of one session, discreet. Nothing without body data or without a connection. Asked again when [version] changes. */
@Composable
fun SessionEnergyLine(api: EnergyApi, sessionId: String, version: Any?) {
    var value by remember(sessionId, version) { mutableStateOf<SessionEnergy?>(null) }
    LaunchedEffect(sessionId, version) {
        guarded(R.string.feature_energy) { value = (apiCall { api.session(sessionId) } as? ApiResult.Success)?.value }
    }
    val energy = value?.energy ?: return
    if (value?.planned == true) Hint(stringResource(R.string.energy_planned, energy.kcal))
    else Text(stringResource(R.string.energy_burned, energy.kcal, energy.lowKcal, energy.highKcal))
}

/** In the progress screen: the last weeks, or the offer to set it up. */
@Composable
fun EnergyProgressCard(api: EnergyApi, onBodyData: () -> Unit, onActivities: () -> Unit) {
    var summary by remember { mutableStateOf<EnergySummary?>(null) }
    LaunchedEffect(Unit) { guarded(R.string.feature_energy) { summary = (apiCall { api.summary() } as? ApiResult.Success)?.value } }
    val s = summary ?: return
    TrazoCard {
        Text(stringResource(R.string.energy_title), style = MaterialTheme.typography.titleMedium)
        if (!s.hasBodyData) Hint(stringResource(R.string.energy_offer))
        else {
            s.weeks.orEmpty().takeLast(4).forEach { Text(stringResource(R.string.energy_week, formatDate(it.weekStart), it.kcal)) }
            Hint(stringResource(R.string.energy_note))
        }
        TrazoLink(onClick = onBodyData, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.energy_setup)) }
        TrazoLink(onClick = onActivities, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.activity_title)) }
    }
}

/** Under the week of the plan: the activities of those days, and the way to add one. */
@Composable
fun WeekActivities(api: EnergyApi, from: String?, to: String?, onActivities: () -> Unit) {
    var items by remember { mutableStateOf<List<CardioActivity>>(emptyList()) }
    LaunchedEffect(from, to) {
        guarded(R.string.feature_energy) {
            // A sequence plan has no calendar week: the last seven days are shown.
            val start = from ?: LocalDate.now().minusDays(6).toString()
            items = (apiCall { api.activities(start, to ?: LocalDate.now().toString()) } as? ApiResult.Success)?.value.orEmpty()
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { ActivityCard(it) }
        TrazoLink(onClick = onActivities, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.activity_add)) }
    }
}
