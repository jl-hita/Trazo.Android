package com.trazo.android.ui.account

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trazo.android.R
import com.trazo.android.data.model.ImportExercise
import com.trazo.android.ui.common.InlineError
import com.trazo.android.ui.common.Labels
import com.trazo.android.ui.common.MinTouch
import com.trazo.android.ui.common.Notice
import com.trazo.android.ui.common.SectionTitle
import com.trazo.android.ui.common.TrazoTopBar
import com.trazo.android.ui.community.DangerButton
import com.trazo.android.ui.plan.formatDate
import com.trazo.android.ui.theme.TrazoButton
import com.trazo.android.ui.common.TrazoCard
import com.trazo.android.ui.theme.TrazoField
import com.trazo.android.ui.theme.TrazoLink
import com.trazo.android.ui.theme.TrazoPalette

/** Brings the workout history of Strong or Hevy from their CSV export: what the file holds is shown before anything is saved. */
@Composable
fun HistoryImportScreen(viewModel: HistoryImportViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var showRecognised by rememberSaveable { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        viewModel.read(uri?.let { chosen -> { context.contentResolver.openInputStream(chosen) } })
    }
    LaunchedEffect(Unit) { viewModel.load() }

    Column(Modifier.fillMaxSize()) {
        TrazoTopBar(stringResource(R.string.import_title), onBack = onBack)
        val preview = state.preview
        // Fixed once: what was unmatched stays in the first list after an exercise is chosen for it.
        val unmatched = preview?.exercises.orEmpty().filter { it.exerciseId == null }
        val recognised = preview?.exercises.orEmpty().filter { it.exerciseId != null }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.import_intro), color = TrazoPalette.TextSecondary)
                    TrazoButton(
                        // Exports come with several MIME types, and some file managers give none.
                        onClick = { picker.launch(arrayOf("*/*")) }, enabled = !state.busy, secondary = preview != null,
                        modifier = Modifier.fillMaxWidth().heightIn(min = MinTouch)
                    ) { Text(stringResource(R.string.import_choose)) }
                    if (state.busy) Text(stringResource(R.string.loading), color = TrazoPalette.TextSecondary)
                    when (state.problem) {
                        ImportProblem.Unreadable -> Notice(stringResource(R.string.import_unreadable))
                        ImportProblem.TooBig -> Notice(stringResource(R.string.import_too_big))
                        null -> Unit
                    }
                    state.error?.let { InlineError(it) }
                    state.done?.let { Text(stringResource(R.string.import_done, it.workouts), color = TrazoPalette.Ok) }
                }
            }
            if (preview != null) {
                item {
                    TrazoCard {
                        Text(stringResource(R.string.import_workouts, preview.workouts), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.import_sets, preview.sets))
                        if (preview.from != null && preview.to != null) Text(stringResource(R.string.import_range, formatDate(preview.from), formatDate(preview.to)), color = TrazoPalette.TextSecondary)
                        if (preview.alreadyImported > 0) Text(stringResource(R.string.import_already, preview.alreadyImported), color = TrazoPalette.TextSecondary)
                        if (preview.skippedSets > 0) Text(stringResource(R.string.import_skipped, preview.skippedSets), color = TrazoPalette.TextSecondary)
                    }
                }
                // Hevy names the unit in its columns; a Strong file may not.
                if (preview.source == "strong" && preview.workouts > 0) item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.import_unit), Modifier.weight(1f))
                        FilterChip(selected = !state.pounds, onClick = { viewModel.setPounds(false) }, label = { Text("kg") })
                        FilterChip(selected = state.pounds, onClick = { viewModel.setPounds(true) }, label = { Text("lb") })
                    }
                }
                if (unmatched.isNotEmpty()) {
                    item {
                        Column {
                            SectionTitle(stringResource(R.string.import_unmatched))
                            Text(stringResource(R.string.import_unmatched_note), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    items(unmatched, key = { "u:" + it.name }) { ExerciseRow(it, state, viewModel::pick) }
                }
                if (recognised.isNotEmpty()) {
                    item {
                        TrazoLink(onClick = { showRecognised = !showRecognised }, modifier = Modifier.heightIn(min = MinTouch)) {
                            Text(stringResource(R.string.import_recognised, recognised.size))
                        }
                    }
                    if (showRecognised) items(recognised, key = { "r:" + it.name }) { ExerciseRow(it, state, viewModel::pick) }
                }
                item {
                    if (preview.workouts == 0) Text(stringResource(R.string.import_nothing), color = TrazoPalette.TextSecondary)
                    else TrazoButton(onClick = viewModel::import, enabled = !state.busy, modifier = Modifier.fillMaxWidth().heightIn(min = MinTouch)) {
                        Text(stringResource(R.string.import_confirm))
                    }
                }
            }
            state.existing?.takeIf { it.workouts > 0 }?.let { existing ->
                item {
                    Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionTitle(stringResource(R.string.import_existing))
                        Text(stringResource(R.string.import_workouts, existing.workouts))
                        if (existing.from != null && existing.to != null) Text(stringResource(R.string.import_range, formatDate(existing.from), formatDate(existing.to)), color = TrazoPalette.TextSecondary)
                        DangerButton(stringResource(R.string.import_delete), enabled = !state.busy) { confirmDelete = true }
                    }
                }
            }
            item { Column(Modifier.padding(bottom = 16.dp)) {} }
        }
    }

    state.picking?.let { name -> MatchPicker(name, state, viewModel) }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text(stringResource(R.string.import_delete)) },
        text = { Text(stringResource(R.string.import_delete_text)) },
        confirmButton = { TextButton(onClick = { confirmDelete = false; viewModel.delete() }) { Text(stringResource(R.string.import_delete_confirm)) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } }
    )
}

/** A name of the file and what it will be saved as. */
@Composable
private fun ExerciseRow(exercise: ImportExercise, state: HistoryImportState, onPick: (String) -> Unit) {
    val chosen = state.choices[exercise.name]
    Column(Modifier.fillMaxWidth().clickable { onPick(exercise.name) }.heightIn(min = MinTouch).padding(vertical = 4.dp)) {
        Text(exercise.name, style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.import_sets, exercise.sets), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
        Text(
            chosen?.let { "→ " + (state.names[it] ?: it) } ?: stringResource(R.string.import_keep),
            color = if (chosen == null) TrazoPalette.TextSecondary else TrazoPalette.Ok, style = MaterialTheme.typography.bodyMedium
        )
        HorizontalDivider(Modifier.padding(top = 8.dp), color = TrazoPalette.Border)
    }
}

@Composable
private fun MatchPicker(name: String, state: HistoryImportState, viewModel: HistoryImportViewModel) {
    AlertDialog(
        onDismissRequest = viewModel::closePicker,
        title = { Text(name) },
        text = {
            Column {
                TrazoField(state.query, viewModel::search, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.manual_search)) })
                if (state.results.isEmpty()) Text(stringResource(R.string.manual_search_empty), color = TrazoPalette.TextSecondary, modifier = Modifier.padding(top = 12.dp))
                LazyColumn(Modifier.heightIn(max = 320.dp).padding(top = 8.dp)) {
                    items(state.results, key = { it.id }) { item ->
                        Column(Modifier.fillMaxWidth().clickable { viewModel.choose(item) }.heightIn(min = MinTouch).padding(vertical = 6.dp)) {
                            Text(item.localizedName ?: Labels.localName(item.nameEs, item.nameEn))
                            Text(Labels.muscles(item.primaryMuscles), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { viewModel.choose(null) }) { Text(stringResource(R.string.import_keep)) } },
        dismissButton = { TextButton(onClick = viewModel::closePicker) { Text(stringResource(R.string.cancel)) } }
    )
}
