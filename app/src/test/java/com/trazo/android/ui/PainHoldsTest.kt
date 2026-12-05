package com.trazo.android.ui

import com.trazo.android.data.local.JsonFileStore
import com.trazo.android.data.local.PendingLogQueue
import com.trazo.android.data.local.PlanCache
import com.trazo.android.data.model.PainHoldView
import com.trazo.android.data.repo.PlanRepository
import com.trazo.android.testing.*
import com.trazo.android.ui.plan.PainHoldsViewModel
import com.trazo.android.ui.plan.showsAvailabilityState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import retrofit2.Response
import java.io.File
import java.io.IOException

/** A pain hold is lifted only by an explicit answer the server received. */
@OptIn(ExperimentalCoroutinesApi::class)
class PainHoldsTest : ViewModelTestBase() {
    private val api = FakePlansApi().apply {
        painHoldsResponse = {
            Response.success(listOf(
                PainHoldView("h1", "db-bench-press", "Press", "2026-11-16T10:00:00Z"),
                PainHoldView("h2", null, null, "2026-11-16T10:00:00Z")))
        }
    }

    private fun viewModel() = PainHoldsViewModel(PlanRepository(
        api, PlanCache(JsonFileStore(File(tmp.root, "cache"))), PendingLogQueue(JsonFileStore(File(tmp.root, "queue"))), dispatcher))

    @Test fun `confirming lifts that hold only`() = runTest(dispatcher) {
        var lifted = 0
        val viewModel = viewModel()
        viewModel.load()
        advanceUntilIdle()
        viewModel.gone("h1") { lifted++ }
        advanceUntilIdle()
        assertEquals(listOf("h1"), api.resolvedHolds)
        assertEquals(listOf("h2"), viewModel.state.value.holds.map { it.id })
        assertEquals(1, lifted)
    }

    @Test fun `saying it still hurts sends nothing`() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.load()
        advanceUntilIdle()
        viewModel.stillHurts("h1")
        viewModel.load()
        advanceUntilIdle()
        assertTrue(api.resolvedHolds.isEmpty())
        assertEquals(listOf("h2"), viewModel.state.value.holds.map { it.id })
    }

    @Test fun `without a connection the hold stays and says why`() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.load()
        advanceUntilIdle()
        api.resolveHoldResponse = { throw IOException("offline") }
        viewModel.gone("h1")
        advanceUntilIdle()
        assertEquals(2, viewModel.state.value.holds.size)
        assertNotNull(viewModel.state.value.error)
        assertNull(viewModel.state.value.sending)
    }

    /** INC-059: "your muscles are recovered" was shown under an open pain hold. */
    @Test fun `no recovery message while a hold is open, and it returns when none is`() = runTest(dispatcher) {
        val viewModel = viewModel()
        fun shown() = showsAvailabilityState("Ready", viewModel.state.value.nothingHeld)
        assertFalse(shown())
        viewModel.load()
        advanceUntilIdle()
        assertFalse(shown())
        viewModel.stillHurts("h2")
        viewModel.gone("h1")
        advanceUntilIdle()
        assertTrue(viewModel.state.value.holds.isEmpty())
        assertFalse(shown())
        api.painHoldsResponse = { Response.success(emptyList()) }
        viewModel.load()
        advanceUntilIdle()
        assertTrue(shown())
        assertTrue(showsAvailabilityState("Wait", false))
    }

    @Test fun `a failed reading does not clear what was shown`() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.load()
        advanceUntilIdle()
        api.painHoldsResponse = { Response.error(500, "".toResponseBody(null)) }
        viewModel.load()
        advanceUntilIdle()
        assertEquals(2, viewModel.state.value.holds.size)
    }
}
