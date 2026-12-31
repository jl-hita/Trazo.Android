package com.trazo.android.ui.workout

import kotlin.math.roundToInt

/** What a finished workout amounts to, shown before anything else about it. */
data class WorkoutSummary(val sets: Int, val exercises: Int, val volumeKg: Double, val minutes: Int?)

object WorkoutSummaries {
    /** Volume as the progress screens count it: weight times repetitions as logged. The help of an assisted machine is not load. */
    fun of(entries: List<ExerciseEntry>, minutes: Int?): WorkoutSummary {
        val done = entries.map { e -> e to e.sets.filter { it.counts } }.filter { it.second.isNotEmpty() }
        val volume = done.sumOf { (entry, sets) ->
            if (!entry.exercise.mode.asksForWeight || entry.exercise.mode == com.trazo.android.data.model.LoadMode.Assisted) 0.0
            else sets.flatMap { listOf(it) + it.segments.filter { s -> s.done } }.sumOf {
                (WorkoutViewModel.parseWeight(it.weight) ?: 0.0) * (WorkoutViewModel.parseReps(it.reps) ?: 0)
            }
        }
        return WorkoutSummary(done.sumOf { it.second.size }, done.size, volume, minutes)
    }
}

/**
 * Loads to work up to the first set with: a suggestion of the app, not of the engine. Each is a share of the working weight,
 * rounded to what a gym can usually load, with fewer repetitions as it gets heavier.
 */
object WarmupLoads {
    fun of(working: Double, sets: Int): List<Pair<Double, Int>> {
        val shares = when {
            sets <= 0 || working < 10 -> return emptyList()
            sets == 1 -> listOf(0.6 to 6)
            sets == 2 -> listOf(0.5 to 8, 0.7 to 5)
            else -> listOf(0.4 to 8, 0.6 to 5, 0.8 to 3)
        }
        return shares.map { (share, reps) -> (working * share / 2.5).roundToInt() * 2.5 to reps }.filter { it.first > 0 && it.first < working }.distinctBy { it.first }
    }
}

/** Which plates go on each side of a bar. */
object Plates {
    val SIZES = listOf(25.0, 20.0, 15.0, 10.0, 5.0, 2.5, 1.25)
    val BARS = listOf(20.0, 15.0, 10.0)

    data class Result(val perSide: List<Double>, val total: Double)

    /** The heaviest load not above [target] that the plates make on a bar of [bar] kilos. */
    fun of(target: Double, bar: Double): Result {
        var left = ((target - bar) / 2).coerceAtLeast(0.0)
        val used = mutableListOf<Double>()
        SIZES.forEach { plate -> while (left + 1e-9 >= plate) { used += plate; left -= plate } }
        return Result(used, bar + used.sum() * 2)
    }
}
