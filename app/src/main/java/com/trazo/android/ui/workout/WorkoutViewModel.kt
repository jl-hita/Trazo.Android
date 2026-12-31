package com.trazo.android.ui.workout

import androidx.lifecycle.ViewModel
import com.trazo.android.data.net.ErrorKind
import com.trazo.android.R
import com.trazo.android.diagnostics.launchGuarded
import androidx.lifecycle.viewModelScope
import com.trazo.android.data.local.DraftSet
import com.trazo.android.data.local.WorkoutDraftStore
import com.trazo.android.data.model.*
import com.trazo.android.data.net.ApiError
import com.trazo.android.data.net.ApiResult
import com.trazo.android.data.repo.ExerciseFilters
import com.trazo.android.data.repo.ExerciseRepository
import com.trazo.android.data.repo.LogOutcome
import com.trazo.android.data.repo.PlanRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SetEntry(
    val weight: String = "", val reps: String = "", val rir: String = "", val done: Boolean = false,
    /** What followed this set in a technique, in order; the last one may be the segment still to do. */
    val segments: List<SetEntry> = emptyList()
) {
    /**
     * Whether the set is done for everything that counts it (the progress, the result of the session, what is sent): marked done AND with
     * its repetitions. A set marked done whose repetitions were then cleared is not done: it must not be counted in one place and dropped
     * in another.
     */
    val counts: Boolean get() = done && WorkoutViewModel.parseReps(reps) != null
}

data class ExerciseEntry(val exercise: ExerciseView, val sets: List<SetEntry>)

data class RestTimer(val totalSeconds: Int, val remainingSeconds: Int)

data class AlternativesState(
    val exerciseId: String,
    val loading: Boolean = true,
    val items: List<AlternativeView> = emptyList(),
    val message: String? = null,
    val error: ApiError? = null,
    /** A replacement has been sent and the server has not answered yet. */
    val swapping: Boolean = false
)

data class AddExerciseState(
    val query: String = "",
    val results: List<ExerciseListItem> = emptyList(),
    val searching: Boolean = false,
    val error: ApiError? = null
)

sealed interface FinishState {
    data object Idle : FinishState
    data object Sending : FinishState
    data class Done(val result: LogResult?, val queued: Boolean, val summary: WorkoutSummary? = null) : FinishState
    data class Failed(val error: ApiError) : FinishState
}

data class WorkoutState(
    val session: SessionView? = null,
    /** The session is being read from what the phone holds. */
    val restoring: Boolean = false,
    val entries: List<ExerciseEntry> = emptyList(),
    val rest: RestTimer? = null,
    val alternatives: AlternativesState? = null,
    val swapError: ApiError? = null,
    /** The picker that adds an exercise to this session only. */
    val adding: AddExerciseState? = null,
    val finish: FinishState = FinishState.Idle,
    /** The answers about each muscle, by muscle name. */
    val muscles: Map<String, MuscleFeedbackRequest> = emptyMap(),
    /** What was marked on each exercise, by id: "mild" or "strong" discomfort, or "pain". */
    val discomfort: Map<String, String> = emptyMap(),
    /** The next weights answered in this workout, by exercise id. */
    val loadAnswers: Map<String, LoadAnswerRequest> = emptyMap(),
    /** What was answered the last time this workout was finished, when it came back to be corrected. */
    val savedForm: com.trazo.android.data.local.DraftForm? = null,
    /** The first day this workout can be dated (the start of the plan); null while unknown. */
    val firstDay: java.time.LocalDate? = null
) {
    val allSets: Int get() = entries.sumOf { it.sets.size }
    val doneSets: Int get() = entries.sumOf { e -> e.sets.count { it.counts } }
}

class FinishForm(
    val sessionRpe: Double? = null,
    val pain: Boolean = false,
    val notes: String = "",
    val reason: String = "None",
    /** The day the workout happened when it was not today (a late registration); null means now. */
    val performedOn: java.time.LocalDate? = null
)

/** Records the real sets of one session, runs the rest timer and sends the log (or queues it when offline). */
class WorkoutViewModel(
    private val plans: PlanRepository,
    private val drafts: WorkoutDraftStore,
    private val sessionId: String,
    io: CoroutineDispatcher = Dispatchers.IO,
    private val exercises: ExerciseRepository? = null,
    /** Alerts the user when the rest ends while the app is not in view. */
    private val alarms: com.trazo.android.rest.RestAlarmScheduler = com.trazo.android.rest.RestAlarmScheduler.None,
    private val clock: () -> Long = System::currentTimeMillis
) : ViewModel() {
    // One writer thread keeps the drafts in order; typing never waits for the disk.
    @OptIn(ExperimentalCoroutinesApi::class)
    private val draftWriter = io.limitedParallelism(1)
    private val _state = MutableStateFlow(WorkoutState())
    val state: StateFlow<WorkoutState> = _state.asStateFlow()
    private var timer: Job? = null
    private var restEndsAt = 0L
    /** When the first set was marked in this run of the screen; unknown after the app was closed. */
    private var startedAt = 0L

    /** Whether anything was ever logged, as far as the phone knows; when it cannot tell, it says yes and the question is asked. */
    val hasTrainedBefore: Boolean
        get() {
            val week = plans.week.value ?: return true
            if (week.weekNumber > 1 || week.sessions.any { it.log != null }) return true
            return _state.value.entries.any { it.exercise.lastPerformance != null }
        }

    /** Where the exercise explanations come from (null in tests that do not need them). */
    val catalog: ExerciseRepository? get() = exercises

    init {
        val session = plans.session(sessionId)
        if (session != null) open(session) else restore(io)
    }

    /** The technique of every exercise of the workout stays readable if the connection is lost halfway. */
    private fun keepExercises(session: SessionView) {
        val repo = exercises ?: return
        viewModelScope.launchGuarded(R.string.feature_workout) { repo.keepForOffline(session.exercises.map { it.exerciseId }) }
    }

    private fun open(session: SessionView) {
        val draft = drafts.load(sessionId)
        _state.value = WorkoutState(
            session, entries = buildEntries(session, draft?.sets.orEmpty()),
            muscles = draft?.muscles.orEmpty(), discomfort = draft?.discomfort.orEmpty(), savedForm = draft?.form,
            loadAnswers = draft?.loadAnswers.orEmpty().associateBy { it.exerciseId }
        )
        keepExercises(session)
        findFirstDay()
    }

    /** The server refuses a workout from before the plan: those days are not offered. Unknown (null) offers every past day. */
    private fun findFirstDay() {
        viewModelScope.launchGuarded(R.string.feature_workout, onFailure = { }) {
            val first = (plans.currentPlan() as? ApiResult.Success)?.value?.value?.earliestLogDate ?: return@launchGuarded
            _state.update { it.copy(firstDay = runCatching { java.time.LocalDate.parse(first) }.getOrNull()) }
        }
    }

    /** The app was closed in the middle of the workout, perhaps without a connection: the cached week or the draft has it. */
    private fun restore(io: CoroutineDispatcher) {
        _state.value = WorkoutState(restoring = true)
        viewModelScope.launchGuarded(R.string.feature_workout, onFailure = { _state.update { it.copy(restoring = false) } }) {
            val found = plans.recall(sessionId) ?: withContext(io) { drafts.load(sessionId)?.session }
            if (found != null) open(found) else _state.update { it.copy(restoring = false) }
        }
    }

    /** Choosing the selected answer again removes it: every question can be left unanswered. */
    fun answerRecovery(muscle: String, value: String) = answer(muscle) { it.copy(recovery = value.takeUnless { v -> v == it.recovery }) }

    fun answerWorkload(muscle: String, value: String) = answer(muscle) { it.copy(workload = value.takeUnless { v -> v == it.workload }) }

    private fun answer(muscle: String, change: (MuscleFeedbackRequest) -> MuscleFeedbackRequest) {
        _state.update { s ->
            val next = change(s.muscles[muscle] ?: MuscleFeedbackRequest())
            s.copy(muscles = if (next.isEmpty) s.muscles - muscle else s.muscles + (muscle to next))
        }
        saveDraft()
    }

    fun toggleDiscomfort(exerciseId: String, value: String) {
        _state.update { s ->
            val marks = if (s.discomfort[exerciseId] == value) s.discomfort - exerciseId else s.discomfort + (exerciseId to value)
            // A mark on the exercise takes back a heavier weight already put in the fields; removing it puts it again.
            val answer = s.loadAnswers[exerciseId]
            s.copy(discomfort = marks, entries = s.entries.map { e ->
                if (e.exercise.exerciseId != exerciseId || answer == null) e
                else NextLoad.applied(e, s.session?.manual == true, marks[exerciseId] != null, answer, answer)
            })
        }
        saveDraft()
    }

    /**
     * Keeps what was answered about the next weight ([nextKg] null: not known) and, where it can be used today, puts it in the sets
     * still to do. An answer that does not go the way asked is not kept. Nothing waits for an answer: the workout goes on without it.
     */
    fun answerNextLoad(exerciseId: String, nextKg: Double?): NextLoadCheck {
        val entry = _state.value.entries.firstOrNull { it.exercise.exerciseId == exerciseId } ?: return NextLoadCheck.NotAsked
        val question = entry.exercise.lastPerformance?.loadQuestion ?: return NextLoadCheck.NotAsked
        val check = if (nextKg == null) NextLoadCheck.Ok else NextLoad.check(question, nextKg)
        if (check != NextLoadCheck.Ok) return check
        val answer = LoadAnswerRequest(exerciseId, question.fromKg, question.direction, nextKg)
        _state.update { s ->
            s.copy(loadAnswers = s.loadAnswers + (exerciseId to answer), entries = s.entries.map { e ->
                if (e.exercise.exerciseId != exerciseId) e
                else NextLoad.applied(e, s.session?.manual == true, s.discomfort[exerciseId] != null, s.loadAnswers[exerciseId], answer)
            })
        }
        saveDraft()
        return check
    }

    fun updateSet(exerciseId: String, index: Int, transform: (SetEntry) -> SetEntry) {
        _state.update { s ->
            s.copy(entries = s.entries.map { e ->
                if (e.exercise.exerciseId != exerciseId) e else e.copy(sets = e.sets.mapIndexed { i, set ->
                    // Clearing the repetitions of a set that was marked done takes the mark away: it would otherwise be shown as done and lost.
                    if (i == index) transform(set).let { changed -> if (changed.done && WorkoutViewModel.parseReps(changed.reps) == null) changed.copy(done = false) else changed } else set
                })
            })
        }
        saveDraft()
    }

    /** Marks a set done (it needs repetitions, as the API requires) and starts the rest timer of that exercise. */
    fun toggleDone(exerciseId: String, index: Int) {
        val entry = _state.value.entries.firstOrNull { it.exercise.exerciseId == exerciseId } ?: return
        val set = entry.sets.getOrNull(index) ?: return
        if (!set.done && parseReps(set.reps) == null) return
        updateSet(exerciseId, index) { it.copy(done = !it.done) }
        if (set.done) return
        if (startedAt == 0L) startedAt = clock()
        carryWeight(exerciseId, index)
        if (carried(entry, index) != null) continueTechnique(exerciseId, index) else restAfter(exerciseId, index)
    }

    /** The weight just lifted is offered in the sets that follow and were not touched: empty, or still with the starting proposal. */
    private fun carryWeight(exerciseId: String, index: Int) {
        val entry = entryOf(exerciseId) ?: return
        val weight = entry.sets.getOrNull(index)?.weight?.takeIf { entry.exercise.mode.asksForWeight && parseWeight(it) != null } ?: return
        val proposed = proposedLoad(entry.exercise, _state.value.session?.manual == true)?.let(::formatKg).orEmpty()
        entry.sets.forEachIndexed { i, set ->
            if (i > index && !set.done && set.weight != weight && (set.weight.isBlank() || set.weight == proposed))
                updateSet(exerciseId, i) { it.copy(weight = weight) }
        }
    }

    /**
     * Moves the weight of the sets still to do by [delta]: the next one and those that carry the same weight as it. An empty field
     * only goes up, from zero.
     */
    fun stepWeight(exerciseId: String, delta: Double) {
        val entry = entryOf(exerciseId) ?: return
        val index = entry.sets.indexOfFirst { !it.done }
        if (index < 0 || !entry.exercise.mode.asksForWeight) return
        val from = entry.sets[index].weight
        val base = parseWeight(from) ?: if (from.isBlank() && delta > 0) 0.0 else return
        val next = formatKg((base + delta).coerceIn(0.0, 1000.0))
        entry.sets.forEachIndexed { i, set -> if (i >= index && !set.done && set.weight == from) updateSet(exerciseId, i) { it.copy(weight = next) } }
    }

    /** Writes in the next set what was done in the same set last time and marks it done. The RIR is today's, so it is left alone. */
    fun repeatLast(exerciseId: String) {
        val entry = entryOf(exerciseId) ?: return
        val index = entry.sets.indexOfFirst { !it.done }
        val last = repeatable(entry, index) ?: return
        updateSet(exerciseId, index) { set ->
            set.copy(
                weight = last.weightKg?.takeIf { entry.exercise.mode.asksForWeight }?.let(::formatKg) ?: set.weight,
                reps = last.repetitions.toString()
            )
        }
        toggleDone(exerciseId, index)
    }

    fun updateSegment(exerciseId: String, index: Int, segment: Int, transform: (SetEntry) -> SetEntry) =
        updateSet(exerciseId, index) { set -> set.copy(segments = set.segments.mapIndexed { i, s -> if (i == segment) transform(s) else s }) }

    /** Marks a segment done and either offers the next one after its short rest or starts the normal rest. */
    fun toggleSegment(exerciseId: String, index: Int, segment: Int) {
        val set = entryOf(exerciseId)?.sets?.getOrNull(index) ?: return
        val target = set.segments.getOrNull(segment) ?: return
        if (!target.done && parseReps(target.reps) == null) return
        updateSegment(exerciseId, index, segment) { it.copy(done = !it.done) }
        if (!target.done) continueTechnique(exerciseId, index)
    }

    /** Offers one more segment even if the rule of the technique says it is over: the user decides. */
    fun addSegment(exerciseId: String, index: Int) {
        val entry = entryOf(exerciseId) ?: return
        val technique = carried(entry, index) ?: return
        val set = entry.sets.getOrNull(index) ?: return
        if (set.segments.size >= technique.maxSegments || set.segments.any { !it.done }) return
        updateSet(exerciseId, index) { it.copy(segments = it.segments + pendingSegment(technique, it)) }
    }

    /** The user stops here: the segment not done is dropped and the normal rest starts. */
    fun finishSet(exerciseId: String, index: Int) {
        updateSet(exerciseId, index) { it.copy(segments = it.segments.filter { s -> s.done }) }
        restAfter(exerciseId, index)
    }

    private fun entryOf(exerciseId: String) = _state.value.entries.firstOrNull { it.exercise.exerciseId == exerciseId }

    private fun continueTechnique(exerciseId: String, index: Int) {
        val entry = entryOf(exerciseId) ?: return
        val technique = carried(entry, index) ?: return
        val set = entry.sets.getOrNull(index) ?: return
        val pending = set.segments.any { !it.done }
        val another = pending || Techniques.wantsAnother(
            technique, parseReps(entry.sets.first().reps), parseReps(set.reps), set.segments.mapNotNull { parseReps(it.reps) }
        )
        if (!another) return restAfter(exerciseId, index)
        if (!pending) updateSet(exerciseId, index) { it.copy(segments = it.segments + pendingSegment(technique, it)) }
        startRest(technique.restSeconds)
    }

    /**
     * The rest after a finished set. Inside a superset the next exercise follows at once (or after the short rest the plan sets
     * between them) and the long rest comes after the last one of the round.
     */
    private fun restAfter(exerciseId: String, index: Int) {
        val exercise = entryOf(exerciseId)?.exercise ?: return
        val superset = exercise.supersetGroup?.let { group -> _state.value.session?.supersets?.firstOrNull { it.group == group } }
        if (isLastOfRound(_state.value.entries, exerciseId, index)) startRest(superset?.restAfterRoundSeconds ?: exercise.restSeconds)
        else if (superset != null) startRest(superset.restBetweenSeconds)
    }

    fun startRest(seconds: Int) {
        timer?.cancel()
        if (seconds <= 0) { alarms.cancel(); _state.update { it.copy(rest = null) }; return }
        _state.update { it.copy(rest = RestTimer(seconds, seconds)) }
        restEndsAt = clock() + seconds * 1000L
        alarms.schedule(restEndsAt)
        timer = viewModelScope.launchGuarded(R.string.feature_workout) {
            var left = seconds
            while (left > 0) {
                delay(1000)
                left--
                _state.update { it.copy(rest = it.rest?.copy(remainingSeconds = left)) }
            }
        }
    }

    fun adjustRest(deltaSeconds: Int) {
        val rest = _state.value.rest ?: return
        startRest((rest.remainingSeconds + deltaSeconds).coerceAtLeast(0).coerceAtMost(900))
    }

    /** Plans the alert again on coming back to the screen: the user may have just allowed exact alarms. */
    fun replanRestAlert() {
        if (_state.value.rest != null && restEndsAt > clock()) alarms.schedule(restEndsAt)
    }

    fun skipRest() { timer?.cancel(); alarms.cancel(); _state.update { it.copy(rest = null) } }

    fun showAlternatives(exerciseId: String) {
        _state.update { it.copy(alternatives = AlternativesState(exerciseId), swapError = null) }
        viewModelScope.launchGuarded(R.string.feature_workout, onFailure = { _state.update { it.copy(alternatives = it.alternatives?.copy(loading = false, error = ApiError(ErrorKind.Unknown))) } }) {
            val next = when (val r = plans.alternatives(sessionId, exerciseId)) {
                is ApiResult.Success -> AlternativesState(exerciseId, false, r.value.alternatives, r.value.message)
                is ApiResult.Failure -> AlternativesState(exerciseId, false, error = r.error)
            }
            _state.update { if (it.alternatives?.exerciseId == exerciseId) it.copy(alternatives = next) else it }
        }
    }

    fun openAddExercise() {
        if (exercises == null) return
        _state.update { it.copy(adding = AddExerciseState()) }
        searchToAdd("")
    }

    fun closeAddExercise() = _state.update { it.copy(adding = null) }

    fun searchToAdd(query: String) {
        val repo = exercises ?: return
        _state.update { it.copy(adding = it.adding?.copy(query = query, searching = true, error = null)) }
        viewModelScope.launchGuarded(R.string.feature_workout, onFailure = { _state.update { s -> s.copy(adding = s.adding?.copy(results = emptyList(), searching = false)) } }) {
            val result = repo.search(ExerciseFilters(query = query), page = 1, pageSize = 20)
            _state.update { s ->
                val adding = s.adding
                // A newer query may have been typed meanwhile: ignore the stale answer.
                if (adding == null || adding.query != query) s
                else s.copy(adding = when (result) {
                    is ApiResult.Success -> adding.copy(results = result.value.items, searching = false)
                    is ApiResult.Failure -> adding.copy(results = emptyList(), searching = false, error = result.error)
                })
            }
        }
    }

    /** Adds the exercise to this session only (the server never repeats it in other sessions); what was typed is kept. */
    fun addExercise(item: ExerciseListItem) {
        viewModelScope.launchGuarded(R.string.feature_workout, onFailure = { _state.update { it.copy(adding = it.adding?.copy(error = ApiError(ErrorKind.Unknown))) } }) {
            when (val r = plans.addExercise(sessionId, item.id)) {
                is ApiResult.Success -> {
                    _state.update { s ->
                        val keep = s.entries.associateBy { it.exercise.exerciseId }
                        s.copy(
                            session = r.value, adding = null,
                            entries = r.value.exercises.map { ex -> keep[ex.exerciseId]?.copy(exercise = ex) ?: freshEntry(ex, r.value.manual) }
                        )
                    }
                    saveDraft()
                }
                is ApiResult.Failure -> _state.update { it.copy(adding = it.adding?.copy(error = r.error)) }
            }
        }
    }

    fun dismissAlternatives() = _state.update { it.copy(alternatives = null, swapError = null) }

    fun swap(exerciseId: String, replacementId: String, remainingBlock: Boolean) {
        if (_state.value.alternatives?.swapping == true) return
        _state.update { it.copy(alternatives = it.alternatives?.copy(swapping = true), swapError = null) }
        viewModelScope.launchGuarded(R.string.feature_workout, onFailure = { _state.update { it.copy(alternatives = it.alternatives?.copy(swapping = false), swapError = ApiError(ErrorKind.Unknown)) } }) {
            when (val r = plans.swap(sessionId, exerciseId, replacementId, remainingBlock)) {
                is ApiResult.Success -> _state.update { s ->
                    // Keep what was typed for the exercises that did not change; the swapped one starts fresh.
                    val keep = s.entries.associateBy { it.exercise.exerciseId }
                    s.copy(
                        session = r.value, alternatives = null, swapError = null,
                        entries = r.value.exercises.map { ex -> keep[ex.exerciseId]?.copy(exercise = ex) ?: freshEntry(ex, r.value.manual) }
                    )
                }
                is ApiResult.Failure -> _state.update { it.copy(alternatives = it.alternatives?.copy(swapping = false), swapError = r.error) }
            }
            saveDraft()
        }
    }

    /**
     * Submits a snapshot of the current entries. A queued offline result counts as safely handed off because the repository
     * has persisted it; only then is the editable draft deleted. A rejected request keeps the draft so the user can correct
     * the data and retry. The Sending guard prevents double taps from creating competing submissions.
     */
    fun finish(form: FinishForm) {
        val s = _state.value
        val session = s.session ?: return
        if (s.finish is FinishState.Sending) return
        _state.update { it.copy(finish = FinishState.Sending) }
        viewModelScope.launchGuarded(R.string.feature_workout, onFailure = { _state.update { it.copy(finish = FinishState.Failed(ApiError(ErrorKind.Unknown))) } }) {
            val request = buildLogRequest(s.entries, form, muscles = s.muscles, discomfort = s.discomfort, loadAnswers = s.loadAnswers)
            val outcome = plans.submitLog(session.id, request)
            val next = when (outcome) {
                is LogOutcome.Sent -> FinishState.Done(outcome.result, queued = false, summary = summaryOf(s, form))
                LogOutcome.Queued -> FinishState.Done(null, queued = true, summary = summaryOf(s, form))
                is LogOutcome.Rejected -> FinishState.Failed(outcome.error)
            }
            if (next is FinishState.Done) { withContext(draftWriter) { drafts.delete(session.id) }; timer?.cancel(); alarms.cancel() }
            _state.update { it.copy(finish = next, rest = if (next is FinishState.Done) null else it.rest) }
        }
    }

    private fun summaryOf(state: WorkoutState, form: FinishForm): WorkoutSummary {
        // A workout registered on another day says nothing about how long it took.
        val minutes = startedAt.takeIf { it > 0 && form.performedOn == null }?.let { ((clock() - it) / 60_000).toInt() }?.takeIf { it in 1..600 }
        return WorkoutSummaries.of(state.entries, minutes)
    }

    fun dismissFinishError() = _state.update { it.copy(finish = FinishState.Idle) }

    private fun saveDraft() {
        val state = _state.value
        val sets = state.entries.flatMap { e ->
            e.sets.flatMapIndexed { i, set ->
                listOf(DraftSet(e.exercise.exerciseId, i + 1, set.weight, set.reps, set.rir, set.done)) +
                    set.segments.mapIndexed { k, s -> DraftSet(e.exercise.exerciseId, i + 1, s.weight, s.reps, s.rir, s.done, k + 1) }
            }
        }
        // Not tied to viewModelScope: leaving the screen right after typing must still persist the last edit.
        CoroutineScope(draftWriter).launchGuarded(R.string.feature_workout) { drafts.save(sessionId, sets, state.muscles, state.discomfort, state.session, state.savedForm, state.loadAnswers.values.toList()) }
    }

    override fun onCleared() { timer?.cancel(); alarms.cancel() }

    companion object {
        const val WEIGHT_STEP = 2.5

        /** The set of last time that the set at [index] can repeat, when there is one with its repetitions. */
        fun repeatable(entry: ExerciseEntry, index: Int): LastSetView? =
            entry.exercise.lastPerformance?.sets?.firstOrNull { it.setNumber == index + 1 && it.repetitions != null }

        /**
         * Which exercise of a superset comes after the set [set] of the one at [position]: the next of the group that still has that
         * set, or the first of the group with a later one. Null outside a superset or when the group is over.
         */
        fun supersetTurn(entries: List<ExerciseEntry>, position: Int, set: Int): Int? {
            val group = entries.getOrNull(position)?.exercise?.supersetGroup ?: return null
            val members = entries.indices.filter { entries[it].exercise.supersetGroup == group }
            return members.firstOrNull { it > position && entries[it].sets.size > set }
                ?: members.firstOrNull { entries[it].sets.size > set + 1 }?.takeIf { it != position }
        }

        /**
         * True when the set at [index] closes its round: no later exercise of the same superset still has a set in it (one with
         * fewer sets drops out of the last rounds). Always true outside a superset.
         */
        fun isLastOfRound(entries: List<ExerciseEntry>, exerciseId: String, index: Int): Boolean {
            val i = entries.indexOfFirst { it.exercise.exerciseId == exerciseId }
            if (i < 0) return true
            val group = entries[i].exercise.supersetGroup ?: return true
            return entries.drop(i + 1).takeWhile { it.exercise.supersetGroup == group }.none { it.sets.size > index }
        }

        /** The technique of the set at [index], or null when it is a straight set. */
        fun carried(entry: ExerciseEntry, index: Int): TechniqueView? =
            entry.exercise.technique?.takeIf { Techniques.carries(it, index, entry.sets.size) }

        /** The next segment, with the load it starts from. */
        fun pendingSegment(technique: TechniqueView, set: SetEntry): SetEntry {
            val previous = parseWeight(set.segments.lastOrNull()?.weight ?: set.weight)
            return SetEntry(weight = Techniques.segmentLoad(technique, previous)?.let(::formatKg).orEmpty())
        }

        /** [manual]: a session of a plan the user wrote. */
        fun freshEntry(ex: ExerciseView, manual: Boolean = false) = ExerciseEntry(
            ex, List(ex.sets) { SetEntry(weight = proposedLoad(ex, manual)?.let(::formatKg).orEmpty()) }
        )

        /**
         * The load to start with: the engine's target when it has one, else the proposal made from the last time (repeat the
         * heaviest load, or one increment more when every set reached the top of the range), else the last load used.
         *
         * In a plan the user wrote ([manual]) a change of load is only theirs once they accept it, so the fields take nothing but
         * their target (written when they accepted it) or a repetition the server states as such: no proposal, nothing taken from
         * another exercise, nothing guessed from the sets.
         */
        fun proposedLoad(ex: ExerciseView, manual: Boolean = false): Double? =
            if (!ex.mode.asksForWeight) null
            else if (manual) ex.targetLoadKg
                ?: ex.lastPerformance?.takeIf { !it.adviceWithheld && it.suggestionBasis == "repeat" }?.suggestedLoadKg
            // After a long break the old load is not put in the fields: the user finds it again.
            // Nor when a lighter load is called for and which one is not known: the last one would be the heavy one.
            else ex.targetLoadKg ?: ex.lastPerformance?.takeIf {
                !it.adviceWithheld && it.suggestionBasis != "recalibrate" && it.loadGuidance != "lower_available"
            }?.let { last ->
                last.suggestedLoadKg ?: last.sets.mapNotNull { it.weightKg }.maxOrNull()
            }

        /** The muscles whose recovery is asked on the exercise at [index]: those no earlier exercise of the session trains. */
        fun recoveryQuestions(entries: List<ExerciseEntry>, index: Int): List<String> {
            val earlier = entries.take(index).flatMap { it.exercise.primaryMuscles }.toSet()
            return entries.getOrNull(index)?.exercise?.primaryMuscles.orEmpty().distinct().filterNot { it in earlier }
        }

        /** The muscles whose work is asked on the exercise at [index]: it is their last one and every set of them is done. */
        fun workloadQuestions(entries: List<ExerciseEntry>, index: Int): List<String> {
            val later = entries.drop(index + 1).flatMap { it.exercise.primaryMuscles }.toSet()
            return entries.getOrNull(index)?.exercise?.primaryMuscles.orEmpty().distinct().filter { muscle ->
                muscle !in later && entries.filter { muscle in it.exercise.primaryMuscles }.all { e -> e.sets.all { it.counts } }
            }
        }

        /**
         * The answers that are sent. How recovered a muscle was counts even when its exercises were then left undone (it may be
         * why); how much work it was only once something of it was done.
         */
        fun muscleFeedbackFor(entries: List<ExerciseEntry>, muscles: Map<String, MuscleFeedbackRequest>): Map<String, MuscleFeedbackRequest>? =
            muscles.mapNotNull { (muscle, answer) ->
                val own = entries.filter { muscle in it.exercise.primaryMuscles }
                if (own.isEmpty()) return@mapNotNull null
                val kept = if (own.any { e -> e.sets.any { it.counts } }) answer else answer.copy(workload = null)
                if (kept.isEmpty) null else muscle to kept
            }.toMap().ifEmpty { null }

        /** The mark of an exercise that hurt. It is sent on its sets, apart from the discomfort answers and the session switch. */
        const val PAIN = "pain"

        /** The marks of a log as the workout screen keeps them. */
        fun discomfortOf(request: LogSessionRequest): Map<String, String> = marksOf(request.exerciseFeedback) +
            request.sets.filter { it.painReported || it.skippedReason == PAIN }.associate { it.exerciseId to PAIN }

        private fun marksOf(feedback: Map<String, ExerciseFeedbackRequest>?): Map<String, String> = feedback.orEmpty()
            .mapNotNull { (id, answer) ->
                (if (answer.pain == true) PAIN else answer.discomfort?.takeIf { it != "none" })?.let { id to it }
            }.toMap()

        /** The marks of a log taken back to be corrected. */
        fun marksOf(log: LogView): Map<String, String> = marksOf(log.exerciseFeedback) +
            log.sets.filter { it.pain || it.skippedReason == PAIN }.associate { it.exerciseId to PAIN }

        /** The sets of a log as the workout screen keeps them while they are edited. */
        fun draftOf(request: LogSessionRequest): List<DraftSet> = request.sets.map {
            DraftSet(
                it.exerciseId, it.setNumber, it.weightKg?.let(::formatKg).orEmpty(), it.repetitions?.toString().orEmpty(),
                it.rir?.let(::formatKg).orEmpty(), it.completed, it.segment ?: 0
            )
        }

        /** The same advice text for several exercises is one entry with all of them, in the order received. */
        fun groupAdvice(advice: List<com.trazo.android.data.model.ExerciseAdviceView>) = advice.groupBy { it.explanation }.values.toList()

        fun formOf(log: LogView) = com.trazo.android.data.local.DraftForm(
            log.nonCompletionReason.takeUnless { it == "None" }, log.sessionRpe, log.painReported, log.notes, log.performedOn
        )

        fun formOf(request: LogSessionRequest) = com.trazo.android.data.local.DraftForm(
            request.nonCompletionReason.takeUnless { it == "None" }, request.sessionRpe, request.painReported, request.notes,
            // The request holds the instant: the day is the one it was on this phone.
            request.performedAt?.let { at ->
                runCatching { java.time.Instant.parse(at).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString() }.getOrNull()
            }
        )

        fun draftOf(log: LogView): List<DraftSet> = log.sets.map {
            DraftSet(
                it.exerciseId, it.setNumber, it.weightKg?.let(::formatKg).orEmpty(), it.repetitions?.toString().orEmpty(),
                it.rir?.let(::formatKg).orEmpty(), it.completed, it.segment
            )
        }

        fun buildEntries(session: SessionView, draft: List<DraftSet>): List<ExerciseEntry> = session.exercises.map { ex ->
            val mine = draft.filter { it.exerciseId == ex.exerciseId }
            val saved = mine.filter { it.segment == 0 }.associateBy { it.setNumber }
            val base = freshEntry(ex, session.manual)
            base.copy(sets = base.sets.mapIndexed { i, set ->
                saved[i + 1]?.let { main ->
                    val segments = mine.filter { it.setNumber == i + 1 && it.segment > 0 }.sortedBy { it.segment }
                    SetEntry(main.weight, main.reps, main.rir, main.done, segments.map { SetEntry(it.weight, it.reps, it.rir, it.done) })
                } ?: set
            })
        }

        /** A weight (or any decimal) as the user's language writes it: "62,5" in Spanish, "62.5" in English. */
        fun formatKg(value: Double): String = com.trazo.android.ui.common.Labels.decimal(value)

        /** Accepts a comma or a dot as decimal separator; returns null for empty or out-of-range input. */
        fun parseWeight(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it in 0.0..1000.0 }
        fun parseReps(text: String): Int? = text.trim().toIntOrNull()?.takeIf { it in 0..100 }
        fun parseRir(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it in 0.0..10.0 }

        private val skipReasonFor = mapOf(
            "Time" to "time", "Fatigue" to "fatigue", "Equipment" to "equipment",
            "Motivation" to "motivation", "Illness" to "illness", "Other" to "other"
        )

        /**
         * The instant to send when the user says the workout happened on another day: that day at the current time of day, in the
         * device zone. Today (or nothing chosen) sends nothing: the repository stamps the moment the workout ends.
         */
        fun performedAtFor(day: java.time.LocalDate?, now: java.time.ZonedDateTime = java.time.ZonedDateTime.now()): String? {
            if (day == null || day == now.toLocalDate()) return null
            if (day.isAfter(now.toLocalDate())) return null
            return day.atTime(now.toLocalTime()).atZone(now.zone).toInstant().toString()
        }

        /**
         * What is told about exercises apart from their sets. One still in the session says its discomfort once something of it was
         * done (its pain travels on the sets). One that was swapped out while training keeps what was marked on it.
         */
        private fun feedbackFor(entries: List<ExerciseEntry>, marks: Map<String, String>): Map<String, ExerciseFeedbackRequest>? =
            marks.mapNotNull { (id, mark) ->
                val entry = entries.firstOrNull { it.exercise.exerciseId == id }
                when {
                    entry == null -> id to if (mark == PAIN) ExerciseFeedbackRequest(pain = true) else ExerciseFeedbackRequest(discomfort = mark)
                    mark != PAIN && entry.sets.any { it.counts } -> id to ExerciseFeedbackRequest(discomfort = mark)
                    else -> null
                }
            }.toMap().ifEmpty { null }

        fun buildLogRequest(
            entries: List<ExerciseEntry>, form: FinishForm, now: java.time.ZonedDateTime = java.time.ZonedDateTime.now(),
            muscles: Map<String, MuscleFeedbackRequest> = emptyMap(), discomfort: Map<String, String> = emptyMap(),
            loadAnswers: Map<String, LoadAnswerRequest> = emptyMap()
        ): LogSessionRequest {
            val total = entries.sumOf { it.sets.size }
            val done = entries.sumOf { e -> e.sets.count { it.counts } }
            val outcome = when {
                done == 0 -> "NotCompleted"
                done == total -> "Completed"
                else -> "Partial"
            }
            val reason = if (outcome == "Completed") "None" else form.reason
            val sets = entries.flatMap { e ->
                // Pain marked on the exercise travels with every one of its sets, done or not: the server reads it per exercise.
                val hurt = discomfort[e.exercise.exerciseId] == PAIN
                e.sets.flatMapIndexed { i, set ->
                    val reps = parseReps(set.reps)
                    // An exercise with no weight to say never sends one, whatever the field held.
                    val sendsWeight = e.exercise.mode.asksForWeight
                    val weight = if (sendsWeight) parseWeight(set.weight) else null
                    val rir = parseRir(set.rir)
                    if (set.counts && reps != null) {
                        // Only the segments that were done are sent, numbered without gaps; one not done is not a skipped set.
                        val segments = set.segments.filter { it.done && parseReps(it.reps) != null }.mapIndexed { k, s ->
                            LogSetRequest(e.exercise.exerciseId, i + 1, if (sendsWeight) parseWeight(s.weight) else null, parseReps(s.reps), parseRir(s.rir), true, segment = k + 1)
                        }
                        listOf(LogSetRequest(e.exercise.exerciseId, i + 1, weight, reps, rir, true)) + segments
                    }
                    // A set left undone is reported as skipped, which is what lets the engine see fatigue or lack of time.
                    else listOf(LogSetRequest(e.exercise.exerciseId, i + 1, weight, reps, rir, false, skipReasonFor[reason]))
                }.map { if (hurt) it.copy(painReported = true) else it }
            }
            return LogSessionRequest(
                outcome = outcome,
                nonCompletionReason = reason,
                sessionRpe = form.sessionRpe,
                painReported = form.pain,
                notes = form.notes.trim().take(1000).ifEmpty { null },
                sets = sets,
                repetitionConvention = if (entries.any { it.exercise.isUnilateral }) 1 else null,
                performedAt = performedAtFor(form.performedOn, now),
                // Only what was really trained is told about, and only answered questions are sent.
                exerciseFeedback = feedbackFor(entries, discomfort),
                muscleFeedback = muscleFeedbackFor(entries, muscles),
                // Only about exercises still in the session: the server keeps nothing about one that was swapped out.
                loadAnswers = loadAnswers.values.filter { a -> entries.any { it.exercise.exerciseId == a.exerciseId } }.ifEmpty { null }
            )
        }
    }
}
