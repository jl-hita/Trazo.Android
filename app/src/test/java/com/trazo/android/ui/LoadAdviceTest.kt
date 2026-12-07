package com.trazo.android.ui

import com.trazo.android.data.local.JsonFileStore
import com.trazo.android.data.local.WorkoutDraftStore
import com.trazo.android.data.model.LoadAcceptedView
import com.trazo.android.data.model.LoadRecommendationView
import com.trazo.android.data.model.LoadRecommendationsView
import com.trazo.android.testing.*
import com.trazo.android.ui.plan.LoadAdviceViewModel
import com.trazo.android.ui.plan.LoadNotice
import com.trazo.android.ui.plan.LoadSheet
import com.trazo.android.data.local.DraftSet
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import retrofit2.Response
import java.io.File

/** Reviewing a load recommendation: nothing is saved without the server saying so, and nothing is sent without being asked. */
@OptIn(ExperimentalCoroutinesApi::class)
class LoadAdviceTest : ViewModelTestBase() {
    private val api = FakePlansApi()
    private var ids = 0

    private fun recommendation(
        id: String = "r1", proposed: Double = 62.5, mode: String = "External", limit: Double? = null, current: Double? = null
    ) = LoadRecommendationView(
        id, "s3", "Press", "2026-11-18", "bench-press", "Bench press", mode, 6, 10, 2.0, current, 60.0, proposed,
        "increase", "Why", "2026-11-17", limit
    )

    private fun offer(vararg items: LoadRecommendationView) {
        api.recommendationsResponse = { Response.success(LoadRecommendationsView(items.toList())) }
    }

    private fun viewModel() = LoadAdviceViewModel(plansRepo(api)) { "request-${++ids}" }

    @Test fun `saving shows it as saved only with the answer of the server`() = runTest(dispatcher) {
        offer(recommendation())
        val vm = viewModel()
        vm.refresh(); advanceUntilIdle()
        vm.open(vm.state.value.items.single())
        assertEquals("62.5", vm.state.value.sheet!!.value)
        assertTrue(api.accepted.isEmpty())

        vm.save()
        assertTrue(vm.state.value.sheet!!.sending)
        assertTrue(vm.state.value.saved.isEmpty())
        advanceUntilIdle()

        assertNull(vm.state.value.sheet)
        assertEquals(62.5, vm.state.value.saved.getValue("s3|bench-press"), 0.0)
        assertTrue(vm.state.value.items.isEmpty())
        val (id, request) = api.accepted.single()
        assertEquals("r1", id)
        assertEquals(62.5, request.loadKg, 0.0)
        assertEquals("s3", request.sessionId)
    }

    @Test fun `an edited value with a comma is the one sent`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open(recommendation())
        vm.type("61,25")
        vm.save(); advanceUntilIdle()
        assertEquals(61.25, api.accepted.single().second.loadKg, 0.0)
    }

    @Test fun `pressing twice sends once`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open(recommendation())
        vm.save(); vm.save(); vm.notNow()
        advanceUntilIdle()
        assertEquals(1, api.accepted.size)
        assertTrue(api.dismissed.isEmpty())
    }

    @Test fun `closing sends nothing`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open(recommendation())
        vm.close(); advanceUntilIdle()
        assertNull(vm.state.value.sheet)
        assertTrue(api.accepted.isEmpty() && api.dismissed.isEmpty())
    }

    @Test fun `a lost answer is not success, and the retry is the same request`() = runTest(dispatcher) {
        api.acceptResponse = { throw java.io.IOException("lost") }
        val vm = viewModel()
        vm.open(recommendation())
        vm.save(); advanceUntilIdle()

        assertEquals(LoadNotice.Unconfirmed, vm.state.value.sheet!!.notice)
        assertTrue(vm.state.value.saved.isEmpty())

        // The connection is back.
        api.acceptResponse = { Response.success(LoadAcceptedView(sampleSession(it.sessionId), null, it.loadKg, 1, replayed = true)) }
        vm.save(); advanceUntilIdle()

        assertEquals(2, api.accepted.size)
        assertEquals(api.accepted[0].second, api.accepted[1].second)
        assertNull(vm.state.value.sheet)
        assertEquals(62.5, vm.state.value.saved.getValue("s3|bench-press"), 0.0)
    }

    @Test fun `another value after a lost answer is another request`() = runTest(dispatcher) {
        api.acceptResponse = { httpError(503) }
        val vm = viewModel()
        vm.open(recommendation())
        vm.save(); advanceUntilIdle()
        vm.type("61")
        vm.save(); advanceUntilIdle()
        assertNotEquals(api.accepted[0].second.clientRequestId, api.accepted[1].second.clientRequestId)
    }

    @Test fun `an outdated one shows the new values and saves nothing by itself`() = runTest(dispatcher) {
        api.acceptResponse = { httpError(409, problem(409, "recommendation_outdated")) }
        offer(recommendation("r2", proposed = 65.0))
        val vm = viewModel()
        vm.open(recommendation())
        vm.save(); advanceUntilIdle()

        val sheet = vm.state.value.sheet!!
        assertEquals(LoadNotice.Outdated, sheet.notice)
        assertEquals("r2", sheet.recommendation.id)
        assertEquals("65", sheet.value)
        assertEquals(1, api.accepted.size)
        assertTrue(vm.state.value.saved.isEmpty())
    }

    @Test fun `when nothing replaces it, saving is no longer possible`() = runTest(dispatcher) {
        api.acceptResponse = { httpError(409, problem(409, "recommendation_outdated")) }
        val vm = viewModel()
        vm.open(recommendation())
        vm.save(); advanceUntilIdle()

        assertEquals(LoadNotice.Gone, vm.state.value.sheet!!.notice)
        assertFalse(vm.state.value.sheet!!.canSave)
        vm.notNow(); advanceUntilIdle()
        assertNull(vm.state.value.sheet)
        assertTrue(api.dismissed.isEmpty())
    }

    @Test fun `premium lost while the sheet is open is said and nothing is saved`() = runTest(dispatcher) {
        api.acceptResponse = { httpError(402, problem(402, "premium_required")) }
        val vm = viewModel()
        vm.open(recommendation())
        vm.save(); advanceUntilIdle()
        assertEquals("premium_required", vm.state.value.sheet!!.error!!.code)
        assertTrue(vm.state.value.saved.isEmpty())
    }

    @Test fun `not now is told to the server and the recommendation leaves`() = runTest(dispatcher) {
        offer(recommendation())
        val vm = viewModel()
        vm.refresh(); advanceUntilIdle()
        vm.open(vm.state.value.items.single())
        vm.notNow(); advanceUntilIdle()

        assertEquals("r1", api.dismissed.single().first)
        assertNull(vm.state.value.sheet)
        assertTrue(vm.state.value.items.isEmpty())
        assertTrue(api.accepted.isEmpty())
    }

    @Test fun `without a connection nothing is offered`() = runTest(dispatcher) {
        api.recommendationsResponse = { throw java.io.IOException("offline") }
        val vm = viewModel()
        vm.refresh(); advanceUntilIdle()
        assertTrue(vm.state.value.items.isEmpty())
    }

    @Test fun `a workout not yet sent keeps what was written when a load is saved`() = runTest(dispatcher) {
        val drafts = WorkoutDraftStore(JsonFileStore(File(tmp.root, "drafts")))
        drafts.save("s3", listOf(DraftSet("bench-press", 1, "55", "8", "2", true)))
        val vm = viewModel()
        vm.open(recommendation())
        vm.save(); advanceUntilIdle()
        assertEquals("55", drafts.load("s3")!!.sets.single().weight)
    }

    @Test fun `only loads that may be saved can be saved`() {
        fun sheet(value: String, recommendation: LoadRecommendationView = recommendation()) = LoadSheet(recommendation, value)
        listOf("", "0", "-5", "1001", "62.555", "abc", "1e3").forEach { assertNull(it, sheet(it).load) }
        assertEquals(1000.0, sheet("1000").load!!, 0.0)
        // While something holds progression: a maximum, or with assistance a minimum.
        val held = recommendation(limit = 60.0)
        assertNull(sheet("62.5", held).load)
        assertEquals(57.5, sheet("57,5", held).load!!, 0.0)
        val assisted = recommendation(mode = "Assisted", limit = 30.0)
        assertNull(sheet("25", assisted).load)
        assertEquals(35.0, sheet("35", assisted).load!!, 0.0)
        assertFalse(sheet("62.5", recommendation(current = 62.5)).canSave)
    }
}
