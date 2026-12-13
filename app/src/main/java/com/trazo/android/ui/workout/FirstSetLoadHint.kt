package com.trazo.android.ui.workout

import com.trazo.android.data.model.LoadMode

/** Which way to move the load for the rest of the sets of an exercise, from how the first one went. */
enum class LoadHint { Heavier, Lighter }

/**
 * Autoregulation inside the session. Only the first set is read: the server judges an exercise by the load most of its sets used and
 * tolerates one that differs, so changing the load later would leave the session out of the progression. No weight is named: which
 * ones the user has is not known. The thresholds are a product choice.
 */
object FirstSetLoadHint {
    private const val RESERVE_GAP = 2.0

    /** [withheld]: a manual plan without Premium, where proposing a load, lighter or heavier, is not given. */
    fun of(entry: ExerciseEntry, discomfort: Boolean, withheld: Boolean = false): LoadHint? {
        if (withheld) return null
        val ex = entry.exercise
        if (ex.mode != LoadMode.External || ex.technique != null || ex.progressionRule == "None" || discomfort) return null
        val first = entry.sets.firstOrNull()?.takeIf { it.done } ?: return null
        if (entry.sets.size < 2 || entry.sets.drop(1).any { it.done }) return null
        val weight = WorkoutViewModel.parseWeight(first.weight)?.takeIf { it > 0 } ?: return null
        val reps = WorkoutViewModel.parseReps(first.reps) ?: return null
        val rir = WorkoutViewModel.parseRir(first.rir)
        val target = ex.targetRir
        val tooHeavy = reps < ex.minRepetitions || (rir != null && target != null && rir <= target - RESERVE_GAP)
        val tooLight = reps >= ex.maxRepetitions && rir != null && target != null && rir >= target + RESERVE_GAP
        if (!tooHeavy && !tooLight) return null
        // The server holds the increase: only a lighter load may still be proposed.
        if (!tooHeavy && ex.increaseOnHold) return null
        // Already changed that way in the remaining sets: nothing left to say.
        val rest = entry.sets.drop(1).map { WorkoutViewModel.parseWeight(it.weight) }
        if (rest.all { it != null && if (tooHeavy) it < weight else it > weight }) return null
        return if (tooHeavy) LoadHint.Lighter else LoadHint.Heavier
    }
}
