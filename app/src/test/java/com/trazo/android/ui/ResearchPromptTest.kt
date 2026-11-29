package com.trazo.android.ui

import com.trazo.android.data.net.ApiError
import com.trazo.android.data.net.ApiResult
import com.trazo.android.data.net.ErrorKind
import com.trazo.android.data.repo.ResearchPrompt
import com.trazo.android.data.repo.ResearchPromptStore
import com.trazo.android.data.sync.SyncScheduler
import com.trazo.android.testing.*
import com.trazo.android.ui.onboarding.OnboardingViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

/** The research consent asked after generating a plan with free Premium. */
@OptIn(ExperimentalCoroutinesApi::class)
class ResearchPromptTest : ViewModelTestBase() {
    private class Store(var value: Boolean = false) : ResearchPromptStore {
        override fun asked() = value
        override fun markAsked() { value = true }
        var waiting = false
        override fun pending() = waiting
        override fun setPending(value: Boolean) { waiting = value }
        override fun clear() { value = false; waiting = false }
    }

    private val store = Store()
    private var free = true
    private var consented = false
    private val saved = mutableListOf<Boolean>()
    private var saveResult: ApiResult<Unit> = ApiResult.Success(Unit)
    private var scheduled = 0
    private val scheduler = object : SyncScheduler {
        override fun schedule() { scheduled++ }
        override fun cancel() = Unit
    }
    private val prompt = ResearchPrompt({ free }, { ApiResult.Success(consented) }, { saved += it; saveResult }, store, scheduler)
    private val offline = ApiResult.Failure(ApiError(ErrorKind.Network))

    private fun createdPlan(): OnboardingViewModel {
        val viewModel = OnboardingViewModel(plansRepo(FakePlansApi()), research = prompt)
        dispatcher.scheduler.advanceUntilIdle()
        viewModel.toggleDay("Monday")
        viewModel.toggleDay("Wednesday")
        viewModel.toggleDay("Friday")
        viewModel.submit()
        dispatcher.scheduler.advanceUntilIdle()
        return viewModel
    }

    @Test fun `it is asked after the plan is created and leaving waits for the answer`() = runTest(dispatcher) {
        val viewModel = createdPlan()
        assertTrue(viewModel.state.value.researchQuestion)
        assertFalse(viewModel.state.value.created)
        assertTrue(saved.isEmpty())

        viewModel.acceptResearch()

        assertTrue(viewModel.state.value.created)
        assertEquals(1, scheduled)
        assertTrue(prompt.sync())
        assertEquals(listOf(true), saved)
        assertFalse(store.waiting)
    }

    @Test fun `a no is not sent and is not asked again`() = runTest(dispatcher) {
        val viewModel = createdPlan()
        viewModel.declineResearch()

        assertTrue(viewModel.state.value.created)
        assertTrue(saved.isEmpty())
        assertFalse(prompt.shouldAsk())
    }

    @Test fun `a yes the server did not get is kept and sent later`() = runTest(dispatcher) {
        saveResult = offline
        createdPlan().acceptResearch()

        assertFalse(prompt.sync())
        assertTrue(store.waiting)
        assertEquals(ApiResult.Success(true), prompt.read())
        prompt.resume()
        assertEquals(2, scheduled)

        saveResult = ApiResult.Success(Unit)
        assertTrue(prompt.sync())
        assertFalse(store.waiting)
    }

    @Test fun `switching it off drops a yes still to be sent, even offline`() = runTest(dispatcher) {
        saveResult = offline
        prompt.accept()
        prompt.change(false)
        saved.clear()

        assertTrue(prompt.sync())
        assertTrue(saved.isEmpty())
    }

    @Test fun `nobody who pays or already consented is asked`() = runTest(dispatcher) {
        free = false
        assertTrue(createdPlan().state.value.created)
        free = true
        consented = true
        assertTrue(createdPlan().state.value.created)
    }
}
