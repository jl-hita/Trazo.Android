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
        assertEquals(LoadHint.Lighter, FirstSetLoadHint.of(entry("100", "4", "0"), false))
        assertEquals(LoadHint.Lighter, FirstSetLoadHint.of(entry("100", "2", ""), false))
    }

    @Test
    fun aVeryEasyFirstSetProposesMore_unlessSomethingHurts() {
        assertEquals(LoadHint.Heavier, FirstSetLoadHint.of(entry("100", "6", "4"), false))
        assertNull(FirstSetLoadHint.of(entry("100", "6", "4"), true))
    }

    @Test
    fun aHeldExerciseIsNeverToldToAddLoad_butMayStillBeToldToTakeSomeOff() {
        val held = entry("100", "6", "4").let { it.copy(exercise = it.exercise.copy(increaseOnHold = true)) }
        assertNull(FirstSetLoadHint.of(held, false))
        val hard = entry("100", "2", "0").let { it.copy(exercise = it.exercise.copy(increaseOnHold = true)) }
        assertEquals(LoadHint.Lighter, FirstSetLoadHint.of(hard, false))
    }

    @Test
    fun nothingIsSaidWhenAsPlanned_orNotDone() {
        assertNull(FirstSetLoadHint.of(entry("100", "5", "2"), false))
        assertNull(FirstSetLoadHint.of(entry("100", "2", "0", done = false), false))
    }

    /** No weight is named, so a light load is told which way too: there is no step to be too big. */
    @Test
    fun aLightLoadIsToldWhichWayWithoutANumber() {
        assertEquals(LoadHint.Lighter, FirstSetLoadHint.of(entry("6", "2", "0"), false))
    }

    @Test
    fun nothingLeftToSayOnceTheOtherSetsWereChangedThatWay() {
        val changed = entry("100", "2", "0").let { it.copy(sets = listOf(it.sets[0], SetEntry("90"), SetEntry("90"))) }
        assertNull(FirstSetLoadHint.of(changed, false))
    }

    @Test
    fun withoutRecommendationsNoLoadIsProposed_lighterOrHeavier() {
        assertNull(FirstSetLoadHint.of(entry("100", "4", "0"), false, withheld = true))
        assertNull(FirstSetLoadHint.of(entry("100", "6", "4"), false, withheld = true))
    }

    @Test
    fun onlyTheFirstSetIsRead() {
        val second = entry("100", "2", "0").let { it.copy(sets = listOf(it.sets[0], it.sets[0], it.sets[2])) }
        assertNull(FirstSetLoadHint.of(second, false))
    }
}
