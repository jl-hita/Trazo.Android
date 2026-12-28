package com.trazo.android.ui.journal

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trazo.android.R
import com.trazo.android.data.model.Achievement
import com.trazo.android.data.model.Achievements
import com.trazo.android.ui.common.*
import com.trazo.android.ui.plan.formatDate
import com.trazo.android.ui.share.ShareDialog
import com.trazo.android.ui.share.ShareFigure
import com.trazo.android.ui.share.ShareSource
import com.trazo.android.ui.theme.TrazoLink
import com.trazo.android.ui.theme.TrazoPalette
import kotlin.math.cos
import kotlin.math.sin

/** The order the categories are shown in; one the app does not know yet is left out rather than shown without a name. */
private val CATEGORIES = listOf(
    "days" to R.string.xp_stat_days, "weeks" to R.string.xp_stat_weeks, "records" to R.string.xp_stat_records,
    "volume" to R.string.xp_stat_volume, "sets" to R.string.xp_stat_sets, "mastery" to R.string.xp_cat_mastery, "years" to R.string.xp_cat_years
)

/** What a category shows: everything reached, and the next step still ahead. */
fun visibleMilestones(all: List<Achievement>): List<Achievement> {
    val reached = all.filter { it.unlockedOn != null }.sortedBy { it.target }
    val next = all.filter { it.unlockedOn == null }.minByOrNull { it.target }
    return reached + listOfNotNull(next)
}

private fun amount(achievement: Achievement, value: Double): String =
    if (achievement.category == "volume") "${whole(value)} kg" else whole(value)

/** The sporting profile: the trajectory in figures, the exercises done most and the milestones reached. Only the user sees it. */
@Composable
fun ProfileContent(viewModel: ProfileViewModel, displayName: String?) {
    LaunchedEffect(Unit) { viewModel.load() }
    val state by viewModel.state.collectAsStateWithLifecycle()
    LoadedBox(state, viewModel::load) { Profile(it, displayName) }
}

@Composable
private fun Profile(profile: Achievements, displayName: String?) {
    var share by remember { mutableStateOf<ShareSource?>(null) }
    share?.let { ShareDialog(it) { share = null } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            TrazoCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    val initials = displayName.orEmpty().split(' ').filter { it.isNotBlank() }.take(2).map { it.first().uppercaseChar() }.joinToString("")
                    Hexagon(initials.ifEmpty { "T" }, reached = true)
                    Column {
                        displayName?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() }) }
                        profile.firstWorkout?.let { Text(stringResource(R.string.xp_since, formatDate(it)), color = TrazoPalette.TextSecondary) }
                    }
                }
            }
        }
        if (profile.workouts == 0) item { EmptyBox(stringResource(R.string.xp_journal_empty), Modifier.height(120.dp)) }
        else {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Figure(stringResource(R.string.xp_stat_workouts), whole(profile.workouts), Modifier.weight(1f))
                        Figure(stringResource(R.string.xp_stat_weeks), whole(profile.activeWeeks), Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Figure(stringResource(R.string.xp_stat_sets), whole(profile.sets), Modifier.weight(1f))
                        Figure(stringResource(R.string.xp_stat_records), whole(profile.records), Modifier.weight(1f))
                    }
                    Figure(stringResource(R.string.xp_stat_volume), "${whole(profile.volumeKg)} kg", Modifier.fillMaxWidth())
                }
            }
            if (profile.favouriteExercises.isNotEmpty()) item {
                TrazoCard {
                    Text(stringResource(R.string.xp_favourites), style = MaterialTheme.typography.titleMedium)
                    profile.favouriteExercises.forEach {
                        Text("${it.name} · " + stringResource(R.string.progress_sessions, it.workouts), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        item { SectionTitle(stringResource(R.string.xp_achievements)) }
        item { Text(stringResource(R.string.xp_achievements_note), color = TrazoPalette.Muted, style = MaterialTheme.typography.bodySmall) }
        items(CATEGORIES, key = { it.first }) { (category, label) ->
            val title = stringResource(label)
            val mine = visibleMilestones(profile.achievements.filter { it.category == category })
            if (mine.isNotEmpty()) TrazoCard {
                Text(title, style = MaterialTheme.typography.titleMedium)
                mine.forEach { achievement ->
                    Milestone(achievement) { date ->
                        share = ShareSource(
                            title, date, listOf(ShareFigure(title, amount(achievement, achievement.target), load = false)),
                            listOfNotNull(achievement.detail)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Milestone(achievement: Achievement, onShare: (String) -> Unit) {
    val reached = achievement.unlockedOn?.let { formatDate(it) }
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val short = achievement.target.let { if (it >= 1_000_000) "${whole(it / 1_000_000)}M" else if (it >= 1000) "${Labels.decimal(it / 1000, 1)}k" else whole(it) }
        Hexagon(short, reached != null)
        Column(Modifier.weight(1f)) {
            Text(amount(achievement, achievement.target), style = MaterialTheme.typography.titleSmall)
            achievement.detail?.let { Text(it, color = TrazoPalette.Link, style = MaterialTheme.typography.bodySmall) }
            if (reached != null) Text(stringResource(R.string.xp_unlocked_on, reached), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
            else {
                LinearProgressIndicator(
                    progress = { (achievement.current / achievement.target).toFloat().coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), color = TrazoPalette.PrimaryButton, trackColor = TrazoPalette.Border
                )
                Text(
                    stringResource(R.string.xp_progress_of, amount(achievement, achievement.current), amount(achievement, achievement.target)),
                    color = TrazoPalette.Muted, style = MaterialTheme.typography.bodySmall
                )
            }
        }
        if (reached != null) TrazoLink(onClick = { onShare(reached) }, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.xp_share)) }
    }
}

/** The badge of the app: a hexagon, filled once reached and only outlined while ahead. */
@Composable
private fun Hexagon(text: String, reached: Boolean) {
    val fill = TrazoPalette.PrimaryButton
    val line = if (reached) TrazoPalette.PrimaryButtonBorder else TrazoPalette.Border
    Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2, size.height / 2)
            val radius = size.minDimension / 2 - 3f
            val path = Path()
            for (i in 0..5) {
                val angle = Math.toRadians(60.0 * i - 90)
                val x = center.x + radius * cos(angle).toFloat()
                val y = center.y + radius * sin(angle).toFloat()
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            if (reached) drawPath(path, fill)
            drawPath(path, line, style = Stroke(width = 2.dp.toPx()))
        }
        Text(
            text, color = if (reached) androidx.compose.ui.graphics.Color.White else TrazoPalette.Muted,
            style = MaterialTheme.typography.labelLarge, maxLines = 1
        )
    }
}
