package com.trazo.android.ui

import com.trazo.android.data.model.TrainingDaysRequest
import com.trazo.android.data.net.ErrorKind
import com.trazo.android.testing.*
import com.trazo.android.ui.plan.TrainingDaysViewModel
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

/** Changing the training days: every choice is previewed by the server and only a previewed change is saved. */
class TrainingDaysTest : ViewModelTestBase() {
    @Test fun `it starts with the days of the plan and nothing to save`() = runTest(dispatcher) {
        val api = FakePlansApi()
        val vm = TrainingDaysViewModel(plansRepo(api))
        advanceUntilIdle()
        assertEquals(samplePlan().trainingDays.toSet(), vm.state.value.days)
        assertFalse(vm.state.value.preview!!.changes)
        assertFalse(vm.state.value.canSave)
    }

    @Test fun `a new day is previewed without a split and saved with the split the server proposed`() = runTest(dispatcher) {
        val api = FakePlansApi()
        val vm = TrainingDaysViewModel(plansRepo(api))
        advanceUntilIdle()
        vm.toggleDay("Saturday"); advanceUntilIdle()
        assertNull(api.daysPreviewed.last().split)
        assertTrue(vm.state.value.canSave)
        vm.save(); advanceUntilIdle()
        val sent = api.daysSent.single()
        assertEquals((samplePlan().trainingDays + "Saturday").toSet(), sent.days.toSet())
        assertEquals("Automatic", sent.split)
        assertTrue(vm.state.value.saved)
    }

    @Test fun `choosing a split asks again with it`() = runTest(dispatcher) {
        val api = FakePlansApi()
        val vm = TrainingDaysViewModel(plansRepo(api))
        advanceUntilIdle()
        vm.chooseSplit("FullBody"); advanceUntilIdle()
        assertEquals("FullBody", api.daysPreviewed.last().split)
        assertEquals("FullBody", vm.state.value.preview!!.split)
        assertTrue(vm.state.value.canSave)
    }

    @Test fun `with one day nothing is asked and nothing can be saved`() = runTest(dispatcher) {
        val api = FakePlansApi()
        val vm = TrainingDaysViewModel(plansRepo(api))
        advanceUntilIdle()
        val days = vm.state.value.days.toList()
        days.drop(1).forEach { vm.toggleDay(it) }
        advanceUntilIdle()
        assertFalse(vm.state.value.enoughDays)
        assertNull(vm.state.value.preview)
        assertFalse(vm.state.value.canSave)
        assertTrue(api.daysPreviewed.all { it.days.size >= 2 })
        vm.save(); advanceUntilIdle()
        assertEquals(emptyList<TrainingDaysRequest>(), api.daysSent)
    }

    @Test fun `without Premium the refusal is shown and the screen stays`() = runTest(dispatcher) {
        val api = FakePlansApi()
        api.daysPreviewResponse = { httpError(402, problem(402, "premium_required")) }
        val vm = TrainingDaysViewModel(plansRepo(api))
        advanceUntilIdle()
        assertEquals(ErrorKind.SubscriptionRequired, vm.state.value.error!!.kind)
        assertNull(vm.state.value.preview)
        assertFalse(vm.state.value.saved)
    }
}
