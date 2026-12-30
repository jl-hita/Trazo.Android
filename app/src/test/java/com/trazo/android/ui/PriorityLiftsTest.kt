package com.trazo.android.ui

import com.google.gson.Gson
import com.trazo.android.data.model.PlanOptions
import com.trazo.android.data.model.PlanProfileRequest
import com.trazo.android.data.model.PlanView
import com.trazo.android.data.model.PriorityLiftDelivery
import com.trazo.android.data.model.PriorityLiftOptions
import com.trazo.android.testing.*
import com.trazo.android.ui.onboarding.OnboardingViewModel
import com.trazo.android.ui.plan.PriorityLifts
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

/** The lifts a person wants to get stronger at: what the screen offers, what the request sends, and what an older server does not say. */
class PriorityLiftsTest : ViewModelTestBase() {
    private val offered = PriorityLiftOptions(listOf("Squat", "Hinge", "HorizontalPush", "VerticalPush"), 2, listOf("Strength", "Hypertrophy"))

    @Test fun `the section is offered only when the server offers it, the goal accepts it and the plan is not a program`() {
        assertTrue(PriorityLifts.offered("Hypertrophy", offered, program = false))
        assertTrue(PriorityLifts.offered("Strength", offered, program = false))
        assertFalse(PriorityLifts.offered("GeneralFitness", offered, program = false))
        assertFalse(PriorityLifts.offered("Strength", offered, program = true))
        assertFalse(PriorityLifts.offered("Strength", null, program = false))
    }

    @Test fun `tapping adds and removes, and a third family changes nothing`() {
        var chosen = emptyList<String>()
        chosen = PriorityLifts.toggle(chosen, "Squat", offered)
        chosen = PriorityLifts.toggle(chosen, "HorizontalPush", offered)
        assertEquals(listOf("Squat", "HorizontalPush"), chosen)
        assertEquals(chosen, PriorityLifts.toggle(chosen, "Hinge", offered))
        assertEquals(listOf("HorizontalPush"), PriorityLifts.toggle(chosen, "Squat", offered))
        assertEquals(emptyList<String>(), PriorityLifts.toggle(emptyList(), "Core", offered))
        assertEquals(emptyList<String>(), PriorityLifts.toggle(emptyList(), "Squat", null))
    }

    @Test fun `nothing chosen sends nothing, and a goal that does not accept them drops them`() {
        assertNull(PriorityLifts.forRequest("Hypertrophy", emptyList(), offered, program = false))
        assertEquals(listOf("Squat"), PriorityLifts.forRequest("Hypertrophy", listOf("Squat"), offered, program = false))
        assertNull(PriorityLifts.forRequest("GeneralFitness", listOf("Squat"), offered, program = false))
        assertNull(PriorityLifts.forRequest("Strength", listOf("Squat"), null, program = false))
        assertNull(PriorityLifts.forRequest("Strength", listOf("Squat"), offered, program = true))
    }

    @Test fun `the onboarding sends the chosen lifts only for goals that accept them`() = runTest(dispatcher) {
        val api = FakePlansApi()
        api.optionsResponse = { retrofit2.Response.success(sampleOptions().copy(priorityLifts = offered)) }
        val vm = OnboardingViewModel(plansRepo(api))
        advanceUntilIdle()
        vm.toggleDay("Monday"); vm.toggleDay("Thursday")
        vm.setGoal("Strength")
        vm.togglePriorityLift("Squat"); vm.togglePriorityLift("Hinge"); vm.togglePriorityLift("VerticalPush")
        vm.submit(); advanceUntilIdle()
        assertEquals(listOf("Squat", "Hinge"), api.createdWith!!.priorityLifts)

        vm.setGoal("GeneralFitness")
        assertNull(OnboardingViewModel.buildRequest(vm.state.value, vm.state.value.options!!).priorityLifts)
        vm.setGoal("Hypertrophy")
        assertEquals(listOf("Squat", "Hinge"), OnboardingViewModel.buildRequest(vm.state.value, vm.state.value.options!!).priorityLifts)
    }

    @Test fun `a server that does not know them is never sent them`() = runTest(dispatcher) {
        val api = FakePlansApi()
        val vm = OnboardingViewModel(plansRepo(api))
        advanceUntilIdle()
        vm.toggleDay("Monday"); vm.toggleDay("Thursday")
        vm.setGoal("Strength")
        vm.togglePriorityLift("Squat")
        assertTrue(vm.state.value.priorityLifts.isEmpty())
        assertNull(OnboardingViewModel.buildRequest(vm.state.value, vm.state.value.options!!).priorityLifts)
    }

    @Test fun `without choices the request carries no lifts at all`() {
        assertNull(Gson().toJsonTree(PlanProfileRequest("Hypertrophy", "Beginner")).asJsonObject.get("priorityLifts"))
        assertEquals("""["Squat"]""", Gson().toJsonTree(PlanProfileRequest("Hypertrophy", "Beginner", priorityLifts = listOf("Squat"))).asJsonObject.get("priorityLifts").toString())
    }

    @Test fun `the plan reads its lifts and an older server without them gives none`() {
        val gson = Gson()
        val base = gson.toJsonTree(samplePlan()).asJsonObject
        val with = gson.fromJson(base.deepCopy().also { it.add("priorityLifts", gson.toJsonTree(listOf("Squat", "VerticalPush"))) }, PlanView::class.java)
        assertEquals(listOf("Squat", "VerticalPush"), with.lifts)
        base.remove("priorityLifts")
        assertTrue(gson.fromJson(base, PlanView::class.java).lifts.isEmpty())
    }

    @Test fun `the options of a server that offers lifts are read, and those of one that does not give none`() {
        val gson = Gson()
        val json = gson.toJsonTree(sampleOptions()).asJsonObject
        assertNull(gson.fromJson(json, PlanOptions::class.java).priorityLifts)
        json.add("priorityLifts", gson.toJsonTree(offered))
        assertEquals(offered, gson.fromJson(json, PlanOptions::class.java).priorityLifts)
    }

    @Test fun `every family the server can offer is named as a lift, and an unknown one falls back`() {
        val labels = offered.families.map { PriorityLifts.label(it) }
        assertTrue(labels.all { it != null })
        assertEquals(labels.size, labels.distinct().size)
        assertNull(PriorityLifts.label("Lunge"))
    }

    @Test fun `what the plan does for each lift is read, and an older server without it gives none`() {
        val gson = Gson()
        val base = gson.toJsonTree(samplePlan()).asJsonObject
        base.remove("priorityLiftDelivery")
        assertNull(gson.fromJson(base, PlanView::class.java).priorityLiftDelivery)
        val delivery = listOf(PriorityLiftDelivery("Squat", "Lift", listOf("Back squat"), 2), PriorityLiftDelivery("Hinge", PriorityLifts.NOT_APPLIED, emptyList(), 0))
        base.add("priorityLiftDelivery", gson.toJsonTree(delivery))
        assertEquals(delivery, gson.fromJson(base, PlanView::class.java).priorityLiftDelivery)
    }

    @Test
    fun buildingMuscleKeepsTheLiftsFoldedUntilAskedFor() {
        assertEquals(false, PriorityLifts.expanded("Hypertrophy", emptyList(), false))
        assertEquals(true, PriorityLifts.expanded("Hypertrophy", emptyList(), true))
        assertEquals(true, PriorityLifts.expanded("Hypertrophy", listOf("Squat"), false))
        assertEquals(true, PriorityLifts.expanded("Strength", emptyList(), false))
    }
}
