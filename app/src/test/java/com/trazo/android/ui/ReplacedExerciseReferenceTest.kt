package com.trazo.android.ui

import com.google.gson.Gson
import com.trazo.android.data.model.ExerciseView
import com.trazo.android.data.model.LastSetView
import com.trazo.android.data.model.LoadMode
import com.trazo.android.ui.workout.replacedSetsText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** INC-093: what was done with a replaced exercise is read and shown, and is never taken for this one's load. */
class ReplacedExerciseReferenceTest {
    private val sets = listOf(LastSetView(1, 40.0, 10, 2.0), LastSetView(2, 40.0, 8, 1.0), LastSetView(3, 40.0, null, null))

    @Test
    fun theReferenceTheServerSendsIsKeptAndProposesNothing() {
        val view = Gson().fromJson(
            """{"exerciseId":"b","name":"B","swappedFromExerciseId":"a","lastPerformance":null,
               "replacedPerformance":{"date":"2026-12-01","suggestedLoadKg":null,"suggestionBasis":"reference",
               "sets":[{"setNumber":1,"weightKg":40.0,"repetitions":10,"rir":2}]}}""",
            ExerciseView::class.java
        )
        assertEquals("reference", view.replacedPerformance?.suggestionBasis)
        assertEquals(40.0, view.replacedPerformance?.sets?.single()?.weightKg)
        assertNull(view.lastPerformance)
    }

    @Test
    fun theWeightsOfAnExerciseWithALoadAreWritten() {
        assertEquals("40\u00A0kg\u00A0×\u00A010, 8", replacedSetsText(sets, LoadMode.External))
    }

    @Test
    fun theHelpOfAnAssistedMachineIsNeverWrittenAsAWeight() {
        assertEquals("10 · 8", replacedSetsText(sets, LoadMode.Assisted))
    }
}
