package com.trazo.android.ui

import com.trazo.android.data.local.JsonFileStore
import com.trazo.android.data.local.PendingLogQueue
import com.trazo.android.data.local.PlanCache
import com.trazo.android.data.local.WorkoutDraftStore
import com.trazo.android.data.net.ApiResult
import com.trazo.android.data.repo.PlanRepository
import com.trazo.android.testing.*
import com.trazo.android.ui.plan.PlanViewModel
import com.trazo.android.ui.workout.WorkoutViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.LocalDate

/** A gym without signal, or a server that is down, must not stop a workout. */
@OptIn(ExperimentalCoroutinesApi::class)
class OfflineTrainingTest : ViewModelTestBase() {
    private val api = FakePlansApi()
    private var now = 0L

    private fun cache() = PlanCache(JsonFileStore(File(tmp.root, "cache")), { now }, { LocalDate.of(2026, 11, 17) })
    private fun drafts() = WorkoutDraftStore(JsonFileStore(File(tmp.root, "drafts")), { now })
    private fun repo() = PlanRepository(api, cache(), PendingLogQueue(JsonFileStore(File(tmp.root, "queue"))), dispatcher)

    @Test fun `the week is still there the next day`() = runTest(dispatcher) {
        repo().currentWeek()
        now += 24L * 60 * 60 * 1000
        api.weekResponse = { networkFailure() }
        assertTrue((repo().currentWeek() as ApiResult.Success).value.fromCache)
    }

    @Test fun `a server in trouble also falls back to the copy`() = runTest(dispatcher) {
        repo().currentWeek()
        api.weekResponse = { httpError(502, "{}") }
        assertTrue((repo().currentWeek() as ApiResult.Success).value.fromCache)
    }

    @Test fun `a workout opens again in a new process without a connection`() = runTest(dispatcher) {
        repo().currentWeek()
        api.weekResponse = { networkFailure() }
        val workout = WorkoutViewModel(repo(), drafts(), "s1", dispatcher)
        advanceUntilIdle()
        assertEquals("s1", workout.state.value.session?.id)
    }

    @Test fun `an unfinished workout survives the cached week`() = runTest(dispatcher) {
        val online = repo()
        online.currentWeek()
        val first = WorkoutViewModel(online, drafts(), "s1", dispatcher)
        val exercise = first.state.value.entries.first().exercise.exerciseId
        first.updateSet(exercise, 0) { it.copy(reps = "8") }
        advanceUntilIdle()
        cache().clear()
        api.weekResponse = { networkFailure() }

        val plan = PlanViewModel(repo(), unfinished = { drafts().unfinished() })
        advanceUntilIdle()
        assertEquals(listOf("s1"), plan.state.value.unfinished.map { it.id })

        val again = WorkoutViewModel(repo(), drafts(), "s1", dispatcher)
        advanceUntilIdle()
        assertEquals("8", again.state.value.entries.first().sets.first().reps)
    }

    @Test fun `nothing to take up is said so`() = runTest(dispatcher) {
        val workout = WorkoutViewModel(repo(), drafts(), "unknown", dispatcher)
        advanceUntilIdle()
        assertNull(workout.state.value.session)
        assertFalse(workout.state.value.restoring)
    }
}
