package com.trazo.android.ui.community

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.trazo.android.R
import com.trazo.android.data.community.Activity
import com.trazo.android.data.community.Member
import com.trazo.android.ui.common.*
import com.trazo.android.ui.plan.formatDate
import com.trazo.android.ui.theme.TrazoLink
import com.trazo.android.ui.theme.TrazoPalette
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields

/** One line per person and day: who and, if they show it, which muscles. The exercises appear when the line is opened. */
@Composable
fun ActivityRow(item: Activity, showDate: Boolean, busy: Boolean, onKudos: () -> Unit) {
    var open by rememberSaveable("${item.groupId}|${item.id}") { mutableStateOf(false) }
    val who = item.alias.orEmpty()
    val workout = item.workout
    val expandable = workout != null || item.kudosBy.isNotEmpty()
    TrazoCard(onClick = if (expandable) ({ open = !open }) else null) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                if (workout != null) {
                    Text(who, fontWeight = FontWeight.SemiBold)
                    Text(Labels.muscles(workout.primaryMuscles.take(3)), style = MaterialTheme.typography.bodyMedium)
                } else Text(
                    when (item.type) {
                        "workout" -> stringResource(R.string.community_act_workout, who)
                        "milestone" -> stringResource(R.string.community_act_milestone, who, item.value ?: 0)
                        "joined" -> stringResource(R.string.community_act_joined, who)
                        "challenge" -> stringResource(R.string.community_act_challenge) + " · " + challengeTitle(item.challengeKind)
                        else -> who
                    }
                )
                if (showDate) Text(formatDate(item.date), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
            }
            val count = if (item.kudos > 0) " ${item.kudos}" else ""
            if (item.canKudos) {
                val label = stringResource(R.string.community_kudos)
                TrazoLink(onClick = onKudos, enabled = !busy, modifier = Modifier.heightIn(min = MinTouch).semantics { contentDescription = label + count }) {
                    Text((if (item.myKudos) "✓" else "👏") + count)
                }
            } else if (item.kudos > 0) Text("👏$count", color = TrazoPalette.TextSecondary)
        }
        if (open) {
            workout?.let { Column(Modifier.padding(top = 8.dp)) {
                val others = it.primaryMuscles.drop(3) + it.secondaryMuscles
                if (others.isNotEmpty()) Text(Labels.muscles(others), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
                it.exercises.forEach { name -> Text(name) }
            } }
            if (item.kudosBy.isNotEmpty()) Text(
                stringResource(R.string.community_kudos_by, item.kudosBy.joinToString(", ")),
                color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

/** A month at a time: a calendar saying how many trained each day, and below it only the days of that month. */
@Composable
fun GroupHistory(state: HistoryState, members: List<Member>, busy: Boolean, onMonth: (String) -> Unit, onKudos: (Activity) -> Unit) {
    var person by rememberSaveable { mutableStateOf("") }
    var day by rememberSaveable(state.month) { mutableStateOf("") }
    val locale = LocalConfiguration.current.locales[0]
    val month = state.month?.let { runCatching { YearMonth.parse(it) }.getOrNull() }
    val ofPerson = state.items.filter { person.isEmpty() || it.memberId == person }
    val counts = ofPerson.filter { it.type == "workout" }.groupBy { it.date }.mapValues { (_, list) -> list.map { it.memberId }.distinct().size }
    val shown = ofPerson.filter { day.isEmpty() || it.date == day }
    val everyone = stringResource(R.string.catalog_any)

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        state.error?.let { item { ActionError(it) } }
        if (month != null) {
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { onMonth(month.minusMonths(1).toString()) }, enabled = !state.loading && month.toString() > state.firstMonth.orEmpty(), modifier = Modifier.size(MinTouch)) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(R.string.xp_prev_month))
                    }
                    Text(
                        month.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale)).replaceFirstChar { it.titlecase(locale) },
                        Modifier.weight(1f), textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold
                    )
                    IconButton(onClick = { onMonth(month.plusMonths(1).toString()) }, enabled = !state.loading && month < YearMonth.now(), modifier = Modifier.size(MinTouch)) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(R.string.xp_next_month))
                    }
                }
            }
            item { MonthCalendar(month, locale, counts, day) { picked -> day = if (day == picked) "" else picked } }
            item {
                DropdownSelect(listOf("") + members.map { it.memberId }, person, { id -> members.firstOrNull { it.memberId == id }?.alias ?: everyone }, { person = it })
            }
        }
        if (state.loading) item { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
        else if (shown.isEmpty() && state.error == null) item { Text(stringResource(R.string.community_no_activity), color = TrazoPalette.TextSecondary) }
        if (!state.loading) shown.groupBy { it.date }.forEach { (date, ofDay) ->
            item(key = "day-$date") { SectionTitle(formatDate(date)) }
            items(ofDay, key = { it.id }) { a -> ActivityRow(a, showDate = false, busy = busy) { onKudos(a) } }
        }
    }
}

@Composable
private fun MonthCalendar(month: YearMonth, locale: java.util.Locale, counts: Map<String, Int>, selected: String, onDay: (String) -> Unit) {
    val first = WeekFields.of(locale).firstDayOfWeek
    val lead = (month.atDay(1).dayOfWeek.value - first.value + 7) % 7
    val cells: List<LocalDate?> = List(lead) { null } + (1..month.lengthOfMonth()).map { month.atDay(it) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth()) {
            repeat(7) {
                Text(first.plus(it.toLong()).getDisplayName(TextStyle.NARROW_STANDALONE, locale), Modifier.weight(1f), textAlign = TextAlign.Center,
                    color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
            }
        }
        cells.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(7) { column ->
                    val date = week.getOrNull(column)
                    val key = date?.toString().orEmpty()
                    val count = counts[key] ?: 0
                    Box(Modifier.weight(1f).heightIn(min = MinTouch), contentAlignment = Alignment.Center) {
                        if (date != null) Surface(
                            shape = MaterialTheme.shapes.small,
                            color = if (key == selected) TrazoPalette.PrimaryButton else if (count > 0) TrazoPalette.Card else androidx.compose.ui.graphics.Color.Transparent,
                            contentColor = if (key == selected) TrazoPalette.OnPrimary else TrazoPalette.Text,
                            modifier = Modifier.fillMaxWidth().clickable(enabled = count > 0) { onDay(key) }
                        ) {
                            Column(Modifier.padding(vertical = 4.dp).semantics(mergeDescendants = true) { contentDescription = formatDate(key) + if (count > 0) ": $count" else "" },
                                horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(date.dayOfMonth.toString(), style = MaterialTheme.typography.bodyMedium,
                                    color = if (count > 0) TrazoPalette.Text else TrazoPalette.TextSecondary)
                                Text(if (count > 0) count.toString() else " ", style = MaterialTheme.typography.labelSmall, color = TrazoPalette.Link)
                            }
                        }
                    }
                }
            }
        }
    }
}
