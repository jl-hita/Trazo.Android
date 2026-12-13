package com.trazo.android.ui

import com.google.gson.Gson
import com.trazo.android.data.model.ExerciseView
import com.trazo.android.data.model.LastPerformanceView
import com.trazo.android.data.model.LastSetView
import com.trazo.android.ui.workout.WorkoutViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** A direction without a weight: what the fields start with. */
class LoadGuidanceTest {
    private val squat = ExerciseView(
        "squat", "Squat", 1, 3, 3, 6, 2.0, 240, "DoubleProgression", null, null, null, null, emptyList(), emptyList(), null
    )

    private fun last(basis: String, suggested: Double?, guidance: String?) =
        LastPerformanceView("2026-12-01", listOf(LastSetView(1, 60.0, 6, 2.0)), suggested, basis, loadGuidance = guidance)

    @Test
    fun whenALighterOneIsCalledForTheHeavyLoadIsNotFilledIn() {
        val ex = squat.copy(lastPerformance = last("lower", null, "lower_available"))
        assertNull(WorkoutViewModel.proposedLoad(ex))
    }

    @Test
    fun whenAHeavierOneIsCalledForTheLastLoadIsFilledIn_neverAnotherNumber() {
        val ex = squat.copy(lastPerformance = last("repeat", 60.0, "next_available"))
        assertEquals(60.0, WorkoutViewModel.proposedLoad(ex)!!, 0.0)
    }

    @Test
    fun anAnswerOfAnOlderServerHasNoGuidance() {
        val old = Gson().fromJson(
            """{"date":"2026-12-01","sets":[],"suggestedLoadKg":62.5,"suggestionBasis":"increase","adviceWithheld":false}""",
            LastPerformanceView::class.java
        )
        assertNull(old.loadGuidance)
        assertEquals(62.5, WorkoutViewModel.proposedLoad(squat.copy(lastPerformance = old))!!, 0.0)
    }
}
