package com.trazo.android.ui.workout

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.trazo.android.R
import com.trazo.android.data.model.LoadAnswerRequest
import com.trazo.android.data.model.LoadMode
import com.trazo.android.data.model.LoadQuestionView
import com.trazo.android.ui.common.MinTouch
import com.trazo.android.ui.theme.TrazoField
import com.trazo.android.ui.theme.TrazoLink
import com.trazo.android.ui.theme.TrazoPalette

/** Why an answer is or is not taken. */
enum class NextLoadCheck { Ok, NotBeyond, TooFar, NotAsked }

/** The rules of the next weight the person is asked for. The limits are the server's: none is worked out here. */
object NextLoad {
    private const val TOLERANCE = 1e-6

    /** It has to go the way asked and stay within what can be an answer (a value in pounds or a typing mistake does not). */
    fun check(question: LoadQuestionView, kg: Double): NextLoadCheck = when {
        kg <= 0 || (if (question.heavier) kg <= question.fromKg else kg >= question.fromKg) -> NextLoadCheck.NotBeyond
        if (question.heavier) kg > question.plausibleKg + TOLERANCE else kg < question.plausibleKg - TOLERANCE -> NextLoadCheck.TooFar
        else -> NextLoadCheck.Ok
    }

    /** Whether the answer is about this question: a change of the load asked from makes it another one. */
    fun answers(answer: LoadAnswerRequest, question: LoadQuestionView): Boolean =
        answer.fromKg == question.fromKg && answer.direction == question.direction

    /** More weight, or with assistance less help. */
    fun asksForMore(question: LoadQuestionView, mode: LoadMode): Boolean = question.heavier != (mode == LoadMode.Assisted)

    /** A heavier weight that is too big a jump for today is kept as an answer and not proposed. */
    fun recommendable(question: LoadQuestionView, kg: Double): Boolean =
        !question.heavier || question.recommendableKg == null || kg <= question.recommendableKg + TOLERANCE

    /**
     * The sets of the exercise after an answer. Only before any set is done, and only fields nobody wrote in: what the person typed
     * stays. In a plan they wrote nothing is put in: a change is theirs once they accept its recommendation.
     */
    fun applied(entry: ExerciseEntry, manual: Boolean, marked: Boolean, previous: LoadAnswerRequest?, answer: LoadAnswerRequest): ExerciseEntry {
        val exercise = entry.exercise
        val question = exercise.lastPerformance?.loadQuestion ?: return entry
        if (manual || entry.sets.any { it.done } || !answers(answer, question)) return entry
        val start = WorkoutViewModel.proposedLoad(exercise)?.let(WorkoutViewModel::formatKg).orEmpty()
        val before = previous?.takeIf { answers(it, question) }?.nextKg?.let(WorkoutViewModel::formatKg)
        val held = (marked || exercise.increaseOnHold) && asksForMore(question, exercise.mode)
        val next = answer.nextKg?.takeIf { recommendable(question, it) && !held }?.let(WorkoutViewModel::formatKg) ?: start
        return entry.copy(sets = entry.sets.map { if (it.weight == start || it.weight == before) it.copy(weight = next) else it })
    }
}

/**
 * The question, inside the card of the exercise: it can be answered, left as not known, or ignored. It never blocks the sets nor the
 * end of the workout.
 */
@Composable
internal fun NextLoadQuestion(
    question: LoadQuestionView, mode: LoadMode, answer: LoadAnswerRequest?, manual: Boolean, onAnswer: (Double?) -> NextLoadCheck
) {
    var changing by rememberSaveable(question.fromKg, question.direction) { mutableStateOf(false) }
    var text by rememberSaveable(question.fromKg, question.direction) { mutableStateOf("") }
    var error by remember(question.fromKg, question.direction) { mutableStateOf<NextLoadCheck?>(null) }
    val from = WorkoutViewModel.formatKg(question.fromKg)
    val small = MaterialTheme.typography.bodySmall
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (answer != null && !changing) {
            val next = answer.nextKg
            val said = when {
                next == null -> stringResource(R.string.load_q_dunno)
                !NextLoad.recommendable(question, next) -> stringResource(R.string.load_q_big, WorkoutViewModel.formatKg(next), from)
                manual -> stringResource(R.string.load_q_manual, WorkoutViewModel.formatKg(next))
                else -> stringResource(R.string.load_q_done, WorkoutViewModel.formatKg(next))
            }
            Text(said, color = TrazoPalette.TextSecondary, style = small)
            TrazoLink(onClick = { changing = true; error = null }, modifier = Modifier.heightIn(min = MinTouch)) {
                Text(stringResource(R.string.load_q_change))
            }
            return@Column
        }
        Text(
            stringResource(
                when {
                    mode == LoadMode.Assisted && !question.heavier -> R.string.load_q_less_help
                    question.heavier -> R.string.load_q_heavier
                    else -> R.string.load_q_lighter
                }
            ),
            style = MaterialTheme.typography.labelLarge
        )
        Text(stringResource(R.string.load_q_current, from), color = TrazoPalette.TextSecondary, style = small)
        TrazoField(
            value = text, onValueChange = { text = it; error = null },
            label = { Text(stringResource(R.string.load_q_field)) }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            isError = error != null, modifier = Modifier.fillMaxWidth()
        )
        error?.let {
            val message = when {
                it == NextLoadCheck.TooFar -> R.string.load_q_err_far
                question.heavier -> R.string.load_q_err_heavier
                else -> R.string.load_q_err_lighter
            }
            Text(stringResource(message, from), color = MaterialTheme.colorScheme.error, style = small)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TrazoLink(onClick = {
                val kg = WorkoutViewModel.parseWeight(text) ?: return@TrazoLink
                val check = onAnswer(kg)
                if (check == NextLoadCheck.Ok) { changing = false; error = null } else error = check
            }, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.load_q_save)) }
            TrazoLink(onClick = { onAnswer(null); changing = false; error = null }, modifier = Modifier.heightIn(min = MinTouch)) {
                Text(stringResource(R.string.load_q_unknown))
            }
            if (changing) TrazoLink(onClick = { changing = false; error = null }, modifier = Modifier.heightIn(min = MinTouch)) {
                Text(stringResource(R.string.cancel))
            }
        }
    }
}
