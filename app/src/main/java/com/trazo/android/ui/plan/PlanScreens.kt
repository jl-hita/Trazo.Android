package com.trazo.android.ui.plan

import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trazo.android.R
import com.trazo.android.data.model.*
import com.trazo.android.ui.common.*
import com.trazo.android.ui.theme.TrazoButton
import com.trazo.android.ui.theme.TrazoLink
import com.trazo.android.ui.theme.TrazoPalette
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

internal fun appLocale(): Locale = Locale.getDefault()

fun formatDate(iso: String): String = runCatching {
    LocalDate.parse(iso).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(appLocale()))
}.getOrDefault(iso)

/** An ISO instant ("2026-11-14T10:01:00Z") as a date (same style as [formatDate]) and time in the device time zone. */
fun formatDateTime(iso: String): String = runCatching {
    java.time.OffsetDateTime.parse(iso).atZoneSameInstant(java.time.ZoneId.systemDefault())
        .format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(appLocale()))
}.getOrDefault(iso.take(16).replace('T', ' '))

@Composable
private fun statusLabel(status: String) = when (status) {
    "Completed" -> stringResource(R.string.status_completed)
    "Partial" -> stringResource(R.string.status_partial)
    "NotCompleted", "Skipped" -> stringResource(R.string.status_skipped)
    else -> stringResource(R.string.status_planned)
}

@Composable
fun PlanScreen(
    viewModel: PlanViewModel,
    onOpenSession: (String) -> Unit,
    onOverview: () -> Unit,
    onHistory: () -> Unit,
    onAdjustments: () -> Unit = {},
    onBlock: () -> Unit,
    onEditPlan: () -> Unit,
    onCreatePlan: () -> Unit,
    onCreateManualPlan: () -> Unit,
    onPremium: () -> Unit,
    onSendPending: () -> Unit,
    autoNeedsPremium: Boolean = false,
    /** What goes under the sessions of the week: runs, rides and swims. */
    weekExtra: @Composable (WeekView) -> Unit = {},
    /** What has been done this week, under what comes next. */
    recap: @Composable () -> Unit = {},
    onPrograms: () -> Unit = {},
    onCatalog: () -> Unit = {},
    onResumeWorkout: (String) -> Unit = {},
    /** What pain is holding back, with the question that can lift it. */
    painHolds: @Composable () -> Unit = {},
    nothingHeld: Boolean = false
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val pending by viewModel.pendingLogs.collectAsStateWithLifecycle()
    val queued by viewModel.queuedSessions.collectAsStateWithLifecycle()
    val rejected by viewModel.rejectedLogs.collectAsStateWithLifecycle()
    val waitingPlan by viewModel.pendingPlan.collectAsStateWithLifecycle()
    // No answer from the server and no copy: whether there is a plan is unknown, but writing one is still possible.
    val offlineStart = state.week == null && state.error?.retryable == true
    state.archiveQuestion?.let { ArchiveReasonDialog(it, onAnswer = viewModel::archiveBecause, onCancel = viewModel::cancelArchive) }
    LaunchedEffect(Unit) { viewModel.refreshUnfinished() }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        val week = state.week
        when {
            state.loading && week == null -> LoadingBox()
            waitingPlan != null && week == null -> Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                PendingPlanCard(waitingPlan!!, onRetry = viewModel::retryPendingPlan, onDiscard = viewModel::discardPendingPlan)
            }
            state.needsOnboarding -> OnboardingPrompt(autoNeedsPremium, onCreatePlan, onCreateManualPlan, onPrograms, onCatalog = onCatalog)
            offlineStart && state.unfinished.isEmpty() ->
                OnboardingPrompt(autoNeedsPremium, onCreatePlan, onCreateManualPlan, onPrograms, offline = true, onRetry = viewModel::load, onCatalog = onCatalog)
            state.error != null && week == null -> Column {
                state.unfinished.forEach { session ->
                    TrazoCard(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Text(session.title, style = MaterialTheme.typography.titleLarge)
                        TrazoButton(onClick = { onResumeWorkout(session.id) }, modifier = Modifier.padding(top = 8.dp).heightIn(min = MinTouch)) {
                            Text(stringResource(R.string.session_resume))
                        }
                    }
                }
                ErrorBox(state.error!!, viewModel::load)
            }
            week != null -> Refreshable(viewModel::load) { LazyColumn(
                Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                waitingPlan?.let { waiting -> item { PendingPlanCard(waiting, onRetry = viewModel::retryPendingPlan, onDiscard = viewModel::discardPendingPlan) } }
                item { WeekHeader(state.plan, week) }
                state.plan?.notices?.forEach { notice -> item { Notice(notice) } }
                item { painHolds() }
                // Only what is still to be logged: not what the server already has, nor what waits to be sent.
                val halfDone = state.unfinished.filter { draft ->
                    draft.id !in queued && rejected.none { it.sessionId == draft.id } &&
                        (week.sessions.firstOrNull { it.id == draft.id } ?: state.next?.session?.takeIf { it.id == draft.id })
                            ?.let { it.log == null && it.status == "Planned" && !it.awaitsReview } == true
                }
                // The half-done session that is also the next one is resumed from that card, not from a second one.
                val nextId = state.next?.session?.id?.takeIf { week.timeline != "Finished" && halfDone.any { draft -> draft.id == it } }
                items(halfDone.filter { it.id != nextId }, key = { "resume-" + it.id }) { session ->
                    TrazoCard {
                        Text(session.title, style = MaterialTheme.typography.titleLarge)
                        TrazoButton(onClick = { onResumeWorkout(session.id) }, modifier = Modifier.padding(top = 8.dp).heightIn(min = MinTouch)) {
                            Text(stringResource(R.string.session_resume))
                        }
                    }
                }
                // A finished plan has nothing "next": the way on is the button to create the following plan, below.
                state.next?.takeIf { week.timeline != "Finished" }?.let { next -> item { NextSessionCard(next, openable = { id -> week.sessions.any { it.id == id } || id == next.session?.id }, onOpenSession = onOpenSession, rescheduling = state.rescheduling, onReschedule = viewModel::reschedule, skipping = state.skipping, onSkip = viewModel::skip, onRebuild = viewModel::startNextPlan, offline = state.fromCache, nothingHeld = nothingHeld, onResume = nextId?.let { id -> { onResumeWorkout(id) } }) } }
                item(key = "recap") { recap() }
                if (state.fromCache) item { Notice(stringResource(R.string.offline_copy)) }
                if (pending > 0) item {
                    Notice(stringResource(R.string.plan_pending_logs, pending))
                    TrazoLink(onClick = onSendPending, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.plan_send_now)) }
                    if (state.sendStillPending) Notice(stringResource(R.string.finish_queued))
                }
                if (rejected.isNotEmpty()) item { RejectedLogs(rejected, viewModel::retryRejected, viewModel::discardRejected) }
                if (week.timeline == "Finished") item {
                    Notice(stringResource(R.string.plan_finished))
                    TrazoButton(onClick = viewModel::startNextPlan, modifier = Modifier.padding(top = 8.dp).heightIn(min = MinTouch)) { Text(stringResource(R.string.plan_next_plan)) }
                }
                if (week.timeline == "NotStarted" && week.weekStart != null) item { Notice(stringResource(R.string.plan_not_started, formatDate(week.weekStart))) }
                if (week.locked) item {
                    Notice(stringResource(R.string.plan_generated_premium_locked))
                    TrazoButton(onClick = onPremium, modifier = Modifier.padding(top = 8.dp).heightIn(min = MinTouch)) { Text(stringResource(R.string.premium_get)) }
                }
                if (week.sessions.isEmpty() && week.timeline != "Finished" && !week.locked) item { EmptyBox(stringResource(R.string.plan_no_sessions), Modifier.height(120.dp)) }
                items(week.sessions, key = { it.id }) { SessionCard(it, queued = it.log == null && it.id in queued) { onOpenSession(it.id) } }
                item(key = "week-extra") { weekExtra(week) }
                // Editing rewrites the routines: by weekday in a calendar plan, in rotation order in a sequence plan.
                if (state.plan?.origin == "Manual") item {
                    TrazoButton(onClick = onEditPlan, secondary = true, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.plan_edit_button)) }
                }
                item {
                    TrazoCard {
                        PlanRow(stringResource(R.string.plan_block_button), onBlock)
                        PlanRow(stringResource(R.string.plan_overview), onOverview)
                        PlanRow(stringResource(R.string.plan_adjustments), onAdjustments)
                        PlanRow(stringResource(R.string.plan_history), onHistory)
                        PlanRow(stringResource(R.string.catalog_title), onCatalog, last = true)
                    }
                }
            } }
        }
    }
}

/** One place to go from the plan, as a row of a list. */
@Composable
private fun PlanRow(label: String, onClick: () -> Unit, last: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(label, Modifier.weight(1f))
        Text("\u203a", color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.titleLarge, modifier = Modifier.clearAndSetSemantics {})
    }
    if (!last) HorizontalDivider(color = TrazoPalette.Border)
}

/**
 * First screen of an account with no plan: the automatic plan is the recommended path and the manual one the free alternative.
 * [autoNeedsPremium] is true when the account has no Premium access: the automatic card then carries a Premium tag and its button offers Premium.
 */
@Composable
private fun OnboardingPrompt(
    autoNeedsPremium: Boolean, onCreatePlan: () -> Unit, onCreateManualPlan: () -> Unit, onPrograms: () -> Unit,
    offline: Boolean = false, onRetry: () -> Unit = {}, onCatalog: () -> Unit = {}
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(stringResource(R.string.plan_empty_intro), style = MaterialTheme.typography.headlineSmall, color = TrazoPalette.Text, modifier = Modifier.padding(top = 24.dp, bottom = 8.dp))
        if (offline) {
            Notice(stringResource(R.string.plan_offline_no_auto))
            TrazoLink(onClick = onRetry, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.retry)) }
        }
        TrazoCard {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(R.string.plan_choice_auto_title), style = MaterialTheme.typography.titleMedium, color = TrazoPalette.Text)
                Text(
                    stringResource(if (autoNeedsPremium) R.string.plan_choice_premium_tag else R.string.plan_choice_recommended),
                    style = MaterialTheme.typography.labelMedium, color = TrazoPalette.TextSecondary
                )
            }
            ChoiceText(stringResource(R.string.plan_choice_auto_desc))
            ChoiceBullet(stringResource(R.string.plan_choice_auto_b1))
            ChoiceBullet(stringResource(R.string.plan_choice_auto_b2))
            TrazoButton(onClick = onCreatePlan, enabled = !offline, modifier = Modifier.fillMaxWidth().padding(top = 10.dp).heightIn(min = MinTouch)) {
                Text(stringResource(if (autoNeedsPremium) R.string.premium_get else R.string.onb_title_auto))
            }
        }
        TrazoCard {
            Text(stringResource(R.string.plan_choice_manual_title), style = MaterialTheme.typography.titleMedium, color = TrazoPalette.Text)
            ChoiceText(stringResource(R.string.plan_choice_manual_desc))
            ChoiceBullet(stringResource(R.string.plan_choice_manual_b1))
            ChoiceBullet(stringResource(R.string.plan_choice_manual_b2))
            TrazoButton(onClick = onCreateManualPlan, secondary = true, modifier = Modifier.fillMaxWidth().padding(top = 10.dp).heightIn(min = MinTouch)) { Text(stringResource(R.string.manual_start)) }
        }
        // Ready-made programs and the advice to use the automatic plan only make sense with the server there.
        if (!offline) {
            TrazoLink(onClick = onPrograms, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.programs_link)) }
            Text(stringResource(R.string.plan_choice_hint), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
        }
        TrazoLink(onClick = onCatalog, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.catalog_title)) }
    }
}

/** A manual plan written without a connection: where it is and, if the server refused it, why. */
@Composable
private fun PendingPlanCard(plan: com.trazo.android.data.model.PendingManualPlan, onRetry: () -> Unit, onDiscard: () -> Unit) {
    var confirming by remember { mutableStateOf(false) }
    if (confirming) AlertDialog(
        onDismissRequest = { confirming = false },
        text = { Text(stringResource(R.string.plan_waiting_discard_confirm)) },
        confirmButton = { TextButton(onClick = { confirming = false; onDiscard() }) { Text(stringResource(R.string.plan_waiting_discard)) } },
        dismissButton = { TextButton(onClick = { confirming = false }) { Text(stringResource(R.string.cancel)) } }
    )
    TrazoCard {
        Text(plan.request.name, style = MaterialTheme.typography.titleMedium, color = TrazoPalette.Text)
        Notice(
            if (plan.rejected) listOfNotNull(stringResource(R.string.plan_waiting_rejected), plan.error).joinToString(" ")
            else stringResource(R.string.plan_waiting_desc),
            Modifier.padding(vertical = 8.dp)
        )
        TrazoButton(onClick = onRetry, modifier = Modifier.fillMaxWidth().heightIn(min = MinTouch)) { Text(stringResource(R.string.plan_send_now)) }
        TrazoLink(onClick = { confirming = true }, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.plan_waiting_discard)) }
    }
}

@Composable
private fun ChoiceText(text: String) =
    Text(text, color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 4.dp))

@Composable
private fun ChoiceBullet(text: String) =
    Text("•  $text", color = TrazoPalette.Text, style = MaterialTheme.typography.bodyMedium)

/** "Acumulación · descarga": the phase and, for a lighter week inside another phase, the word. A deload phase is not said twice. */
@Composable
fun blockPhase(m: com.trazo.android.data.model.MesocycleView): String {
    val phase = Labels.phase(m.phaseType)
    val deload = stringResource(R.string.plan_deload)
    return if (m.isDeload && !phase.equals(deload, ignoreCase = true) && !m.phaseType.equals("deload", ignoreCase = true)) "$phase · $deload" else phase
}

@Composable
private fun WeekHeader(plan: PlanView?, week: WeekView) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        val sequence = plan?.schedulingMode == "Sequence"
        if (plan != null) Text(stringResource(if (sequence) R.string.plan_cycle_of else R.string.plan_week_of, week.weekNumber, plan.totalWeeks), style = MaterialTheme.typography.headlineLarge)
        // A sequence plan has no calendar: only its position in the program is shown.
        if (week.weekStart != null && week.weekEnd != null) Text("${formatDate(week.weekStart)} – ${formatDate(week.weekEnd)}", color = TrazoPalette.TextSecondary)
        // Blocks and phases are the engine's: a plan the person wrote has none to speak of.
        week.mesocycle?.takeUnless { plan?.origin == "Manual" }?.let {
            val phase = blockPhase(it)
            Text(stringResource(if (sequence) R.string.plan_block_cycle else R.string.plan_block, it.sequence, phase, it.weekInBlock, it.weeks), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
            // What changes in these weeks; the block line above says how many are left before the plan proper.
            if (it.phaseType == "preparation") Text(stringResource(R.string.plan_prep_note), color = TrazoPalette.Muted, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun SessionCard(session: SessionView, queued: Boolean = false, onClick: () -> Unit) {
    TrazoCard(onClick = onClick) {
        val done = session.log != null
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            DateTile(session.date, done)
            Column(Modifier.weight(1f)) {
                Text(session.title, style = MaterialTheme.typography.titleMedium)
                Text(sessionWhen(session), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
                Text(
                    stringResource(R.string.plan_session_minutes, session.estimatedDurationMinutes) + " · " +
                        stringResource(R.string.plan_session_exercises, session.exercises.size),
                    color = TrazoPalette.Muted, style = MaterialTheme.typography.bodySmall
                )
            }
            Text(
                when {
                    queued -> stringResource(R.string.session_queued)
                    session.awaitsReview -> stringResource(R.string.session_needs_review)
                    else -> statusLabel(session.log?.outcome ?: session.status)
                },
                color = if (done || queued) TrazoPalette.Ok else TrazoPalette.Muted, style = MaterialTheme.typography.labelMedium
            )
        }
    }
}

/** The day of a session as a calendar leaf, filled once it is done. Decoration: the line beside it says the date. */
@Composable
private fun DateTile(date: String?, done: Boolean) {
    val day = date?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() } ?: return
    // With large text the words need the width.
    if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f) return
    val ink = if (done) TrazoPalette.OnPrimary else TrazoPalette.Text
    Column(
        Modifier.size(52.dp).background(if (done) TrazoPalette.PrimaryButton else TrazoPalette.SecondaryButton, RoundedCornerShape(12.dp)).clearAndSetSemantics {},
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        Text(day.dayOfMonth.toString(), color = ink, style = MaterialTheme.typography.titleLarge, maxLines = 1)
    }
}

/** The areas the plan can rule exercises out for; the same closed list as the onboarding. */
private val INJURY_AREAS = listOf("Knee", "Shoulder", "LowerBack", "Wrist", "Elbow")

@Composable
fun PlanOverviewScreen(viewModel: PlanViewModel, loadViewModel: LoadViewModel, onBack: () -> Unit, onChangeDays: () -> Unit = {}) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val load by loadViewModel.state.collectAsStateWithLifecycle()
    var editPriorities by remember { mutableStateOf(false) }
    var editInjuries by remember { mutableStateOf(false) }
    var editMinutes by remember { mutableStateOf(false) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    state.plan?.takeIf { editMinutes }?.let { plan ->
        var draft by remember(plan.maxSessionMinutes) { mutableStateOf(plan.maxSessionMinutes) }
        AlertDialog(
            onDismissRequest = { editMinutes = false },
            title = { Text(stringResource(R.string.overview_minutes_edit)) },
            text = {
                Column {
                    Text(stringResource(R.string.overview_minutes_note), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.onb_minutes, draft), modifier = Modifier.padding(top = 12.dp))
                    Slider(value = draft.toFloat(), onValueChange = { draft = (it / 5).toInt() * 5 }, valueRange = 35f..180f, modifier = Modifier.heightIn(min = MinTouch))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.chooseSessionMinutes(draft); editMinutes = false },
                    enabled = !state.savingMinutes, modifier = Modifier.heightIn(min = MinTouch)
                ) { Text(stringResource(R.string.overview_priorities_save)) }
            },
            dismissButton = { TextButton(onClick = { editMinutes = false }, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.cancel)) } }
        )
    }
    state.minutesPreview?.let { preview ->
        AlertDialog(
            onDismissRequest = viewModel::dismissMinutesPreview,
            title = { Text(stringResource(R.string.overview_minutes_apply_title)) },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val from = preview.fromWeek ?: 0
                    Text(stringResource(R.string.overview_minutes_apply_summary, from, preview.updatedSessions, preview.keptSessions))
                    Text(stringResource(R.string.overview_minutes_apply_detail, from, preview.longestBefore, preview.longestAfter, preview.setsBefore, preview.setsAfter))
                    Text(stringResource(R.string.overview_minutes_apply_history), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                Column(horizontalAlignment = Alignment.End) {
                    TextButton(onClick = { viewModel.updateSessionMinutes(preview.minutes, applyToPendingWeeks = true) }, modifier = Modifier.heightIn(min = MinTouch)) {
                        Text(stringResource(R.string.overview_minutes_apply_yes))
                    }
                    TextButton(onClick = { viewModel.updateSessionMinutes(preview.minutes) }, modifier = Modifier.heightIn(min = MinTouch)) {
                        Text(stringResource(R.string.overview_minutes_apply_no))
                    }
                    TextButton(onClick = viewModel::dismissMinutesPreview, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.cancel)) }
                }
            }
        )
    }
    state.plan?.takeIf { editInjuries }?.let { plan ->
        var draft by remember(plan.limitations) { mutableStateOf(plan.limitations.toSet()) }
        AlertDialog(
            onDismissRequest = { editInjuries = false },
            title = { Text(stringResource(R.string.injury_title)) },
            text = {
                Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                    Text(stringResource(R.string.injury_note), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
                    val health = com.trazo.android.ui.common.LocalHealthGate.current
                    ChipGroup(INJURY_AREAS, draft, Labels::limitation, { area -> if (area in draft) draft = draft - area else health { draft = draft + area } })
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.updateLimitations(INJURY_AREAS.filter { it in draft }); editInjuries = false },
                    enabled = !state.savingLimitations, modifier = Modifier.heightIn(min = MinTouch)
                ) { Text(stringResource(R.string.overview_priorities_save)) }
            },
            dismissButton = {
                Row {
                    if (plan.limitations.isNotEmpty()) TextButton(
                        onClick = { viewModel.updateLimitations(emptyList()); editInjuries = false },
                        enabled = !state.savingLimitations, modifier = Modifier.heightIn(min = MinTouch)
                    ) { Text(stringResource(R.string.injury_recovered)) }
                    TextButton(onClick = { editInjuries = false }, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.cancel)) }
                }
            }
        )
    }
    state.plan?.takeIf { editPriorities }?.let { plan ->
        var draft by remember(plan.musclePriorities) { mutableStateOf(plan.priorities) }
        AlertDialog(
            onDismissRequest = { editPriorities = false },
            title = { Text(stringResource(R.string.overview_priorities_title)) },
            text = {
                Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                    Text(stringResource(R.string.overview_priorities_note), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
                    MusclePriorityEditor(draft, { muscle, priority -> draft = MusclePriorities.with(draft, muscle, priority) })
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.updateMusclePriorities(draft); editPriorities = false },
                    enabled = !state.savingPriorities, modifier = Modifier.heightIn(min = MinTouch)
                ) { Text(stringResource(R.string.overview_priorities_save)) }
            },
            dismissButton = { TextButton(onClick = { editPriorities = false }, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.cancel)) } }
        )
    }
    Column(Modifier.fillMaxSize()) {
        TrazoTopBar(stringResource(R.string.overview_title), onBack)
        val plan = state.plan
        if (plan == null) { if (state.loading) LoadingBox() else EmptyBox(stringResource(R.string.err_no_active_plan)) } else {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    Text(plan.macrocycle.name, style = MaterialTheme.typography.titleLarge)
                    // The notes of a generated plan come from the engine and are not written for this app: only the user's own notes are shown.
                    if (plan.origin != "Generated") plan.macrocycle.notes?.takeIf { it.isNotBlank() }?.let { Text(it, color = TrazoPalette.TextSecondary) }
                    Text(
                        if (plan.endDate != null) "${formatDate(plan.startDate)} – ${formatDate(plan.endDate)}"
                        else stringResource(R.string.overview_cycles, plan.totalWeeks),
                        color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall
                    )
                }
                item { PlanSettingsHeader(plan, settingsOpen) { settingsOpen = !settingsOpen } }
                if (settingsOpen) item {
                    TrazoCard {
                        // Ordered by how much each one changes the plan.
                        if (plan.schedulingMode == "Sequence") Text(stringResource(R.string.overview_sessions_per_cycle, plan.sessionsPerPeriod))
                        else Text(stringResource(R.string.overview_days, Labels.inWeekOrder(plan.trainingDays).joinToString(", ") { Labels.day(it) }))
                        if (plan.canChangeTrainingDays) TrazoLink(onClick = onChangeDays, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.days_change_title)) }
                        Text(limitationsText(plan))
                        if (plan.origin == "Generated") {
                            TrazoLink(onClick = { editInjuries = true }, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.injury_report)) }
                            Text(stringResource(R.string.onb_minutes, plan.maxSessionMinutes))
                            TrazoLink(onClick = { editMinutes = true }, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.overview_minutes_edit)) }
                        }
                        if (plan.origin == "Generated" && plan.goal == "Hypertrophy") {
                            val chosen = plan.priorities
                            Text(
                                stringResource(
                                    R.string.overview_priorities,
                                    // map is inline, so stringResource may be read inside it; joinToString is not.
                                    chosen.entries.sortedBy { it.key }.map { "${Labels.muscle(it.key)}: ${stringResource(MusclePriorities.label(it.value))}" }
                                        .takeIf { it.isNotEmpty() }?.joinToString(", ") ?: stringResource(R.string.overview_none)
                                )
                            )
                            TrazoLink(onClick = { editPriorities = true }, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.overview_priorities_edit)) }
                        }
                        Text(stringResource(R.string.overview_goal, if (plan.goal == NOT_DECLARED) stringResource(R.string.not_declared) else Labels.goal(plan.goal)))
                        Text(stringResource(R.string.overview_level, if (plan.experience == NOT_DECLARED) stringResource(R.string.not_declared) else Labels.experience(plan.experience)))
                        if (plan.origin == "Generated" && plan.lifts.isNotEmpty()) PriorityLiftSummary(plan)
                    }
                }
                // Outside the collapsible: a failed change must show even when it is closed.
                state.error?.let { error -> item { InlineError(error) } }
                item {
                    SectionTitle(stringResource(if (load.load?.periodKind == "Rotation") R.string.overview_load_title_rotation else R.string.overview_load_title))
                    TrazoCard {
                        val data = load.load
                        when {
                            load.loading -> LoadingBox(Modifier.height(120.dp))
                            data == null -> Text(stringResource(R.string.overview_load_unavailable), color = TrazoPalette.TextSecondary)
                            else -> {
                                LoadChart(data, Modifier.fillMaxWidth())
                                Text(stringResource(if (data.periodKind == "Rotation") R.string.overview_load_note_rotation else R.string.overview_load_note), color = TrazoPalette.Muted, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                item { SectionTitle(stringResource(R.string.overview_phases)) }
                item { PhaseStrip(plan.macrocycle.phases, plan.currentPhase) }
                item(key = "phase-list") {
                    TrazoCard {
                        // Each kind of phase says what it is for once; the later ones of the same kind only name their dates.
                        val explained = mutableSetOf<String>()
                        plan.macrocycle.phases.forEachIndexed { index, phase ->
                            if (index > 0) HorizontalDivider(Modifier.padding(vertical = 6.dp), color = TrazoPalette.Border)
                            val current = phase.sequence == plan.currentPhase
                            Text(phase.name, style = MaterialTheme.typography.titleMedium, color = if (current) TrazoPalette.Accent else TrazoPalette.Text)
                            val range = if (phase.startDate != null && phase.endDate != null) "${formatDate(phase.startDate)} – ${formatDate(phase.endDate)}"
                            else stringResource(R.string.overview_phase_cycles, phase.startPeriod, phase.endPeriod)
                            Text("${Labels.phase(phase.type)} · $range", color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
                            if (explained.add(phase.objective) || current) Text(phase.objective, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                item { Notice(stringResource(if (plan.origin == "Manual") R.string.overview_future_note_manual else R.string.overview_future_note)) }
                plan.notices?.forEach { notice -> item { Notice(notice) } }
                item { Text(plan.disclaimer, color = TrazoPalette.Muted, style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
}

@Composable
private fun limitationsText(plan: PlanView) = stringResource(
    R.string.overview_limitations,
    plan.limitations.takeIf { it.isNotEmpty() }?.joinToString(", ") { Labels.limitation(it) } ?: stringResource(R.string.overview_none)
)

/** Closed, it already shows the current values, so the user can tell what can be changed without opening it. */
@Composable
private fun PlanSettingsHeader(plan: PlanView, open: Boolean, onToggle: () -> Unit) {
    val editable = plan.origin == "Generated" || plan.canChangeTrainingDays
    val days = if (plan.schedulingMode == "Sequence") stringResource(R.string.overview_sessions_per_cycle, plan.sessionsPerPeriod)
    else Labels.inWeekOrder(plan.trainingDays).joinToString(", ") { Labels.dayShort(it) }
    val minutes = if (plan.origin == "Generated") stringResource(R.string.plan_session_minutes, plan.maxSessionMinutes) else null
    val summary = listOfNotNull(days, minutes, limitationsText(plan)).joinToString(" · ")
    val toggle = { onToggle(); true }
    TrazoCard(
        modifier = Modifier.semantics { if (open) collapse(action = toggle) else expand(action = toggle) },
        onClick = onToggle
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(if (editable) R.string.overview_adjust else R.string.overview_profile), style = MaterialTheme.typography.titleMedium)
                Text(summary, color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
            }
            Icon(if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, contentDescription = null)
        }
    }
}

/** Every adjustment the engine made (or decided not to make) with its numbers and the session that caused it. */
@Composable
fun AdaptationsScreen(viewModel: AdaptationsViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        val history = state.history
        // In a plan the user wrote the list is theirs, not what TRAZO adjusted.
        TrazoTopBar(stringResource(if (history?.automatic == false) R.string.adjustments_title_manual else R.string.adjustments_title), onBack)
        when {
            state.loading -> LoadingBox()
            state.error != null -> ErrorBox(state.error!!, viewModel::load)
            history == null || (history.entries.isEmpty() && !history.hasEarlier) ->
                EmptyBox(stringResource(if (history?.automatic == false) R.string.adjustments_empty_manual else R.string.adjustments_empty))
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    Text(
                        stringResource(if (state.wholePlan) R.string.adjustments_totals_plan else R.string.adjustments_totals_block, history.changes, history.sessionsAdjusted, history.reviews),
                        style = MaterialTheme.typography.titleMedium
                    )
                    if (history.acceptedByUser > 0) Text(stringResource(R.string.adjustments_accepted, history.acceptedByUser), color = TrazoPalette.Link)
                }
                if (history.entries.isEmpty()) item { Text(stringResource(R.string.adjustments_block_empty), color = TrazoPalette.TextSecondary) }
                // Earlier blocks are not forgotten, but the screen is about what is being trained now.
                if (history.hasEarlier || state.wholePlan) item {
                    TrazoLink(onClick = { viewModel.showWholePlan(!state.wholePlan) }, modifier = Modifier.heightIn(min = MinTouch)) {
                        Text(stringResource(if (state.wholePlan) R.string.adjustments_only_block else R.string.adjustments_whole_plan, history.planChanges))
                    }
                }
                items(history.entries, key = { it.id }) { entry ->
                    TrazoCard {
                        Text(formatDate(entry.at.take(10)), color = TrazoPalette.Muted, style = MaterialTheme.typography.labelMedium)
                        Text(entry.summary, style = MaterialTheme.typography.titleMedium, color = if (entry.changed) TrazoPalette.Text else TrazoPalette.TextSecondary)
                        if (entry.explanation.isNotBlank() && entry.explanation != entry.summary)
                            Text(entry.explanation, color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
                        val touched = entry.exercises.map { it.name }.filterNot { entry.summary.contains(it) || entry.explanation.contains(it) }
                        if (entry.changed && touched.isNotEmpty()) Text(touched.joinToString(", "), style = MaterialTheme.typography.bodySmall)
                        val source = listOfNotNull(entry.sourceSession, entry.sourceDate?.let { formatDate(it) }).joinToString(" · ")
                        if (source.isNotBlank()) Text(stringResource(R.string.adjustments_after, source), color = TrazoPalette.Muted, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
fun HistoryScreen(viewModel: HistoryViewModel, onBack: () -> Unit, onOpen: (String) -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        TrazoTopBar(stringResource(R.string.history_title), onBack)
        when {
            state.loading -> LoadingBox()
            state.error != null -> ErrorBox(state.error!!, viewModel::load)
            state.items.isEmpty() -> EmptyBox(stringResource(R.string.history_empty))
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(state.items, key = { it.sessionId }) {
                    TrazoCard(onClick = { onOpen(it.sessionId) }) {
                        Text(it.title, style = MaterialTheme.typography.titleMedium)
                        // The day shown is the one the workout happened, not the one it was planned or registered.
                        val day = it.performedAt?.let { at -> formatDateTime(at) } ?: it.date?.let { d -> formatDate(d) } ?: ""
                        Text("$day · ${statusLabel(it.outcome)} · ${stringResource(R.string.history_sets, it.completedSets, it.plannedSets)}", color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

/** The declared lifts and, when the server says it, what the plan really does for each: including that one could not be applied. */
@Composable
private fun PriorityLiftSummary(plan: PlanView) {
    @Composable fun name(family: String) = PriorityLifts.label(family)?.let { stringResource(it) } ?: Labels.pattern(family)
    val delivery = plan.priorityLiftDelivery
    if (delivery == null) {
        val names = plan.lifts.map { name(it) }
        Text(stringResource(R.string.overview_lifts, names.joinToString(", ")))
        return
    }
    delivery.forEach { item ->
        val exercises = item.exercises.joinToString(", ")
        Text(
            when (item.status) {
                PriorityLifts.NOT_APPLIED -> stringResource(R.string.overview_lift_not_applied, name(item.family))
                PriorityLifts.VARIATION -> stringResource(R.string.overview_lift_variation, name(item.family), exercises, item.sessionsPerWeek)
                else -> stringResource(R.string.overview_lift_applied, name(item.family), exercises, item.sessionsPerWeek)
            }
        )
    }
}

/**
 * The whole plan at a glance: one segment per phase, as long as it lasts, the current one in the accent. The cards below name
 * and date each one, so the line is decoration for a screen reader.
 */
@Composable
private fun PhaseStrip(phases: List<com.trazo.android.data.model.PhaseView>, current: Int?) {
    Row(Modifier.fillMaxWidth().clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        phases.forEach { phase ->
            val length = (phase.endPeriod - phase.startPeriod + 1).coerceAtLeast(1)
            Column(Modifier.weight(length.toFloat()), horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().height(8.dp).background(if (phase.sequence == current) TrazoPalette.Accent else TrazoPalette.InputBorder, RoundedCornerShape(4.dp)))
                Text(phase.sequence.toString(), color = if (phase.sequence == current) TrazoPalette.Accent else TrazoPalette.Muted, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
