package com.trazo.android.ui.community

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

/** One thing that happened: a day trained, a milestone, someone joining or a challenge reached. Never anything about the training itself. */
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
