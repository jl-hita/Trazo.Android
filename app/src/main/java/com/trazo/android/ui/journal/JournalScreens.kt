package com.trazo.android.ui.journal

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trazo.android.R
import com.trazo.android.data.model.JournalDetail
import com.trazo.android.data.model.JournalExercise
import com.trazo.android.data.model.JournalMemory
import com.trazo.android.ui.progress.formatKgText
import com.trazo.android.ui.common.*
import com.trazo.android.ui.plan.formatDate
import com.trazo.android.ui.share.ShareDialog
import com.trazo.android.ui.share.ShareFigure
import com.trazo.android.ui.share.ShareSource
import com.trazo.android.ui.theme.TrazoButton
import com.trazo.android.ui.theme.TrazoLink
import com.trazo.android.ui.theme.TrazoPalette
import java.time.LocalDate
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

/** The calendar of the months and every workout done, newest first. Read-only: nothing here changes what was logged. */
@Composable
fun JournalContent(viewModel: JournalViewModel, onOpen: (String) -> Unit) {
    LaunchedEffect(Unit) { viewModel.load() }
    val state by viewModel.state.collectAsStateWithLifecycle()
    Refreshable(viewModel::load) {
        when {
            state.unsupported -> EmptyBox(stringResource(R.string.xp_not_available))
            state.loading && state.items.isEmpty() -> LoadingBox()
            state.items.isEmpty() && state.error != null -> ErrorBox(state.error!!, viewModel::load)
            state.items.isEmpty() -> EmptyBox(stringResource(R.string.xp_journal_empty))
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item(key = "calendar") { Calendar(state, viewModel::showMonth, viewModel::select) }
                state.error?.let { item(key = "error") { InlineError(it) } }
                state.memory?.takeIf { state.selectedDay == null }?.let { item(key = "memory") { MemoryCard(it, onOpen) } }
                items(state.shown, key = { it.id }) { card -> WorkoutCard(card) { onOpen(card.id) } }
                if (state.selectedDay != null) item(key = "all") {
                    TrazoLink(onClick = { viewModel.select(null) }, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.xp_show_all)) }
                } else if (state.nextCursor != null) item(key = "more") {
                    TrazoButton(onClick = viewModel::more, secondary = true, enabled = !state.loadingMore, modifier = Modifier.fillMaxWidth().heightIn(min = MinTouch)) {
                        Text(stringResource(R.string.xp_load_more))
                    }
                }
            }
        }
    }
}

@Composable
private fun Calendar(state: JournalUiState, onMonth: (java.time.YearMonth) -> Unit, onDay: (LocalDate) -> Unit) {
    val locale = Locale.getDefault()
    val firstDay = WeekFields.of(locale).firstDayOfWeek
    val trained = state.trainedDays
    TrazoCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onMonth(state.month.minusMonths(1)) }, modifier = Modifier.size(MinTouch)) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(R.string.xp_prev_month))
            }
            Text(monthName(state.month), Modifier.weight(1f).semantics { heading() }, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
            IconButton(
                onClick = { onMonth(state.month.plusMonths(1)) }, enabled = state.month < java.time.YearMonth.now(), modifier = Modifier.size(MinTouch)
            ) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(R.string.xp_next_month)) }
        }
        Row(Modifier.fillMaxWidth()) {
            (0..6).forEach { i ->
                Text(
                    firstDay.plus(i.toLong()).getDisplayName(TextStyle.NARROW_STANDALONE, locale), Modifier.weight(1f),
                    textAlign = TextAlign.Center, color = TrazoPalette.Muted, style = MaterialTheme.typography.labelSmall
                )
            }
        }
        monthGrid(state.month, firstDay).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEach { day ->
                    Box(Modifier.weight(1f).height(MinTouch).padding(2.dp), contentAlignment = Alignment.Center) {
                        if (day != null) Day(day, day in trained, day == state.selectedDay, onDay)
                    }
                }
            }
        }
    }
}

@Composable
private fun Day(day: LocalDate, trained: Boolean, selected: Boolean, onDay: (LocalDate) -> Unit) {
    val label = if (trained) stringResource(R.string.xp_day_trained, formatDate(day.toString())) else formatDate(day.toString())
    Surface(
        onClick = { onDay(day) }, enabled = trained,
        modifier = Modifier.fillMaxSize().semantics { contentDescription = label },
        shape = RoundedCornerShape(8.dp),
        color = if (trained) TrazoPalette.PrimaryButton else Color.Transparent,
        contentColor = if (trained) TrazoPalette.OnPrimary else TrazoPalette.TextSecondary,
        border = BorderStroke(2.dp, if (selected) TrazoPalette.Ok else if (day == LocalDate.now()) TrazoPalette.Focus else Color.Transparent)
    ) {
        Box(contentAlignment = Alignment.Center) { Text(day.dayOfMonth.toString(), style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
private fun MemoryCard(memory: JournalMemory, onOpen: (String) -> Unit) {
    TrazoCard(onClick = { onOpen(memory.workout.id) }) {
        Text(
            stringResource(if (memory.monthsAgo >= 12) R.string.xp_memory_year else R.string.xp_memory_half),
            color = TrazoPalette.Ok, style = MaterialTheme.typography.labelLarge
        )
        Text(memory.workout.title.ifBlank { stringResource(R.string.xp_workout) }, style = MaterialTheme.typography.titleMedium)
        Text(formatDate(memory.workout.date), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
        memory.comparisons.take(4).forEach {
            Text(it.name, style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.xp_then_now, topSet(it.then), topSet(it.now)), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** One workout as it was done, each exercise beside the last time before it. */
@Composable
fun WorkoutDetailScreen(viewModel: WorkoutDetailViewModel, onBack: () -> Unit) {
    LaunchedEffect(Unit) { viewModel.load() }
    val state by viewModel.state.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        TrazoTopBar(stringResource(R.string.xp_workout), onBack)
        LoadedBox(state, viewModel::load) { WorkoutDetail(it) }
    }
}

@Composable
private fun WorkoutDetail(detail: JournalDetail) {
    var share by remember { mutableStateOf<ShareSource?>(null) }
    share?.let { ShareDialog(it) { share = null } }
    val card = detail.workout
    val title = card.title.ifBlank { stringResource(R.string.xp_workout) }
    val source = ShareSource(
        title, formatDate(card.date),
        listOfNotNull(
            ShareFigure(stringResource(R.string.xp_stat_exercises), whole(card.exerciseCount)),
            ShareFigure(stringResource(R.string.xp_stat_sets), whole(card.sets)),
            card.records.takeIf { it > 0 }?.let { ShareFigure(stringResource(R.string.xp_stat_records), whole(it)) },
            ShareFigure(stringResource(R.string.xp_stat_volume), isolate("${whole(card.volumeKg)} kg"), load = true)
        ),
        detail.exercises.map { it.name }
    )
    val recordLabel = stringResource(R.string.xp_record_badge)
    val estimate = stringResource(R.string.xp_stat_estimate)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
            Text(formatDate(card.date), color = TrazoPalette.TextSecondary)
        }
        item {
            TrazoCard {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Figure(stringResource(R.string.xp_stat_sets), whole(card.sets), Modifier.weight(1f))
                    Figure(stringResource(R.string.xp_stat_volume), isolate("${whole(card.volumeKg)} kg"), Modifier.weight(1.5f))
                    Figure(stringResource(R.string.xp_stat_records), whole(card.records), Modifier.weight(1f))
                }
            }
        }
        detail.previousSame?.let { previous ->
            item { Text(stringResource(R.string.xp_same_before, formatDate(previous.date), isolate("${whole(previous.volumeKg)} kg")), color = TrazoPalette.TextSecondary) }
        }
        items(detail.exercises, key = { it.exerciseId }) { exercise ->
            ExerciseDone(exercise, onShare = {
                share = ShareSource(
                    recordLabel, formatDate(card.date),
                    listOfNotNull(
                        exercise.totals.estimatedOneRepMaxKg?.let { ShareFigure(estimate, isolate("${Labels.decimal(it)} kg"), load = true) },
                        ShareFigure(exercise.name, topSet(exercise.totals), load = true)
                    ),
                    listOf(exercise.name)
                )
            })
        }
        detail.muscles?.takeIf { it.isNotEmpty() }?.let { muscles ->
            item {
                TrazoCard {
                    Text(stringResource(R.string.progress_muscles), color = TrazoPalette.Eyebrow, style = MaterialTheme.typography.labelMedium)
                    muscles.forEach { m ->
                        Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(Labels.muscle(m.muscle))
                            Text(isolate(formatKgText(m.sets)))
                        }
                    }
                }
            }
        }
        detail.sessionRpe?.let { rpe -> item { Text(stringResource(R.string.xp_effort, Labels.decimal(rpe))) } }
        detail.notes?.takeIf { it.isNotBlank() }?.let { notes ->
            item {
                TrazoCard {
                    Text(stringResource(R.string.xp_notes), color = TrazoPalette.Eyebrow, style = MaterialTheme.typography.labelMedium)
                    Text(notes)
                }
            }
        }
        item {
            TrazoButton(onClick = { share = source }, modifier = Modifier.fillMaxWidth().heightIn(min = MinTouch)) { Text(stringResource(R.string.xp_share)) }
        }
    }
}

@Composable
private fun ExerciseDone(exercise: JournalExercise, onShare: () -> Unit) {
    TrazoCard {
        Text(exercise.name, style = MaterialTheme.typography.titleMedium)
        if (exercise.record) Text(stringResource(R.string.xp_record_badge), color = TrazoPalette.Ok, style = MaterialTheme.typography.labelLarge)
        exercise.sets.forEach { set ->
            val value = if (!set.completed) stringResource(R.string.xp_skipped_set) else listOfNotNull(
                set.weightKg?.takeIf { it > 0 }?.let { isolate("${Labels.decimal(it)} kg") },
                set.repetitions?.let { "× $it" },
                set.rir?.let { stringResource(R.string.xp_rir, Labels.decimal(it)) }
            ).joinToString(" ")
            val pain = if (set.pain) " · " + stringResource(R.string.xp_pain) else ""
            Text(
                (if (set.segment > 0) "   + " else "${set.setNumber}.  ") + value + pain,
                color = if (set.completed) TrazoPalette.Text else TrazoPalette.Muted, style = MaterialTheme.typography.bodyMedium
            )
        }
        exercise.previous?.let {
            Text(
                stringResource(R.string.xp_previous_time, formatDate(it.date), topSet(it)),
                color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall
            )
        }
        if (exercise.record) TrazoLink(onClick = onShare, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.xp_share)) }
    }
}
