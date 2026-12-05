package com.trazo.android.ui

import com.trazo.android.data.model.ExerciseView
import com.trazo.android.data.model.SessionView
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionAwaitsReviewTest {
    private val empty = SessionView("s", 1, null, null, "A", 45, "Planned", emptyList(), null)
    private val squat = ExerciseView(
        "squat", "Squat", 1, 3, 3, 6, 2.0, 240, "DoubleProgression", 100.0, null, null, null, emptyList(), emptyList(), null
    )

    @Test
    fun aPendingSessionWithoutExercisesAwaitsReview_evenFromAServerWithoutTheFlag() {
        assertTrue(empty.awaitsReview)
        assertTrue(empty.copy(needsReview = true).awaitsReview)
    }

    @Test
    fun aSessionWithExercisesOrAlreadyResolvedDoesNot() {
        assertFalse(empty.copy(exercises = listOf(squat)).awaitsReview)
        assertFalse(empty.copy(status = "Skipped").awaitsReview)
    }
}
