package com.trazo.android.data

import com.google.gson.Gson
import com.trazo.android.data.model.ExerciseProgress
import com.trazo.android.data.model.ExerciseView
import com.trazo.android.data.model.LoadRecommendationView
import com.trazo.android.testing.sampleSession
import com.trazo.android.ui.workout.FinishForm
import com.trazo.android.ui.workout.WorkoutViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The dumbbell convention: the weight is that of ONE dumbbell. The server says how many carry the set; a server that says nothing
 * (older, or an exercise that is not classified) gives no hint and nothing is assumed.
 */
class DumbbellConventionTest {
    private val gson = Gson()
    private val exercise = sampleSession().exercises.first()

    @Test fun `an exercise with two dumbbells and one with a single dumbbell are read as the server sent them`() {
        val base = gson.toJson(exercise)
        val two = gson.fromJson(base.replaceFirst("{", "{\"dumbbellCount\":2,"), ExerciseView::class.java)
        val one = gson.fromJson(base.replaceFirst("{", "{\"dumbbellCount\":1,"), ExerciseView::class.java)
        assertEquals(2, two.dumbbellCount)
        assertEquals(1, one.dumbbellCount)
    }

    @Test fun `a server without the field gives no hint and nothing is assumed`() {
        val plain = gson.fromJson(gson.toJson(exercise).replace(Regex("\"dumbbellCount\":[^,}]*,?"), ""), ExerciseView::class.java)
        assertNull(plain.dumbbellCount)
        assertNull(exercise.copy(dumbbellCount = null).dumbbellCount)
    }

    @Test fun `the progress and the recommendations carry the count and the derived total, and an old server's payload still reads`() {
        val progress = gson.fromJson(
            "{\"exerciseId\":\"db-curl\",\"name\":\"x\",\"sessions\":1,\"lastDate\":\"2026-12-29\",\"newRecord\":false," +
                "\"points\":[{\"date\":\"2026-12-29\",\"topWeightKg\":20.0,\"repsAtTop\":10,\"volumeKg\":200.0,\"sets\":1,\"totalLoadKg\":400.0}],\"dumbbellCount\":2}",
            ExerciseProgress::class.java
        )
        assertEquals(2, progress.dumbbellCount)
        assertEquals(400.0, progress.points.single().totalLoadKg!!, 0.0)
        assertEquals(200.0, progress.points.single().volumeKg, 0.0)
        val old = gson.fromJson(
            "{\"date\":\"2026-12-20\",\"topWeightKg\":20.0,\"repsAtTop\":10,\"volumeKg\":200.0,\"sets\":1}",
            com.trazo.android.data.model.ExercisePoint::class.java
        )
        assertNull(old.totalLoadKg)
        val recommendation = gson.fromJson(
            "{\"id\":\"a\",\"sessionId\":\"s\",\"sessionTitle\":\"t\",\"exerciseId\":\"e\",\"name\":\"n\",\"minRepetitions\":8,\"maxRepetitions\":12,\"proposedKg\":22.0," +
                "\"action\":\"Increase\",\"explanation\":\"x\",\"basedOnDate\":\"2026-12-20\",\"dumbbellCount\":2}",
            LoadRecommendationView::class.java
        )
        assertEquals(2, recommendation.dumbbellCount)
    }

    @Test fun `a log with a one-sided exercise states that its repetitions are per side, and any other log says nothing`() {
        val oneSided = WorkoutViewModel.freshEntry(exercise.copy(isUnilateral = true))
        val twoSided = WorkoutViewModel.freshEntry(exercise.copy(isUnilateral = false))
        assertEquals(1, WorkoutViewModel.buildLogRequest(listOf(twoSided, oneSided), FinishForm()).repetitionConvention)
        assertNull(WorkoutViewModel.buildLogRequest(listOf(twoSided), FinishForm()).repetitionConvention)
    }

    @Test fun `an older server sends no unilateral flag and the exercise reads as two-sided`() {
        val plain = gson.fromJson(gson.toJson(exercise).replace(Regex(",\"isUnilateral\":[^,}]*"), ""), ExerciseView::class.java)
        assertEquals(false, plain.isUnilateral)
    }
}
