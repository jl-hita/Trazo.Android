package com.trazo.android.ui.journal

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.res.pluralStringResource
import com.trazo.android.ui.common.isolate
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.trazo.android.R
import com.trazo.android.data.model.JournalCard
import com.trazo.android.ui.common.EmptyBox
import com.trazo.android.ui.common.ErrorBox
import com.trazo.android.ui.common.LoadingBox
import com.trazo.android.ui.common.TrazoCard
import com.trazo.android.ui.plan.formatDate
import com.trazo.android.ui.theme.TrazoPalette

/** Loading, "not offered by the server yet", error or content. */
@Composable
internal fun <T> LoadedBox(state: Loaded<T>, retry: () -> Unit, content: @Composable (T) -> Unit) {
    val value = state.value
    when {
        state.unsupported -> EmptyBox(stringResource(R.string.xp_not_available))
        value != null -> content(value)
        state.loading -> LoadingBox()
        else -> state.error?.let { ErrorBox(it, retry) }
    }
}

/** A headline number with its name, and how it moved when there is something to compare with. */
@Composable
internal fun Figure(label: String, value: String, modifier: Modifier = Modifier, change: String? = null, before: String? = null) {
    Column(modifier) {
        Text(value, style = MaterialTheme.typography.headlineSmall)
        Text(label, color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
        if (change != null && before != null)
            Text("$change · " + stringResource(R.string.xp_before, before), color = TrazoPalette.Muted, style = MaterialTheme.typography.labelSmall)
    }
}

/** One bar per day, week or month. Tapping a bar says its value; the same text is there for screen readers. */
@Composable
internal fun BarChart(values: List<Double>, labels: List<String>, modifier: Modifier = Modifier, format: (Double) -> String) {
    var selected by remember(values) { mutableIntStateOf(values.indexOfLast { it > 0 }) }
    val top = (values.maxOrNull() ?: 0.0).coerceAtLeast(1.0)
    val bar = TrazoPalette.PrimaryButton
    val chosen = TrazoPalette.Ok
    val axis = TrazoPalette.Border
    val summary = values.indices.filter { values[it] > 0 }.joinToString("; ") { "${labels[it]}: ${format(values[it])}" }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            if (selected in values.indices) "${labels[selected]} · ${format(values[selected])}" else " ",
            color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall
        )
        Canvas(
            Modifier.fillMaxWidth().height(132.dp).semantics { contentDescription = summary }
                .pointerInput(values) {
                    detectTapGestures { at -> selected = (at.x / size.width * values.size).toInt().coerceIn(0, values.lastIndex) }
                }
        ) {
            if (values.isEmpty()) return@Canvas
            val slot = size.width / values.size
            drawLine(axis, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = 2f)
            values.forEachIndexed { i, v ->
                val h = if (v > 0) (v / top * (size.height - 4f)).toFloat().coerceAtLeast(4f) else 0f
                if (h > 0) drawRoundRect(
                    if (i == selected) chosen else bar, Offset(slot * i + slot * 0.18f, size.height - h), Size(slot * 0.64f, h),
                    CornerRadius(3.dp.toPx())
                )
            }
        }
        if (labels.size > 1) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(labels.first(), color = TrazoPalette.Muted, style = MaterialTheme.typography.labelSmall)
            Text(labels.last(), color = TrazoPalette.Muted, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
internal fun WorkoutCard(card: JournalCard, onOpen: () -> Unit) {
    TrazoCard(onClick = onOpen) {
        Text(formatDate(card.date), color = TrazoPalette.Eyebrow, style = MaterialTheme.typography.labelMedium)
        Text(card.title.ifBlank { stringResource(R.string.xp_workout) }, style = MaterialTheme.typography.titleMedium)
        if (card.exercises.isNotEmpty()) {
            val more = card.exerciseCount - card.exercises.size
            Text(
                card.exercises.joinToString(", ") + if (more > 0) " +$more" else "",
                color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall
            )
        }
        Text(
            listOfNotNull(
                pluralStringResource(R.plurals.progress_sets, card.sets, card.sets),
                card.volumeKg.takeIf { it > 0 }?.let { isolate("${whole(it)} kg") },
                stringResource(R.string.xp_partial).takeIf { card.outcome != "Completed" }
            ).joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium
        )
        if (card.records > 0)
            Text(stringResource(R.string.xp_records_count, card.records), color = TrazoPalette.Ok, style = MaterialTheme.typography.labelLarge)
    }
}
