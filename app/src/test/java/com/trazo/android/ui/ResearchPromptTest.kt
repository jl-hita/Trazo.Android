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

/** The research consent offered on the plan screen with free Premium: asked once and never in the way of a new plan. */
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

    @Test fun `creating a plan never waits for the question`() = runTest(dispatcher) {
        val viewModel = OnboardingViewModel(plansRepo(FakePlansApi()))
        dispatcher.scheduler.advanceUntilIdle()
        listOf("Monday", "Wednesday", "Friday").forEach(viewModel::toggleDay)
        viewModel.submit()
        dispatcher.scheduler.advanceUntilIdle()
        assertTrue(viewModel.state.value.created)
    }

    @Test fun `a yes is sent`() = runTest(dispatcher) {
        assertTrue(prompt.shouldAsk())
        prompt.accept()
        assertEquals(1, scheduled)
        assertTrue(prompt.sync())
        assertEquals(listOf(true), saved)
        assertFalse(store.waiting)
    }

    @Test fun `a no is not sent and is not asked again`() = runTest(dispatcher) {
        prompt.decline()
        assertTrue(saved.isEmpty())
        assertFalse(prompt.shouldAsk())
    }

    @Test fun `a yes the server did not get is kept and sent later`() = runTest(dispatcher) {
        saveResult = offline
        prompt.accept()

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
        assertFalse(prompt.shouldAsk())
        free = true
        consented = true
        assertFalse(prompt.shouldAsk())
    }
}
