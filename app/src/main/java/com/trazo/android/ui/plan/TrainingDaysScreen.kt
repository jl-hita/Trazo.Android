package com.trazo.android.ui.plan

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trazo.android.R
import com.trazo.android.data.model.TrainingDaysPreview
import com.trazo.android.ui.common.*
import com.trazo.android.ui.theme.TrazoButton
import com.trazo.android.ui.theme.TrazoPalette
import java.text.NumberFormat
import java.time.DayOfWeek

/** The weekdays by the names the server uses ("Monday"). */
private val WEEKDAYS = DayOfWeek.values().map { day -> day.name.lowercase(java.util.Locale.ROOT).replaceFirstChar { it.uppercaseChar() } }

/** New training days and split for a generated plan, with what changes before it is saved. */
@Composable
fun TrainingDaysScreen(viewModel: TrainingDaysViewModel, onBack: () -> Unit, onSaved: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.saved) { if (state.saved) onSaved() }
    Column(Modifier.fillMaxSize()) {
        TrazoTopBar(stringResource(R.string.days_change_title), onBack)
        if (state.loading) { LoadingBox(); return@Column }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(stringResource(R.string.days_change_note), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
            SectionTitle(stringResource(R.string.onb_days))
            Text(
                stringResource(R.string.onb_days_hint, TRAINING_DAYS.first, TRAINING_DAYS.last),
                color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall
            )
            DayPicker(WEEKDAYS, state.days, viewModel::toggleDay)

            val preview = state.preview
            if (preview != null) {
                SectionTitle(stringResource(R.string.onb_split))
                ChipGroup(preview.splits, setOf(preview.split), Labels::split, viewModel::chooseSplit)
                if (preview.split != preview.currentSplit) Text(
                    stringResource(R.string.days_change_split_changed, Labels.split(preview.currentSplit), Labels.split(preview.split)),
                    color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall
                )
            }
            state.error?.let { InlineError(it) }
            when {
                state.previewing -> LoadingBox(Modifier.height(120.dp))
                preview != null && !preview.changes ->
                    Text(stringResource(R.string.days_change_none), color = TrazoPalette.TextSecondary)
                preview != null -> {
                    Changes(preview)
                    TrazoButton(
                        onClick = viewModel::save, enabled = state.canSave, modifier = Modifier.fillMaxWidth().heightIn(min = MinTouch)
                    ) {
                        Text(
                            if (state.saving) stringResource(R.string.days_change_saving)
                            else stringResource(R.string.days_change_apply, formatDate(preview.fromDate))
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Changes(preview: TrainingDaysPreview) {
    val numbers = NumberFormat.getNumberInstance(appLocale()).apply { maximumFractionDigits = 1 }
    TrazoCard {
        Text(stringResource(R.string.days_change_from, formatDate(preview.fromDate), preview.fromWeek), style = MaterialTheme.typography.titleMedium)
        preview.comparison?.let { week ->
            Text(stringResource(R.string.days_change_sessions, week.currentSessionsPerWeek, week.proposedSessionsPerWeek))
            Text(stringResource(R.string.days_change_minutes, week.currentAverageSessionMinutes, week.proposedAverageSessionMinutes))
            if (week.muscles.isNotEmpty()) SectionTitle(stringResource(R.string.days_change_sets))
            week.muscles.forEach { muscle ->
                Row(Modifier.fillMaxWidth()) {
                    Text(Labels.muscle(muscle.muscle), Modifier.weight(1f).padding(end = 12.dp))
                    Text("${numbers.format(muscle.currentSets)} → ${numbers.format(muscle.proposedSets)}")
                }
            }
            week.warnings.forEach { Text(it, color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall) }
        }
    }
    if (preview.replacedSessions > 0) Text(stringResource(R.string.days_change_replaced, preview.replacedSessions), style = MaterialTheme.typography.bodySmall)
    if (preview.adjustedSessions > 0) Notice(stringResource(R.string.days_change_adjusted, preview.adjustedSessions))
    if (preview.lostAdjustments.isNotEmpty()) Notice(stringResource(R.string.days_change_lost, preview.lostAdjustments.joinToString(", ")))
}
