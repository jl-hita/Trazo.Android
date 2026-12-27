package com.trazo.android.ui.plan

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.trazo.android.R
import com.trazo.android.ui.common.*
import com.trazo.android.ui.theme.TrazoLink
import com.trazo.android.ui.theme.TrazoPalette

/**
 * The reasons behind one exercise, on a sheet opened from the exercise itself. A short summary first; the rest on demand. It says what the
 * engine used and when it was recorded, never that the exercise is the best one, and it keeps the five states apart (see [ExplanationState]).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExplanationSheet(state: ExplanationUiState, exerciseName: String, onRetry: () -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(stringResource(R.string.expl_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            Text(exerciseName, style = MaterialTheme.typography.titleMedium)
            when {
                state.loading -> LoadingBox(Modifier.height(120.dp))
                state.manual -> ExplanationBody(ExplanationModel.Manual)
                state.unsupported -> Text(stringResource(R.string.expl_state_unsupported), color = TrazoPalette.TextSecondary)
                state.error != null -> {
                    InlineError(state.error)
                    Text(stringResource(R.string.expl_state_unavailable), color = TrazoPalette.TextSecondary)
                    TrazoLink(onClick = onRetry, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.retry)) }
                }
                else -> {
                    val names = state.names
                    val model = remember(state.result, names) {
                        ExplanationModel.of(
                            state.result, name = { names[it] ?: Labels.humanize(it) }, muscle = Labels::muscle, pattern = Labels::pattern,
                            number = { Labels.decimal(it) }, humanize = Labels::humanize
                        )
                    }
                    ExplanationBody(model)
                }
            }
        }
    }
}

@Composable
internal fun ExplanationBody(model: ExplanationModel) {
    val context = LocalContext.current
    var shown by rememberSaveable { mutableStateOf(false) }
    fun text(line: ExplanationLine): String =
        context.getString(line.res, *line.args.map { if (it is ResRef) context.getString(it.id) else it.toString() }.toTypedArray())
    when (model.state) {
        ExplanationState.Manual -> { Text(stringResource(R.string.expl_state_manual)); return }
        ExplanationState.Unavailable -> { Text(stringResource(R.string.expl_state_unavailable)); return }
        ExplanationState.NotRecorded -> Text(stringResource(R.string.expl_state_not_recorded))
        ExplanationState.Incomplete -> Notice(stringResource(R.string.expl_state_incomplete))
        ExplanationState.Recorded -> {}
    }
    model.summary.forEach { Text(text(it)) }
    if (model.hasDetails) {
        TrazoLink(onClick = { shown = !shown }, modifier = Modifier.heightIn(min = MinTouch)) {
            Text(stringResource(if (shown) R.string.expl_hide_details else R.string.expl_show_details))
        }
    }
    if (shown) {
        model.blocks.forEach { block ->
            SectionTitle(stringResource(block.title))
            if (block.partial) Text(stringResource(R.string.expl_partial_tag), color = TrazoPalette.Muted, style = MaterialTheme.typography.labelSmall)
            block.lines.forEach { line ->
                Text(text(line), color = if (line.known) TrazoPalette.Text else TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (model.notRecorded.isNotEmpty())
            Text(
                stringResource(R.string.expl_not_recorded_aspects, model.notRecorded.joinToString(", ") { context.getString(it) }),
                color = TrazoPalette.Muted, style = MaterialTheme.typography.bodySmall
            )
    }
    Text(stringResource(R.string.expl_disclaimer), color = TrazoPalette.Muted, style = MaterialTheme.typography.bodySmall)
    if (model.history) Text(stringResource(R.string.expl_history_access), color = TrazoPalette.Muted, style = MaterialTheme.typography.bodySmall)
    model.recordedAt?.let { Text(stringResource(R.string.expl_recorded_on, recordedDate(it)), color = TrazoPalette.Muted, style = MaterialTheme.typography.bodySmall) }
}

/** An ISO date-time as a date in the language of the app; unreadable text is shown as it came. */
internal fun recordedDate(iso: String): String = runCatching {
    java.time.OffsetDateTime.parse(iso).toLocalDate()
        .format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM))
}.getOrDefault(iso)
