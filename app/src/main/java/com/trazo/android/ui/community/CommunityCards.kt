package com.trazo.android.ui.community

import com.trazo.android.data.community.WorkoutDetail
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.trazo.android.R
import com.trazo.android.data.community.Activity
import com.trazo.android.data.community.Challenge
import com.trazo.android.ui.common.*
import com.trazo.android.ui.plan.formatDate
import com.trazo.android.ui.theme.TrazoLink
import com.trazo.android.ui.theme.TrazoPalette

@Composable
fun challengeTitle(kind: String?): String = stringResource(
    when (kind) {
        "team_days" -> R.string.community_ch_team
        "steady_weeks" -> R.string.community_ch_steady
        "shared_goal" -> R.string.community_ch_shared
        else -> R.string.community_challenges
    }
)

@Composable
fun challengeDescription(kind: String, target: Int, capDays: Int): String = when (kind) {
    "team_days" -> stringResource(R.string.community_ch_team_desc, target, capDays)
    "steady_weeks" -> stringResource(R.string.community_ch_steady_desc, target)
    "shared_goal" -> stringResource(R.string.community_ch_shared_desc, target)
    else -> ""
}

@Composable
fun ChallengeCard(challenge: Challenge, showGroup: Boolean, onClick: (() -> Unit)?) {
    TrazoCard(onClick = onClick) {
        Text(challengeTitle(challenge.kind), fontWeight = FontWeight.SemiBold)
        if (showGroup) Text(challenge.groupName, color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
        LinearProgressIndicator(
            progress = { challenge.fraction }, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            color = if (challenge.status == "achieved") TrazoPalette.Ok else TrazoPalette.Link, trackColor = TrazoPalette.Border
        )
        val status = when (challenge.status) {
            "achieved" -> " · " + stringResource(R.string.community_ch_done)
            "ended" -> " · " + stringResource(R.string.community_ch_ended)
            else -> " · " + stringResource(R.string.community_ch_until, formatDate(challenge.endsOn))
        }
        Text(stringResource(R.string.community_ch_progress, challenge.progress, challenge.goal) + status, style = MaterialTheme.typography.bodySmall)
    }
}

/** One thing that happened: a day trained, a milestone, someone joining or a challenge reached. Never a figure about the training itself. */
@Composable
fun ActivityCard(item: Activity, showGroup: Boolean, busy: Boolean, onKudos: () -> Unit) {
    TrazoCard {
        val who = item.alias.orEmpty()
        val text = when (item.type) {
            "workout" -> stringResource(R.string.community_act_workout, who)
            "milestone" -> stringResource(R.string.community_act_milestone, who, item.value ?: 0)
            "joined" -> stringResource(R.string.community_act_joined, who)
            "challenge" -> stringResource(R.string.community_act_challenge) + " · " + challengeTitle(item.challengeKind)
            else -> who
        }
        Text(text)
        Text(
            formatDate(item.date) + if (showGroup) " · ${item.groupName}" else "",
            color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall
        )
        item.workout?.let { WorkoutSummary(it, "${item.groupId}|${item.id}") }
        if (item.kudosBy.isNotEmpty()) Text(
            stringResource(R.string.community_kudos_by, item.kudosBy.joinToString(", ")),
            color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall
        )
        if (item.canKudos) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            TrazoLink(onClick = onKudos, enabled = !busy, modifier = Modifier.heightIn(min = MinTouch)) {
                Text((if (item.myKudos) "✓ " else "👏 ") + stringResource(R.string.community_kudos) + if (item.kudos > 0) " · ${item.kudos}" else "")
            }
        }
    }
}

private const val TITLE_MUSCLES = 3
private const val SHOWN_EXERCISES = 3

/** What was trained: the main muscles as a title, the others as labels, and the exercises, a few until asked for all. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WorkoutSummary(workout: WorkoutDetail, key: String) {
    var open by rememberSaveable(key) { mutableStateOf(false) }
    if (workout.primaryMuscles.isNotEmpty()) Text(
        Labels.muscles(workout.primaryMuscles.take(TITLE_MUSCLES)), fontWeight = FontWeight.SemiBold,
        style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp)
    )
    val others = workout.primaryMuscles.drop(TITLE_MUSCLES) + workout.secondaryMuscles
    if (others.isNotEmpty()) FlowRow(
        Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        others.forEach {
            Surface(shape = MaterialTheme.shapes.small, color = Color.Transparent, border = BorderStroke(1.dp, TrazoPalette.TextSecondary.copy(alpha = 0.4f))) {
                Text(Labels.muscle(it), Modifier.padding(horizontal = 8.dp, vertical = 2.dp), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    Column(Modifier.padding(top = 8.dp)) {
        (if (open) workout.exercises else workout.exercises.take(SHOWN_EXERCISES)).forEach { Text(it) }
    }
    if (workout.exercises.size > SHOWN_EXERCISES) TrazoLink(onClick = { open = !open }, modifier = Modifier.heightIn(min = MinTouch)) {
        Text(if (open) stringResource(R.string.community_show_less) else stringResource(R.string.community_show_all, workout.exercises.size))
    }
}
