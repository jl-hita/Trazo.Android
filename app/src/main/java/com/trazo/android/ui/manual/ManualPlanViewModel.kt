package com.trazo.android.ui.manual

import androidx.lifecycle.ViewModel
import com.trazo.android.data.net.ErrorKind
import com.trazo.android.R
import com.trazo.android.diagnostics.launchGuarded
import androidx.lifecycle.viewModelScope
import com.trazo.android.data.model.ExerciseListItem
import com.trazo.android.data.model.ManualDayRequest
import com.trazo.android.data.model.ManualExerciseRequest
import com.trazo.android.data.model.ManualPlanRequest
import com.trazo.android.data.model.NOT_DECLARED
import com.trazo.android.data.model.SupersetView
import com.trazo.android.data.model.TechniqueView
import com.trazo.android.data.model.Techniques
import com.trazo.android.data.net.ApiError
import com.trazo.android.data.net.ApiResult
import com.trazo.android.data.repo.ExerciseRepository
import com.trazo.android.data.repo.PlanRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** An exercise the user picked for a routine, with the dose they want. */
data class ManualExercise(
    val id: String, val name: String, val sets: Int = 3, val minReps: Int = 8, val maxReps: Int = 12,
    /** Done as a superset with the exercise that follows it. */
    val linkedToNext: Boolean = false,
    /** Kept from the stored plan when editing, so saving does not reset them. */
    val targetRir: Double? = null, val restSeconds: Int? = null,
    val technique: TechniqueView? = null,
    /** The rounds and rests of the superset it came in, kept when saving. */
    val superset: SupersetView? = null
)

/** The technique dialog of one exercise: what the catalog admits on it, once known. */
data class TechniquePick(
    val day: String, val exerciseId: String, val loading: Boolean = true, val allowed: List<String> = emptyList(), val error: ApiError? = null
)

data class ManualDay(val title: String = "", val exercises: List<ManualExercise> = emptyList())

data class ManualPlanState(
    val name: String = "",
    val totalWeeks: Int = 8,
    /** Selected weekdays (English ids, as the API names them) and their routine. */
    val days: Map<String, ManualDay> = emptyMap(),
    /** The weekday whose exercise picker is open, if any. */
    val picking: String? = null,
    val query: String = "",
    val results: List<ExerciseListItem> = emptyList(),
    val searching: Boolean = false,
    val submitting: Boolean = false,
    val created: Boolean = false,
    val error: ApiError? = null,
    /** Editing the active plan instead of creating one. */
    val editing: Boolean = false,
    val loadingExisting: Boolean = false,
    val notes: String? = null,
    /** "Calendar" (routines on weekdays, repeated every week) or "Sequence" (routines that rotate in order, no weekdays). */
    val schedulingMode: String = "Calendar",
    /** The server announces the sequence mode: only then it is offered when creating. */
    val sequenceAvailable: Boolean = false,
    /** Counter for the keys of the routines of a sequence plan, so a key is never reused after removing one. */
    val nextRoutine: Int = 1,
    /**
     * The order of the routines of a sequence plan. It is a list on purpose: [days] is a map, and maps with the same entries are
     * equal whatever their order, so a reordering kept only there would never reach the state flow.
     */
    val order: List<String> = emptyList(),
    val technique: TechniquePick? = null,
    /** Editing one session of a generated plan: its only routine is kept under [SESSION_KEY]. */
    val session: Boolean = false,
    /** Whether that edit also reaches the later repetitions of the session. */
    val keepForLater: Boolean = false,
    /** The lasting changes were just forgotten. */
    val forgotten: Boolean = false,
    /** The plan being edited trains for strength: techniques and supersets get a warning, and stay allowed. */
    val strengthPlan: Boolean = false,
    /** What the user says the plan is for, and their level. Null when they do not say; nothing is filled in for them. */
    val goal: String? = null,
    val experience: String? = null,
    /** The plan being written was brought back from the copy kept on the phone. */
    val restored: Boolean = false,
    /** What the plan said when it was opened: taking it away has to be told to the server. */
    val savedGoal: String? = null,
    val savedExperience: String? = null
) {
    val isSequence: Boolean get() = schedulingMode == "Sequence"
    /** What is still needed before the plan can be saved, to say it next to the button. */
    val missing: Int?
        get() = when {
            !session && name.isBlank() -> R.string.manual_need_name
            days.isEmpty() -> R.string.manual_need_day
            days.values.any { it.exercises.isEmpty() } -> R.string.manual_need_exercise
            else -> null
        }
    val canSubmit: Boolean
        get() = (session || name.isNotBlank()) && days.isNotEmpty() && days.values.all { it.exercises.isNotEmpty() } && !submitting
}

/** Lets the user write their own plan: weekday → routine → exercises with sets and repetitions. Free for every account. */
class ManualPlanViewModel(
    private val plans: PlanRepository, private val exercises: ExerciseRepository, editing: Boolean = false,
    /** Edits this pending session of a generated plan instead of a whole plan. */
    private val sessionId: String? = null,
    /** Keeps a new plan while it is being written; an edit of a stored plan is not copied. */
    private val drafts: ManualDraftStore? = null
) : ViewModel() {
    private val _state = MutableStateFlow(
        ManualPlanState(editing = editing || sessionId != null, loadingExisting = editing || sessionId != null, session = sessionId != null)
    )
    val state: StateFlow<ManualPlanState> = _state.asStateFlow()

    /** What an edit looked like when it was opened, to know whether leaving would lose something. */
    private var opened: ManualPlanDraft? = null

    init { if (sessionId != null) loadSession(sessionId) else if (editing) loadExisting() else { restore(); keepDraft(); loadOptions() } }

    private fun restore() {
        val draft = drafts?.load() ?: return
        _state.update { draft.applyTo(it).copy(restored = true) }
    }

    private fun keepDraft() {
        val store = drafts ?: return
        viewModelScope.launchGuarded(R.string.feature_manual_plan, onFailure = { }) {
            _state.map { if (it.created) null else ManualPlanDraft.of(it).takeUnless(ManualPlanDraft::isBlank) }
                .distinctUntilChanged()
                .collect { draft -> if (draft == null) store.delete() else store.save(draft) }
        }
    }

    /** Throws away what was brought back and starts an empty plan. */
    fun startOver() = _state.update { ManualPlanState(sequenceAvailable = it.sequenceAvailable) }

    /** Whether an edit of a stored plan or session differs from what was opened. */
    fun hasUnsavedChanges(): Boolean = opened?.let { it != ManualPlanDraft.of(_state.value) } == true

    private fun loadSession(id: String) {
        viewModelScope.launchGuarded(R.string.feature_manual_plan, onFailure = { _state.update { it.copy(loadingExisting = false, error = ApiError(ErrorKind.Unknown)) } }) {
            var found = plans.session(id)
            if (found == null) {
                when (val block = plans.block()) {
                    is ApiResult.Failure -> return@launchGuarded _state.update { it.copy(loadingExisting = false, error = block.error) }
                    is ApiResult.Success -> found = block.value.weeks.flatMap { it.sessions }.firstOrNull { it.id == id }
                }
            }
            val session = found ?: return@launchGuarded _state.update { it.copy(loadingExisting = false, error = ApiError(ErrorKind.Unknown)) }
            val routine = routinesOf(listOf(session.copy(day = SESSION_KEY))).getValue(SESSION_KEY)
            // Only for the warning: without the plan the session is edited all the same.
            val goal = (plans.currentPlan() as? ApiResult.Success)?.value?.value?.goal
            _state.update {
                it.copy(loadingExisting = false, name = session.title, days = mapOf(SESSION_KEY to routine), strengthPlan = goal == STRENGTH_GOAL)
            }
            opened = ManualPlanDraft.of(_state.value)
        }
    }

    fun setKeepForLater(value: Boolean) = _state.update { it.copy(keepForLater = value) }

    fun forgetChanges() {
        viewModelScope.launchGuarded(R.string.feature_manual_plan, onFailure = { _state.update { it.copy(error = ApiError(ErrorKind.Unknown)) } }) {
            when (val result = plans.clearAdjustments()) {
                is ApiResult.Success -> _state.update { it.copy(forgotten = true, error = null) }
                is ApiResult.Failure -> _state.update { it.copy(error = result.error) }
            }
        }
    }

    private fun loadOptions() {
        viewModelScope.launchGuarded(R.string.feature_manual_plan, onFailure = { }) {
            val options = (plans.options() as? ApiResult.Success)?.value
            _state.update { it.copy(sequenceAvailable = options != null && "Sequence" in options.schedulingModes) }
        }
    }

    /** Fills the editor with the routines of the active plan: the days and exercises of the current week. */
    private fun loadExisting() {
        viewModelScope.launchGuarded(R.string.feature_manual_plan, onFailure = { _state.update { it.copy(loadingExisting = false, error = ApiError(ErrorKind.Unknown)) } }) {
            val plan = (plans.currentPlan() as? ApiResult.Success)?.value?.value
            when (val week = plans.currentWeek()) {
                is ApiResult.Failure -> _state.update { it.copy(loadingExisting = false, error = week.error) }
                is ApiResult.Success -> _state.update {
                    val sequence = plan?.schedulingMode == "Sequence"
                    val routines = routinesOf(week.value.value.sessions, sequence)
                    val goal = plan?.goal?.takeUnless { g -> g == NOT_DECLARED }
                    val experience = plan?.experience?.takeUnless { e -> e == NOT_DECLARED }
                    it.copy(
                        goal = goal, experience = experience, savedGoal = goal, savedExperience = experience,
                        loadingExisting = false, name = plan?.macrocycle?.name.orEmpty(), notes = plan?.macrocycle?.notes,
                        totalWeeks = plan?.totalWeeks ?: it.totalWeeks, days = routines,
                        schedulingMode = if (sequence) "Sequence" else "Calendar", nextRoutine = routines.size + 1,
                        order = if (sequence) routines.keys.toList() else emptyList(), strengthPlan = plan?.goal == STRENGTH_GOAL
                    )
                }
            }
            opened = ManualPlanDraft.of(_state.value)
        }
    }

    fun setName(value: String) = _state.update { it.copy(name = value.take(80)) }
    /** Choosing the one already chosen takes it away: saying it is optional. */
    fun toggleGoal(value: String) = _state.update {
        val goal = value.takeUnless { v -> v == it.goal }
        it.copy(goal = goal, strengthPlan = goal == STRENGTH_GOAL)
    }
    fun toggleExperience(value: String) = _state.update { it.copy(experience = value.takeUnless { v -> v == it.experience }) }
    fun setTotalWeeks(value: Int) = _state.update { it.copy(totalWeeks = value.coerceIn(MIN_WEEKS, MAX_WEEKS)) }

    /** Only when creating: an existing plan keeps its way of scheduling. Changing it starts the routines again. */
    fun setSchedulingMode(mode: String) = _state.update {
        if (it.editing || it.schedulingMode == mode || (mode == "Sequence" && !it.sequenceAvailable)) it
        else it.copy(schedulingMode = mode, days = emptyMap(), nextRoutine = 1, order = emptyList())
    }

    /** Adds a routine at the end of the rotation of a sequence plan. */
    fun addRoutine(defaultTitle: String) = _state.update {
        if (!it.isSequence || it.days.size >= MAX_ROUTINES) it
        else it.copy(days = it.days + ("r${it.nextRoutine}" to ManualDay(title = defaultTitle)), order = it.order + "r${it.nextRoutine}", nextRoutine = it.nextRoutine + 1)
    }

    fun removeRoutine(key: String) = _state.update { it.copy(days = it.days - key, order = it.order - key) }

    /** Moves a routine earlier (-1) or later (+1) in the rotation. */
    fun moveRoutine(key: String, delta: Int) = _state.update {
        val keys = it.order.toMutableList()
        val from = keys.indexOf(key)
        val to = from + delta
        if (from < 0 || to !in keys.indices) it
        else {
            keys.add(to, keys.removeAt(from))
            it.copy(order = keys)
        }
    }

    fun toggleDay(day: String, defaultTitle: String) = _state.update {
        it.copy(days = if (day in it.days) it.days - day else it.days + (day to ManualDay(title = defaultTitle)))
    }

    fun setTitle(day: String, title: String) = updateDay(day) { it.copy(title = title.take(60)) }

    fun removeExercise(day: String, id: String) = updateDay(day) { d -> d.copy(exercises = normalizeLinks(d.exercises.filterNot { it.id == id })) }

    /** Joins an exercise with the next one in a superset (or splits them). A superset has two to four exercises. */
    fun toggleLink(day: String, id: String) = updateDay(day) { d ->
        val index = d.exercises.indexOfFirst { it.id == id }
        if (index < 0 || index == d.exercises.lastIndex) return@updateDay d
        val linked = !d.exercises[index].linkedToNext
        // A superset is not combined with another technique: joining two exercises takes theirs away.
        val next = d.exercises.mapIndexed { i, e ->
            val joined = linked && (i == index || i == index + 1)
            val changed = if (i == index) e.copy(linkedToNext = linked) else e
            if (joined) changed.copy(technique = null) else changed
        }
        if (linked && runLength(next, index) > MAX_SUPERSET) d
        else d.copy(exercises = if (linked) evenSets(next, index) else next)
    }

    fun changeSets(day: String, id: String, delta: Int) = updateExercise(day, id) {
        val sets = (it.sets + delta).coerceIn(1, MAX_SETS)
        // A match needs a first set to match and at least one more.
        it.copy(sets = sets, technique = it.technique?.takeUnless { t -> t.type == Techniques.MATCH && sets < 2 })
    }

    fun changeReps(day: String, id: String, delta: Int) = updateExercise(day, id) {
        val min = (it.minReps + delta).coerceIn(1, 50)
        it.copy(minReps = min, maxReps = maxOf(min, (it.maxReps + delta).coerceIn(1, 100)))
    }

    fun openPicker(day: String) {
        _state.update { it.copy(picking = day, query = "", results = emptyList()) }
        search("")
    }

    fun closePicker() = _state.update { it.copy(picking = null, query = "", results = emptyList(), searching = false) }

    fun search(query: String) {
        _state.update { it.copy(query = query, searching = true) }
        viewModelScope.launchGuarded(R.string.feature_manual_plan, onFailure = { _state.update { it.copy(results = emptyList(), searching = false) } }) {
            val result = exercises.pickerSearch(query)
            _state.update {
                // A newer query may have been typed meanwhile: ignore the stale answer.
                if (it.query != query) it
                else when (result) {
                    is ApiResult.Success -> it.copy(results = result.value, searching = false)
                    is ApiResult.Failure -> it.copy(results = emptyList(), searching = false)
                }
            }
        }
    }

    /** Adds the exercise to the open routine; an exercise already in it is not added twice. */
    fun pick(item: ExerciseListItem, displayName: String) {
        val day = _state.value.picking ?: return
        updateDay(day) { d ->
            if (d.exercises.any { it.id == item.id }) d else d.copy(exercises = d.exercises + ManualExercise(item.id, displayName))
        }
        closePicker()
    }

    fun submit(weekOrder: List<String>) {
        val s = _state.value
        if (!s.canSubmit) return
        _state.update { it.copy(submitting = true, error = null) }
        viewModelScope.launchGuarded(R.string.feature_manual_plan, onFailure = { _state.update { it.copy(submitting = false, error = ApiError(ErrorKind.Unknown)) } }) {
            val request = if (sessionId != null) null else buildRequest(s, weekOrder)
            val result: ApiResult<Any> = if (sessionId != null) plans.editSession(sessionId, buildSessionRequest(s))
            else request!!.let { if (s.editing) plans.updateManualPlan(it) else plans.createManualPlan(it) }
            // A new plan that could not be sent is kept on the phone; changes to an existing one still need the server.
            if (result is ApiResult.Failure && result.error.retryable && !s.editing && plans.keepManualPlan(request!!)) {
                return@launchGuarded _state.update { it.copy(submitting = false, created = true) }
            }
            when (result) {
                is ApiResult.Success -> _state.update { it.copy(submitting = false, created = true) }
                is ApiResult.Failure -> _state.update { it.copy(submitting = false, error = result.error) }
            }
        }
    }

    /** One more or one fewer round: every exercise of the superset that starts at [firstId] does that many sets. */
    fun changeRounds(day: String, firstId: String, delta: Int) = updateRun(day, firstId) { run ->
        val rounds = (run.maxOf { it.sets } + delta).coerceIn(1, MAX_SETS)
        run.map { it.copy(sets = rounds) }
    }

    /** The short rest between the exercises of a round, or (with [afterRound]) the rest once the round is done. */
    fun changeSupersetRest(day: String, firstId: String, afterRound: Boolean, delta: Int) = updateRun(day, firstId) { run ->
        val current = supersetOf(run)
        val next = if (afterRound) current.copy(restAfterRoundSeconds = (current.restAfterRoundSeconds + delta).coerceIn(0, MAX_REST))
        else current.copy(restBetweenSeconds = (current.restBetweenSeconds + delta).coerceIn(0, MAX_REST))
        run.map { it.copy(superset = next) }
    }

    private fun updateRun(day: String, firstId: String, transform: (List<ManualExercise>) -> List<ManualExercise>) = updateDay(day) { d ->
        val start = d.exercises.indexOfFirst { it.id == firstId }
        if (start < 0) return@updateDay d
        val end = start + runLength(d.exercises, start)
        d.copy(exercises = d.exercises.take(start) + transform(d.exercises.subList(start, end)) + d.exercises.drop(end))
    }

    /** Opens the technique dialog, asking the catalog which ones the exercise admits. */
    fun openTechnique(day: String, id: String) {
        _state.update { it.copy(technique = TechniquePick(day, id)) }
        viewModelScope.launchGuarded(R.string.feature_manual_plan, onFailure = { _state.update { it.copy(technique = it.technique?.copy(loading = false, error = ApiError(ErrorKind.Unknown))) } }) {
            val result = exercises.allowedTechniques(id)
            _state.update { s ->
                val open = s.technique
                if (open == null || open.exerciseId != id || open.day != day) s
                else s.copy(technique = when (result) {
                    is ApiResult.Success -> open.copy(loading = false, allowed = result.value)
                    is ApiResult.Failure -> open.copy(loading = false, error = result.error)
                })
            }
        }
    }

    fun closeTechnique() = _state.update { it.copy(technique = null) }

    /** Chooses a technique (with its default figures) or, with null, goes back to straight sets. */
    fun setTechnique(type: String?) = updatePicked { e ->
        when {
            type == null -> e.copy(technique = null)
            e.technique?.type == type || (type == Techniques.MATCH && e.sets < 2) -> e
            else -> e.copy(technique = Techniques.defaults(type))
        }
    }

    fun changeDrops(delta: Int) = updatePicked { e ->
        val t = e.technique
        if (t?.type != Techniques.DROP_SET) e else e.copy(technique = t.copy(maxSegments = (t.maxSegments + delta).coerceIn(1, Techniques.MAX_DROPS)))
    }

    fun setTechniqueScope(appliesTo: String) = updatePicked { e -> e.copy(technique = e.technique?.copy(appliesTo = appliesTo)) }

    private fun updatePicked(transform: (ManualExercise) -> ManualExercise) {
        val open = _state.value.technique ?: return
        updateExercise(open.day, open.exerciseId, transform)
    }

    private fun updateDay(day: String, transform: (ManualDay) -> ManualDay) =
        _state.update { s -> s.days[day]?.let { s.copy(days = s.days + (day to transform(it))) } ?: s }

    private fun updateExercise(day: String, id: String, transform: (ManualExercise) -> ManualExercise) =
        updateDay(day) { d -> d.copy(exercises = d.exercises.map { if (it.id == id) transform(it) else it }) }

    companion object {
        const val MAX_SUPERSET = 4
        const val SESSION_KEY = "session"
        private const val STRENGTH_GOAL = "Strength"
        /** What a plan of the user's may say it is for; the same names the server uses. */
        val GOALS = listOf("GeneralFitness", "Hypertrophy", "Strength")

        /** The routine of a session being edited, as the server takes it. */
        fun buildSessionRequest(s: ManualPlanState): com.trazo.android.data.model.SessionEditRequest {
            val sent = buildRequest(s.copy(name = "-", schedulingMode = "Calendar"), listOf(SESSION_KEY)).days.single()
            return com.trazo.android.data.model.SessionEditRequest(if (s.keepForLater) "plan" else "session", sent.exercises, sent.supersets)
        }
        const val REST_STEP = 15
        const val MAX_REST = 600

        /** The routines of the sessions of a week, one per weekday, with the supersets as links between consecutive exercises. */
        fun routinesOf(sessions: List<com.trazo.android.data.model.SessionView>, sequence: Boolean = false): Map<String, ManualDay> =
            // A sequence plan has no weekdays: the routines are the sessions of one period, in program order, under their own keys.
            (if (sequence) sessions.sortedBy { it.sequenceIndex }.mapIndexed { i, s -> "r${i + 1}" to s }
            else sessions.filter { it.day != null }.map { it.day!! to it }).associate { (key, session) ->
                val list = session.exercises.sortedBy { it.order }
                key to ManualDay(
                    session.title,
                    list.mapIndexed { i, e ->
                        ManualExercise(
                            e.exerciseId, e.name, e.sets, e.minRepetitions, e.maxRepetitions,
                            linkedToNext = e.supersetGroup != null && list.getOrNull(i + 1)?.supersetGroup == e.supersetGroup,
                            targetRir = e.targetRir, restSeconds = e.restSeconds, technique = e.technique,
                            superset = session.supersets?.firstOrNull { it.group == e.supersetGroup }
                        )
                    }
                )
            }
        const val MIN_WEEKS = 1
        const val MAX_WEEKS = 52
        const val MAX_SETS = 10
        const val MAX_ROUTINES = 7
        const val DEFAULT_REST = 90

        /** Length of the superset run that contains [index]. */
        fun runLength(list: List<ManualExercise>, index: Int): Int {
            var start = index
            while (start > 0 && list[start - 1].linkedToNext) start--
            var end = index
            while (end < list.lastIndex && list[end].linkedToNext) end++
            return end - start + 1
        }

        /** The exercises of the superset that holds [index] do the same rounds: the most any of them had. */
        fun evenSets(list: List<ManualExercise>, index: Int): List<ManualExercise> {
            var start = index
            while (start > 0 && list[start - 1].linkedToNext) start--
            val end = start + runLength(list, index)
            val rounds = list.subList(start, end).maxOf { it.sets }
            return list.mapIndexed { i, e -> if (i in start until end) e.copy(sets = rounds) else e }
        }

        /** The last exercise cannot link to a next one. */
        fun normalizeLinks(list: List<ManualExercise>): List<ManualExercise> =
            list.mapIndexed { i, e -> if (i == list.lastIndex && e.linkedToNext) e.copy(linkedToNext = false) else e }

        /** Letters A, B, C... for each run of linked exercises; exercises outside a run get none. */
        fun supersetGroups(list: List<ManualExercise>): List<String?> {
            val groups = arrayOfNulls<String>(list.size)
            var letter = 'A'
            var i = 0
            while (i < list.size) {
                var j = i
                while (j < list.lastIndex && list[j].linkedToNext) j++
                if (j > i) { for (k in i..j) groups[k] = letter.toString(); letter++ }
                i = j + 1
            }
            return groups.toList()
        }

        /**
         * The rounds and rests of a superset: the ones it was given, or else how supersets are done without them (no rest between
         * exercises and the rest of the last one after the round). The rounds are the most sets of its exercises.
         */
        fun supersetOf(run: List<ManualExercise>): SupersetView {
            val rounds = run.maxOf { it.sets }
            return run.firstNotNullOfOrNull { it.superset }?.copy(rounds = rounds)
                ?: SupersetView("A", rounds, 0, run.last().restSeconds ?: DEFAULT_REST)
        }

        /** The supersets that have their own rests, under the letters they are sent with now; null when none has. */
        fun supersetRounds(list: List<ManualExercise>, groups: List<String?>): List<SupersetView>? =
            groups.filterNotNull().distinct().mapNotNull { letter ->
                val run = list.filterIndexed { i, _ -> groups[i] == letter }
                if (run.none { it.superset != null }) null else supersetOf(run).copy(group = letter)
            }.ifEmpty { null }

        /** [weekOrder] is the order the routines are sent in (the week as the user sees it). */
        fun buildRequest(s: ManualPlanState, weekOrder: List<String>) = ManualPlanRequest(
            name = s.name.trim(),
            totalWeeks = s.totalWeeks,
            notes = s.notes,
            // Only what the user says. Taking away what the plan said is said too; otherwise nothing is sent.
            goal = s.goal ?: NOT_DECLARED.takeIf { s.savedGoal != null },
            experience = s.experience ?: NOT_DECLARED.takeIf { s.savedExperience != null },
            schedulingMode = if (s.isSequence) "Sequence" else null,
            days = (if (s.isSequence) s.order.filter { it in s.days } else weekOrder.filter { it in s.days }).mapIndexed { index, day ->
                val d = s.days.getValue(day)
                val groups = supersetGroups(d.exercises)
                // A sequence routine has no weekday to send, nor to name it by: it falls back to its place in the rotation.
                ManualDayRequest(if (s.isSequence) null else day, d.title.trim().ifEmpty { if (s.isSequence) "R${index + 1}" else day }, d.exercises.mapIndexed { i, it ->
                    ManualExerciseRequest(it.id, it.sets, it.minReps, it.maxReps, it.targetRir, it.restSeconds, groups[i], it.technique.takeIf { groups[i] == null })
                }, supersetRounds(d.exercises, groups))
            }
        )
    }
}
