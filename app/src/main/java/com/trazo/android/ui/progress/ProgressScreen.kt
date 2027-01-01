package com.trazo.android.ui.progress

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.clickable
import com.trazo.android.ui.theme.TrazoStroke
import com.trazo.android.ui.journal.HeroCard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.trazo.android.R
import com.trazo.android.data.model.BlockSummary
import com.trazo.android.data.model.ExercisePoint
import com.trazo.android.data.model.ExerciseProgress
import com.trazo.android.data.model.MuscleVolume
import com.trazo.android.data.model.ProgressView
import com.trazo.android.data.model.Recommendation
import com.trazo.android.data.net.ApiError
import com.trazo.android.data.net.ApiResult
import com.trazo.android.data.net.ErrorKind
import com.trazo.android.data.repo.PlanRepository
import com.trazo.android.diagnostics.launchGuarded
import com.trazo.android.ui.common.*
import com.trazo.android.ui.plan.formatDate
import com.trazo.android.ui.theme.TrazoLink
import com.trazo.android.ui.theme.TrazoPalette
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ProgressUiState(
    val loading: Boolean = true, val progress: ProgressView? = null, val error: ApiError? = null,
    /** The blocks of the active plan, newest first; empty without a plan or when they could not be read. */
    val blocks: List<BlockSummary> = emptyList(),
    /** What is worth reviewing; empty without a plan, without Premium or when it could not be read. */
    val advice: List<Recommendation> = emptyList()
)

/** What the user has achieved over time, across every plan: records, exercise history, weekly sets per muscle and the streak. */
class ProgressViewModel(private val plans: PlanRepository) : ViewModel() {
    private val _state = MutableStateFlow(ProgressUiState())
    val state: StateFlow<ProgressUiState> = _state.asStateFlow()

    fun load(): kotlinx.coroutines.Job {
        // Keep what is on screen while it refreshes; only the first load shows the spinner.
        _state.value = _state.value.copy(loading = _state.value.progress == null, error = null)
        return viewModelScope.launchGuarded(R.string.feature_progress, onFailure = { _state.value = ProgressUiState(false, error = ApiError(ErrorKind.Unknown)) }) {
            _state.value = when (val r = plans.progress()) {
                is ApiResult.Success -> ProgressUiState(false, r.value, blocks = _state.value.blocks, advice = _state.value.advice)
                is ApiResult.Failure -> ProgressUiState(false, _state.value.progress, r.error, _state.value.blocks, _state.value.advice)
            }
            val summaries = plans.blockSummaries()
            if (summaries is ApiResult.Success) _state.value = _state.value.copy(blocks = summaries.value.blocks.sortedByDescending { it.sequence })
            val advice = plans.recommendations()
            if (advice is ApiResult.Success) _state.value = _state.value.copy(advice = advice.value.items)
        }
    }
}

internal fun formatKgText(value: Double?): String =
    if (value == null) "–" else com.trazo.android.ui.common.Labels.decimal(value, maxDecimals = 1)

@Composable
fun ProgressScreen(viewModel: ProgressViewModel, onOpenSession: (String) -> Unit = {}, energy: @Composable () -> Unit = {}) {
    LaunchedEffect(Unit) { viewModel.load() }
    val state by viewModel.state.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        TrazoTopBar(stringResource(R.string.progress_title))
    Refreshable(viewModel::load) {
            val progress = state.progress
            when {
                state.loading && progress == null -> LoadingBox()
                progress == null -> ErrorBox(state.error ?: ApiError(ErrorKind.Unknown), viewModel::load)
                progress.summary.totalSessions == 0 -> Column(Modifier.padding(16.dp)) {
                    energy()
                    EmptyBox(stringResource(R.string.progress_empty))
                }
                else -> ProgressContent(progress, state.blocks, state.advice, onOpenSession, energy)
            }
    }
    }
}

@Composable
private fun ProgressContent(
    progress: ProgressView, blocks: List<BlockSummary>, advice: List<Recommendation>, onOpenSession: (String) -> Unit,
    energy: @Composable () -> Unit
) {
    val s = progress.summary
    val records = progress.exercises.filter { it.newRecord }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var allRecords by rememberSaveable { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            HeroCard(stroke = false) {
                Text(stringResource(R.string.progress_volume), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
                val counted = com.trazo.android.ui.journal.entrance(s.totalVolumeKg)
                Text("${com.trazo.android.ui.journal.whole(s.totalVolumeKg * counted)} kg", style = MaterialTheme.typography.displaySmall)
                TrazoStroke(Modifier.padding(bottom = 10.dp), width = 96.dp)
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Figure(Modifier.padding(end = 12.dp), stringResource(R.string.progress_streak), stringResource(R.string.progress_weeks_value, s.streakWeeks))
                    Figure(
                        Modifier.padding(end = 12.dp), stringResource(R.string.progress_this_week),
                        if (s.weeklyGoal > 0) stringResource(R.string.progress_of_goal, s.sessionsThisWeek, s.weeklyGoal) else s.sessionsThisWeek.toString()
                    )
                    Figure(Modifier, stringResource(R.string.progress_last_30), s.sessionsLast30Days.toString())
                }
            }
        }
        item(key = "energy") { energy() }
        if (advice.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.advice_title)) }
            items(advice, key = { "advice-" + it.kind + (it.exerciseId ?: "") }) { AdviceCard(it, onOpenSession) }
        }
        if (records.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.progress_records)) }
            item(key = "records") {
                TrazoCard {
                    (if (allRecords) records else records.take(RECORDS_SHOWN)).forEachIndexed { index, e ->
                        if (index > 0) HorizontalDivider(Modifier.padding(vertical = 6.dp), color = TrazoPalette.Border)
                        Text(e.name, style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.progress_best_1rm, formatKgText(e.bestEstimatedOneRepMaxKg)), color = TrazoPalette.Ok, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        if (records.size > RECORDS_SHOWN) item {
            TrazoLink(onClick = { allRecords = !allRecords }, modifier = Modifier.heightIn(min = MinTouch)) {
                Text(if (allRecords) stringResource(R.string.records_show_less) else stringResource(R.string.records_show_all, records.size))
            }
        }
        if (progress.muscles.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.progress_muscles)) }
            item { Text(stringResource(R.string.progress_muscles_note), color = TrazoPalette.Muted, style = MaterialTheme.typography.bodySmall) }
            item {
                TrazoCard { progress.muscles.take(12).forEach { MuscleRow(it) } }
            }
        }
        if (blocks.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.progress_blocks)) }
            item { Text(stringResource(R.string.progress_block_note), color = TrazoPalette.Muted, style = MaterialTheme.typography.bodySmall) }
            items(blocks, key = { "block-" + it.sequence }) { BlockCard(it) }
        }
        if (progress.exercises.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.progress_exercises)) }
            items(progress.exercises, key = { it.exerciseId }) { e ->
                ExerciseCard(e, expanded = open == e.exerciseId, onToggle = { open = if (open == e.exerciseId) null else e.exerciseId })
            }
        }
    }
}

private const val RECORDS_SHOWN = 3

@Composable
private fun Figure(modifier: Modifier, label: String, value: String) {
    Column(modifier) {
        Text(value, style = MaterialTheme.typography.titleLarge)
        Text(label, color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.labelSmall)
    }
}

/** This week's effective sets, with the last eight weeks as small bars so the trend is visible at a glance. */
@Composable
private fun MuscleRow(m: MuscleVolume) {
    val color = TrazoPalette.PrimaryButton
    val current = TrazoPalette.Ok
    val top = (m.setsByWeek.maxOrNull() ?: 0.0).coerceAtLeast(1.0).toFloat()
    val breakdown = remember(m) { VolumeBreakdown.of(m) }
    var detail by rememberSaveable(m.muscle) { mutableStateOf(false) }
    val opens = breakdown?.direct != null && breakdown.secondary != null
    val action = stringResource(if (detail) R.string.volume_hide_parts else R.string.volume_show_parts)
    Column(if (opens) Modifier.clickable(onClickLabel = action) { detail = !detail } else Modifier) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(Labels.muscle(m.muscle) + if (opens) (if (detail) "  \u25b4" else "  \u25be") else "", style = MaterialTheme.typography.titleSmall)
            Text(
                stringResource(R.string.progress_sets_this_week, formatKgText(m.setsByWeek.lastOrNull())),
                color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall
            )
            val asked = m.prescribedPerSevenDays?.let { stringResource(R.string.progress_planned, formatKgText(it)) }
            val times = m.sessionsByWeek?.lastOrNull()?.takeIf { it > 0 }?.let { stringResource(R.string.progress_muscle_sessions, it) }
            listOfNotNull(asked, times).takeIf { it.isNotEmpty() }?.let {
                Text(it.joinToString(" · "), color = TrazoPalette.Muted, style = MaterialTheme.typography.bodySmall)
            }
        }
        Canvas(Modifier.width(120.dp).height(32.dp)) {
            val n = m.setsByWeek.size
            val slot = size.width / n
            m.setsByWeek.forEachIndexed { i, v ->
                val h = (v.toFloat() / top) * size.height
                drawRect(if (i == n - 1) current else color.copy(alpha = 0.6f), Offset(slot * i + slot * 0.15f, size.height - h), Size(slot * 0.7f, h.coerceAtLeast(if (v > 0) 2f else 0f)))
            }
        }
    }
    m.prescribedPerSevenDays?.takeIf { it > 0 }?.let { PlannedBar(m.setsByWeek.lastOrNull() ?: 0.0, it) }
    if (breakdown != null) VolumeBreakdownDetail(breakdown, detail)
    }
}

/** This week's sets as a line against what the plan asks: the figures are written above, so the bar says nothing more to a screen reader. */
@Composable
private fun PlannedBar(done: Double, planned: Double) {
    val track = TrazoPalette.Border
    val fill = TrazoPalette.Accent
    val mark = TrazoPalette.Text
    val top = (maxOf(done, planned) * 1.15).toFloat()
    Canvas(Modifier.fillMaxWidth().padding(bottom = 6.dp).height(8.dp)) {
        val y = size.height / 2
        drawLine(track, Offset(0f, y), Offset(size.width, y), strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
        if (done > 0) drawLine(fill, Offset(0f, y), Offset(size.width * (done.toFloat() / top), y), strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
        val x = size.width * (planned.toFloat() / top)
        drawLine(mark, Offset(x, 0f), Offset(x, size.height), strokeWidth = 2.dp.toPx())
    }
}

/**
 * Direct, secondary and total of the latest week, and the sets that are not in the total. The two kinds of unestimated sets are always said when
 * there are any (never hidden, never zero, never summed); the split of direct and secondary opens on demand.
 */
@Composable
private fun VolumeBreakdownDetail(b: VolumeBreakdown, open: Boolean) {
    val note = MaterialTheme.typography.bodySmall
    if (b.notEstimated > 0.0) Text(stringResource(R.string.volume_not_estimated, Labels.decimal(b.notEstimated)), color = TrazoPalette.Muted, style = note)
    if (b.unknown > 0.0) Text(stringResource(R.string.volume_unknown, Labels.decimal(b.unknown)), color = TrazoPalette.Muted, style = note)
    if (b.direct != null && b.secondary != null) {
        if (open) {
            Text(stringResource(R.string.volume_direct, Labels.decimal(b.direct)), style = note)
            Text(stringResource(R.string.volume_secondary, Labels.decimal(b.secondary)), style = note)
            Text(stringResource(R.string.volume_total, Labels.decimal(b.total)), style = note)
            Text(stringResource(R.string.volume_parts_note), color = TrazoPalette.Muted, style = note)
        }
    }
}

@Composable
private fun AdviceCard(item: Recommendation, onOpenSession: (String) -> Unit) {
    TrazoCard(Modifier.fillMaxWidth()) {
        Text(item.title, style = MaterialTheme.typography.titleSmall)
        item.exerciseName?.let { Text(it, color = TrazoPalette.Link) }
        Text(item.why, style = MaterialTheme.typography.bodyMedium)
        Text(item.suggestion, color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
        Text(
            stringResource(if (item.confidence == "medium") R.string.advice_confidence_medium else R.string.advice_confidence_low),
            color = TrazoPalette.Muted, style = MaterialTheme.typography.labelSmall
        )
        // The change itself is the user's, made in the session.
        item.sessionId?.let { id ->
            TrazoLink(onClick = { onOpenSession(id) }, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.advice_open_session)) }
        }
    }
}

/** One block: sessions done, sets per muscle against what was asked and the exercises it shares with the one before. */
@Composable
private fun BlockCard(block: BlockSummary) {
    TrazoCard(Modifier.fillMaxWidth()) {
        Text(
            stringResource(R.string.progress_block_title, block.sequence, block.startWeek, block.startWeek + block.weeks - 1),
            style = MaterialTheme.typography.titleSmall
        )
        Text(stringResource(R.string.progress_block_sessions, block.sessionsDone, block.sessionsPlanned), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
        if (block.sessionsDone > 0) block.muscles.take(6).forEach {
            Text(
                stringResource(R.string.progress_block_sets, Labels.muscle(it.muscle), formatKgText(it.performedSets), formatKgText(it.prescribedSets)),
                style = MaterialTheme.typography.bodySmall
            )
        }
        block.exercises.forEach {
            val change = (if (it.changePercent > 0) "+" else "") + formatKgText(it.changePercent)
            Text(stringResource(R.string.progress_block_change, it.name, change), color = TrazoPalette.Link, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun ExerciseCard(e: ExerciseProgress, expanded: Boolean, onToggle: () -> Unit) {
    TrazoCard(onClick = onToggle) {
        Text(e.name, style = MaterialTheme.typography.titleMedium)
        val best = if (e.bestEstimatedOneRepMaxKg != null) stringResource(R.string.progress_best_1rm, formatKgText(e.bestEstimatedOneRepMaxKg))
        else e.points.maxOfOrNull { it.repsAtTop }?.let { stringResource(R.string.progress_best_reps, it) } ?: ""
        Text(
            listOf(best, stringResource(R.string.progress_sessions, e.sessions), formatDate(e.lastDate)).filter { it.isNotEmpty() }.joinToString(" · "),
            color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall
        )
        if (expanded) ExercisePointList(e)
    }
}

/** The chart and the latest workouts of one exercise: the same here and on the exercise's own page. */
@Composable
internal fun ExercisePointList(e: ExerciseProgress) {
    if (e.points.size > 1) ExerciseChart(e.points, useEstimate = e.bestEstimatedOneRepMaxKg != null)
    e.points.takeLast(5).reversed().forEach { p ->
        Text(
            formatDate(p.date) + ": " + (if (p.topWeightKg > 0) formatKgText(p.topWeightKg) + " kg × " else "") + p.repsAtTop +
                " · " + pluralStringResource(R.plurals.progress_sets, p.sets, p.sets),
            style = MaterialTheme.typography.bodySmall
        )
    }
}

/** One line over the workouts of an exercise: estimated 1RM (or repetitions for bodyweight work). */
@Composable
private fun ExerciseChart(points: List<ExercisePoint>, useEstimate: Boolean) {
    val values = points.map { (if (useEstimate) it.estimatedOneRepMaxKg ?: it.topWeightKg else it.repsAtTop.toDouble()).toFloat() }
    val lo = values.min()
    val hi = values.max()
    val line = TrazoPalette.Ok
    val grid = TrazoPalette.Muted.copy(alpha = 0.35f)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            stringResource(if (useEstimate) R.string.progress_chart_1rm else R.string.progress_chart_reps),
            color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall
        )
        Row(Modifier.fillMaxWidth().height(110.dp)) {
            Column(Modifier.fillMaxHeight().padding(end = 6.dp), verticalArrangement = Arrangement.SpaceBetween, horizontalAlignment = Alignment.End) {
                Text(formatKgText(hi.toDouble()), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.labelSmall)
                Text(formatKgText(lo.toDouble()), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.labelSmall)
            }
            Canvas(Modifier.weight(1f).fillMaxHeight()) {
                val span = (hi - lo).takeIf { it > 0f } ?: 1f
                fun x(i: Int) = if (values.size == 1) size.width / 2 else size.width * i / (values.size - 1)
                fun y(v: Float) = size.height - 8f - (v - lo) / span * (size.height - 16f)
                drawLine(grid, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = 2f)
                drawLine(grid, Offset(0f, 0f), Offset(0f, size.height), strokeWidth = 2f)
                for (i in 0 until values.size - 1) drawLine(line, Offset(x(i), y(values[i])), Offset(x(i + 1), y(values[i + 1])), strokeWidth = 5f, cap = StrokeCap.Round)
                values.forEachIndexed { i, v -> drawCircle(line, radius = 7f, center = Offset(x(i), y(v))) }
            }
        }
    }
}
