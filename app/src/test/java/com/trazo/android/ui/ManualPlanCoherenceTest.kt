package com.trazo.android.ui

import com.trazo.android.data.model.LastPerformanceView
import com.trazo.android.data.model.LastSetView
import com.trazo.android.data.model.NOT_DECLARED
import com.trazo.android.testing.sampleSession
import com.trazo.android.ui.manual.ManualPlanState
import com.trazo.android.ui.manual.ManualPlanViewModel
import com.trazo.android.ui.workout.WorkoutViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A plan the user wrote: nothing in the fields that they did not accept, and no goal or level they did not say. */
class ManualPlanCoherenceTest {
    private val exercise = sampleSession().exercises.first().copy(targetLoadKg = null)
    private fun last(suggested: Double?, basis: String?, withheld: Boolean = false) =
        LastPerformanceView("2026-11-10", listOf(LastSetView(1, 60.0, 10, 2.0)), suggested, basis, adviceWithheld = withheld)

    @Test fun `a proposal nobody accepted is not put in the fields of a manual plan`() {
        listOf("increase", "decrease", "estimate").forEach { basis ->
            val proposed = exercise.copy(lastPerformance = last(62.5, basis))
            assertNull(basis, WorkoutViewModel.proposedLoad(proposed, manual = true))
            assertTrue(basis, WorkoutViewModel.freshEntry(proposed, manual = true).sets.all { it.weight.isEmpty() })
            // A generated plan keeps what was already validated.
            assertEquals(62.5, WorkoutViewModel.proposedLoad(proposed)!!, 0.0)
        }
    }

    @Test fun `a manual plan starts from the accepted target or from a repetition the server states`() {
        assertEquals(60.0, WorkoutViewModel.proposedLoad(exercise.copy(lastPerformance = last(60.0, "repeat")), manual = true)!!, 0.0)
        assertEquals(65.0, WorkoutViewModel.proposedLoad(exercise.copy(targetLoadKg = 65.0, lastPerformance = last(62.5, "increase")), manual = true)!!, 0.0)
    }

    @Test fun `without Premium, or with only another exercise to go by, nothing is put in the fields of a manual plan`() {
        assertNull(WorkoutViewModel.proposedLoad(exercise.copy(lastPerformance = last(null, null, withheld = true)), manual = true))
        assertNull(WorkoutViewModel.proposedLoad(exercise.copy(lastPerformance = last(null, "reference")), manual = true))
        assertNull(WorkoutViewModel.proposedLoad(exercise.copy(lastPerformance = last(null, null)), manual = true))
        assertNull(WorkoutViewModel.proposedLoad(exercise, manual = true))
    }

    private val state = ManualPlanState(name = "Plan")
    private fun sent(s: ManualPlanState) = ManualPlanViewModel.buildRequest(s, emptyList()).let { it.goal to it.experience }

    @Test fun `no goal or level is sent unless the user says one`() {
        assertEquals(null to null, sent(state))
        assertEquals("Strength" to null, sent(state.copy(goal = "Strength")))
        assertEquals("Hypertrophy" to "Advanced", sent(state.copy(goal = "Hypertrophy", experience = "Advanced")))
    }

    @Test fun `taking away what the plan said is told to the server`() {
        assertEquals(NOT_DECLARED to null, sent(state.copy(savedGoal = "Strength")))
        assertEquals("Strength" to NOT_DECLARED, sent(state.copy(goal = "Strength", savedExperience = "Beginner")))
    }
}
