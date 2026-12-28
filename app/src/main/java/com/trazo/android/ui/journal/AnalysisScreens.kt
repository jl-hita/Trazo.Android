package com.trazo.android.ui.journal

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trazo.android.R
import com.trazo.android.data.model.PeriodExercise
import com.trazo.android.data.model.PeriodStats
import com.trazo.android.ui.common.*
import com.trazo.android.ui.plan.formatDate
import com.trazo.android.ui.share.ShareDialog
import com.trazo.android.ui.share.ShareFigure
import com.trazo.android.ui.share.ShareSource
import com.trazo.android.ui.theme.TrazoButton
import com.trazo.android.ui.theme.TrazoLink
import com.trazo.android.ui.theme.TrazoPalette
import kotlinx.coroutines.launch

@Composable
internal fun periodName(period: String): String = stringResource(
    when (period) {
        "30d" -> R.string.xp_period_30d
        "90d" -> R.string.xp_period_90d
        "6m" -> R.string.xp_period_6m
        "12m" -> R.string.xp_period_12m
        "week" -> R.string.xp_period_week
        "month" -> R.string.xp_period_month
        "year" -> R.string.xp_period_year
        else -> R.string.xp_period_all
    }
)

private fun range(from: String, to: String) = formatDate(from) + " – " + formatDate(to)

/** Any period beside an equivalent one, and the week, month and year summaries. */
@Composable
fun AnalysisContent(viewModel: AnalysisViewModel) {
    LaunchedEffect(Unit) { viewModel.load() }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val names = (AnalysisViewModel.ROLLING + AnalysisViewModel.SUMMARIES).associateWith { periodName(it) }
    Column(Modifier.fillMaxSize()) {
        // One row each, scrolling sideways: the figures keep the height of the screen.
        PeriodRow(AnalysisViewModel.ROLLING, state.period, names, viewModel::show)
        Spacer(Modifier.height(4.dp))
        PeriodRow(AnalysisViewModel.SUMMARIES, state.period, names, viewModel::show, stringResource(R.string.xp_summaries))
        LoadedBox(state.stats, viewModel::load) { Statistics(it) }
    }
}

@Composable
private fun PeriodRow(periods: List<String>, selected: String, names: Map<String, String>, onSelect: (String) -> Unit, title: String? = null) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        title?.let { Text(it, color = TrazoPalette.Eyebrow, style = MaterialTheme.typography.labelMedium) }
        periods.forEach { period ->
            FilterChip(
                selected = period == selected, onClick = { onSelect(period) }, label = { Text(names.getValue(period)) },
                modifier = Modifier.heightIn(min = MinTouch),
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = TrazoPalette.PrimaryButton, selectedLabelColor = Color.White
                )
            )
        }
    }
}

@Composable
private fun Statistics(stats: PeriodStats) {
    var share by remember { mutableStateOf<ShareSource?>(null) }
    var story by rememberSaveable { mutableStateOf(false) }
    share?.let { ShareDialog(it) { share = null } }
    val now = stats.current
    val title = periodName(stats.period)
    val source = summarySource(stats, title)
    if (story && stats.period == "year") YearStory(stats, onShare = { story = false; share = source }, onClose = { story = false })
    var metric by rememberSaveable { mutableStateOf("sets") }
    val setsName = stringResource(R.string.xp_stat_sets)
    val volumeName = stringResource(R.string.xp_stat_volume)
    val workoutsName = stringResource(R.string.xp_stat_workouts)

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text(range(stats.from, stats.to), style = MaterialTheme.typography.titleMedium)
            val from = stats.previousFrom
            val to = stats.previousTo
            val note = MaterialTheme.typography.bodySmall
            if (from != null && to != null) {
                Text(stringResource(R.string.xp_compared_with, range(from, to)), color = TrazoPalette.TextSecondary, style = note)
                if (stats.inProgress) Text(stringResource(R.string.xp_in_progress), color = TrazoPalette.Muted, style = note)
                if (stats.previousPartial) Text(stringResource(R.string.xp_previous_partial), color = TrazoPalette.Muted, style = note)
            } else if (stats.period != "all") Text(stringResource(R.string.xp_no_previous), color = TrazoPalette.Muted, style = note)
        }
        if (now.workouts == 0) item { EmptyBox(stringResource(R.string.xp_empty), Modifier.height(120.dp)) }
        else {
            if (stats.period == "year") item {
                TrazoButton(onClick = { story = true }, modifier = Modifier.fillMaxWidth().heightIn(min = MinTouch)) { Text(stringResource(R.string.xp_story_open)) }
            }
            item { Totals(stats) }
            item {
                TrazoCard {
                    Text(stringResource(R.string.xp_activity), style = MaterialTheme.typography.titleMedium)
                    ChipGroup(
                        listOf("sets", "volume", "workouts"), setOf(metric),
                        { if (it == "sets") setsName else if (it == "volume") volumeName else workoutsName }, { metric = it }
                    )
                    val values = stats.buckets.map { if (metric == "sets") it.sets.toDouble() else if (metric == "volume") it.volumeKg else it.workouts.toDouble() }
                    val labels = stats.buckets.map { b -> monthOf(b.start)?.takeIf { stats.bucketDays == 30 }?.let { monthName(it) } ?: formatDate(b.start) }
                    BarChart(values, labels) { if (metric == "volume") "${whole(it)} kg" else whole(it) }
                }
            }
            if (stats.muscles.isNotEmpty()) item { Muscles(stats) }
            if (stats.exercises.isNotEmpty()) {
                item { SectionTitle(stringResource(R.string.xp_top_exercises)) }
                items(stats.exercises, key = { it.exerciseId }) { exercise -> Exercise(exercise, onShare = { share = it }) }
            }
            if (stats.records.isNotEmpty()) {
                item { SectionTitle(stringResource(R.string.xp_stat_records)) }
                items(stats.records.take(10)) { record ->
                    TrazoCard {
                        Text(record.name, style = MaterialTheme.typography.titleSmall)
                        Text(
                            "${Labels.decimal(record.previousKg)} → ${Labels.decimal(record.estimatedOneRepMaxKg)} kg · " + formatDate(record.date),
                            color = TrazoPalette.Ok, style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
                item { Text(stringResource(R.string.xp_estimated_note), color = TrazoPalette.Muted, style = MaterialTheme.typography.bodySmall) }
            }
            item { TrazoButton(onClick = { share = source }, secondary = true, modifier = Modifier.fillMaxWidth().heightIn(min = MinTouch)) { Text(stringResource(R.string.xp_share)) } }
            item {
                Text(stringResource(R.string.xp_volume_note), color = TrazoPalette.Muted, style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.xp_time_note), color = TrazoPalette.Muted, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
internal fun summarySource(stats: PeriodStats, title: String): ShareSource = ShareSource(
    title, range(stats.from, stats.to),
    listOf(
        ShareFigure(stringResource(R.string.xp_stat_workouts), whole(stats.current.workouts)),
        ShareFigure(stringResource(R.string.xp_stat_sets), whole(stats.current.sets)),
        ShareFigure(stringResource(R.string.xp_stat_records), whole(stats.current.records)),
        ShareFigure(stringResource(R.string.xp_stat_volume), "${whole(stats.current.volumeKg)} kg", load = true),
        ShareFigure(stringResource(R.string.xp_stat_days), whole(stats.current.trainingDays))
    ),
    stats.exercises.map { it.name }
)

@Composable
private fun Totals(stats: PeriodStats) {
    val now = stats.current
    val before = stats.previous

    @Composable
    fun cell(modifier: Modifier, label: Int, value: Double, earlier: Double?, unit: String = "") {
        Figure(
            stringResource(label), whole(value) + unit, modifier,
            change = earlier?.let { delta(value, it) }, before = earlier?.let { whole(it) + unit }
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            cell(Modifier.weight(1f), R.string.xp_stat_workouts, now.workouts.toDouble(), before?.workouts?.toDouble())
            cell(Modifier.weight(1f), R.string.xp_stat_days, now.trainingDays.toDouble(), before?.trainingDays?.toDouble())
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            cell(Modifier.weight(1f), R.string.xp_stat_sets, now.sets.toDouble(), before?.sets?.toDouble())
            cell(Modifier.weight(1f), R.string.xp_stat_volume, now.volumeKg, before?.volumeKg, " kg")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            cell(Modifier.weight(1f), R.string.xp_stat_records, now.records.toDouble(), before?.records?.toDouble())
            cell(Modifier.weight(1f), R.string.xp_stat_exercises, now.exercises.toDouble(), before?.exercises?.toDouble())
        }
    }
}

/** Effective sets per muscle, with the earlier period as a thin bar under each. */
@Composable
private fun Muscles(stats: PeriodStats) {
    val top = stats.muscles.maxOf { maxOf(it.sets, it.previousSets ?: 0.0) }.coerceAtLeast(1.0)
    val strong = TrazoPalette.PrimaryButton
    val faint = TrazoPalette.Muted
    TrazoCard {
        Text(stringResource(R.string.xp_muscles), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.xp_muscles_note), color = TrazoPalette.Muted, style = MaterialTheme.typography.bodySmall)
        stats.muscles.forEach { muscle ->
            val earlier = muscle.previousSets
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(Labels.muscle(muscle.muscle), style = MaterialTheme.typography.bodyMedium)
                Text(
                    Labels.decimal(muscle.sets, 1) + (earlier?.let { "  (${delta(muscle.sets, it)})" } ?: ""),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            Canvas(Modifier.fillMaxWidth().height(10.dp)) {
                drawRoundRect(strong, size = Size(size.width * (muscle.sets / top).toFloat(), size.height * 0.6f), cornerRadius = CornerRadius(4f))
                if (earlier != null) drawRect(
                    faint, androidx.compose.ui.geometry.Offset(0f, size.height * 0.75f), Size(size.width * (earlier / top).toFloat(), size.height * 0.25f)
                )
            }
        }
        if (stats.muscleWorkoutsNotCounted > 0)
            Text(stringResource(R.string.xp_muscles_missing, stats.muscleWorkoutsNotCounted), color = TrazoPalette.Muted, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun Exercise(exercise: PeriodExercise, onShare: (ShareSource) -> Unit) {
    val name = stringResource(R.string.xp_stat_estimate)
    val workouts = stringResource(R.string.xp_stat_workouts)
    val sets = stringResource(R.string.xp_stat_sets)
    val volume = stringResource(R.string.xp_stat_volume)
    val best = exercise.bestEstimatedOneRepMaxKg
    val before = exercise.previousBestEstimatedOneRepMaxKg
    TrazoCard {
        Text(exercise.name, style = MaterialTheme.typography.titleSmall)
        Text(
            stringResource(R.string.progress_sessions, exercise.workouts) + " · " + stringResource(R.string.progress_sets, exercise.sets) +
                if (exercise.volumeKg > 0) " · ${whole(exercise.volumeKg)} kg" else "",
            color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall
        )
        if (best != null) Text(
            "$name: ${Labels.decimal(best)} kg" + (before?.let { "  (${delta(best, it)})" } ?: ""),
            style = MaterialTheme.typography.bodyMedium
        )
        TrazoLink(onClick = {
            onShare(
                ShareSource(
                    exercise.name, null,
                    listOfNotNull(
                        ShareFigure(workouts, whole(exercise.workouts)), ShareFigure(sets, whole(exercise.sets)),
                        best?.let { ShareFigure(name, "${Labels.decimal(it)} kg", load = true) },
                        ShareFigure(volume, "${whole(exercise.volumeKg)} kg", load = true)
                    )
                )
            )
        }, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.xp_share)) }
    }
}

private data class StoryPage(val eyebrow: String, val big: String, val text: String)

/** The year told one figure at a time. Only what was recorded: a page without data is not there. */
@Composable
private fun YearStory(stats: PeriodStats, onShare: () -> Unit, onClose: () -> Unit) {
    val now = stats.current
    val year = stats.from.take(4)
    val favourite = stats.exercises.firstOrNull()
    val pages = listOfNotNull(
        StoryPage(stringResource(R.string.xp_story_title, year), whole(now.workouts), stringResource(R.string.xp_stat_workouts)),
        StoryPage(stringResource(R.string.xp_stat_days), whole(now.trainingDays), "${whole(now.sets)} · " + stringResource(R.string.xp_stat_sets)),
        StoryPage(stringResource(R.string.xp_stat_volume), "${whole(now.volumeKg)} kg", stringResource(R.string.xp_volume_note)),
        favourite?.let { StoryPage(stringResource(R.string.xp_top_exercises), whole(it.workouts), it.name) },
        stats.busiestMonth?.let { monthOf(it) }?.let { month ->
            val workouts = stats.buckets.firstOrNull { it.start == stats.busiestMonth }?.workouts ?: 0
            StoryPage(stringResource(R.string.xp_story_busiest), whole(workouts), monthName(month))
        },
        now.records.takeIf { it > 0 }?.let { count ->
            StoryPage(stringResource(R.string.xp_stat_records), whole(count), stats.records.firstOrNull()?.name.orEmpty())
        },
        stats.previous?.let { before ->
            StoryPage(
                stringResource(R.string.xp_compared_with, range(stats.previousFrom!!, stats.previousTo!!)),
                delta(now.workouts.toDouble(), before.workouts.toDouble()), stringResource(R.string.xp_stat_workouts)
            )
        }
    )
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = TrazoPalette.Background, contentColor = TrazoPalette.Text) {
            Box(Modifier.fillMaxSize()) {
            // The two strokes of the brand, as on the card that is shared.
            val strong = TrazoPalette.PrimaryButton
            Canvas(Modifier.align(Alignment.TopEnd).padding(top = 112.dp).size(160.dp, 200.dp)) {
                listOf(0.15f to 1f, 0.55f to 0.5f).forEach { (start, alpha) ->
                    drawPath(Path().apply {
                        moveTo(size.width * (start + 0.3f), 0f); lineTo(size.width * (start + 0.5f), 0f)
                        lineTo(size.width * (start + 0.05f), size.height); lineTo(size.width * (start - 0.15f), size.height); close()
                    }, strong.copy(alpha = alpha * 0.5f))
                }
            }
            Column(Modifier.safeDrawingPadding().padding(24.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("${pager.currentPage + 1} / ${pages.size}", color = TrazoPalette.Muted)
                    TrazoLink(onClick = onClose, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.xp_close)) }
                }
                HorizontalPager(pager, Modifier.weight(1f)) { index ->
                    val page = pages[index]
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(page.eyebrow, color = TrazoPalette.Eyebrow, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
                        Text(page.big, style = MaterialTheme.typography.displayLarge, textAlign = TextAlign.Center)
                        Text(page.text, color = TrazoPalette.TextSecondary, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
                    }
                }
                val last = pager.currentPage == pages.lastIndex
                TrazoButton(
                    onClick = { if (last) onShare() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } },
                    modifier = Modifier.fillMaxWidth().heightIn(min = MinTouch)
                ) { Text(stringResource(if (last) R.string.xp_share else R.string.xp_story_next)) }
            }
            }
        }
    }
}
