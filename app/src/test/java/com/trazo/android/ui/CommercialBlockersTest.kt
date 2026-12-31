package com.trazo.android.ui

import com.google.gson.Gson
import com.trazo.android.R
import com.trazo.android.data.local.JsonFileStore
import com.trazo.android.data.repo.ExerciseRepository
import com.trazo.android.testing.*
import com.trazo.android.ui.account.subscriptionStatusText
import com.trazo.android.ui.billing.priceText
import com.trazo.android.ui.manual.*
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Nothing written is lost by leaving, the price says how often it is charged, and no server value is shown as it came. */
class CommercialBlockersTest : ViewModelTestBase() {
    @get:Rule val folder = TemporaryFolder()

    private fun store() = FileManualDraftStore(JsonFileStore(folder.root, Gson()))
    private fun vm(drafts: ManualDraftStore, editing: Boolean = false) =
        ManualPlanViewModel(plansRepo(FakePlansApi()), ExerciseRepository(FakeExercisesApi()), editing, drafts = drafts)

    private suspend fun kotlinx.coroutines.test.TestScope.write(vm: ManualPlanViewModel) {
        vm.setName("Mi rutina")
        vm.toggleDay("Monday", "Rutina 1")
        vm.openPicker("Monday"); advanceUntilIdle()
        vm.pick(vm.state.value.results.first(), "Ejercicio")
        advanceUntilIdle()
    }

    @Test fun `a plan being written is there when the screen is opened again`() = runTest(dispatcher) {
        val first = vm(store()); advanceUntilIdle()
        write(first)

        val again = vm(store()); advanceUntilIdle()
        assertTrue(again.state.value.restored)
        assertEquals("Mi rutina", again.state.value.name)
        assertEquals(listOf("Ejercicio"), again.state.value.days.getValue("Monday").exercises.map { it.name })
    }

    @Test fun `starting over and creating the plan both forget the copy`() = runTest(dispatcher) {
        val first = vm(store()); advanceUntilIdle()
        write(first)
        first.startOver(); advanceUntilIdle()
        assertNull(store().load())

        write(first)
        first.submit(listOf("Monday")); advanceUntilIdle()
        assertTrue(first.state.value.created)
        assertNull(store().load())
    }

    @Test fun `an edit of a stored plan is not copied and knows when something changed`() = runTest(dispatcher) {
        val vm = vm(store(), editing = true); advanceUntilIdle()
        assertFalse(vm.hasUnsavedChanges())
        vm.setName("Otro nombre"); advanceUntilIdle()
        assertTrue(vm.hasUnsavedChanges())
        assertNull(store().load())
    }

    @Test fun `the price says how often it is charged`() {
        assertEquals(R.string.paywall_price_month, priceText("P1M"))
        assertEquals(R.string.paywall_price_year, priceText("P1Y"))
        assertEquals(R.string.paywall_price, priceText("P2D"))
    }

    @Test fun `every subscription state of the server has its words`() {
        listOf("none", "pending", "trial", "active", "grace_period", "on_hold", "canceled", "expired", "revoked")
            .forEach { assertNotNull(it, subscriptionStatusText(it)) }
        assertNull(subscriptionStatusText("SomethingNew"))
    }
}
