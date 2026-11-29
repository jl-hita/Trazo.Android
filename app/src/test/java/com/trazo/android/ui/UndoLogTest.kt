package com.trazo.android.ui

import com.trazo.android.data.local.JsonFileStore
import com.trazo.android.data.local.PendingLogQueue
import com.trazo.android.data.local.PlanCache
import com.trazo.android.data.local.WorkoutDraftStore
import com.trazo.android.data.model.LogView
import com.trazo.android.data.model.LoggedSetView
import com.trazo.android.data.repo.ExerciseRepository
import com.trazo.android.data.repo.PlanRepository
import com.trazo.android.testing.*
import com.trazo.android.ui.plan.SessionViewModel
import com.trazo.android.ui.workout.WorkoutViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Undoing a workout leaves what was recorded ready to be corrected. */
@OptIn(ExperimentalCoroutinesApi::class)
class UndoLogTest : ViewModelTestBase() {
    private val api = FakePlansApi()
    private fun drafts() = WorkoutDraftStore(JsonFileStore(File(tmp.root, "drafts")))
    private fun repo() = PlanRepository(
        api, PlanCache(JsonFileStore(File(tmp.root, "cache"))), PendingLogQueue(JsonFileStore(File(tmp.root, "queue"))), dispatcher,
        restoreSets = { session, log -> drafts().save(session.id, WorkoutViewModel.draftOf(log), session = session) }
    )

    private val logged = sampleSession().copy(
        status = "Completed",
        log = LogView(
            "log-1", "2026-11-17T10:00:00Z", "Completed", "None", "Unknown", null, false, null,
            listOf(LoggedSetView("db-bench-press", 1, 600.0, 8, 2.0, true, null, false))
        )
    )

    @Test fun `the mistyped sets come back to be corrected`() = runTest(dispatcher) {
        val viewModel = SessionViewModel(repo(), ExerciseRepository(FakeExercisesApi()), "s1", drafts(), dispatcher)
        viewModel.undo(logged)
        advanceUntilIdle()
        assertNull(viewModel.state.value.undoError)
        assertTrue(viewModel.state.value.started)
        assertEquals("600", drafts().load("s1")!!.sets.single().weight)
    }

    @Test fun `a refusal keeps the log and says so`() = runTest(dispatcher) {
        api.undoResponse = { httpError(409, """{"title":"log_not_undoable","detail":"later work"}""") }
        val viewModel = SessionViewModel(repo(), ExerciseRepository(FakeExercisesApi()), "s1", drafts(), dispatcher)
        viewModel.undo(logged)
        advanceUntilIdle()
        assertEquals("log_not_undoable", viewModel.state.value.undoError?.code)
        assertNull(drafts().load("s1"))
    }
}
