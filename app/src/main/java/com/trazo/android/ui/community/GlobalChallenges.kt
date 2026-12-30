package com.trazo.android.ui.community

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.trazo.android.R
import com.trazo.android.data.community.Badge
import com.trazo.android.data.community.GlobalChallenge
import com.trazo.android.ui.common.*
import com.trazo.android.ui.plan.formatDate
import com.trazo.android.ui.theme.TrazoButton
import com.trazo.android.ui.theme.TrazoLink
import com.trazo.android.ui.theme.TrazoPalette

/** A badge: the motif on its colour, with a ring of the level once one is reached. Decorative: the name is always written beside it. */
@Composable
fun BadgeMedal(icon: String, color: String, level: Int, size: Dp) {
    val path = remember(icon) { PathParser().parsePathString(BadgeIcons[icon] ?: BadgeIcons.getValue("star")).toPath() }
    val fill = BadgeColors[color] ?: BadgeColors.getValue("slate")
    Canvas(Modifier.size(size)) {
        val radius = this.size.minDimension / 2
        drawCircle(fill, radius)
        LevelColors[level]?.let { drawCircle(it, radius - radius * 0.06f, style = Stroke(radius * 0.12f)) }
        val unit = this.size.minDimension * 0.6f / 24f
        translate(center.x - 12 * unit, center.y - 12 * unit) {
            scale(unit, pivot = androidx.compose.ui.geometry.Offset.Zero) {
                drawPath(path, Color.White, style = Stroke(2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}

@Composable
private fun metricText(metric: String, minPerWeek: Int): String = when (metric) {
    "active_weeks" -> stringResource(R.string.community_global_weeks, minPerWeek)
    "cardio_days" -> stringResource(R.string.community_global_cardio_days)
    "cardio_minutes" -> stringResource(R.string.community_global_cardio_minutes)
    "cardio_km" -> stringResource(R.string.community_global_cardio_km)
    else -> stringResource(R.string.community_global_days)
}

@Composable
private fun levelText(level: Int): String = stringResource(
    when (level) { 1 -> R.string.community_global_bronze; 2 -> R.string.community_global_silver; else -> R.string.community_global_gold }
)

@Composable
fun GlobalChallengeCard(challenge: GlobalChallenge, busy: Boolean, onJoin: () -> Unit, onLeave: () -> Unit) {
    TrazoCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BadgeMedal(challenge.icon, challenge.color, challenge.level, 48.dp)
            Column(Modifier.weight(1f)) {
                Text(challenge.title, fontWeight = FontWeight.SemiBold)
                Text(
                    if (challenge.status == "upcoming") stringResource(R.string.community_global_starts, formatDate(challenge.startsOn))
                    else stringResource(R.string.community_ch_until, formatDate(challenge.endsOn)),
                    color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall
                )
            }
        }
        if (challenge.text.isNotBlank()) Text(challenge.text, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium)
        Text(metricText(challenge.metric, challenge.minPerWeek), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall)
        val next = challenge.nextTarget
        if (challenge.joined && challenge.status == "active") {
            LinearProgressIndicator(
                progress = { if (next > 0) (challenge.progress.toFloat() / next).coerceIn(0f, 1f) else 0f },
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                color = if (challenge.level >= challenge.targets.size) TrazoPalette.Ok else TrazoPalette.Link, trackColor = TrazoPalette.Border
            )
            Text(stringResource(R.string.community_ch_progress, challenge.progress, next), style = MaterialTheme.typography.bodySmall)
        }
        challenge.targets.forEachIndexed { index, target ->
            Text(
                (if (challenge.level > index) "✓ " else "") + levelText(index + 1) + " · " + target,
                color = if (challenge.level > index) TrazoPalette.Text else TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall
            )
        }
        if (!challenge.joined) TrazoButton(onClick = onJoin, enabled = !busy, modifier = Modifier.padding(top = 8.dp).heightIn(min = MinTouch)) {
            Text(stringResource(R.string.community_global_join))
        } else if (challenge.level == 0) TrazoLink(onClick = onLeave, enabled = !busy, modifier = Modifier.heightIn(min = MinTouch)) {
            Text(stringResource(R.string.community_global_leave))
        }
    }
}

/** The badges earned, three to a row; touching one shows what it was for. */
@Composable
fun BadgeShelf(badges: List<Badge>) {
    var opened by remember { mutableStateOf<Badge?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        badges.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { badge ->
                    Column(Modifier.weight(1f).clickable { opened = badge }, horizontalAlignment = Alignment.CenterHorizontally) {
                        BadgeMedal(badge.icon, badge.color, badge.level, 72.dp)
                        Text(badge.title, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall)
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
    opened?.let { badge ->
        AlertDialog(
            onDismissRequest = { opened = null },
            confirmButton = { TextButton(onClick = { opened = null }) { Text("OK") } },
            icon = { BadgeMedal(badge.icon, badge.color, badge.level, 96.dp) },
            title = { Text(badge.title, textAlign = TextAlign.Center) },
            text = {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(levelText(badge.level), fontWeight = FontWeight.SemiBold)
                    if (badge.text.isNotBlank()) Text(badge.text, textAlign = TextAlign.Center)
                    Text(stringResource(R.string.community_global_earned, formatDate(badge.achievedAt.take(10))), style = MaterialTheme.typography.bodySmall)
                }
            }
        )
    }
}
