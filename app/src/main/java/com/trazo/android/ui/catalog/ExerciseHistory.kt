package com.trazo.android.ui.catalog

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.res.stringResource
import com.trazo.android.R
import com.trazo.android.data.model.ProgressView
import com.trazo.android.data.net.ApiResult
import com.trazo.android.ui.common.SectionTitle
import com.trazo.android.ui.plan.formatDate
import com.trazo.android.ui.progress.formatKgText
import com.trazo.android.ui.progress.ExercisePointList
import com.trazo.android.ui.theme.TrazoPalette

/** Where the person's history comes from, for the exercise page and the explanation shown over a workout. */
val LocalExerciseHistory = staticCompositionLocalOf<(suspend () -> ApiResult<ProgressView>)?> { null }

/** What the person has done with this exercise. Nothing is shown while it loads or when it cannot be read: the exercise matters more. */
@Composable
internal fun ExerciseHistory(exerciseId: String) {
    val load = LocalExerciseHistory.current ?: return
    val result by produceState<ApiResult<ProgressView>?>(null, exerciseId) { value = load() }
    val view = (result as? ApiResult.Success)?.value ?: return
    val e = view.exercises.firstOrNull { it.exerciseId == exerciseId }
    SectionTitle(stringResource(R.string.history_title))
    if (e == null) {
        Text(stringResource(R.string.exercise_history_empty), color = TrazoPalette.TextSecondary)
        return
    }
    val best = if (e.bestEstimatedOneRepMaxKg != null) stringResource(R.string.progress_best_1rm, formatKgText(e.bestEstimatedOneRepMaxKg))
    else e.points.maxOfOrNull { it.repsAtTop }?.let { stringResource(R.string.progress_best_reps, it) } ?: ""
    Text(
        listOf(best, stringResource(R.string.progress_sessions, e.sessions), formatDate(e.lastDate)).filter { it.isNotEmpty() }.joinToString(" · "),
        style = MaterialTheme.typography.bodyMedium
    )
    if (e.newRecord) Text(stringResource(R.string.progress_new_record), color = TrazoPalette.Ok, style = MaterialTheme.typography.bodySmall)
    ExercisePointList(e)
}
