package com.trazo.android.ui

import com.trazo.android.data.local.DraftForm
import com.trazo.android.data.local.ExerciseCache
import com.trazo.android.data.local.JsonFileStore
import com.trazo.android.data.local.WorkoutDraftStore
import com.trazo.android.data.model.ExerciseAdviceView
import com.trazo.android.data.model.LogSessionRequest
import com.trazo.android.data.net.ApiResult
import com.trazo.android.data.repo.ExerciseRepository
import com.trazo.android.testing.*
import com.trazo.android.ui.manual.ManualExercise
import com.trazo.android.ui.manual.ManualPlanViewModel
import com.trazo.android.ui.plan.PlanViewModel
import com.trazo.android.ui.workout.WorkoutViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.io.IOException

/** Faults found walking through the app on a phone. */
@OptIn(ExperimentalCoroutinesApi::class)
class DeviceFindingsTest : ViewModelTestBase() {
    private val api = FakePlansApi()
    private fun offline(): Nothing = throw IOException("offline")
    private val request = LogSessionRequest("Partial", "Time", sets = emptyList())

    @Test fun `a workout sent in the background reloads the plan on screen`() = runTest(dispatcher) {
        val repo = plansRepo(api)
        api.logResponse = { _, _ -> offline() }
        repo.submitLog("s1", request)
        val viewModel = PlanViewModel(repo)
        advanceUntilIdle()
        val readsBefore = api.weekCalls
        api.logResponse = { _, _ -> retrofit2.Response.success(com.trazo.android.data.model.LogResult(sampleSession(), sampleReport())) }
        api.weekResponse = { retrofit2.Response.success(sampleWeek(sampleSession().copy(status = "Partial"))) }

        repo.flushPending() // what the background worker does
        advanceUntilIdle()

        assertTrue(api.weekCalls > readsBefore)
        assertEquals("Partial", viewModel.state.value.week!!.sessions.single().status)
        assertEquals(0, viewModel.pendingLogs.value)
    }

    @Test fun `a reload that delivers the queue itself does not loop`() = runTest(dispatcher) {
        val repo = plansRepo(api)
        api.logResponse = { _, _ -> offline() }
        repo.submitLog("s1", request)
        api.logResponse = { _, _ -> retrofit2.Response.success(com.trazo.android.data.model.LogResult(sampleSession(), sampleReport())) }

        PlanViewModel(repo)
        advanceUntilIdle()

        assertEquals(1, api.weekCalls)
    }

    @Test fun `send now says so when nothing could be delivered`() = runTest(dispatcher) {
        val repo = plansRepo(api)
        api.logResponse = { _, _ -> offline() }
        repo.submitLog("s1", request)
        val viewModel = PlanViewModel(repo)
        advanceUntilIdle()

        viewModel.sendPending()
        advanceUntilIdle()

        assertTrue(viewModel.state.value.sendStillPending)
        assertEquals(1, viewModel.pendingLogs.value)
    }

    @Test fun `the plan keeps the next session readable without a connection`() = runTest(dispatcher) {
        val kept = mutableListOf<String>()
        api.nextResponse = { retrofit2.Response.success(sampleNext()) }
        PlanViewModel(plansRepo(api), keepOffline = { kept += it })
        advanceUntilIdle()
        assertEquals(listOf("db-bench-press"), kept)
    }

    @Test fun `an exercise kept for offline can be read when the server cannot answer`() = runTest(dispatcher) {
        val exercises = FakeExercisesApi()
        val repo = ExerciseRepository(exercises, offline = ExerciseCache(JsonFileStore(File(tmp.root, "exercises"))), io = dispatcher)
        repo.keepForOffline(listOf("db-bench-press"))

        exercises.detailResponse = httpError(503, """{"title":"unavailable"}""")
        exercises.imagesResponse = httpError(503, """{"title":"unavailable"}""")

        val detail = repo.detail("db-bench-press")
        assertTrue(detail is ApiResult.Success)
        assertEquals("db-bench-press", (detail as ApiResult.Success).value.id)
        assertTrue(repo.images("db-bench-press") is ApiResult.Success)
        assertTrue(repo.detail("another") is ApiResult.Failure)
    }

    @Test fun `a saved exercise expires and is not shown in another language`() {
        var now = 0L
        var language = "es-ES"
        val cache = ExerciseCache(JsonFileStore(File(tmp.root, "exercises")), now = { now }, language = { language }, ttlMillis = 100)
        val detail = (FakeExercisesApi().detailResponse.body())!!
        cache.save("a", detail, null)
        assertNotNull(cache.get("a"))
        language = "de-DE"
        assertNull(cache.get("a"))
        cache.save("a", detail, null)
        now = 101
        assertNull(cache.get("a"))
    }

    @Test fun `what was answered when finishing is kept with the draft, without health data once withdrawn`() {
        val drafts = WorkoutDraftStore(JsonFileStore(File(tmp.root, "drafts")))
        drafts.save("s1", emptyList(), form = DraftForm("Illness", 7.0, true, "note", "2026-11-17"))
        assertEquals("Illness", drafts.load("s1")!!.form!!.reason)

        drafts.forgetHealthData()

        val form = drafts.load("s1")!!.form!!
        assertNull(form.reason)
        assertFalse(form.pain)
        assertEquals("note", form.notes)
    }

    @Test fun `the answers of a refused request come back`() {
        val form = WorkoutViewModel.formOf(request.copy(sessionRpe = 8.0, notes = "n", performedAt = "2026-11-17T12:00:00Z"))
        assertEquals("Time", form.reason)
        assertEquals(8.0, form.sessionRpe!!, 0.0)
        assertEquals("2026-11-17", form.performedOn)
        assertNull(WorkoutViewModel.formOf(request.copy(nonCompletionReason = "None")).reason)
    }

    @Test fun `the same advice for several exercises is said once`() {
        fun advice(id: String, text: String) = ExerciseAdviceView(id, "hold", text, null, null)
        val groups = WorkoutViewModel.groupAdvice(listOf(advice("a", "missing"), advice("b", "hold"), advice("c", "missing")))
        assertEquals(listOf(listOf("a", "c"), listOf("b")), groups.map { same -> same.map { it.exerciseId } })
    }

    @Test fun `the same advice with different loads is said once too`() {
        fun advice(id: String, load: Double) = ExerciseAdviceView(id, "hold", "same", load, null)
        val groups = WorkoutViewModel.groupAdvice(listOf(advice("a", 40.0), advice("b", 30.0)))
        assertEquals(listOf(40.0, 30.0), groups.single().map { it.nextLoadKg })
    }

    @Test fun `an edited session of a later week can still be opened`() = runTest(dispatcher) {
        val repo = plansRepo(api)
        repo.editSession("later", com.trazo.android.data.model.SessionEditRequest("Session", emptyList(), null))
        advanceUntilIdle()
        assertTrue(repo.week.value!!.sessions.none { it.id == "later" })
        assertEquals("later", repo.session("later")?.id)
        repo.clearLocal()
        assertNull(repo.session("later"))
    }

    @Test fun `a workout with nothing noted is not offered to be taken up again`() {
        val drafts = WorkoutDraftStore(JsonFileStore(File(tmp.root, "drafts")))
        fun set(reps: String) = com.trazo.android.data.local.DraftSet("a", 1, "12,5", reps, "", false)
        drafts.save("empty", listOf(set("")), session = sampleSession("empty"))
        drafts.save("noted", listOf(set("10")), session = sampleSession("noted"))
        assertEquals(listOf("noted"), drafts.unfinished().map { it.id })
    }

    @Test fun `joining a superset gives both exercises the same sets`() {
        val list = listOf(
            ManualExercise("a", "A", sets = 3, linkedToNext = true), ManualExercise("b", "B", sets = 2), ManualExercise("c", "C", sets = 5)
        )
        assertEquals(listOf(3, 3, 5), ManualPlanViewModel.evenSets(list, 0).map { it.sets })
    }
}
