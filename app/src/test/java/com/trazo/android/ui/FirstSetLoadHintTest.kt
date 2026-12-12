package com.trazo.android.ui

import com.trazo.android.data.model.ExerciseView
import com.trazo.android.ui.workout.ExerciseEntry
import com.trazo.android.ui.workout.FirstSetLoadHint
import com.trazo.android.ui.workout.LoadHint
import com.trazo.android.ui.workout.SetEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FirstSetLoadHintTest {
    private val squat = ExerciseView(
        "squat", "Squat", 1, 3, 3, 6, 2.0, 240, "DoubleProgression", 100.0, null, null, null, emptyList(), emptyList(), null
    )

    private fun entry(weight: String, reps: String, rir: String, done: Boolean = true) =
        ExerciseEntry(squat, listOf(SetEntry(weight, reps, rir, done), SetEntry(weight), SetEntry(weight)))

    @Test
    fun aHardFirstSetProposesLessLoad() {
        assertEquals(LoadHint(95.0, false), FirstSetLoadHint.of(entry("100", "4", "0"), false))
        assertEquals(LoadHint(95.0, false), FirstSetLoadHint.of(entry("100", "2", ""), false))
    }

    @Test
    fun aVeryEasyFirstSetProposesMore_unlessSomethingHurts() {
        assertEquals(LoadHint(105.0, true), FirstSetLoadHint.of(entry("100", "6", "4"), false))
        assertNull(FirstSetLoadHint.of(entry("100", "6", "4"), true))
    }

    @Test
    fun aHeldExerciseIsNeverToldToAddLoad_butMayStillBeToldToTakeSomeOff() {
        val held = entry("100", "6", "4").let { it.copy(exercise = it.exercise.copy(increaseOnHold = true)) }
        assertNull(FirstSetLoadHint.of(held, false))
        val hard = entry("100", "2", "0").let { it.copy(exercise = it.exercise.copy(increaseOnHold = true)) }
        assertEquals(LoadHint(95.0, false), FirstSetLoadHint.of(hard, false))
    }

    @Test
    fun nothingIsProposedWhenAsPlanned_notDone_orTheStepIsTooBig() {
        assertNull(FirstSetLoadHint.of(entry("100", "5", "2"), false))
        assertNull(FirstSetLoadHint.of(entry("100", "2", "0", done = false), false))
        assertNull(FirstSetLoadHint.of(entry("6", "2", "0"), false))
    }

    @Test
    fun withoutRecommendationsNoLoadIsProposed_lighterOrHeavier() {
        assertNull(FirstSetLoadHint.of(entry("100", "4", "0"), false, withheld = true))
        assertNull(FirstSetLoadHint.of(entry("100", "6", "4"), false, withheld = true))
    }

    @Test
    fun theStepOfTheEquipmentSentByTheServerIsTheOneUsed() {
        fun machine(weight: String, step: Double) =
            entry(weight, "2", "0").let { it.copy(exercise = it.exercise.copy(loadStepKg = step)) }
        assertEquals(LoadHint(95.0, false), FirstSetLoadHint.of(machine("100", 5.0), false))
        assertEquals(LoadHint(94.0, false), FirstSetLoadHint.of(machine("100", 2.0), false))
        // A step of more than 10 % of the load is not proposed.
        assertNull(FirstSetLoadHint.of(machine("40", 5.0), false))
    }

    @Test
    fun onlyTheFirstSetIsRead() {
        val second = entry("100", "2", "0").let { it.copy(sets = listOf(it.sets[0], it.sets[0], it.sets[2])) }
        assertNull(FirstSetLoadHint.of(second, false))
    }
}
