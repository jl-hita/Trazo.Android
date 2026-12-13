package com.trazo.android.ui

import com.google.gson.Gson
import com.trazo.android.data.local.JsonFileStore
import com.trazo.android.data.local.WorkoutDraftStore
import com.trazo.android.data.model.ExerciseView
import com.trazo.android.data.model.LastPerformanceView
import com.trazo.android.data.model.LastSetView
import com.trazo.android.data.model.LoadAnswerRequest
import com.trazo.android.data.model.LoadMode
import com.trazo.android.data.model.LoadQuestionView
import com.trazo.android.data.model.LogSessionRequest
import com.trazo.android.data.model.withoutHealthData
import com.trazo.android.testing.FakePlansApi
import com.trazo.android.testing.sampleWeek
import com.trazo.android.ui.workout.ExerciseEntry
import com.trazo.android.ui.workout.FinishForm
import com.trazo.android.ui.workout.NextLoad
import com.trazo.android.ui.workout.NextLoadCheck
import com.trazo.android.ui.workout.SetEntry
import com.trazo.android.ui.workout.WorkoutViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response
import java.io.File

/** The next weight the server asks for: what is taken as an answer, what it does to the sets and what travels with the log. */
@OptIn(ExperimentalCoroutinesApi::class)
class LoadQuestionTest : ViewModelTestBase() {
    private val up = LoadQuestionView(60.0, "heavier", 63.0, 90.0)
    private val down = LoadQuestionView(60.0, "lighter", null, 40.0)

    private fun exercise(question: LoadQuestionView?, mode: String? = null, hold: Boolean = false, suggested: Double? = 60.0) = ExerciseView(
        "bench", "bench", 1, 3, 8, 12, 2.0, 90, "DoubleProgression", null, null, null, null, listOf("Chest"), emptyList(), null,
        lastPerformance = LastPerformanceView(
            "2026-11-10", listOf(LastSetView(1, 60.0, 12, 2.0)), suggested, if (suggested == null) "lower" else "repeat",
            loadGuidance = if (question?.heavier == false) "lower_available" else "next_available", loadQuestion = question
        ),
        loadMode = mode, increaseOnHold = hold
    )

    private fun entry(question: LoadQuestionView, mode: String? = null, hold: Boolean = false): ExerciseEntry =
        WorkoutViewModel.freshEntry(exercise(question, mode, hold, if (question.heavier) 60.0 else null))

    private fun answer(next: Double?, question: LoadQuestionView = up) =
        LoadAnswerRequest("bench", question.fromKg, question.direction, next)

    private fun ExerciseEntry.weights() = sets.map { it.weight }

    @Test fun `an answer has to go the way asked and stay close enough to be a weight`() {
        assertEquals(NextLoadCheck.Ok, NextLoad.check(up, 62.5))
        assertEquals(NextLoadCheck.Ok, NextLoad.check(up, 90.0))
        assertEquals(NextLoadCheck.NotBeyond, NextLoad.check(up, 60.0))
        assertEquals(NextLoadCheck.NotBeyond, NextLoad.check(up, 57.5))
        assertEquals("a value in pounds", NextLoadCheck.TooFar, NextLoad.check(up, 137.5))
        assertEquals(NextLoadCheck.Ok, NextLoad.check(down, 55.0))
        assertEquals(NextLoadCheck.NotBeyond, NextLoad.check(down, 62.5))
        assertEquals(NextLoadCheck.NotBeyond, NextLoad.check(down, 60.0))
        assertEquals(NextLoadCheck.NotBeyond, NextLoad.check(down, 0.0))
        assertEquals(NextLoadCheck.TooFar, NextLoad.check(down, 25.0))
    }

    @Test fun `a usable weight goes into the sets still to do`() {
        assertEquals(listOf("62.5", "62.5", "62.5"), NextLoad.applied(entry(up), false, false, null, answer(62.5)).weights())
        assertEquals(listOf("55", "55", "55"), NextLoad.applied(entry(down), false, false, null, answer(55.0, down)).weights())
    }

    @Test fun `too big a jump, not knowing or another question leaves the sets as they were`() {
        val start = entry(up)
        assertEquals(start.weights(), NextLoad.applied(start, false, false, null, answer(70.0)).weights())
        assertEquals(start.weights(), NextLoad.applied(start, false, false, null, answer(null)).weights())
        assertEquals(start.weights(), NextLoad.applied(start, false, false, null, LoadAnswerRequest("bench", 55.0, "heavier", 57.5)).weights())
    }

    @Test fun `changing the answer changes only what the app had put there`() {
        val answered = NextLoad.applied(entry(up), false, false, null, answer(62.5))
        val typed = answered.copy(sets = answered.sets.mapIndexed { i, s -> if (i == 2) s.copy(weight = "61") else s })

        assertEquals(listOf("60", "60", "61"), NextLoad.applied(typed, false, false, answer(62.5), answer(null)).weights())
    }

    @Test fun `nothing changes once a set is done, nor in a plan the person wrote`() {
        val entry = entry(up)
        val started = entry.copy(sets = listOf(SetEntry("60", "10", "2", true)) + entry.sets.drop(1))
        assertEquals(started.weights(), NextLoad.applied(started, false, false, null, answer(62.5)).weights())
        val manual = WorkoutViewModel.freshEntry(entry.exercise, manual = true)
        assertEquals(manual.weights(), NextLoad.applied(manual, true, false, null, answer(62.5)).weights())
    }

    @Test fun `with pain or a hold nothing harder is put in, and with assistance harder is less help`() {
        assertEquals(listOf("60", "60", "60"), NextLoad.applied(entry(up), false, true, null, answer(62.5)).weights())
        assertEquals(listOf("60", "60", "60"), NextLoad.applied(entry(up, hold = true), false, false, null, answer(62.5)).weights())
        assertTrue(NextLoad.asksForMore(down, LoadMode.Assisted))
        assertTrue(!NextLoad.asksForMore(down, LoadMode.External))
        val assisted = entry(down, mode = "Assisted")
        assertEquals(assisted.weights(), NextLoad.applied(assisted, false, true, null, answer(55.0, down)).weights())
        // A lighter weight is put in whatever holds the increases.
        assertEquals(listOf("55", "55", "55"), NextLoad.applied(entry(down, hold = true), false, true, null, answer(55.0, down)).weights())
    }

    // The exact JSON of the server (see NextLoadAnswerApiTests in the backend), and what an older one sends.
    @Test fun `the contract is read and written as the server says it`() {
        val gson = Gson()
        val last = gson.fromJson(
            """{"date":"2026-11-10","sets":[],"suggestedLoadKg":60,"suggestionBasis":"repeat","loadGuidance":"next_available",
               "loadQuestion":{"fromKg":60.0,"direction":"heavier","recommendableKg":63.0,"plausibleKg":90.0}}""",
            LastPerformanceView::class.java
        )
        assertEquals(up, last.loadQuestion)
        assertNull(gson.fromJson("""{"date":"2026-11-10","sets":[]}""", LastPerformanceView::class.java).loadQuestion)

        val request = WorkoutViewModel.buildLogRequest(listOf(entry(up)), FinishForm(), loadAnswers = mapOf("bench" to answer(62.5)))
        assertTrue(gson.toJson(request).contains(
            """"loadAnswers":[{"exerciseId":"bench","fromKg":60.0,"direction":"heavier","nextKg":62.5}]"""))
        assertEquals(request.loadAnswers, request.withoutHealthData().loadAnswers)
        val unknown = WorkoutViewModel.buildLogRequest(listOf(entry(up)), FinishForm(), loadAnswers = mapOf("bench" to answer(null)))
        assertTrue(gson.toJson(unknown.loadAnswers).contains(""""direction":"heavier"}"""))
        assertNull(gson.fromJson(gson.toJson(unknown), LogSessionRequest::class.java).loadAnswers!!.single().nextKg)
    }

    @Test fun `an answer for an exercise no longer in the session is not sent`() {
        val request = WorkoutViewModel.buildLogRequest(
            listOf(entry(up)), FinishForm(), loadAnswers = mapOf("squat" to LoadAnswerRequest("squat", 100.0, "heavier", 102.5)))
        assertNull(request.loadAnswers)
    }

    @Test fun `the workout keeps the answer, survives being closed and ends with or without one`() = runTest(dispatcher) {
        val api = FakePlansApi()
        val week = sampleWeek()
        val asked = week.sessions.first().let { s -> s.copy(exercises = listOf(exercise(up))) }
        api.weekResponse = { Response.success(week.copy(sessions = listOf(asked) + week.sessions.drop(1))) }
        val repo = plansRepo(api)
        repo.currentWeek()
        val drafts = WorkoutDraftStore(JsonFileStore(File(tmp.root, "drafts")))
        val vm = WorkoutViewModel(repo, drafts, asked.id, dispatcher)

        assertEquals("an answer the wrong way is not kept", NextLoadCheck.NotBeyond, vm.answerNextLoad("bench", 50.0))
        assertTrue(vm.state.value.loadAnswers.isEmpty())
        assertEquals(NextLoadCheck.Ok, vm.answerNextLoad("bench", 62.5))
        assertEquals(listOf("62.5", "62.5", "62.5"), vm.state.value.entries.single().weights())
        advanceUntilIdle()

        val reopened = WorkoutViewModel(repo, drafts, asked.id, dispatcher)
        assertEquals(62.5, reopened.state.value.loadAnswers.getValue("bench").nextKg!!, 0.0)
        assertEquals(listOf("62.5", "62.5", "62.5"), reopened.state.value.entries.single().weights())
        reopened.toggleDiscomfort("bench", "mild")
        assertEquals("discomfort takes the heavier weight back", listOf("60", "60", "60"), reopened.state.value.entries.single().weights())

        reopened.updateSet("bench", 0) { it.copy(reps = "10") }
        reopened.toggleDone("bench", 0)
        reopened.finish(FinishForm())
        advanceUntilIdle()
        assertEquals(62.5, api.logCalls.single().second.loadAnswers!!.single().nextKg!!, 0.0)
    }
}
