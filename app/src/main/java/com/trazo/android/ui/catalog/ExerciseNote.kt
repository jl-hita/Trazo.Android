package com.trazo.android.ui.catalog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trazo.android.R
import com.trazo.android.data.repo.ExerciseNotesRepository
import com.trazo.android.ui.common.MinTouch
import com.trazo.android.ui.theme.TrazoLink
import com.trazo.android.ui.theme.TrazoPalette
import kotlinx.coroutines.CoroutineScope

/** The notes and where to save them: the scope outlives the screen, so leaving it does not lose what was written. */
class ExerciseNotes(val repository: ExerciseNotesRepository, val scope: CoroutineScope, val save: (String, String) -> Unit)

val LocalExerciseNotes = staticCompositionLocalOf<ExerciseNotes?> { null }

/** The person's note for an exercise, with the way to write it. Nothing is shown until the server has offered notes at least once. */
@Composable
internal fun ExerciseNote(exerciseId: String) {
    val source = LocalExerciseNotes.current ?: return
    LaunchedEffect(source) { source.repository.refresh() }
    val notes by source.repository.notes.collectAsStateWithLifecycle()
    val all = notes ?: return
    val note = all[exerciseId].orEmpty()
    var editing by rememberSaveable(exerciseId) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (note.isNotEmpty()) Text(note, color = TrazoPalette.TextSecondary)
        TrazoLink(onClick = { editing = true }, modifier = Modifier.heightIn(min = MinTouch)) {
            Text(stringResource(if (note.isEmpty()) R.string.note_add else R.string.note_edit))
        }
    }
    if (editing) {
        var text by rememberSaveable(exerciseId) { mutableStateOf(note) }
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text(stringResource(if (note.isEmpty()) R.string.note_add else R.string.note_edit)) },
            text = {
                OutlinedTextField(
                    value = text, onValueChange = { text = it.take(ExerciseNotesRepository.MAX_LENGTH) },
                    supportingText = { Text(stringResource(R.string.note_warning)) }, minLines = 2
                )
            },
            confirmButton = {
                TextButton(onClick = { source.save(exerciseId, text); editing = false }, modifier = Modifier.heightIn(min = MinTouch)) {
                    Text(stringResource(R.string.energy_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { editing = false }, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
}
