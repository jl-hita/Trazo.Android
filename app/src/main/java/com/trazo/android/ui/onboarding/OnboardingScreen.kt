package com.trazo.android.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trazo.android.R
import com.trazo.android.data.model.PlanPreview
import com.trazo.android.ui.common.*
import com.trazo.android.ui.plan.MusclePriorities
import com.trazo.android.ui.plan.PriorityLifts
import com.trazo.android.ui.plan.SplitChoices
import com.trazo.android.ui.plan.MusclePriorityEditor
import com.trazo.android.ui.theme.TrazoButton
import com.trazo.android.ui.theme.TrazoLink
import com.trazo.android.ui.theme.TrazoPalette

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardingScreen(viewModel: OnboardingViewModel, onBack: () -> Unit, onPremium: () -> Unit, onManualPlan: () -> Unit, onCreated: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.created) { if (state.created) onCreated() }
    // The account turned out not to have Premium (the app could not know, or it lapsed): same choice as before opening this form.
    var promptDismissed by remember(state.error) { mutableStateOf(false) }
    var showEquipmentDialog by remember { mutableStateOf(false) }
    val availableEquipmentOptions = state.options?.equipment.orEmpty()
    if (state.error?.kind == com.trazo.android.data.net.ErrorKind.SubscriptionRequired && !promptDismissed) {
        com.trazo.android.ui.billing.PremiumRequiredDialog(onPremium = onPremium, onManualPlan = onManualPlan, onDismiss = { promptDismissed = true })
    }
    if (state.researchQuestion) ResearchQuestion(viewModel::acceptResearch, viewModel::declineResearch)
    if (showEquipmentDialog && state.options != null) {
        val equipmentOptions = availableEquipmentOptions
        AlertDialog(
            onDismissRequest = { showEquipmentDialog = false; viewModel.refreshProgram() },
            title = { Text(stringResource(R.string.onb_equipment)) },
            text = {
                var query by rememberSaveable { mutableStateOf("") }
                // Looked up by the names shown; what is ticked stays ticked while it is filtered out of sight.
                val labels = equipmentOptions.associateWith { Labels.equipment(it) }
                val shown = filterEquipment(equipmentOptions, query) { labels.getValue(it) }
                Column {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text(stringResource(R.string.onb_equipment_search)) },
                        singleLine = true,
                        trailingIcon = {
                            if (query.isNotEmpty()) IconButton(onClick = { query = "" }) {
                                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.onb_equipment_search_clear))
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Column(
                        Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        // Always offered, whatever is searched for: it is an answer, not one more piece of equipment.
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = MinTouch).toggleable(
                                value = NO_EQUIPMENT in state.equipment, role = androidx.compose.ui.semantics.Role.Checkbox,
                                onValueChange = { viewModel.toggleEquipment(NO_EQUIPMENT) }
                            ),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                        ) {
                            Checkbox(checked = NO_EQUIPMENT in state.equipment, onCheckedChange = null, modifier = Modifier.padding(horizontal = 12.dp))
                            Text(stringResource(R.string.onb_equipment_none), modifier = Modifier.weight(1f), color = TrazoPalette.Text)
                        }
                        if (shown.isEmpty()) {
                            Text(stringResource(R.string.onb_equipment_no_match), color = TrazoPalette.TextSecondary, modifier = Modifier.padding(12.dp))
                        }
                        shown.forEach { item ->
                            Row(
                                // The whole row ticks it: a tap on the name is how most people choose.
                                Modifier.fillMaxWidth().heightIn(min = MinTouch).toggleable(
                                    value = item in state.equipment, role = androidx.compose.ui.semantics.Role.Checkbox,
                                    onValueChange = { viewModel.toggleEquipment(item) }
                                ),
                                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                            ) {
                                Checkbox(checked = item in state.equipment, onCheckedChange = null, modifier = Modifier.padding(horizontal = 12.dp))
                                Text(
                                    Labels.equipment(item),
                                    modifier = Modifier.weight(1f),
                                    color = TrazoPalette.Text
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showEquipmentDialog = false; viewModel.refreshProgram() }) {
                    Text(stringResource(R.string.close))
                }
            }
        )
    }
    Column(Modifier.fillMaxSize()) {
        val back = { if (!viewModel.back()) onBack() }
        BackHandler(onBack = back)
        TrazoTopBar(state.program?.program?.name ?: stringResource(R.string.onb_title), back)
        val options = state.options
        val preview = state.preview
        // Every step, and the preview, starts at its top.
        val scroll = key(state.step, preview != null) { rememberScrollState() }
        when {
            state.loadingOptions -> LoadingBox()
            options == null -> ErrorBox(state.error ?: com.trazo.android.data.net.ApiError(com.trazo.android.data.net.ErrorKind.Unknown), viewModel::loadOptions)
            preview != null -> PreviewWeek(preview, state.error, Modifier.weight(1f).verticalScroll(scroll).padding(16.dp))
            else -> Column(Modifier.weight(1f).verticalScroll(scroll).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // A ready-made program is one page; a plan of your own is asked in three steps.
                val program = state.program
                val step = if (program == null) state.step else null
                if (step != null) {
                    Text(stringResource(R.string.onb_step, step + 1, OnboardingState.STEPS), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.labelMedium)
                    LinearProgressIndicator(progress = { (step + 1f) / OnboardingState.STEPS }, modifier = Modifier.fillMaxWidth(), color = TrazoPalette.Link, trackColor = TrazoPalette.Border)
                    Text(
                        stringResource(listOf(R.string.onb_step_you, R.string.onb_step_week, R.string.onb_step_details)[step]),
                        style = MaterialTheme.typography.titleLarge
                    )
                }
                if (step == null || step == 0) {
                    // A ready-made program says what it is instead of asking what it fixes.
                    if (program != null) {
                        ProgramSheet(program)
                        if (state.muscleChoices > 0) {
                            SectionTitle(stringResource(R.string.program_choose_muscles, state.muscleChoices))
                            ChipGroup(MusclePriorities.muscles, state.musclePriorities.keys, Labels::muscle, viewModel::toggleProgramMuscle)
                        }
                    } else {
                        Text(stringResource(R.string.onb_intro), color = TrazoPalette.TextSecondary)

                        GoalHeader(options.goals)
                        ChipGroup(options.goals, setOf(state.goal), Labels::goal, viewModel::setGoal)
                    }

                    SectionTitle(stringResource(R.string.onb_level))
                    val levels = program?.let { p -> options.experience.drop(options.experience.indexOf(p.program.minimumExperience).coerceAtLeast(0)) }
                    ChipGroup(levels ?: options.experience, setOf(state.experience), Labels::experience, viewModel::setExperience)

                    // The starting point is only offered when the server announces the preparation.
                    options.preparation?.let { prep ->
                        SectionTitle(stringResource(R.string.onb_start))
                        val context = androidx.compose.ui.platform.LocalContext.current
                        DropdownSelect(
                            prep.readiness.filter { it in listOf(PreparationChoice.REGULAR, PreparationChoice.NEW, PreparationChoice.RETURNING) },
                            state.readiness,
                            {
                                context.getString(when (it) {
                                    PreparationChoice.NEW -> R.string.onb_ready_new
                                    PreparationChoice.RETURNING -> R.string.onb_ready_returning
                                    else -> R.string.onb_ready_regular
                                })
                            },
                            viewModel::setReadiness
                        )
                        if (state.readiness != PreparationChoice.REGULAR) {
                            Text(stringResource(R.string.onb_ready_hint), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
                            if (state.readiness == PreparationChoice.RETURNING) {
                                ChipGroup(
                                    listOf("short", "long"), setOf(if (state.longBreak) "long" else "short"),
                                    { context.getString(if (it == "long") R.string.onb_break_long else R.string.onb_break_short, prep.longBreakMonths) },
                                    { viewModel.setLongBreak(it == "long") }
                                )
                            }
                            Text(androidx.compose.ui.res.pluralStringResource(R.plurals.onb_prep_weeks, state.preparationWeeks, state.preparationWeeks))
                            Slider(
                                value = state.preparationWeeks.toFloat(),
                                onValueChange = { viewModel.setPreparationWeeks(it.toInt()) },
                                valueRange = prep.minimumWeeks.toFloat()..prep.maximumWeeks.toFloat(),
                                steps = (prep.maximumWeeks - prep.minimumWeeks - 1).coerceAtLeast(0),
                                modifier = Modifier.heightIn(min = MinTouch)
                            )
                            val after = PreparationChoice.weeksAfter(state.totalWeeks, state.preparationWeeks)
                            Text(androidx.compose.ui.res.pluralStringResource(R.plurals.onb_prep_then, after, after), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
                        }
                    }

                    SectionTitle(stringResource(R.string.onb_limitations))
                    Text(stringResource(R.string.onb_limitations_hint), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
                    val health = LocalHealthGate.current
                    ChipGroup(options.limitations, state.limitations, Labels::limitation, { area ->
                        if (area in state.limitations) viewModel.toggleLimitation(area) else health { viewModel.toggleLimitation(area) }
                    })
                }

                if (step == null || step == 1) {
                    // The mode is only offered when the server announces it, so an older server keeps the fixed-days flow.
                    if (program == null && "Sequence" in options.schedulingModes) {
                        val context = androidx.compose.ui.platform.LocalContext.current
                        SectionTitle(stringResource(R.string.onb_mode))
                        ChipGroup(
                            listOf("Calendar", "Sequence"), setOf(state.schedulingMode),
                            { context.getString(if (it == "Sequence") R.string.onb_mode_sequence else R.string.onb_mode_calendar) },
                            viewModel::setSchedulingMode
                        )
                        if (state.isSequence) Text(stringResource(R.string.onb_mode_sequence_hint), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
                    }

                    if (state.isSequence && program != null) {
                        Text(stringResource(R.string.onb_mode_sequence_hint), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
                    } else if (state.isSequence) {
                        SectionTitle(stringResource(R.string.onb_sessions_per_cycle))
                        Text(stringResource(R.string.onb_sessions_hint, options.minimumSessionsPerPeriod, options.maximumSessionsPerPeriod), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
                        ChipGroup(
                            (options.minimumSessionsPerPeriod..options.maximumSessionsPerPeriod).map { it.toString() }, setOf(state.sessionsPerPeriod.toString()),
                            { it }, { viewModel.setSessionsPerPeriod(it.toInt()) }
                        )
                    } else {
                        SectionTitle(stringResource(R.string.onb_days))
                        // While the choice is not enough, the same sentence stands next to the button.
                        if (state.daysOk) Text(
                            program?.let { stringResource(R.string.program_days, it.program.sessionsPerWeek) }
                                ?: stringResource(R.string.onb_days_hint, options.minimumTrainingDays, options.maximumTrainingDays),
                            color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall
                        )
                        DayPicker(options.days, state.days, viewModel::toggleDay)
                    }

                    Text(stringResource(R.string.onb_minutes,state.sessionMinutes), modifier = Modifier.padding(top = 12.dp))
                    Slider(
                        value = state.sessionMinutes.toFloat(),
                        onValueChange = { viewModel.setSessionMinutes((it / 5).toInt() * 5) },
                        valueRange = minOf(options.minimumSessionMinutes, state.program?.program?.minimumSessionMinutes ?: options.minimumSessionMinutes).toFloat()..options.maximumSessionMinutes.toFloat(),
                        modifier = Modifier.heightIn(min = MinTouch)
                    )

                    SectionTitle(stringResource(R.string.onb_equipment))
                    Text(stringResource(R.string.onb_equipment_hint), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(
                        onClick = { showEquipmentDialog = true },
                        modifier = Modifier.fillMaxWidth().heightIn(min = MinTouch)
                    ) {
                        Text(
                            when {
                                NO_EQUIPMENT in state.equipment -> stringResource(R.string.onb_equipment_none)
                                state.equipment.isEmpty() -> stringResource(R.string.onb_equipment_select)
                                else -> stringResource(R.string.onb_equipment_selected_count, state.equipment.size)
                            }
                        )
                    }
                    if (NO_EQUIPMENT in state.equipment) {
                        Text(stringResource(R.string.onb_equipment_none_hint), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
                    } else if (state.equipment.isNotEmpty()) {
                        Text(
                            state.equipment.sorted().take(4).joinToString(" · ", transform = Labels::equipment) +
                                if (state.equipment.size > 4) " · +${state.equipment.size - 4}" else "",
                            color = TrazoPalette.TextSecondary,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                if (step == null || step == 2) {
                    Text(stringResource(R.string.onb_weeks, state.totalWeeks))
                    Slider(
                        value = state.totalWeeks.toFloat(),
                        onValueChange = { viewModel.setTotalWeeks(it.toInt()) },
                        valueRange = (state.options?.preparation?.let { PreparationChoice.minimumTotalWeeks(options.minimumTotalWeeks, state.preparationWeeks, it) } ?: options.minimumTotalWeeks)
                            .toFloat()..options.maximumTotalWeeks.toFloat(),
                        modifier = Modifier.heightIn(min = MinTouch)
                    )

                    SectionTitle(stringResource(R.string.onb_start_date))
                    StartDatePicker(state.startDate, viewModel::setStartDate)

                    // What most people can leave as it is stays folded.
                    var advanced by rememberSaveable { mutableStateOf(false) }
                    if (program == null) TrazoLink(onClick = { advanced = !advanced }, modifier = Modifier.heightIn(min = MinTouch)) {
                        Text(stringResource(R.string.onb_advanced) + if (advanced) "  ▴" else "  ▾")
                    }
                    if (advanced || program != null) {
                        if (program == null) {
                            SectionTitle(stringResource(R.string.onb_split))
                            Text(stringResource(R.string.onb_split_hint), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
                            val count = if (state.isSequence) state.sessionsPerPeriod else state.days.size
                            DropdownSelect(
                                SplitChoices.offered(options.splits, options.splitSupport, state.isSequence, count),
                                SplitChoices.effective(state.split, options.splitSupport, state.isSequence, count), Labels::split, viewModel::setSplit
                            )
                        }

                        Row(Modifier.fillMaxWidth().heightIn(min = MinTouch), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                                SectionTitle(stringResource(R.string.onb_deload))
                                Text(stringResource(R.string.onb_deload_hint), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
                            }
                            Switch(checked = state.includeDeload, onCheckedChange = viewModel::setIncludeDeload)
                        }
                        if (state.includeDeload) {
                            val context = androidx.compose.ui.platform.LocalContext.current
                            DropdownSelect(
                                listOf("automatic", "3", "4", "5", "6", "7", "8"),
                                state.deloadEvery?.toString() ?: "automatic",
                                { value ->
                                    if (value == "automatic") context.getString(R.string.onb_deload_auto)
                                    else context.getString(R.string.onb_deload_every, value.toInt())
                                },
                                { value -> viewModel.setDeloadEvery(value.toIntOrNull()) }
                            )
                        }

                        if (program == null && state.goal == "Hypertrophy") {
                            SectionTitle(stringResource(R.string.onb_priorities))
                            Text(stringResource(R.string.onb_priorities_hint, MusclePriorities.MAX_EMPHASIZED), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
                            MusclePriorityEditor(state.musclePriorities, viewModel::setMusclePriority)
                        }

                        // Building muscle does not ask which lifts to get stronger at unless the person wants to: it stays folded away.
                        var liftsOpened by rememberSaveable { mutableStateOf(false) }
                        val liftsOffered = PriorityLifts.offered(state.goal, options.priorityLifts, program = program != null)
                        val liftsShown = liftsOffered && PriorityLifts.expanded(state.goal, state.priorityLifts, liftsOpened)
                        if (liftsOffered && !liftsShown) {
                            TrazoLink(onClick = { liftsOpened = true }, modifier = Modifier.heightIn(min = MinTouch)) {
                                Text(stringResource(R.string.onb_lifts_optional) + "  ▾")
                            }
                        }
                        if (liftsShown) {
                            SectionTitle(stringResource(R.string.onb_lifts))
                            Text(
                                stringResource(R.string.onb_lifts_hint, options.priorityLifts!!.maximum),
                                color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall
                            )
                            val names = options.priorityLifts.families.associateWith { family ->
                                PriorityLifts.label(family)?.let { stringResource(it) } ?: Labels.pattern(family)
                            }
                            ChipGroup(options.priorityLifts.families, state.priorityLifts.toSet(), { names.getValue(it) }, viewModel::togglePriorityLift)
                        }
                    }
                }

                state.error?.let { InlineError(it, Modifier.padding(top = 8.dp)) }
                if (state.error?.kind == com.trazo.android.data.net.ErrorKind.SubscriptionRequired) {
                    TrazoLink(onClick = onPremium, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.premium_get)) }
                }
            }
        }
        if (options != null) Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val stepping = state.program == null && preview == null && state.step < OnboardingState.STEPS - 1
            // Why the button cannot be pressed is said next to it.
            if (!state.daysOk && preview == null && (state.program != null || state.step == OnboardingState.WEEK_STEP))
                Text(
                    state.program?.let { stringResource(R.string.program_days, it.program.sessionsPerWeek) }
                        ?: stringResource(R.string.onb_days_hint, options.minimumTrainingDays, options.maximumTrainingDays),
                    color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall
                )
            TrazoButton(
                onClick = if (stepping) viewModel::nextStep else if (preview == null && state.previews) viewModel::requestPreview else viewModel::submit,
                enabled = if (stepping) state.canContinue else state.canSubmit,
                modifier = Modifier.fillMaxWidth().heightIn(min = MinTouch)
            ) {
                Text(stringResource(when {
                    stepping -> R.string.onb_next
                    state.submitting -> R.string.onb_creating
                    state.program != null -> R.string.program_start
                    preview == null && state.previews -> R.string.onb_preview
                    else -> R.string.onb_create
                }))
            }
            if (preview != null) TrazoButton(onClick = back, enabled = !state.submitting, secondary = true, modifier = Modifier.fillMaxWidth().heightIn(min = MinTouch)) {
                Text(stringResource(R.string.onb_preview_edit))
            }
        }
    }
}

/** The first week as it would be, before anything is created. */
@Composable
private fun PreviewWeek(preview: PlanPreview, error: com.trazo.android.data.net.ApiError?, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.onb_preview_title), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.onb_preview_intro), color = TrazoPalette.TextSecondary)
        preview.notices?.forEach { Notice(it) }
        preview.sessions.forEach { session ->
            TrazoCard {
                Text(session.title, style = MaterialTheme.typography.titleMedium)
                Text(
                    listOfNotNull(session.day?.let(Labels::day), stringResource(R.string.plan_session_minutes, session.estimatedDurationMinutes)).joinToString(" · "),
                    color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall
                )
                session.exercises.forEach { exercise ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(exercise.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Text(
                            stringResource(R.string.session_sets_reps, exercise.sets, exercise.minRepetitions, exercise.maxRepetitions),
                            color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }
        error?.let { InlineError(it) }
    }
}

/** The goal title with an "i" that explains each goal offered. */
@Composable
private fun GoalHeader(goals: List<String>) {
    var explaining by rememberSaveable { mutableStateOf(false) }
    val help = stringResource(R.string.onb_goal_help_title)
    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        SectionTitle(stringResource(R.string.onb_goal))
        IconButton(onClick = { explaining = true }, modifier = Modifier.padding(top = 8.dp).size(MinTouch)) {
            Icon(Icons.Filled.Info, contentDescription = help, tint = TrazoPalette.Link)
        }
    }
    if (explaining) {
        AlertDialog(
            onDismissRequest = { explaining = false },
            title = { Text(help) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    goals.forEach { goal ->
                        GoalHelp.textFor(goal)?.let { text ->
                            Column {
                                Text(Labels.goal(goal), style = MaterialTheme.typography.titleSmall)
                                Text(stringResource(text))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { explaining = false }, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.close)) }
            }
        )
    }
}

/** Today (the default) or a later day picked from a calendar. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StartDatePicker(selected: java.time.LocalDate?, onChange: (java.time.LocalDate?) -> Unit) {
    val today = java.time.LocalDate.now()
    var picking by remember { mutableStateOf(false) }
    val other = stringResource(R.string.finish_when_other)
    val todayLabel = stringResource(R.string.finish_when_today)
    val otherLabel = selected?.let { java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM).format(it) } ?: other
    ChipGroup(
        listOf("today", "other"), setOf(if (selected == null) "today" else "other"),
        { if (it == "today") todayLabel else otherLabel },
        { if (it == "today") onChange(null) else picking = true }
    )
    if (picking) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = (selected ?: today).atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli(),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) =
                    !java.time.Instant.ofEpochMilli(utcTimeMillis).atZone(java.time.ZoneOffset.UTC).toLocalDate().isBefore(today)
            }
        )
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let {
                        val date = java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneOffset.UTC).toLocalDate()
                        onChange(date.takeIf { d -> d.isAfter(today) })
                    }
                    picking = false
                }) { Text(stringResource(R.string.finish_when_ok)) }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text(stringResource(R.string.cancel)) } }
        ) { DatePicker(state) }
    }
}

/** Both answers weigh the same and neither is preselected; closing the dialog is a "no". */
@Composable
private fun ResearchQuestion(onAccept: () -> Unit, onDecline: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDecline,
        properties = androidx.compose.ui.window.DialogProperties(dismissOnClickOutside = false),
        title = { Text(stringResource(R.string.research_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.research_prompt))
            }
        },
        confirmButton = {
            TextButton(onClick = onAccept, modifier = Modifier.heightIn(min = MinTouch)) {
                Text(stringResource(R.string.research_accept))
            }
        },
        dismissButton = {
            TextButton(onClick = onDecline, modifier = Modifier.heightIn(min = MinTouch)) {
                Text(stringResource(R.string.health_decline))
            }
        }
    )
}

private val Accents = Regex("\\p{Mn}+")

private fun plain(text: String) = java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFD).replace(Accents, "").lowercase()

/** The options whose shown name contains [query], whatever the accents and capitals; all of them for a blank query. */
internal fun filterEquipment(options: List<String>, query: String, label: (String) -> String): List<String> {
    val wanted = plain(query.trim())
    return if (wanted.isEmpty()) options else options.filter { wanted in plain(label(it)) }
}
