package com.trazo.android.ui.workout

import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.trazo.android.data.model.CatalogExercise
import com.trazo.android.data.model.ExerciseView
import com.trazo.android.data.model.LastSetView
import com.trazo.android.data.repo.ExerciseRepository
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trazo.android.R
import com.trazo.android.data.model.AlternativeView
import com.trazo.android.data.model.LastPerformanceView
import com.trazo.android.data.model.LoadMode
import com.trazo.android.rest.ExactAlarmOffer
import com.trazo.android.ui.plan.formatDate
import com.trazo.android.ui.plan.LoadModeTag
import com.trazo.android.ui.plan.supersetHint
import com.trazo.android.ui.catalog.ExerciseInfoDialog
import com.trazo.android.ui.plan.LoadAdviceLine
import com.trazo.android.ui.plan.LoadAdviceSheet
import com.trazo.android.ui.plan.LoadAdviceViewModel
import com.trazo.android.ui.common.*
import com.trazo.android.ui.theme.TrazoButton
import com.trazo.android.ui.theme.TrazoField
import com.trazo.android.ui.theme.TrazoLink
import com.trazo.android.ui.theme.TrazoPalette

private val SetTitleWidth = 52.dp
private val CardPadding = PaddingValues(16.dp)
private const val ShortScreenDp = 500
/** From this text size on, "Set 1" goes on its own line so the fields keep the whole width. */
private const val StackedSetsFontScale = 1.5f
@Composable
private fun stackedSets() = LocalDensity.current.fontScale >= StackedSetsFontScale
/** The column of "Set 1" grows with the text size, up to the point where it moves above the fields. */
@Composable
private fun setTitleWidth() = SetTitleWidth * LocalDensity.current.fontScale.coerceIn(1f, 1.4f)
// Lower than a button to keep the exercise compact; Compose still gives a small clickable the minimum touch target.
private val HeaderHeight = 32.dp

@Composable
fun WorkoutScreen(
    viewModel: WorkoutViewModel, onExit: () -> Unit, onExercise: (String) -> Unit, onRestStarted: () -> Unit = {},
    exactAlarm: ExactAlarmOffer? = null,
    /** The calories of the workout just sent, when the user asked for them. */
    energy: @Composable () -> Unit = {},
    /** The load recommendations of a manual plan, offered once the workout is sent. */
    loadAdvice: LoadAdviceViewModel? = null,
    /** Whether this account would have to subscribe for TRAZO to act on the answers. */
    needsPremium: Boolean = false
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val resting = state.rest != null
    LaunchedEffect(resting) { if (resting) onRestStarted() }
    var returns by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        viewModel.replanRestAlert()
        returns++
        onPauseOrDispose {}
    }
    // Looked at when a rest starts and again on every return: the notification request or the settings switch may have changed it.
    var exactAlarmDeclined by remember { mutableStateOf(false) }
    val offerExactAlarm = remember(resting, returns) { resting && exactAlarm?.isDue?.invoke() == true } && !exactAlarmDeclined
    var confirmLeave by remember { mutableStateOf(false) }
    var showFinish by remember { mutableStateOf(false) }
    // The exercise whose explanation is open (steps and photos), reachable from the photo and from the swap picker.
    var info by remember { mutableStateOf<String?>(null) }
    var rirHelp by rememberSaveable { mutableStateOf(false) }
    var dumbbellHelp by rememberSaveable { mutableStateOf<Int?>(null) }
    val done = state.finish as? FinishState.Done

    // The phone does not turn the screen off between sets: it is being looked at with the hands busy.
    val view = androidx.compose.ui.platform.LocalView.current
    DisposableEffect(done == null) {
        view.keepScreenOn = done == null
        onDispose { view.keepScreenOn = false }
    }
    // One exercise in front of the person, or the whole list.
    var showAll by rememberSaveable { mutableStateOf(false) }
    var chosen by rememberSaveable { mutableStateOf<Int?>(null) }
    val current = (chosen ?: state.entries.indexOfFirst { e -> e.sets.any { !it.done } }.coerceAtLeast(0))
        .coerceIn(0, (state.entries.size - 1).coerceAtLeast(0))
    // Pinned as soon as it is known, so that finishing an exercise does not jump away from its last questions.
    LaunchedEffect(state.entries.isNotEmpty()) { if (state.entries.isNotEmpty() && chosen == null) chosen = current }
    val list = rememberLazyListState()
    // An exercise added in the middle of the workout is brought to the front: it goes at the end of the list.
    var exerciseCount by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(state.entries.size) {
        if (exerciseCount in 1 until state.entries.size) chosen = state.entries.size - 1
        exerciseCount = state.entries.size
    }
    LaunchedEffect(current, showAll) { if (!showAll) list.scrollToItem(0) }

    BackHandler(enabled = done == null) { confirmLeave = true }
    val health = com.trazo.android.ui.common.LocalHealthGate.current

    if (done != null) { FinishedScreen(done, onExit, energy, loadAdvice); return }

    Column(Modifier.fillMaxSize().imePadding()) {
        // On a short screen every line counts: the count of sets gives way to the sets, and the way back joins the pager.
        val short = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < ShortScreenDp
        val backInPager = short && !showAll && state.entries.size > 1 && state.session?.awaitsReview == false
        if (!backInPager) TrazoTopBar(state.session?.title ?: stringResource(R.string.workout_title), onBack = { confirmLeave = true })
        if (state.session == null) {
            if (state.restoring) com.trazo.android.ui.common.LoadingBox() else EmptyBox(stringResource(R.string.err_not_found))
            return@Column
        }
        if (state.session?.awaitsReview == true) {
            Notice(stringResource(R.string.session_needs_review_text))
            return@Column
        }
        if (!short) Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.workout_progress, state.doneSets, state.allSets),
                Modifier.weight(1f), color = TrazoPalette.TextSecondary
            )
            if (state.entries.size > 1) TrazoLink(onClick = { showAll = !showAll; chosen = current }, modifier = Modifier.heightIn(min = MinTouch)) {
                Text(stringResource(if (showAll) R.string.workout_one_by_one else R.string.workout_show_all))
            }
        }
        if (!showAll && state.entries.size > 1) Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (backInPager) IconButton(onClick = { confirmLeave = true }, modifier = Modifier.size(MinTouch)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
            }
            IconButton(onClick = { chosen = current - 1 }, enabled = current > 0, modifier = Modifier.size(MinTouch)) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(R.string.workout_previous_exercise))
            }
            Text(
                stringResource(R.string.workout_exercise_of, current + 1, state.entries.size),
                Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleSmall
            )
            IconButton(onClick = { chosen = current + 1 }, enabled = current < state.entries.size - 1, modifier = Modifier.size(MinTouch)) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(R.string.workout_next_exercise))
            }
        }
        val askRecovery = viewModel.hasTrainedBefore
        val card: @Composable (ExerciseEntry) -> Unit = { entry ->
            TrazoCard {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                val explain = stringResource(R.string.exercise_explain)
                ExerciseThumb(
                    exerciseImageUrl(entry.exercise.exerciseId), entry.exercise.name, 56.dp,
                    Modifier.clickable(onClickLabel = explain) { info = entry.exercise.exerciseId }
                )
                Column {
                    Text(entry.exercise.name, style = MaterialTheme.typography.titleMedium)
                    LoadModeTag(entry.exercise.mode)
                    if (entry.exercise.isExtra) Text(stringResource(R.string.workout_extra_tag), color = TrazoPalette.Link, style = MaterialTheme.typography.labelMedium)
                    entry.exercise.supersetGroup?.let { group ->
                        val next = state.entries.getOrNull(state.entries.indexOf(entry) + 1)?.exercise?.supersetGroup
                        Text(supersetHint(group, next, state.session?.supersets), color = TrazoPalette.Link, style = MaterialTheme.typography.labelMedium)
                        state.session?.supersets?.firstOrNull { it.group == group }?.let {
                            Text(stringResource(R.string.workout_superset_rounds, it.rounds), color = TrazoPalette.Link, style = MaterialTheme.typography.labelMedium)
                            techniqueReason(it.reason)?.let { why -> Text(why, color = TrazoPalette.Muted, style = MaterialTheme.typography.bodySmall) }
                        }
                    }
                }
            }
            val ex = entry.exercise
            Text(
                stringResource(R.string.session_sets_reps, ex.sets, ex.minRepetitions, ex.maxRepetitions) +
                    (ex.targetRir?.let { " · " + stringResource(R.string.session_rir, WorkoutViewModel.formatKg(it)) } ?: ""),
                style = MaterialTheme.typography.titleLarge
            )
            ex.targetLoadKg?.let {
                Text(stringResource(R.string.session_target_load, WorkoutViewModel.formatKg(it)), style = MaterialTheme.typography.titleLarge, color = TrazoPalette.Accent)
                val before = ex.lastPerformance?.sets?.mapNotNull { set -> set.weightKg }?.maxOrNull()
                if (before != null && ex.mode == LoadMode.External) Text(
                    when {
                        it > before -> stringResource(R.string.load_more_than_last, WorkoutViewModel.formatKg(it - before))
                        it < before -> stringResource(R.string.load_less_than_last, WorkoutViewModel.formatKg(before - it))
                        else -> stringResource(R.string.load_same_as_last)
                    },
                    color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall
                )
            }
            ex.lastPerformance?.let { LastTimeInfo(it, ex.targetLoadKg == null && ex.mode.asksForWeight, ex.mode, state.session?.manual == true) }
            ex.replacedPerformance?.let { ReplacedInfo(ex, it, viewModel.catalog) }
            ex.lastPerformance?.loadQuestion?.let { question ->
                val hold = state.discomfort[ex.exerciseId] != null
                // With pain or discomfort marked, nothing is asked about doing more.
                if (ex.mode.asksForWeight && ex.lastPerformance?.adviceWithheld != true && !(hold && NextLoad.asksForMore(question, ex.mode)))
                    NextLoadQuestion(
                        question, ex.mode, state.loadAnswers[ex.exerciseId]?.takeIf { NextLoad.answers(it, question) },
                        state.session?.manual == true, onAnswer = { viewModel.answerNextLoad(ex.exerciseId, it) }
                    )
            }
            // First time with the exercise and no target: say what to do, since the fields start empty.
            val firstTime: @Composable () -> Unit = {
                if (ex.targetLoadKg == null && ex.lastPerformance == null) Text(
                    stringResource(
                        when (ex.mode) {
                            LoadMode.External -> R.string.workout_first_load
                            LoadMode.Assisted -> R.string.workout_first_assisted
                            else -> R.string.workout_first_bodyweight
                        },
                        ex.minRepetitions, ex.maxRepetitions
                    ),
                    color = TrazoPalette.Link, style = MaterialTheme.typography.bodySmall
                )
            }
            if (!short) firstTime()
            // In a plan the person wrote a load is only proposed with Premium and on request, so no warm-up loads there.
            val working = if (state.session?.manual != true && ex.mode == LoadMode.External)
                WorkoutViewModel.parseWeight(entry.sets.firstOrNull()?.weight.orEmpty()) else null
            WarmupLine(ex, working)
            val position = state.entries.indexOf(entry)
            ex.technique?.let {
                Text(techniqueSummary(it), color = TrazoPalette.Link, style = MaterialTheme.typography.labelMedium)
                Text(techniqueHelp(it), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
                techniqueReason(it.reason)?.let { why -> Text(why, color = TrazoPalette.Muted, style = MaterialTheme.typography.bodySmall) }
            }
            SetHeader(ex.mode, onRirHelp = { rirHelp = true }, perSide = ex.isUnilateral, dumbbells = ex.dumbbellCount, onWeightHelp = { dumbbellHelp = ex.dumbbellCount })
            entry.sets.forEachIndexed { index, set ->
                SetRow(
                    ex.mode, stringResource(R.string.workout_set, index + 1), stringResource(R.string.workout_mark_set, index + 1),
                    stringResource(R.string.workout_set_done, index + 1), set,
                    previous = ex.lastPerformance?.sets?.firstOrNull { it.setNumber == index + 1 && it.repetitions != null },
                    onChange = { t -> viewModel.updateSet(ex.exerciseId, index, t) },
                    onToggle = {
                        viewModel.toggleDone(ex.exerciseId, index)
                        // Inside a superset the next exercise follows at once: it is brought to the front.
                        if (!showAll && !set.done && WorkoutViewModel.parseReps(set.reps) != null && WorkoutViewModel.carried(entry, index) == null)
                            WorkoutViewModel.supersetTurn(state.entries, position, index)?.let { chosen = it }
                    }
                )
                val technique = WorkoutViewModel.carried(entry, index)
                // Segments appear once their set is done, and stay out of the way if it is unmarked.
                if (technique != null && set.done) {
                    set.segments.forEachIndexed { k, segment ->
                        val label = stringResource(R.string.workout_segment, k + 1)
                        SetRow(
                            ex.mode, label, label, stringResource(R.string.workout_segment_done, label), segment,
                            onChange = { t -> viewModel.updateSegment(ex.exerciseId, index, k, t) },
                            onToggle = { viewModel.toggleSegment(ex.exerciseId, index, k) }
                        )
                    }
                    if (set.segments.any { !it.done }) TrazoLink(onClick = { viewModel.finishSet(ex.exerciseId, index) }, modifier = Modifier.heightIn(min = MinTouch)) {
                        Text(stringResource(R.string.workout_finish_set))
                    }
                    else if (set.segments.size < technique.maxSegments) TrazoLink(onClick = { viewModel.addSegment(ex.exerciseId, index) }, modifier = Modifier.heightIn(min = MinTouch)) {
                        Text(stringResource(R.string.workout_add_segment))
                    }
                }
            }
            if (short) firstTime()
            QuickActions(entry, onStep = { viewModel.stepWeight(ex.exerciseId, it) }, onRepeat = {
                viewModel.repeatLast(ex.exerciseId)
                val index = entry.sets.indexOfFirst { !it.done }
                if (!showAll && WorkoutViewModel.carried(entry, index) == null) WorkoutViewModel.supersetTurn(state.entries, position, index)?.let { chosen = it }
            })
            PlateLink(entry, viewModel.catalog)
            FirstSetLoadHint.of(entry, state.discomfort[ex.exerciseId] != null, state.session?.adviceWithheld == true)?.let { hint ->
                Text(
                    stringResource(if (hint == LoadHint.Heavier) R.string.workout_next_heavier else R.string.workout_next_lighter),
                    color = TrazoPalette.Link, style = MaterialTheme.typography.bodySmall
                )
            }
            // Asked after the sets, so that they do not push the first one out of sight. Before anything was ever logged there
            // is no "last time" to have recovered from.
            if (askRecovery) WorkoutViewModel.recoveryQuestions(state.entries, position).forEach { muscle ->
                MuscleQuestion(
                    stringResource(R.string.mq_recovery, Labels.muscle(muscle)), RECOVERY_ANSWERS,
                    state.muscles[muscle]?.recovery
                ) { viewModel.answerRecovery(muscle, it) }
            }
            WorkoutViewModel.workloadQuestions(state.entries, position).forEach { muscle ->
                MuscleQuestion(
                    stringResource(R.string.mq_workload, Labels.muscle(muscle)), WORKLOAD_ANSWERS,
                    state.muscles[muscle]?.workload
                ) { viewModel.answerWorkload(muscle, it) }
            }
            // Said once, with the first questions of the session.
            if (position == 0) Text(stringResource(if (state.session?.manual == true) R.string.fb_hint_manual else if (needsPremium) R.string.fb_hint else R.string.fb_hint_access), color = TrazoPalette.Muted, style = MaterialTheme.typography.bodySmall)
            DiscomfortQuestion(state.discomfort[ex.exerciseId]) { value ->
                // Marking it needs the consent; taking a mark away never does.
                if (state.discomfort[ex.exerciseId] == value) viewModel.toggleDiscomfort(ex.exerciseId, value)
                else health { viewModel.toggleDiscomfort(ex.exerciseId, value) }
            }
            com.trazo.android.ui.catalog.ExerciseNote(ex.exerciseId)
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow {
                TrazoLink(onClick = { viewModel.showAlternatives(ex.exerciseId) }, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.workout_swap)) }
                TrazoLink(onClick = { onExercise(ex.exerciseId) }, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.session_view_exercise)) }
            }
            if (!showAll && position < state.entries.size - 1 && entry.sets.all { it.done })
                TrazoButton(onClick = { chosen = position + 1 }, secondary = true, modifier = Modifier.fillMaxWidth().heightIn(min = MinTouch)) {
                    Text(stringResource(R.string.workout_next_exercise))
                }
            }
        }
        // On a short screen (a phone held sideways) the actions under the sets scroll with them, so the sets stay in sight.
        // While typing, the keyboard leaves little room: the actions that are not part of a set step aside.
        // The height, not WindowInsets.isImeVisible: that one says true until the system sends the insets, which on Android 14
        // and older may never happen, and it hid these actions with no keyboard on the screen.
        val typing = WindowInsets.ime.getBottom(LocalDensity.current) > 0
        val actions: @Composable () -> Unit = {
            val side = if (short) 0.dp else 16.dp
            if (!typing && state.rest == null) TrazoLink(onClick = viewModel::openAddExercise, modifier = Modifier.padding(horizontal = side).heightIn(min = MinTouch)) { Text(stringResource(R.string.workout_add_exercise)) }
            if (!typing && offerExactAlarm && exactAlarm != null) ExactAlarmCard(
                onAllow = exactAlarm.allow, onDecline = { exactAlarm.decline(); exactAlarmDeclined = true }
            )
            // It stands out once there is nothing left to do; before that it does not compete with the sets.
            if (!typing) TrazoButton(onClick = { showFinish = true }, secondary = state.doneSets < state.allSets, modifier = Modifier.fillMaxWidth().padding(side).heightIn(min = MinTouch)) { Text(stringResource(R.string.workout_finish)) }
        }
        val below: @Composable () -> Unit = { if (short) Column(Modifier.padding(top = 8.dp)) { actions() } }
        if (showAll || state.entries.size <= 1) LazyColumn(Modifier.weight(1f), state = list, contentPadding = CardPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(state.entries, key = { it.exercise.exerciseId }) { card(it) }
            item { below() }
        } else ExercisePager(state.entries, current, onSwiped = { chosen = it }, Modifier.weight(1f), { card(it); below() })
        state.rest?.let { RestBar(it, viewModel::adjustRest, viewModel::skipRest) }
        if (!short) actions()
    }

    if (confirmLeave) AlertDialog(
        onDismissRequest = { confirmLeave = false },
        title = { Text(stringResource(R.string.workout_leave_title)) },
        text = { Text(stringResource(R.string.workout_leave_text)) },
        confirmButton = { TextButton(onClick = { confirmLeave = false; onExit() }) { Text(stringResource(R.string.workout_leave)) } },
        dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text(stringResource(R.string.cancel)) } }
    )
    state.alternatives?.let { AlternativesDialog(it, state.swapError, viewModel::swap, viewModel::dismissAlternatives, onInfo = { info = it }) }
    info?.let { id -> viewModel.catalog?.let { ExerciseInfoDialog(id, it, onDismiss = { info = null }) } }
    state.adding?.let { AddExerciseDialog(it, viewModel) }
    if (rirHelp) RirHelpDialog(onDismiss = { rirHelp = false })
    dumbbellHelp?.let { DumbbellHelpDialog(it, onDismiss = { dumbbellHelp = null }) }
    if (showFinish) FinishDialog(state, onDismiss = { showFinish = false; viewModel.dismissFinishError() }, onSend = viewModel::finish)
}

/**
 * One exercise per page: swiping sideways goes to the next or the previous one, as the arrows do. [current] rules; [onSwiped]
 * reports the page the finger left it on. Each page keeps its own vertical scroll.
 */
@Composable
private fun ExercisePager(
    entries: List<ExerciseEntry>, current: Int, onSwiped: (Int) -> Unit, modifier: Modifier, card: @Composable (ExerciseEntry) -> Unit
) {
    val pager = rememberPagerState(initialPage = current) { entries.size }
    val focus = LocalFocusManager.current
    val latest by rememberUpdatedState(current)
    val swiped by rememberUpdatedState(onSwiped)
    LaunchedEffect(current) {
        // The field being typed in stays behind with its page.
        if (pager.currentPage != current) {
            focus.clearFocus()
            pager.animateScrollToPage(current)
        }
    }
    LaunchedEffect(pager) {
        // Both are watched: the page can read as settled for an instant between the drag and the fling, and watching
        // the page alone would then never report it again.
        snapshotFlow { pager.isScrollInProgress to pager.settledPage }.collect { (scrolling, page) ->
            if (!scrolling && page != latest) {
                focus.clearFocus()
                swiped(page)
            }
        }
    }
    HorizontalPager(pager, modifier, key = { entries[it].exercise.exerciseId }, verticalAlignment = Alignment.Top) { page ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = CardPadding) { item { card(entries[page]) } }
    }
}

/** The warm-up in one line, with loads to work up with when the working weight is known; the explanation is one tap away. */
@Composable
private fun WarmupLine(ex: ExerciseView, working: Double?) {
    val sets = ex.warmupSets?.takeIf { it > 0 } ?: return
    var open by rememberSaveable(ex.exerciseId) { mutableStateOf(false) }
    val note = ex.warmupNote?.takeIf(String::isNotBlank)
    Column(Modifier.fillMaxWidth().then(if (note != null) Modifier.clickable { open = !open } else Modifier).padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.session_warmup, sets), Modifier.weight(1f), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
            if (note != null) Icon(Icons.Filled.Info, contentDescription = null, tint = TrazoPalette.Link, modifier = Modifier.size(14.dp))
        }
        val loads = working?.let { WarmupLoads.of(it, sets) }.orEmpty()
        if (loads.isNotEmpty()) Text(
            stringResource(R.string.workout_warmup_suggested, loads.joinToString(" · ") { (kg, reps) -> WorkoutViewModel.formatKg(kg) + "\u00A0kg\u00A0×\u00A0" + reps }),
            style = MaterialTheme.typography.bodySmall, color = TrazoPalette.Accent
        )
        if (open && note != null) Text(note, color = TrazoPalette.Muted, style = MaterialTheme.typography.bodySmall)
    }
}

/** What the user did last time and, when the engine gave no target, the load proposed for today. */
@Composable
private fun LastTimeInfo(last: LastPerformanceView, showProposal: Boolean, mode: LoadMode = LoadMode.External, manual: Boolean = false) {
    val sets = doneSetsText(last.sets, mode)
    if (sets.isNotEmpty()) Text(
        stringResource(R.string.workout_last_time, formatDate(last.date), sets),
        color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall
    )
    if (showProposal && !last.adviceWithheld && last.suggestionBasis == "recalibrate") Text(
        stringResource(R.string.workout_proposal_recalibrate),
        color = TrazoPalette.Link, style = MaterialTheme.typography.bodySmall
    )
    // Which way to go without saying to what: the loads the user has are not known.
    val guidance = if (last.adviceWithheld || !mode.asksForWeight) null else when (last.loadGuidance) {
        "next_available" -> if (mode == LoadMode.Assisted) R.string.workout_guidance_next_help else R.string.workout_guidance_next
        "lower_available" -> R.string.workout_guidance_lower
        else -> null
    }
    if (guidance != null) {
        Text(stringResource(guidance), color = TrazoPalette.Link, style = MaterialTheme.typography.bodySmall)
        return
    }
    // In a plan the user wrote the card only repeats what was lifted: a change is offered apart, to be accepted.
    val proposed = last.suggestedLoadKg.takeUnless { manual && last.suggestionBasis != "repeat" }
    if (showProposal && proposed != null) Text(
        when (last.suggestionBasis) {
            "increase" -> stringResource(R.string.workout_proposal_increase, WorkoutViewModel.formatKg(proposed))
            "estimate" -> stringResource(R.string.workout_proposal_estimate, WorkoutViewModel.formatKg(proposed), last.basedOnSessions ?: 2)
            "decrease" -> stringResource(
                if (mode == LoadMode.Assisted) R.string.workout_proposal_less_help else R.string.workout_proposal_decrease,
                WorkoutViewModel.formatKg(proposed)
            )
            else -> stringResource(R.string.workout_proposal_repeat, WorkoutViewModel.formatKg(proposed))
        },
        color = TrazoPalette.Link, style = MaterialTheme.typography.bodySmall
    )
}

/**
 * The sets of a last time, as they are written on a card. Sets in a row with the same weight say it once ("60 kg × 8, 8, 7"), and a
 * weight is never cut from its repetitions by a line break.
 */
internal fun doneSetsText(sets: List<LastSetView>, mode: LoadMode): String {
    val groups = mutableListOf<Pair<String?, MutableList<Int>>>()
    sets.forEach { set ->
        val repetitions = set.repetitions ?: return@forEach
        // No weight to say: only the repetitions. An added load of zero is "just my body".
        val weight = when {
            !mode.asksForWeight || (mode == LoadMode.BodyweightLoadable && (set.weightKg ?: 0.0) <= 0.0) -> null
            else -> set.weightKg?.let { WorkoutViewModel.formatKg(it) + "\u00A0kg" } ?: "–"
        }
        val last = groups.lastOrNull()
        if (last != null && weight != null && last.first == weight) last.second += repetitions else groups += weight to mutableListOf(repetitions)
    }
    return groups.joinToString(" · ") { (weight, repetitions) ->
        repetitions.joinToString(", ").let { if (weight == null) it else "$weight\u00A0×\u00A0$it" }
    }
}

/** The changes made most often without the keyboard: a step of weight up or down, and doing the same as last time. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickActions(entry: ExerciseEntry, onStep: (Double) -> Unit, onRepeat: () -> Unit) {
    val index = entry.sets.indexOfFirst { !it.done }
    if (index < 0) return
    val weighs = entry.exercise.mode.asksForWeight
    val repeatable = WorkoutViewModel.repeatable(entry, index) != null
    if (!weighs && !repeatable) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // Which set the buttons change.
        Text(stringResource(R.string.workout_set, index + 1), Modifier.align(Alignment.CenterVertically), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.labelMedium)
        if (weighs) listOf(-WorkoutViewModel.WEIGHT_STEP, WorkoutViewModel.WEIGHT_STEP).forEach { step ->
            val label = (if (step > 0) "+" else "−") + WorkoutViewModel.formatKg(kotlin.math.abs(step)) + "\u00A0kg"
            OutlinedButton(onClick = { onStep(step) }, modifier = Modifier.heightIn(min = MinTouch)) { Text(label) }
        }
        if (repeatable) OutlinedButton(onClick = onRepeat, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.workout_same_as_last)) }
    }
}

/** For a barbell: what to put on each side for the weight of the next set. Nothing for other equipment. */
@Composable
private fun PlateLink(entry: ExerciseEntry, exercises: ExerciseRepository?) {
    val id = entry.exercise.exerciseId
    val barbell by produceState(false, id, exercises) { value = exercises?.cataloged(id)?.requiredEquipment?.contains("barbell") == true }
    val target = entry.sets.firstOrNull { !it.done }?.let { WorkoutViewModel.parseWeight(it.weight) }
    var open by rememberSaveable(id) { mutableStateOf(false) }
    if (!barbell || target == null || target <= 0) return
    TrazoLink(onClick = { open = true }, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.plates_title)) }
    if (open) PlatesDialog(target) { open = false }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlatesDialog(target: Double, onDismiss: () -> Unit) {
    var bar by rememberSaveable { mutableStateOf(Plates.BARS.first()) }
    val result = Plates.of(target, bar)
    val kg = @Composable { value: Double -> WorkoutViewModel.formatKg(value) + "\u00A0kg" }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.plates_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.plates_bar))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Plates.BARS.forEach { option -> FilterChip(selected = bar == option, onClick = { bar = option }, label = { Text(kg(option)) }) }
                }
                Text(
                    if (result.perSide.isEmpty()) stringResource(R.string.plates_none)
                    else stringResource(R.string.plates_per_side, result.perSide.map { kg(it) }.joinToString(" + ")),
                    style = MaterialTheme.typography.titleMedium
                )
                if (kotlin.math.abs(result.total - target) > 0.01) Text(stringResource(R.string.plates_closest, kg(result.total)), color = TrazoPalette.TextSecondary)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } }
    )
}

/**
 * The sets done with a replaced exercise. The kilos of an assisted machine are help, not load: written like the others they would
 * be read as a weight, so only the repetitions are said.
 */
internal fun replacedSetsText(sets: List<LastSetView>, mode: LoadMode): String =
    doneSetsText(sets, if (mode == LoadMode.Assisted) LoadMode.Bodyweight else mode)

/**
 * What was done with the exercise this one replaces, named so that it is not taken for this one. Without its name (no copy of the
 * catalog yet) nothing is shown.
 */
@Composable
private fun ReplacedInfo(exercise: ExerciseView, last: LastPerformanceView, exercises: ExerciseRepository?) {
    val id = exercise.swappedFromExerciseId ?: return
    val replaced by produceState<CatalogExercise?>(null, id, exercises) { value = exercises?.cataloged(id) }
    val found = replaced ?: return
    val sets = replacedSetsText(last.sets, LoadMode.of(found.loadMode))
    if (sets.isEmpty()) return
    val name = found.localizedName?.takeIf { it.isNotBlank() } ?: Labels.localName(found.nameEs.ifBlank { found.nameEn }, found.nameEn)
    Text(
        stringResource(R.string.workout_replaced_reference, name, formatDate(last.date), sets),
        color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall
    )
}

/**
 * The names of the columns of the sets, once per exercise: inside the narrow fields a whole word such as "Repetitions" does not fit.
 * The repetitions heading is given more room than its field, and every heading shrinks before it would be cut.
 */
@Composable
private fun SetHeader(mode: LoadMode, onRirHelp: () -> Unit, perSide: Boolean = false, dumbbells: Int? = null, onWeightHelp: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (!stackedSets()) Spacer(Modifier.width(setTitleWidth()))
        if (mode.asksForWeight) {
            if (dumbbells == null) ColumnName(weightName(mode), Modifier.weight(0.95f))
            else {
                // A dumbbell exercise: the "i" says whether the weight is each of two dumbbells or the single one.
                val weightHelp = stringResource(R.string.dumbbell_help_title)
                Row(
                    Modifier.weight(0.95f).heightIn(min = HeaderHeight).clickable(onClickLabel = weightHelp, role = Role.Button, onClick = onWeightHelp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center
                ) {
                    ColumnName(weightName(mode), Modifier.weight(1f, fill = false))
                    Icon(Icons.Filled.Info, contentDescription = weightHelp, tint = TrazoPalette.Link, modifier = Modifier.padding(start = 3.dp).size(14.dp))
                }
            }
        }
        ColumnName(stringResource(if (perSide) R.string.workout_reps_per_side else R.string.workout_reps), Modifier.weight(1.2f))
        val help = stringResource(R.string.rir_help_title)
        Row(
            Modifier.weight(0.75f).heightIn(min = HeaderHeight).clickable(onClickLabel = help, role = Role.Button, onClick = onRirHelp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center
        ) {
            Text(stringResource(R.string.workout_rir), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            Icon(Icons.Filled.Info, contentDescription = help, tint = TrazoPalette.Link, modifier = Modifier.padding(start = 3.dp).size(14.dp))
        }
        Spacer(Modifier.width(MinTouch))
    }
}

/** The name of the weight column: the load, the weight added to the body, or the help of the machine. */
@Composable
private fun weightName(mode: LoadMode): String = stringResource(
    when (mode) {
        LoadMode.BodyweightLoadable -> R.string.workout_weight_added
        LoadMode.Assisted -> R.string.workout_weight_assist
        else -> R.string.workout_weight
    }
)

@Composable
private fun ColumnName(text: String, modifier: Modifier) {
    val style = MaterialTheme.typography.labelSmall
    BasicText(
        text, modifier, style = style.copy(color = TrazoPalette.TextSecondary, textAlign = TextAlign.Center), maxLines = 1,
        autoSize = TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = style.fontSize, stepSize = 0.5.sp)
    )
}

/** Which weight to enter for an exercise with dumbbells: that of each of the two, or that of the single one. */
@Composable
private fun DumbbellHelpDialog(dumbbells: Int, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dumbbell_help_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(if (dumbbells == 2) R.string.dumbbell_help_two else R.string.dumbbell_help_one))
                Text(stringResource(R.string.dumbbell_help_note), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } }
    )
}

@Composable
private fun RirHelpDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.rir_help_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.rir_help_text))
                RirRow(stringResource(R.string.workout_rir), stringResource(R.string.rir_help_meaning), MaterialTheme.typography.labelMedium)
                HorizontalDivider(color = TrazoPalette.Border)
                listOf(R.string.rir_help_0, R.string.rir_help_1, R.string.rir_help_2, R.string.rir_help_3).forEachIndexed { rir, meaning ->
                    RirRow(rir.toString(), stringResource(meaning), MaterialTheme.typography.bodyMedium)
                }
                Text(stringResource(R.string.rir_help_note), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } }
    )
}

/** One line of the table; read aloud as a whole. */
@Composable
private fun RirRow(value: String, meaning: String, style: TextStyle) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(value, Modifier.width(32.dp), style = style)
        Text(meaning, Modifier.weight(1f), style = style)
    }
}

@Composable
private fun SetRow(mode: LoadMode, title: String, markLabel: String, doneLabel: String, set: SetEntry, onChange: ((SetEntry) -> SetEntry) -> Unit, onToggle: () -> Unit, previous: LastSetView? = null) {
    val haptics = LocalHapticFeedback.current
    val stacked = stackedSets()
    // Marking a set with no repetitions says what is missing and takes the person to the field.
    var missing by remember { mutableStateOf(false) }
    val repsField = remember { FocusRequester() }
    if (stacked) Text(title, style = MaterialTheme.typography.bodySmall)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (!stacked) Text(title, Modifier.width(setTitleWidth()), style = MaterialTheme.typography.bodySmall)
        // The column names are above the first set; each field still says its own to a screen reader.
        val weight = "$title, ${weightName(mode)}"
        val reps = "$title, ${stringResource(R.string.workout_reps)}"
        val rir = "$title, ${stringResource(R.string.workout_rir)}"
        // A value out of range is not sent: it is shown as wrong instead of being dropped without a word.
        // An exercise with no weight to say has no field for it.
        if (mode.asksForWeight) TrazoField(set.weight, { v -> onChange { it.copy(weight = v) } }, Modifier.weight(1.2f).semantics { contentDescription = weight },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
            isError = set.weight.isNotBlank() && WorkoutViewModel.parseWeight(set.weight) == null)
        TrazoField(set.reps, { v -> onChange { it.copy(reps = v.filter(Char::isDigit).take(3)) } }, Modifier.weight(0.9f).focusRequester(repsField).semantics { contentDescription = reps },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
            isError = (missing && set.reps.isBlank()) || (set.reps.isNotBlank() && WorkoutViewModel.parseReps(set.reps) == null),
            placeholder = previous?.repetitions?.toString())
        TrazoField(set.rir, { v -> onChange { it.copy(rir = v) } }, Modifier.weight(0.8f).semantics { contentDescription = rir },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
            isError = set.rir.isNotBlank() && WorkoutViewModel.parseRir(set.rir) == null,
            placeholder = previous?.rir?.let { WorkoutViewModel.formatKg(it) })
        val label = if (set.done) doneLabel else markLabel
        FilledIconToggleButton(
            checked = set.done,
            onCheckedChange = { on ->
                if (on && WorkoutViewModel.parseReps(set.reps) == null) {
                    missing = true
                    repsField.requestFocus()
                } else {
                    missing = false
                    if (on) haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    onToggle()
                }
            },
            modifier = Modifier.size(MinTouch).semantics { contentDescription = label },
            colors = IconButtonDefaults.filledIconToggleButtonColors(
                containerColor = TrazoPalette.SecondaryButton, contentColor = TrazoPalette.TextSecondary,
                checkedContainerColor = TrazoPalette.Ok, checkedContentColor = TrazoPalette.Background
            )
        ) { Icon(Icons.Filled.Check, contentDescription = null) }
    }
    if (missing && set.reps.isBlank())
        Text(stringResource(R.string.workout_reps_needed), color = TrazoPalette.Error, style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}

@Composable
private fun ExactAlarmCard(onAllow: () -> Unit, onDecline: () -> Unit) {
    Surface(color = TrazoPalette.Sidebar, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text(stringResource(R.string.rest_exact_hint), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
            Row {
                TrazoLink(onClick = onAllow, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.rest_exact_allow)) }
                Spacer(Modifier.weight(1f))
                TrazoLink(onClick = onDecline, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.rest_exact_decline)) }
            }
        }
        HorizontalDivider(color = TrazoPalette.Border)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RestBar(rest: RestTimer, onAdjust: (Int) -> Unit, onSkip: () -> Unit) {
    Surface(color = TrazoPalette.Sidebar, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            LinearProgressIndicator(
                progress = { if (rest.totalSeconds == 0) 0f else 1f - rest.remainingSeconds / rest.totalSeconds.toFloat() },
                modifier = Modifier.fillMaxWidth(), color = TrazoPalette.Link, trackColor = TrazoPalette.Border
            )
            // Time and controls on one line, wrapping only when the text is large.
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
                val label = stringResource(R.string.workout_rest)
                Text(
                    Labels.clock(rest.remainingSeconds), Modifier.semantics { contentDescription = label + " " + Labels.clock(rest.remainingSeconds) },
                    style = MaterialTheme.typography.headlineMedium,
                    color = if (rest.remainingSeconds == 0) TrazoPalette.Ok else TrazoPalette.Text
                )
                TrazoLink(onClick = { onAdjust(-15) }, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.workout_rest_minus)) }
                TrazoLink(onClick = { onAdjust(15) }, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.workout_rest_plus)) }
                TrazoLink(onClick = onSkip, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(if (rest.remainingSeconds == 0) R.string.close else R.string.workout_rest_skip)) }
            }
        }
    }
}

/** Picks any exercise of the catalog to do in this session only: it is not repeated in the next ones. */
@Composable
private fun AddExerciseDialog(state: AddExerciseState, vm: WorkoutViewModel) {
    AlertDialog(
        onDismissRequest = vm::closeAddExercise,
        title = { Text(stringResource(R.string.workout_add_exercise)) },
        text = {
            Column {
                Text(stringResource(R.string.workout_add_exercise_hint), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
                TrazoField(state.query, vm::searchToAdd, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text(stringResource(R.string.manual_search)) })
                when {
                    state.searching && state.results.isEmpty() -> LoadingBox(Modifier.height(120.dp))
                    state.results.isEmpty() -> Text(stringResource(R.string.manual_search_empty), color = TrazoPalette.TextSecondary, modifier = Modifier.padding(top = 12.dp))
                    else -> LazyColumn(Modifier.heightIn(max = 320.dp).padding(top = 8.dp)) {
                        items(state.results, key = { it.id }) { item ->
                            TextButton(onClick = { vm.addExercise(item) }, modifier = Modifier.fillMaxWidth().heightIn(min = MinTouch)) {
                                Text(Labels.itemName(item), Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
                state.error?.let { InlineError(it) }
            }
        },
        confirmButton = { TextButton(onClick = vm::closeAddExercise) { Text(stringResource(R.string.close)) } }
    )
}

/**
 * The replacements the engine proposes for an exercise. Each one can be opened to read how it is done before choosing. Choosing one
 * asks how far the change reaches; nothing is sent until that is answered, and cancelling there closes the whole flow.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlternativesDialog(
    state: AlternativesState, swapError: com.trazo.android.data.net.ApiError?,
    onSwap: (exerciseId: String, replacementId: String, remainingBlock: Boolean) -> Unit, onDismiss: () -> Unit, onInfo: (String) -> Unit
) {
    var chosen by remember(state.exerciseId) { mutableStateOf<AlternativeView?>(null) }
    chosen?.let { replacement ->
        SwapScopeDialog(
            replacement.name, state.swapping, swapError,
            onChoose = { remainingBlock -> onSwap(state.exerciseId, replacement.exerciseId, remainingBlock) },
            onCancel = onDismiss
        )
        return
    }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = TrazoPalette.Card, contentColor = TrazoPalette.Text) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Text(stringResource(R.string.workout_alternatives_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 8.dp))
            when {
                state.loading -> LoadingBox(Modifier.height(100.dp))
                state.error != null -> InlineError(state.error)
                state.items.isEmpty() -> Text(state.message ?: stringResource(R.string.workout_alternatives_empty))
                else -> state.items.forEach { alt ->
                    // The row chooses; the "i" opens how it is done.
                    Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { chosen = alt }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(alt.name, style = MaterialTheme.typography.titleSmall)
                            Text(Labels.muscles(alt.primaryMuscles) + " · " + Labels.pattern(alt.movementPattern), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
                            AlternativeDifference(alt)
                        }
                        val detail = stringResource(R.string.exercise_see_detail)
                        IconButton(onClick = { onInfo(alt.exerciseId) }, modifier = Modifier.size(MinTouch)) { Icon(Icons.Filled.Info, contentDescription = detail, tint = TrazoPalette.Link) }
                    }
                    HorizontalDivider(color = TrazoPalette.Border)
                }
            }
            swapError?.let { InlineError(it) }
        }
    }
}

/** How a replacement compares with what it replaces, and what is lost with it; nothing when the server does not say. */
@Composable
private fun AlternativeDifference(alt: AlternativeView) {
    SuitabilityPresentation.of(alt)?.let { AlternativeSuitability(alt, it); return }
    val headline = when (alt.similarity) {
        "same" -> R.string.swap_same
        "similar" -> R.string.swap_similar
        "different" -> R.string.swap_different
        else -> return
    }
    Text(stringResource(headline), style = MaterialTheme.typography.labelMedium)
    val context = androidx.compose.ui.platform.LocalContext.current
    val lost = lostWork(alt, Labels::muscle) { context.getString(it) }
    if (lost.isNotEmpty())
        Text(stringResource(R.string.swap_loses, lost.joinToString(", ")), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
    if (alt.lessLoadable)
        Text(stringResource(R.string.swap_less_load), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
}

/** The four categories of suitability with what was kept and what was lost, compact; what the catalog could not compare is said once and never as good or bad. */
@Composable
private fun AlternativeSuitability(alt: AlternativeView, p: SuitabilityPresentation) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val secondary = TrazoPalette.TextSecondary
    Text(stringResource(p.label), style = MaterialTheme.typography.labelMedium)
    val lost = lostWork(alt, Labels::muscle) { context.getString(it) }
    if (lost.isNotEmpty()) Text(stringResource(R.string.swap_loses, lost.joinToString(", ")), color = secondary, style = MaterialTheme.typography.bodySmall)
    else if (p.keepsMuscles.isNotEmpty()) Text(stringResource(R.string.suit_keeps_muscles, Labels.muscles(p.keepsMuscles)), color = secondary, style = MaterialTheme.typography.bodySmall)
    if (p.patternDiffers) Text(stringResource(R.string.suit_pattern_differs), color = secondary, style = MaterialTheme.typography.bodySmall)
    if (p.lessLoadable) Text(stringResource(R.string.swap_less_load), color = secondary, style = MaterialTheme.typography.bodySmall)
}

/** The muscles a replacement stops training as primary, plus the functions lost of the muscles that stay (a side delt for a rear one). */
internal fun lostWork(alt: AlternativeView, muscle: (String) -> String, text: (Int) -> String): List<String> {
    val muscles = alt.lostMuscles.orEmpty()
    val functions = alt.lostFunctions.orEmpty().mapNotNull { function ->
        val (group, label) = when (function) {
            "AnteriorDeltoid" -> "Deltoids" to R.string.muscle_function_anterior_delt
            "LateralDeltoid" -> "Deltoids" to R.string.muscle_function_lateral_delt
            "PosteriorDeltoid" -> "Deltoids" to R.string.muscle_function_posterior_delt
            "GluteHipExtension" -> "Glutes" to R.string.muscle_function_glute_extension
            "HipAbduction" -> "Abductors" to R.string.muscle_function_hip_abduction
            "HamstringHipExtension" -> "Hamstrings" to R.string.muscle_function_hamstring_extension
            "KneeFlexion" -> "Hamstrings" to R.string.muscle_function_knee_flexion
            else -> return@mapNotNull null
        }
        if (group in muscles) null else text(label)
    }
    return muscles.map(muscle) + functions
}

/** Asks whether a replacement is for this session only or also for the pending ones that follow it in the block. */
@Composable
private fun SwapScopeDialog(
    replacement: String, swapping: Boolean, error: com.trazo.android.data.net.ApiError?,
    onChoose: (remainingBlock: Boolean) -> Unit, onCancel: () -> Unit
) {
    AlertDialog(
        // Once a choice is sent it cannot be taken back, so the dialog stays until the server answers.
        onDismissRequest = { if (!swapping) onCancel() },
        title = { Text(stringResource(R.string.workout_swap_scope_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(replacement, style = MaterialTheme.typography.titleSmall)
                TrazoButton(onClick = { onChoose(false) }, enabled = !swapping, modifier = Modifier.fillMaxWidth().heightIn(min = MinTouch)) {
                    Text(stringResource(R.string.workout_swap_scope_session))
                }
                TrazoButton(onClick = { onChoose(true) }, enabled = !swapping, modifier = Modifier.fillMaxWidth().heightIn(min = MinTouch)) {
                    Text(stringResource(R.string.workout_swap_scope_block))
                }
                Text(stringResource(R.string.workout_swap_scope_hint), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
                if (swapping) LoadingBox(Modifier.height(60.dp))
                error?.let { InlineError(it) }
            }
        },
        confirmButton = { TextButton(onClick = onCancel, enabled = !swapping) { Text(stringResource(R.string.cancel)) } }
    )
}

private val RECOVERY_ANSWERS = listOf("recovered" to R.string.mq_fresh, "justRecovered" to R.string.mq_ready, "notRecovered" to R.string.mq_sore)
private val WORKLOAD_ANSWERS = listOf("low" to R.string.fb_low, "adequate" to R.string.mq_right, "high" to R.string.mq_too_much)
private val DISCOMFORT_ANSWERS = listOf("mild" to R.string.fb_mild, "strong" to R.string.fb_strong, WorkoutViewModel.PAIN to R.string.fb_pain)

/** One optional question about a muscle, answered with a single tap. */
@Composable
private fun MuscleQuestion(question: String, answers: List<Pair<String, Int>>, selected: String?, onAnswer: (String) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    Text(question, style = MaterialTheme.typography.bodySmall, color = TrazoPalette.TextSecondary)
    ChipGroup(answers.map { it.first }, setOfNotNull(selected), { value -> context.getString(answers.first { it.first == value }.second) }, onAnswer)
}

/** Discomfort is only asked about when there is some: a link until the user opens it or has marked it. */
@Composable
private fun DiscomfortQuestion(selected: String?, onChoose: (String) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    if (open || selected != null) MuscleQuestion(stringResource(R.string.fb_discomfort), DISCOMFORT_ANSWERS, selected, onChoose)
    else TrazoLink(onClick = { open = true }, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.mq_mark_discomfort_or_pain)) }
}

private val REASONS = listOf("Time", "Fatigue", "Equipment", "Motivation", "Illness", "Other")

@Composable
private fun FinishDialog(state: WorkoutState, onDismiss: () -> Unit, onSend: (FinishForm) -> Unit) {
    // A workout taken back to be corrected starts with what was answered the first time.
    val saved = state.savedForm
    var rpe by remember { mutableStateOf(saved?.sessionRpe?.toFloat()) }
    var pain by remember { mutableStateOf(saved?.pain == true) }
    var notes by remember { mutableStateOf(saved?.notes.orEmpty()) }
    // No answer is assumed: the reason changes what the plan does next (fatigue holds progression), so the person picks it.
    var reason by remember { mutableStateOf(saved?.reason?.takeIf { it in REASONS }) }
    var performedOn by remember { mutableStateOf(saved?.performedOn?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }) }
    val health = com.trazo.android.ui.common.LocalHealthGate.current
    val incomplete = state.doneSets < state.allSets
    val sending = state.finish is FinishState.Sending
    AlertDialog(
        onDismissRequest = { if (!sending) onDismiss() },
        title = { Text(stringResource(R.string.workout_finish)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.workout_progress, state.doneSets, state.allSets), color = TrazoPalette.TextSecondary)
                // A day from before the plan (of a workout taken back to be corrected) falls back to today.
                val day = performedOn?.takeUnless { d -> state.firstDay?.let { d.isBefore(it) } == true }
                WhenPicker(day, state.firstDay) { performedOn = it }
                if (incomplete) {
                    Text(stringResource(R.string.finish_reason))
                    ChipGroup(REASONS, setOfNotNull(reason), Labels::reason, { value -> if (value == "Illness") health { reason = value } else reason = value })
                    if (reason == null) Text(stringResource(R.string.finish_reason_required), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
                }
                Text(rpe?.let { stringResource(R.string.finish_rpe, it.toInt().toString()) } ?: stringResource(R.string.finish_rpe_none))
                Slider(value = rpe ?: 0f, onValueChange = { rpe = it.toInt().toFloat() }, valueRange = 0f..10f, steps = 9, modifier = Modifier.heightIn(min = MinTouch))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = pain, onCheckedChange = { on -> if (on) health { pain = true } else pain = false })
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.finish_pain))
                }
                Text(stringResource(R.string.finish_pain_hint), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(notes, { notes = it.take(1000) }, label = { Text(stringResource(R.string.finish_notes)) }, modifier = Modifier.fillMaxWidth())
                (state.finish as? FinishState.Failed)?.let { InlineError(it.error) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !sending && (!incomplete || reason != null), modifier = Modifier.heightIn(min = MinTouch),
                onClick = {
                    val day = performedOn?.takeUnless { d -> state.firstDay?.let { d.isBefore(it) } == true }
                    onSend(FinishForm(rpe?.toDouble(), pain, notes, reason?.takeIf { incomplete } ?: "None", day))
                }
            ) { Text(stringResource(if (sending) R.string.finish_sending else R.string.finish_send)) }
        },
        dismissButton = { TextButton(enabled = !sending, onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
private fun FinishedScreen(done: FinishState.Done, onExit: () -> Unit, energy: @Composable () -> Unit, loadAdvice: LoadAdviceViewModel?) {
    // Only for a manual plan with recommendations, and only with the server's answer: a queued workout offers none.
    val advice = loadAdvice?.takeIf { done.result?.adaptation?.let { it.manual && !it.locked } == true }
    LaunchedEffect(advice != null) {
        if (advice != null) advice.refresh()
    }
    advice?.let { LoadAdviceSheet(it) }
    // The end of a workout is felt, not only read.
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(Unit) { haptics.performHapticFeedback(HapticFeedbackType.Confirm) }
    Column(Modifier.fillMaxSize()) {
        TrazoTopBar(stringResource(R.string.finish_sent))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            done.summary?.let { SummaryCard(it) }
            if (done.queued) Notice(stringResource(R.string.finish_queued)) else energy()
            val report = done.result?.adaptation
            if (report != null) {
                // A plan the user wrote is not adapted by TRAZO: what follows is a reading of the session.
                SectionTitle(stringResource(if (report.manual || report.locked) R.string.finish_session_reading else R.string.finish_adaptation))
                if (report.applied.isEmpty() && !report.locked && !report.manual)
                    Text(stringResource(R.string.finish_reviewed_kept), style = MaterialTheme.typography.titleMedium)
                // Without Premium the description of the session is still given; "none" means there was no reading to show.
                if (!report.locked || report.sessionAction != "none") report.sessionExplanation?.takeIf { it.isNotBlank() }?.let { Text(it) }
                if (report.locked) Notice(stringResource(R.string.finish_adaptation_locked))
                val names = done.result.session.exercises.associate { it.exerciseId to it.name }
                WorkoutViewModel.groupAdvice(report.exercises).forEach { same ->
                    TrazoCard {
                        val about = same.mapNotNull { names[it.exerciseId] }.joinToString(", ")
                        if (about.isNotEmpty()) Text(about, color = TrazoPalette.TextSecondary, style = if (same.size == 1) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodySmall)
                        Text(same.first().explanation)
                        // One load for all is said once; different ones say whose each is.
                        val loads = same.mapNotNull { advice -> advice.nextLoadKg?.let { advice.exerciseId to it } }
                        val shared = loads.size == same.size && loads.map { it.second }.distinct().size == 1
                        (if (shared) loads.take(1) else loads).forEach { (id, load) ->
                            val target = stringResource(if (report.manual) R.string.finish_suggested_load else R.string.session_target_load, WorkoutViewModel.formatKg(load))
                            Text(if (shared || same.size == 1) target else "${names[id].orEmpty()} · $target", color = TrazoPalette.Link)
                        }
                        advice?.let { vm ->
                            same.forEach { LoadAdviceLine(vm, it.exerciseId, name = names[it.exerciseId].takeIf { same.size > 1 }) }
                        }
                    }
                }
                if (report.applied.isNotEmpty()) {
                    // The engine recalculated the rest of the block with this session: say it, with what changed.
                    SectionTitle(stringResource(R.string.finish_applied))
                    Text(stringResource(R.string.finish_recalculated, report.applied.size), color = TrazoPalette.Link)
                    report.applied.forEach { Text("• ${it.explanation}") }
                }
                if (report.notes.isNotEmpty()) {
                    SectionTitle(stringResource(R.string.finish_notes_title))
                    report.notes.forEach { Notice(it) }
                }
            }
        }
        TrazoButton(onClick = onExit, modifier = Modifier.fillMaxWidth().padding(16.dp).heightIn(min = MinTouch)) { Text(stringResource(R.string.finish_back_to_plan)) }
    }
}

@Composable
private fun SummaryCard(summary: WorkoutSummary) {
    com.trazo.android.ui.journal.HeroCard(stroke = false) {
        Text(stringResource(R.string.session_done), style = MaterialTheme.typography.headlineSmall)
        com.trazo.android.ui.theme.TrazoStroke(Modifier.padding(top = 2.dp, bottom = 12.dp), width = 96.dp)
        if (summary.volumeKg > 0)
            SummaryFigure(WorkoutViewModel.formatKg((summary.volumeKg * com.trazo.android.ui.journal.entrance(summary.volumeKg)).toLong().toDouble()) + "\u00A0kg", stringResource(R.string.xp_stat_volume), Modifier.fillMaxWidth(), big = true)
        Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SummaryFigure(summary.sets.toString(), pluralStringResource(R.plurals.finish_sets, summary.sets), Modifier.weight(1f))
            SummaryFigure(summary.exercises.toString(), pluralStringResource(R.plurals.finish_exercises, summary.exercises), Modifier.weight(1f))
            summary.minutes?.let { SummaryFigure(it.toString(), pluralStringResource(R.plurals.finish_minutes_label, it), Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun SummaryFigure(value: String, label: String, modifier: Modifier, big: Boolean = false) {
    Column(modifier.padding(vertical = 4.dp), horizontalAlignment = Alignment.Start) {
        Text(value, style = if (big) MaterialTheme.typography.displaySmall else MaterialTheme.typography.headlineMedium)
        Text(label, color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.labelMedium)
    }
}

/** Which day the workout happened: today by default, yesterday, or any earlier day. Registering late never changes when it happened. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun WhenPicker(selected: java.time.LocalDate?, first: java.time.LocalDate?, onChange: (java.time.LocalDate?) -> Unit) {
    val today = java.time.LocalDate.now()
    var picking by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val key = when (selected) {
        null, today -> "today"
        today.minusDays(1) -> "yesterday"
        else -> "other"
    }
    Text(stringResource(R.string.finish_when))
    ChipGroup(
        // Days from before the plan are not offered.
        listOfNotNull(
            "today",
            "yesterday".takeIf { first == null || !today.minusDays(1).isBefore(first) },
            "other".takeIf { first == null || today.minusDays(1).isAfter(first) }
        ), setOf(key),
        { k ->
            when (k) {
                "today" -> context.getString(R.string.finish_when_today)
                "yesterday" -> context.getString(R.string.finish_when_yesterday)
                else -> if (key == "other" && selected != null) formatDate(selected.toString()) else context.getString(R.string.finish_when_other)
            }
        },
        { k ->
            when (k) {
                "today" -> onChange(null)
                "yesterday" -> onChange(today.minusDays(1))
                else -> picking = true
            }
        }
    )
    if (key != "today") Text(stringResource(R.string.finish_when_hint), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
    if (picking) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = (selected ?: today).atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli(),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                    val day = java.time.Instant.ofEpochMilli(utcTimeMillis).atZone(java.time.ZoneOffset.UTC).toLocalDate()
                    return !day.isAfter(today) && (first == null || !day.isBefore(first))
                }
            }
        )
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { onChange(java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneOffset.UTC).toLocalDate()) }
                    picking = false
                }) { Text(stringResource(R.string.finish_when_ok)) }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text(stringResource(R.string.cancel)) } }
        ) { DatePicker(state) }
    }
}
