package com.trazo.android.data.model

/** The training journal, period statistics and achievements of the server (backend docs/training-journal.md). All of it is read-only. */

data class JournalCard(
    val id: String, val performedAt: String, val date: String, val title: String, val outcome: String,
    val exercises: List<String>, val exerciseCount: Int, val sets: Int, val volumeKg: Double, val records: Int
)

data class JournalTotals(val date: String, val topWeightKg: Double, val repsAtTop: Int, val estimatedOneRepMaxKg: Double?, val volumeKg: Double, val sets: Int)

data class JournalSetView(
    val setNumber: Int, val segment: Int, val weightKg: Double?, val repetitions: Int?, val rir: Double?, val completed: Boolean,
    val skippedReason: String?, val pain: Boolean
)

data class JournalExercise(
    val exerciseId: String, val name: String, val dumbbellCount: Int?, val sets: List<JournalSetView>, val totals: JournalTotals,
    val previous: JournalTotals?, val record: Boolean
)

data class JournalDetail(
    val workout: JournalCard, val sessionRpe: Double?, val notes: String?, val exercises: List<JournalExercise>, val previousSame: JournalCard?,
    /** Sets per muscle of this workout; absent from a server that does not count them. */
    val muscles: List<JournalMuscle>? = null
)

data class JournalMuscle(val muscle: String, val sets: Double)

data class JournalThenNow(val exerciseId: String, val name: String, val then: JournalTotals, val now: JournalTotals)

data class JournalMemory(val monthsAgo: Int, val workout: JournalCard, val comparisons: List<JournalThenNow>)

data class JournalPage(val items: List<JournalCard>, val nextCursor: String?, val firstWorkout: String?, val memory: JournalMemory?)

data class PeriodTotals(val workouts: Int, val trainingDays: Int, val sets: Int, val volumeKg: Double, val exercises: Int, val records: Int)

data class PeriodBucket(val start: String, val workouts: Int, val sets: Int, val volumeKg: Double)

data class PeriodExercise(
    val exerciseId: String, val name: String, val workouts: Int, val sets: Int, val volumeKg: Double,
    val bestEstimatedOneRepMaxKg: Double?, val previousBestEstimatedOneRepMaxKg: Double?
)

data class PeriodMuscle(val muscle: String, val sets: Double, val previousSets: Double?)

data class PeriodRecord(val workoutId: String, val date: String, val exerciseId: String, val name: String, val estimatedOneRepMaxKg: Double, val previousKg: Double)

data class PeriodStats(
    val period: String, val from: String, val to: String, val previousFrom: String?, val previousTo: String?, val inProgress: Boolean,
    val previousPartial: Boolean, val firstWorkout: String?, val current: PeriodTotals, val previous: PeriodTotals?, val bucketDays: Int,
    val buckets: List<PeriodBucket>, val muscles: List<PeriodMuscle>, val muscleWorkoutsNotCounted: Int, val exercises: List<PeriodExercise>,
    val records: List<PeriodRecord>, val busiestMonth: String?
)

data class Achievement(val id: String, val category: String, val target: Double, val current: Double, val unlockedOn: String?, val detail: String?)

data class ProfileExercise(val exerciseId: String, val name: String, val workouts: Int)

data class Achievements(
    val firstWorkout: String?, val workouts: Int, val trainingDays: Int, val activeWeeks: Int, val sets: Int, val volumeKg: Double,
    val records: Int, val favouriteExercises: List<ProfileExercise>, val achievements: List<Achievement>
)
