package com.trazo.android.data.model

// Contracts of the TRAZO API (docs/planning-engine.md, docs/subscriptions.md, docs/exercise-catalog-api.md).
// Dates travel as ISO strings (yyyy-MM-dd) and enums by name, exactly as the server sends them.

/** The dates exist only in calendar plans; [startPeriod]/[endPeriod] (weeks, or cycles in a sequence plan) always do. */
data class PhaseView(
    val sequence: Int, val name: String, val type: String, val startDate: String?, val endDate: String?, val objective: String,
    val startPeriod: Int = 0, val endPeriod: Int = 0
)
data class MacrocycleView(val name: String, val notes: String?, val phases: List<PhaseView>)
data class MesocycleView(val sequence: Int, val phaseType: String, val isDeload: Boolean, val startWeek: Int, val weeks: Int, val weekInBlock: Int)

/** What a plan view answers when the user did not say their goal or level (a plan they wrote). */
const val NOT_DECLARED = "NotDeclared"

data class PlanView(
    val id: String, val status: String, val timeline: String, val currentWeek: Int, val totalWeeks: Int,
    val startDate: String, val endDate: String?, val goal: String, val experience: String, val split: String,
    val trainingDays: List<String>, val maxSessionMinutes: Int, val availableEquipment: List<String>,
    val excludedExerciseIds: List<String>, val limitations: List<String>, val currentPhase: Int?,
    val macrocycle: MacrocycleView, val disclaimer: String, val origin: String? = null,
    /** "Calendar" (weeks and days) or "Sequence" (the program follows the order of its sessions; no days or dates). */
    val schedulingMode: String = "Calendar", val sessionsPerPeriod: Int = 0,
    /** Muscle to "Emphasize" or "Maintain"; a muscle that is absent is "Grow". Null when an older server does not send it (read it with [priorities]). */
    val musclePriorities: Map<String, String>? = null,
    /** The first day a workout of this plan can be dated; null when an older server does not send it. */
    val earliestLogDate: String? = null,
    /** Whether the training days and split can be changed; false when an older server does not say. */
    val canChangeTrainingDays: Boolean = false,
    /** Families of lift the plan was created to get stronger at ("Squat", "Hinge", "HorizontalPush", "VerticalPush"); null or empty when none were declared. It never changes. */
    val priorityLifts: List<String>? = null,
    /** What the block in progress does for each declared lift; null on an older server or when there is nothing to look at yet. */
    val priorityLiftDelivery: List<PriorityLiftDelivery>? = null,
    /** What to know about the plan as a whole (a material that allows no pulling); null on an older server or when there is nothing. */
    val notices: List<String>? = null
) {
    val priorities: Map<String, String> get() = musclePriorities.orEmpty()
    val lifts: List<String> get() = priorityLifts.orEmpty()
}

/** For one declared family: [status] is "Lift", "Variation" or "NotApplied"; [exercises] are the ones that lead [sessionsPerWeek] sessions. */
data class PriorityLiftDelivery(val family: String, val status: String, val exercises: List<String>, val sessionsPerWeek: Int)

/** A null [split] keeps the current one when the days allow it. */
data class TrainingDaysRequest(val days: List<String>, val split: String? = null)

data class MuscleComparison(
    val muscle: String, val currentSets: Double, val proposedSets: Double, val currentFrequency: Int, val proposedFrequency: Int
)

/** One typical week with the current days against the same week with the new ones. */
data class DaysComparison(
    val currentSessionsPerWeek: Int, val proposedSessionsPerWeek: Int, val currentAverageSessionMinutes: Int,
    val proposedAverageSessionMinutes: Int, val muscles: List<MuscleComparison>, val warnings: List<String>
)

/**
 * What a change of training days would do. [changes] is false when days and split are already the plan's. [adjustedSessions] are
 * replaced sessions with adjustments that are lost; [lostAdjustments] are sessions whose saved changes no longer apply.
 */
data class TrainingDaysPreview(
    val fromWeek: Int, val fromDate: String, val days: List<String>, val split: String, val currentSplit: String,
    val splits: List<String>, val recommendedSplit: String, val changes: Boolean, val comparison: DaysComparison?,
    val replacedSessions: Int, val adjustedSessions: Int, val lostAdjustments: List<String>
)

/**
 * What the weight of a set means for an exercise (the API's loadMode). A server that does not send it, or sends a mode this app does
 * not know, reads as [External]: the app keeps asking for a weight, as it always did.
 */
enum class LoadMode {
    /** The load that is moved: the weight is required. */
    External,
    /** No load: the body is moved. The app does not ask for a weight. */
    Bodyweight,
    /** The body plus an optional added load; empty means "just my body". */
    BodyweightLoadable,
    /** The weight is the help of a machine: less help is progress. */
    Assisted;

    val asksForWeight: Boolean get() = this != Bodyweight

    companion object {
        fun of(value: String?): LoadMode = entries.firstOrNull { it.name == value } ?: External
    }
}

data class ExerciseView(
    val exerciseId: String, val name: String, val order: Int, val sets: Int, val minRepetitions: Int, val maxRepetitions: Int,
    val targetRir: Double?, val restSeconds: Int, val progressionRule: String, val targetLoadKg: Double?, val loadBasis: String?,
    val warmupSets: Int?, val warmupNote: String?, val primaryMuscles: List<String>, val secondaryMuscles: List<String>,
    val swappedFromExerciseId: String?,
    /** What the user did the last time (any plan), with a proposed load; null when never logged. */
    val lastPerformance: LastPerformanceView? = null,
    /**
     * A swapped exercise never done before: what was done last with the exercise it replaced ([swappedFromExerciseId]). Only to be
     * read: it is another exercise, so nothing of it is proposed or put in the fields.
     */
    val replacedPerformance: LastPerformanceView? = null,
    /** Letter of the superset this exercise belongs to (consecutive exercises with the same letter), or null. */
    val supersetGroup: String? = null,
    /** True when the user added it to this session on top of the program (it is not repeated in other sessions). */
    val isExtra: Boolean = false,
    /** Null for straight sets. */
    val technique: TechniqueView? = null,
    /** What the weight of a set means (see [LoadMode]); null from an older server. */
    val loadMode: String? = null,
    /** Pain, a strong discomfort, a pause or a deload: no more load than last lifted is proposed. False from an older server. */
    val increaseOnHold: Boolean = false,
    /** Dumbbells that carry one set: 2 = the weight is that of EACH dumbbell, 1 = that of the single one; null = not a dumbbell exercise, not classified, or an older server. */
    val dumbbellCount: Int? = null,
    /** Done one side at a time: the repetitions entered are those of EACH side. False from an older server. */
    val isUnilateral: Boolean = false
) {
    val mode: LoadMode get() = LoadMode.of(loadMode)
}

data class LastSetView(val setNumber: Int, val weightKg: Double?, val repetitions: Int?, val rir: Double?)

/**
 * [suggestionBasis] is "repeat" (same load), "increase" (every set reached the top of the range), "decrease" (manual plans), "recalibrate" (last done too long ago: no load is proposed or prefilled)
 * or "estimate" (Premium: estimated from
 * the best of the last [basedOnSessions] sessions of the exercise).
 */
data class LastPerformanceView(
    val date: String, val sets: List<LastSetView>, val suggestedLoadKg: Double?, val suggestionBasis: String?, val basedOnSessions: Int? = null,
    /** Only what was done is given (a manual plan without Premium): nothing is proposed or put in the fields. */
    val adviceWithheld: Boolean = false,
    /**
     * The load should change but which one the user has is not known: "next_available" or "lower_available". No number comes with it.
     * Null with an older server.
     */
    val loadGuidance: String? = null,
    /** The next weight may be asked for. Null with an older server or when there is nothing to ask. */
    val loadQuestion: LoadQuestionView? = null
)

/**
 * The server asks for the next weight above ("heavier") or below ("lighter") [fromKg], in kilograms and counted as the sets are
 * logged. [recommendableKg] is the heaviest answer that can be used at once (null going down) and [plausibleKg] the furthest one
 * taken as an answer at all.
 */
data class LoadQuestionView(val fromKg: Double, val direction: String, val recommendableKg: Double?, val plausibleKg: Double) {
    val heavier: Boolean get() = direction == "heavier"
}

/** What was answered, sent with the log of the workout. No [nextKg]: the person does not know it. */
data class LoadAnswerRequest(val exerciseId: String, val fromKg: Double, val direction: String, val nextKg: Double? = null)

data class ExerciseRefView(val exerciseId: String, val name: String)

/**
 * One thing the engine did (or decided not to do) after a session. [kind] is reduction_sets, raise_reserve, restore_sets, deload, hold_progression,
 * muscle_add_set, muscle_reduce_set, load_update, reentry, reschedule, skip or review; [changed] is false for a review that left the plan as it was.
 */
data class AdaptationEntryView(
    val id: String, val at: String, val kind: String, val summary: String, val explanation: String, val exercises: List<ExerciseRefView> = emptyList(),
    val sessionsChanged: Int = 0, val changed: Boolean = false, val sourceSession: String? = null, val sourceDate: String? = null
)

/** What the engine adjusted in the plan, newest first. [automatic] is false when the account has no automatic adaptation. */
data class AdaptationHistoryView(
    val reviews: Int = 0, val changes: Int = 0, val sessionsAdjusted: Int = 0, val automatic: Boolean = false,
    val entries: List<AdaptationEntryView> = emptyList(),
    /** "block" (the block in progress, the default) or "plan" (every block of the active plan). */
    val scope: String = "block", val planChanges: Int = 0, val hasEarlier: Boolean = false,
    /** Load recommendations the user accepted: theirs, in neither [changes] nor [sessionsAdjusted]. */
    val acceptedByUser: Int = 0
)

/**
 * A change of load proposed for the next pending session of a manual plan. [action] is "increase" or "decrease" of the number; in an
 * assisted exercise the number is the help. [limitKg], when something holds progression back, is the most (or, assisted, the least)
 * that may be saved.
 */
data class LoadRecommendationView(
    val id: String, val sessionId: String, val sessionTitle: String, val date: String?, val exerciseId: String, val name: String,
    val loadMode: String?, val minRepetitions: Int, val maxRepetitions: Int, val targetRir: Double?, val currentTargetKg: Double?,
    val lastUsedKg: Double?, val proposedKg: Double, val action: String, val explanation: String, val basedOnDate: String,
    val limitKg: Double? = null,
    val dumbbellCount: Int? = null
)

data class LoadRecommendationsView(val items: List<LoadRecommendationView> = emptyList(), val locked: Boolean = false)

data class AcceptLoadRequest(val clientRequestId: String, val sessionId: String, val exerciseId: String, val loadKg: Double)

data class DismissLoadRequest(val sessionId: String, val exerciseId: String)

data class LoadAcceptedView(
    val session: SessionView, val previousKg: Double?, val appliedKg: Double, val sessionsChanged: Int, val replayed: Boolean = false
)

data class LoggedSetView(
    val exerciseId: String, val setNumber: Int, val weightKg: Double?, val repetitions: Int?, val rir: Double?,
    val completed: Boolean, val skippedReason: String?, val pain: Boolean,
    /** 0 for the main set; 1 and up for what followed it. */
    val segment: Int = 0
)

data class LogView(
    val id: String, val loggedAt: String, val outcome: String, val nonCompletionReason: String, val recovery: String,
    val sessionRpe: Double?, val painReported: Boolean, val notes: String?, val sets: List<LoggedSetView>,
    /** When the workout really happened (the time it was registered is [loggedAt]). */
    val performedAt: String? = null, val performedOn: String? = null,
    /** What was answered about each exercise, to take a workout back and correct it; null from an older server. */
    val exerciseFeedback: Map<String, ExerciseFeedbackRequest>? = null
)

data class SessionView(
    val id: String, val weekNumber: Int, val date: String?, val day: String?, val title: String,
    val estimatedDurationMinutes: Int, val status: String, val exercises: List<ExerciseView>, val log: LogView?,
    /** Place of the session in the program: its identity and order, whatever day it is done. */
    val sequenceIndex: Int = 0,
    val supersets: List<SupersetView>? = null,
    /** The user fixed something in this session of a generated plan. */
    val customised: Boolean = false,
    /** The limitations left it without exercises: it is reviewed or skipped, never started. */
    val needsReview: Boolean = false,
    /** A session of a plan the user wrote: what they answer or lift never changes it. */
    val manual: Boolean = false,
    /** A manual plan without Premium: no advice on what load to use, the one computed in the app included. */
    val adviceWithheld: Boolean = false
) {
    /** Pending and with nothing to do; also true for a server that does not send [needsReview]. */
    val awaitsReview: Boolean get() = needsReview || (log == null && status == "Planned" && exercises.isEmpty())
}

/**
 * A pending session of a generated plan as the user wants it. [scope] is "session" (only this one) or "plan" (this one and
 * its later repetitions).
 */
data class SessionEditRequest(val scope: String, val exercises: List<ManualExerciseRequest>, val supersets: List<SupersetView>?)

data class WeekView(
    val planId: String, val weekNumber: Int, val weekStart: String?, val weekEnd: String?, val timeline: String,
    val mesocycle: MesocycleView?, val sessions: List<SessionView>,
    /** A generated plan without Premium: it can be read, not used. */
    val locked: Boolean = false
)

data class AppliedAdaptationView(val kind: String, val exerciseIds: List<String>, val sessionsChanged: Int, val explanation: String)
data class ExerciseAdviceView(val exerciseId: String, val action: String, val explanation: String, val nextLoadKg: Double?, val suggestedRepetitions: List<Int>?)
data class AdaptationReport(
    val exercises: List<ExerciseAdviceView>, val sessionAction: String, val sessionExplanation: String?,
    val applied: List<AppliedAdaptationView>, val notes: List<String>,
    /** The session was saved but not adapted: automatic adaptation is a Premium feature. */
    val locked: Boolean = false,
    /** The plan is the user's own: nothing in the report was or will be written into it. */
    val manual: Boolean = false
)
/** [replayed] is true when the session had already been logged with this request: the saved result is returned again. */
data class LogResult(val session: SessionView, val adaptation: AdaptationReport, val replayed: Boolean = false)

data class AlternativeView(
    val exerciseId: String, val name: String, val movementPattern: String, val primaryMuscles: List<String>,
    val requiredEquipment: List<String>, val matchLevel: String,
    // How it compares with the replaced exercise: "same", "similar" or "different". Nullable: an older server sends none of these.
    val similarity: String? = null, val lostMuscles: List<String>? = null, val lostFunctions: List<String>? = null,
    val lessLoadable: Boolean = false,
    /** How far it keeps the purpose of the replaced exercise (F13). Null from an older server, or when the pair could not be compared. */
    val suitability: SuitabilityView? = null
)

/** [category] is "matches", "close", "partial" or "different"; each dimension says what was found, or "notCompared" when the catalog cannot say. */
data class SuitabilityView(val category: String?, val dimensions: List<SuitabilityDimensionView>? = null)
/** [state]: kept, lost, differs, lower, available, notCompared. [items] are the muscles, functions or equipment concerned. */
data class SuitabilityDimensionView(val dimension: String?, val state: String?, val items: List<String>? = null)
data class AlternativesResult(val exerciseId: String, val alternatives: List<AlternativeView>, val message: String?)

data class HistoryItem(
    val sessionId: String, val weekNumber: Int, val date: String?, val title: String, val outcome: String,
    val loggedAt: String, val completedSets: Int, val plannedSets: Int, val performedAt: String? = null
)

/** Volume (sets) of one plan week. [plannedSets] is null while its block is not generated; [completedSets] is null for weeks not reached. */
data class WeekLoadView(
    val week: Int, val weekStart: String?, val phaseType: String?, val isDeload: Boolean, val plannedSets: Int?,
    val completedSets: Int?, val plannedSessions: Int, val loggedSessions: Int
)
data class PlanLoadView(val planId: String, val totalWeeks: Int, val currentWeek: Int, val unit: String, val weeks: List<WeekLoadView>,
    /** "Week" for a calendar plan, "Rotation" for a sequence plan, whose periods are cycles of sessions and not seven days. */
    val periodKind: String? = null
)

data class PlanOptions(
    val goals: List<String>, val experience: List<String>, val splits: List<String>, val days: List<String>,
    val limitations: List<String>, val equipment: List<String>, val minimumTrainingDays: Int, val maximumTrainingDays: Int,
    val minimumSessionMinutes: Int, val maximumSessionMinutes: Int, val minimumTotalWeeks: Int, val maximumTotalWeeks: Int,
    val defaultTotalWeeks: Int,
    val schedulingModes: List<String> = listOf("Calendar"), val minimumSessionsPerPeriod: Int = 2, val maximumSessionsPerPeriod: Int = 6,
    /** Null on a server that does not offer the preparation: the wizard then does not show the choice. */
    val preparation: PreparationOptions? = null,
    /** Null on a server that does not know priority lifts: the wizard then does not ask for them. */
    val priorityLifts: PriorityLiftOptions? = null,
    /** True where the server can show the first week before creating the plan. */
    val preview: Boolean = false,
    /** The days and sessions per cycle each split supports. Null on a server that does not declare them. */
    val splitSupport: List<SplitSupport>? = null
)

data class SplitSupport(val split: String, val calendarDays: List<Int>, val sequenceSessions: List<Int>)

/** The first week of a plan that does not exist yet; creating with [seed] gives that same week. */
data class PlanPreview(val seed: Int, val sessions: List<PreviewSession>, val notices: List<String>? = null)
data class PreviewSession(
    val title: String, val date: String?, val day: String?, val estimatedDurationMinutes: Int, val exercises: List<PreviewExercise>
)
data class PreviewExercise(val exerciseId: String, val name: String, val sets: Int, val minRepetitions: Int, val maxRepetitions: Int)

/** The families of lift a person can declare as the ones they want to get stronger at, how many at most, and the goals that accept them. */
data class PriorityLiftOptions(val families: List<String>, val maximum: Int, val goals: List<String>)

/** The starting points a plan can declare and the weeks of preparation each one suggests; the user may change them within the limits. */
data class PreparationOptions(
    val readiness: List<String>, val minimumWeeks: Int, val maximumWeeks: Int, val newWeeks: Int, val returningShortBreakWeeks: Int,
    val returningLongBreakWeeks: Int, val longBreakMonths: Int, val minimumWeeksAfter: Int
)

// Requests.

/** A plan the user writes: their weekly routines, repeated every week. Free; Premium adapts it as they train. */
data class ManualPlanRequest(
    val name: String, val totalWeeks: Int, val days: List<ManualDayRequest>, val notes: String? = null,
    val startDate: String? = null, val goal: String? = null, val experience: String? = null,
    /** "Sequence": the routines are a rotation in the order given and have no weekday. */
    val schedulingMode: String? = null
)
/** [day] is null in a sequence plan (the routines rotate; there are no weekdays). */
data class ManualDayRequest(val day: String?, val title: String, val exercises: List<ManualExerciseRequest>, val supersets: List<SupersetView>? = null)
data class ManualExerciseRequest(
    val exerciseId: String, val sets: Int, val minRepetitions: Int, val maxRepetitions: Int, val targetRir: Double? = null,
    val restSeconds: Int? = null, val supersetGroup: String? = null, val technique: TechniqueView? = null
)

data class PlanProfileRequest(
    val goal: String, val experience: String, val startDate: String? = null, val totalWeeks: Int? = null,
    val trainingDays: List<String>? = null, val maxSessionMinutes: Int? = null, val availableEquipment: List<String> = emptyList(),
    val excludedExerciseIds: List<String> = emptyList(), val limitations: List<String> = emptyList(),
    val split: String = "Automatic", val includeDeloadPhases: Boolean = true, val deloadEveryTrainingWeeks: Int? = null,
    /** "Sequence" plans have no fixed days: send [sessionsPerPeriod] instead of [trainingDays]. */
    val schedulingMode: String? = null, val sessionsPerPeriod: Int? = null,
    /** Hypertrophy only. Muscle to "Emphasize" / "Maintain"; leave a muscle out for the default dose. Null when nothing is chosen. */
    val musclePriorities: Map<String, String>? = null,
    /** "New" or "Returning" start the plan with a few weeks of preparation, counted inside [totalWeeks]; null for a regular plan. */
    val readiness: String? = null, val preparationWeeks: Int? = null,
    /** Only for "Returning", and only sent when true: the break lasted months. For somebody with experience it also makes the preparation lighter or heavier. */
    val longBreak: Boolean? = null,
    /** Strength and hypertrophy only. The families of lift the person wants to get stronger at (at most two); null when none is chosen. */
    val priorityLifts: List<String>? = null,
    /** The seed of the preview that was shown, so the plan created is that one. */
    val seed: Int? = null
)

/** A ready-made program; [locked] says Premium is needed to start it. */
data class ProgramView(
    val id: String, val name: String, val description: String, val minimumExperience: String, val sessionsPerWeek: Int,
    val schedulingMode: String, val split: String, val sessionMinutes: Int, val totalWeeks: Int,
    val emphasisedMuscles: List<String> = emptyList(), val locked: Boolean = false,
    val minimumSessionMinutes: Int? = null,
    /** "Hypertrophy" or "Strength"; absent from an older server, whose programs are all of hypertrophy. */
    val goal: String? = null,
    /** Above zero, the person chooses which muscles (one to this many) the program emphasises. */
    val maximumChosenMuscles: Int? = null,
    /** Its sessions can be estimated longer than [sessionMinutes]; absent from an older server. */
    val sessionsMayExceedMaximum: Boolean? = null
)

data class ProgramMuscleSets(val muscle: String, val weeklySets: Double)

data class ProgramSampleExercise(val exerciseId: String, val name: String, val sets: Int, val minRepetitions: Int, val maxRepetitions: Int)

data class ProgramSampleSession(val title: String, val estimatedDurationMinutes: Int, val exercises: List<ProgramSampleExercise>)

/** A program as it would look for the equipment sent: nothing is created by reading it. */
data class ProgramSheetView(
    val program: ProgramView, val equipment: List<String>, val weeklySets: List<ProgramMuscleSets>, val sampleSession: ProgramSampleSession,
    /** How long the sessions of a normal week really are for what was sent, and the main muscles nothing trains in it. */
    val shortestSessionMinutes: Int? = null, val longestSessionMinutes: Int? = null, val untrainedMuscles: List<String>? = null
)

/** Replaces every priority of the current plan: an empty map clears them. */
/** The body areas the user cannot load now (an injury outside a session); an empty list means recovered. */
data class UpdateLimitationsRequest(val limitations: List<String>)
data class UpdateMusclePrioritiesRequest(val musclePriorities: Map<String, String>)

data class LogSetRequest(
    val exerciseId: String, val setNumber: Int, val weightKg: Double?, val repetitions: Int?, val rir: Double?,
    val completed: Boolean, val skippedReason: String? = null, val painReported: Boolean = false,
    /** Absent for the main set; 1 and up for its segments. */
    val segment: Int? = null
)

data class LogSessionRequest(
    val outcome: String, val nonCompletionReason: String = "None", val recovery: String = "Unknown", val sessionRpe: Double? = null,
    val painReported: Boolean = false, val notes: String? = null, val sets: List<LogSetRequest>,
    /** The post-exercise questions by exercise id; only answered ones are sent. */
    val exerciseFeedback: Map<String, ExerciseFeedbackRequest>? = null,
    /** When the workout happened (ISO instant). Fixed once, when the workout ends, so a retry or a queued send never changes it. */
    val performedAt: String? = null,
    /** Identifies this request: sending it again (lost answer, queue, second device) returns the saved result. */
    val clientRequestId: String? = null,
    /** The questions about each muscle trained, by the muscle name of the prescription; only answered ones are sent. */
    val muscleFeedback: Map<String, MuscleFeedbackRequest>? = null,
    /** The next weights answered during the workout. An older server ignores them. */
    val loadAnswers: List<LoadAnswerRequest>? = null,
    /** 1 = the repetitions of the one-sided exercises in this log are per side. Sent only when the session has one; an older server ignores it. */
    val repetitionConvention: Int? = null
)

fun LogSessionRequest.withoutHealthData() = copy(
    nonCompletionReason = if (nonCompletionReason == "Illness") "Other" else nonCompletionReason,
    painReported = false,
    sets = sets.map { it.copy(painReported = false, skippedReason = if (it.skippedReason == "pain" || it.skippedReason == "illness") "other" else it.skippedReason) },
    exerciseFeedback = exerciseFeedback?.mapValues { it.value.copy(discomfort = null, pain = null) }?.filterValues { !it.isEmpty }
)

/**
 * recovery: recovered|justRecovered|notRecovered, asked before the first exercise of the muscle; workload: low|adequate|high, asked
 * after its last one. Each may be null (not answered).
 */
data class MuscleFeedbackRequest(val recovery: String? = null, val workload: String? = null) {
    val isEmpty: Boolean get() = recovery == null && workload == null
}

/** stimulus: low|adequate|high, discomfort: none|mild|strong, preFatigue: recovered|loaded. Each may be null (not answered). */
data class ExerciseFeedbackRequest(
    val stimulus: String? = null, val discomfort: String? = null, val preFatigue: String? = null,
    /** It hurt. Only for an exercise no longer in the session: one that is carries the flag on its sets. */
    val pain: Boolean? = null
) {
    val isEmpty: Boolean get() = stimulus == null && discomfort == null && preFatigue == null && pain != true
}

/** One message of the manual-review conversation. [author] is "user" or "team" (the user never sees who on the team). */
data class ReviewMessage(val id: String, val author: String, val body: String, val createdAt: String)

/**
 * A request for a manual review of the plan and its conversation. [status] is "pending", "in_progress" or "reviewed";
 * [unread] counts the team messages not read yet; [messages] is only present when the conversation was asked for.
 */
data class ReviewRequestView(
    val id: String, val status: String, val createdAt: String, val updatedAt: String? = null, val reviewedAt: String? = null,
    val unread: Int = 0, val messages: List<ReviewMessage>? = null
)

data class ReviewRequestBody(val note: String?)

data class ReviewMessageBody(val body: String, val clientRequestId: String? = null)

/** Adds an exercise to one session only; the omitted fields take the server's moderate defaults. */
data class AddExerciseRequest(
    val exerciseId: String, val sets: Int? = null, val minRepetitions: Int? = null, val maxRepetitions: Int? = null,
    val targetRir: Double? = null, val restSeconds: Int? = null
)

data class SwapRequest(val replacementExerciseId: String, val applyToRemainingBlock: Boolean = false)

// Exercise catalog.

data class ExerciseListItem(
    val id: String, val nameEs: String, val nameEn: String, val descriptionEs: String, val difficulty: String,
    val equipment: String?, val requiredEquipment: List<String>, val movementPattern: String,
    val primaryMuscles: List<String>, val secondaryMuscles: List<String>, val minimumExperience: String,
    val isUnilateral: Boolean, val isBodyweight: Boolean, val selectionPriority: Int,
    /** The name in the request language, sent for every language other than Spanish and English. */
    val localizedName: String? = null
)
/** One exercise of the catalog kept on the phone to build a plan without a connection. */
data class CatalogExercise(
    val id: String, val nameEs: String, val nameEn: String, val difficulty: String, val equipment: String?,
    val requiredEquipment: List<String>?, val movementPattern: String, val primaryMuscles: List<String>?,
    val secondaryMuscles: List<String>?, val minimumExperience: String, val isUnilateral: Boolean, val isBodyweight: Boolean,
    val selectionPriority: Int, val allowedTechniques: List<String>?, val loadMode: String?, val localizedName: String? = null
)

/** The catalog as last received, with the tag that tells the server which copy this is. */
data class SavedCatalog(val etag: String?, val items: List<CatalogExercise>)

/** A manual plan written without a connection, waiting to be sent. [rejected] means the server refused it: [error] says why. */
data class PendingManualPlan(
    val request: ManualPlanRequest, val createdAtMillis: Long, val rejected: Boolean = false, val error: String? = null
)

data class ExercisePage(val items: List<ExerciseListItem>, val page: Int, val pageSize: Int, val totalCount: Int, val totalPages: Int)

/** Only the fields the app shows; the server may send more. */
data class ExerciseDetail(
    val id: String, val nameEs: String, val nameEn: String?, val descriptionEs: String?, val instructionsEs: List<String>,
    val tipsEs: List<String>, val difficulty: String, val equipment: String?, val requiredEquipment: List<String>,
    val bodyPart: String?, val movementPattern: String, val primaryMuscles: List<String>, val secondaryMuscles: List<String>, val minimumExperience: String?,
    val localizedName: String? = null, val localizedNameLanguage: String? = null, val localizedDescription: String? = null,
    val localizedInstructions: List<String>? = null, val localizedTips: List<String>? = null,
    /** The techniques a manual plan may use on it; null from an older server. */
    val allowedTechniques: List<String>? = null,
    /** What the weight of a set means (see [LoadMode]); null from an older server. */
    val loadMode: String? = null
)

/** Text resolved by GET /api/v1/exercises/{id}/localized for the request language. */
data class LocalizedExerciseText(
    val requestedLanguage: String, val name: String, val description: String, val instructions: List<String>, val tips: List<String>,
    val nameLanguage: String, val descriptionLanguage: String, val instructionsLanguage: String, val tipsLanguage: String,
    val isCompleteForRequestedLanguage: Boolean, val missingFields: List<String>
)

data class ExerciseImageSlots(val slots: List<Int>, val attribution: String?)

// Subscription.

data class SubscriptionStatus(
    val hasAccess: Boolean, val enforced: Boolean = true, val status: String = "none", val productId: String? = null,
    val startedAt: String? = null, val expiresAt: String? = null, val autoRenewing: Boolean = false, val source: String? = null,
    /** End of the promotional Premium time (welcome period or referral rewards) that is active now; the server decides it. */
    val promoExpiresAt: String? = null
) {
    /** Premium can be offered: the backend charges for it and the account has no access yet. */
    val canUpgrade: Boolean get() = enforced && !hasAccess
}
data class VerifySubscriptionRequest(val productId: String, val purchaseToken: String)

/** Where in the app the Premium offer was opened from: account, plan, session or onboarding. */
data class PaywallViewRequest(val source: String)

// Current block (GET api/v1/plans/current/block): every week of the current mesocycle.
data class BlockWeekView(val weekNumber: Int, val weekStart: String?, val weekEnd: String?, val isCurrent: Boolean, val sessions: List<SessionView>)
data class BlockView(val planId: String, val mesocycle: MesocycleView?, val weeks: List<BlockWeekView>, val locked: Boolean = false)

// Progress (GET api/v1/plans/progress): everything the user logged, across plans.

data class ProgressSummary(
    val totalSessions: Int, val sessionsLast30Days: Int, val sessionsThisWeek: Int, val weeklyGoal: Int, val streakWeeks: Int,
    val totalSets: Int, val totalVolumeKg: Double
)
data class ExercisePoint(val date: String, val topWeightKg: Double, val repsAtTop: Int, val estimatedOneRepMaxKg: Double?, val volumeKg: Double, val sets: Int, val totalLoadKg: Double? = null)
data class ExerciseProgress(
    val exerciseId: String, val name: String, val sessions: Int, val lastDate: String, val bestWeightKg: Double?,
    val bestEstimatedOneRepMaxKg: Double?, val recordDate: String?, val newRecord: Boolean, val points: List<ExercisePoint>, val dumbbellCount: Int? = null
)
/** Effective sets per week of one muscle (primary 1 per set, secondary 0.5), aligned with [ProgressView.weekStarts]. */
data class MuscleVolume(
    val muscle: String, val setsByWeek: List<Double>,
    /** Workouts of each week that really worked the muscle. */
    val sessionsByWeek: List<Int>? = null,
    /** What the active plan asks of it per seven days. */
    val prescribedPerSevenDays: Double? = null,
    /** The direct part of [setsByWeek] (exercises that have the muscle as primary), same weeks. Null from an older server. */
    val directSetsByWeek: List<Double>? = null,
    /** Sets where the muscle takes part with no estimable magnitude, by week. NOT in [setsByWeek]. Null when there are none. */
    val notEstimatedSetsByWeek: List<Double>? = null,
    /** Sets where the participation of the muscle is unknown, by week. NOT in [setsByWeek]. Null when there are none. */
    val unknownSetsByWeek: List<Double>? = null
)

/** Effective sets of one muscle in a block: asked and done. */
data class BlockMuscle(val muscle: String, val prescribedSets: Double, val performedSets: Double)

/** An exercise shared with the previous training block and how its estimated maximum moved. */
data class BlockExercise(val exerciseId: String, val name: String, val changePercent: Double)

data class BlockSummary(
    val sequence: Int, val isDeload: Boolean, val startWeek: Int, val weeks: Int, val sessionsPlanned: Int, val sessionsDone: Int,
    val muscles: List<BlockMuscle>, val exercises: List<BlockExercise>
)

data class BlockSummaries(val blocks: List<BlockSummary>)

/** Something worth reviewing: why, what could be done and how sure it is ("low" or "medium"). Nothing is applied. */
data class Recommendation(
    val kind: String, val title: String, val why: String, val suggestion: String, val confidence: String,
    val exerciseId: String? = null, val exerciseName: String? = null, val sessionId: String? = null
)

data class Recommendations(val items: List<Recommendation>, val locked: Boolean = false)
data class SessionMinutesRequest(
    val minutes: Int,
    /** Also rewrite the weeks already written that have not started. Absent: only the blocks generated from now on. */
    val applyToPendingWeeks: Boolean? = null,
    /** Sessions being trained or waiting to be sent: their weeks count as started. */
    val startedSessionIds: List<String>? = null
)

/** What a new time per session would change; [fromWeek] is null when no written session would. */
data class SessionMinutesPreview(
    val minutes: Int, val fromWeek: Int?, val fromDate: String?, val updatedSessions: Int, val keptSessions: Int,
    val longestBefore: Int, val longestAfter: Int, val setsBefore: Int, val setsAfter: Int
)
data class ProgressView(val summary: ProgressSummary, val weekStarts: List<String>, val muscles: List<MuscleVolume>, val exercises: List<ExerciseProgress>)

// Next session (GET api/v1/plans/current/next): the backend decides which session comes next and whether the muscles are recovered.

/** A pending session whose planned date has passed (calendar plans only). It can still be registered or skipped. */
data class OverdueSessionView(val id: String, val sequenceIndex: Int, val title: String, val date: String)

/** A later pending session that is recovered now. */
data class RecoveryAlternativeView(val sessionId: String, val sequenceIndex: Int, val title: String)

/**
 * Recovery advice (Premium): [state] is "Ready", "Caution" or "Wait"; [availableAt] is the estimate (null when ready), [reasons] say
 * which muscles are still recovering and [alternatives] are later sessions that can be done now. Advice only: the user can always train.
 */
data class AvailabilityView(val state: String, val availableAt: String?, val reasons: List<String>, val alternatives: List<RecoveryAlternativeView>)

/** Where the session is in the program: its period (a week, or a cycle in a sequence plan), its place in it and its block. */
data class NextPositionView(val period: Int, val sessionInPeriod: Int, val sessionsInPeriod: Int, val mesocycle: MesocycleView?)

/** Shown after a long time without training: advice to ease back in. The plan does not move meanwhile. */
data class ReentryView(val daysSinceLastWorkout: Int, val message: String, val applied: Boolean = false)

/** Calendar plans: the pending program is [weeksBehind] whole weeks behind the calendar and can be moved to today. */
data class RescheduleOfferView(val weeksBehind: Int)

/** What moving the plan did: whole weeks moved, sessions whose date changed and the plan's new dates. */
data class RescheduleResult(val weeksShifted: Int, val sessionsMoved: Int, val startDate: String, val endDate: String)

data class NextSessionView(
    val planId: String, val schedulingMode: String, val timeline: String, val session: SessionView?, val position: NextPositionView?,
    val availability: AvailabilityView?, val availabilityLocked: Boolean = false, val overdue: List<OverdueSessionView> = emptyList(),
    val locked: Boolean = false, val reentry: ReentryView? = null, val reschedule: RescheduleOfferView? = null,
    val adjustment: AdjustmentView? = null
)

/**
 * What to do about the sessions not done, decided by the backend. [strategy] is Continue, Shift, EaseBack or Rebuild; [message] explains it in the
 * app language. [suggestSkip]: omitting the oldest late session is better than recovering it. [canSkip]: any pending session can be omitted.
 */
data class AdjustmentView(
    val strategy: String, val reason: String, val message: String, val easeBackSessions: Int = 0,
    val canReschedule: Boolean = false, val suggestSkip: Boolean = false, val canSkip: Boolean = true
)

/** Omits a pending session on purpose: [reason] is Time, Fatigue, Equipment, Motivation, Illness or Other. */
data class SkipSessionRequest(val reason: String, val notes: String? = null)

data class SkipResult(val session: SessionView, val adapted: Boolean = false, val message: String = "")

/** Something pain holds back until the person says it is gone; without an exercise it is the whole plan. */
data class PainHoldView(val id: String, val exerciseId: String?, val exerciseName: String?, val since: String)
