package com.trazo.android.ui.workout

import com.trazo.android.data.model.LoadMode
import kotlin.math.max
import kotlin.math.roundToInt

/** A load proposed for the rest of the sets of an exercise, from how the first one went. */
data class LoadHint(val weightKg: Double, val heavier: Boolean)

/**
 * Autoregulation inside the session. Only the first set is read: the server judges an exercise by the load most of its sets used and
 * tolerates one that differs, so changing the load later would leave the session out of the progression. The step is about 5 % (never
 * less than the step of the equipment, and nothing when that step is more than 10 % of the load). The step of the equipment is the
 * server's when it sends one, else the general default. The figures are a product choice.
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
        val increment = ex.loadStepKg?.takeIf { it > 0 } ?: if (weight < 20.0) 1.0 else 2.5
        val step = max(increment, (weight * 0.05 / increment).roundToInt() * increment)
        if (step > weight * 0.10) return null
        val next = if (tooHeavy) weight - step else weight + step
        // Already written in the remaining sets: nothing left to propose.
        if (entry.sets.drop(1).all { WorkoutViewModel.parseWeight(it.weight) == next }) return null
        return LoadHint(next, heavier = !tooHeavy)
    }
}
