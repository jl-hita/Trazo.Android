package com.trazo.android.ui

import com.trazo.android.data.model.LastPerformanceView
import com.trazo.android.data.model.LastSetView
import com.trazo.android.data.model.LoadMode
import com.trazo.android.testing.sampleSession
import com.trazo.android.ui.workout.WorkoutViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the weight of a set means: which exercises ask for it, and that a bodyweight one never starts with, or sends, one. */
class LoadModeTest {
    private val exercise = sampleSession().exercises.first().copy(targetLoadKg = 20.0)

    @Test fun `a server that says nothing, or something new, reads as an external load`() {
        assertEquals(LoadMode.External, LoadMode.of(null))
        assertEquals(LoadMode.External, LoadMode.of("Something"))
        assertEquals(LoadMode.External, exercise.copy(loadMode = null).mode)
        assertEquals(LoadMode.BodyweightLoadable, LoadMode.of("BodyweightLoadable"))
        assertEquals(LoadMode.Assisted, exercise.copy(loadMode = "Assisted").mode)
    }

    @Test fun `only a bodyweight exercise has no weight field`() {
        assertFalse(LoadMode.Bodyweight.asksForWeight)
        listOf(LoadMode.External, LoadMode.BodyweightLoadable, LoadMode.Assisted).forEach { assertTrue(it.name, it.asksForWeight) }
    }

    @Test fun `a bodyweight exercise starts with no weight in its sets`() {
        val bodyweight = exercise.copy(loadMode = "Bodyweight")

        assertNull(WorkoutViewModel.proposedLoad(bodyweight))
        assertTrue(WorkoutViewModel.freshEntry(bodyweight).sets.all { it.weight.isEmpty() })
        assertEquals(20.0, WorkoutViewModel.proposedLoad(exercise)!!, 0.0)
    }

    @Test fun `after a long break the old weight is not put in the fields`() {
        val old = LastPerformanceView("2026-01-10", listOf(LastSetView(1, 80.0, 8, 2.0)), null, "recalibrate")

        assertNull(WorkoutViewModel.proposedLoad(exercise.copy(targetLoadKg = null, lastPerformance = old)))
        assertEquals(80.0, WorkoutViewModel.proposedLoad(exercise.copy(targetLoadKg = null, lastPerformance = old.copy(suggestionBasis = "repeat")))!!, 0.0)
    }

    @Test fun `without recommendations the last weight is not put in the fields, a written target is`() {
        val last = LastPerformanceView("2026-01-10", listOf(LastSetView(1, 80.0, 8, 2.0)), null, null, adviceWithheld = true)

        assertNull(WorkoutViewModel.proposedLoad(exercise.copy(targetLoadKg = null, lastPerformance = last)))
        assertEquals(20.0, WorkoutViewModel.proposedLoad(exercise.copy(lastPerformance = last))!!, 0.0)
    }
}
