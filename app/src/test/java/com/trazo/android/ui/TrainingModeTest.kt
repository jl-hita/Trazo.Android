package com.trazo.android.ui

import com.trazo.android.data.local.JsonFileStore
import com.trazo.android.data.local.WorkoutDraftStore
import com.trazo.android.data.model.LastPerformanceView
import com.trazo.android.data.model.LastSetView
import com.trazo.android.data.model.LoadMode
import com.trazo.android.testing.sampleExercise
import com.trazo.android.testing.sampleSession
import com.trazo.android.testing.sampleWeek
import com.trazo.android.testing.FakePlansApi
import com.trazo.android.ui.workout.ExerciseEntry
import com.trazo.android.ui.workout.SetEntry
import com.trazo.android.ui.workout.WorkoutViewModel
import com.trazo.android.ui.workout.doneSetsText
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import retrofit2.Response
import java.io.File

/** What the workout screen does with one tap: the weight steps, repeating last time, the order of a superset and how last time reads. */
@OptIn(ExperimentalCoroutinesApi::class)
class TrainingModeTest : ViewModelTestBase() {
    private val last = LastPerformanceView(
        "2026-11-10", listOf(LastSetView(1, 60.0, 8, 2.0), LastSetView(2, 60.0, 7, 1.0)), 60.0, "repeat"
    )

    private suspend fun vm(): WorkoutViewModel {
        val api = FakePlansApi()
        api.weekResponse = { Response.success(sampleWeek(sampleSession(exercises = arrayOf(sampleExercise().copy(targetLoadKg = 60.0, lastPerformance = last))))) }
        val repo = plansRepo(api)
        repo.currentWeek()
        return WorkoutViewModel(repo, WorkoutDraftStore(JsonFileStore(File(tmp.root, "drafts"))), "s1", dispatcher)
    }

    private fun WorkoutViewModel.sets() = state.value.entries.single().sets
    private val WorkoutViewModel.id get() = state.value.entries.single().exercise.exerciseId

    @Test fun `a step moves the pending sets that carry the same weight`() = runTest(dispatcher) {
        val vm = vm()
        vm.updateSet(vm.id, 2) { it.copy(weight = "50") }
        vm.stepWeight(vm.id, WorkoutViewModel.WEIGHT_STEP)
        val up = WorkoutViewModel.formatKg(62.5)
        assertEquals(listOf(up, up, "50"), vm.sets().take(3).map { it.weight })
    }

    @Test fun `a done set keeps its weight`() = runTest(dispatcher) {
        val vm = vm()
        vm.updateSet(vm.id, 0) { it.copy(reps = "8") }
        vm.toggleDone(vm.id, 0)
        vm.stepWeight(vm.id, -WorkoutViewModel.WEIGHT_STEP)
        assertEquals("60", vm.sets()[0].weight)
        assertEquals(WorkoutViewModel.formatKg(57.5), vm.sets()[1].weight)
    }

    @Test fun `repeating last time fills the next set and marks it done, without its RIR`() = runTest(dispatcher) {
        val vm = vm()
        vm.repeatLast(vm.id)
        vm.repeatLast(vm.id)
        assertEquals(listOf("8", "7"), vm.sets().take(2).map { it.reps })
        assertEquals(listOf(true, true), vm.sets().take(2).map { it.done })
        assertEquals("", vm.sets()[0].rir)
        // There is no third set last time: nothing is invented.
        vm.repeatLast(vm.id)
        assertEquals(false, vm.sets()[2].done)
    }

    @Test fun `a superset goes round its exercises`() {
        fun entry(id: String, sets: Int, group: String?) =
            ExerciseEntry(sampleExercise().copy(exerciseId = id, supersetGroup = group), List(sets) { SetEntry() })
        val entries = listOf(entry("a", 3, "A"), entry("b", 2, "A"), entry("c", 3, null))
        assertEquals(1, WorkoutViewModel.supersetTurn(entries, 0, 0))
        assertEquals(0, WorkoutViewModel.supersetTurn(entries, 1, 0))
        // The second one has no third set: the first goes on alone, and stays in front.
        assertEquals(0, WorkoutViewModel.supersetTurn(entries, 1, 1))
        assertNull(WorkoutViewModel.supersetTurn(entries, 0, 2))
        assertNull(WorkoutViewModel.supersetTurn(entries, 2, 0))
    }

    @Test fun `sets in a row with the same weight say it once`() {
        val sets = listOf(LastSetView(1, 60.0, 8, null), LastSetView(2, 60.0, 8, null), LastSetView(3, 62.5, 6, null), LastSetView(4, 60.0, 7, null))
        val kg = { w: Double -> WorkoutViewModel.formatKg(w) + "\u00A0kg\u00A0×\u00A0" }
        assertEquals("${kg(60.0)}8, 8 · ${kg(62.5)}6 · ${kg(60.0)}7", doneSetsText(sets, LoadMode.External))
    }
}

/** The plan form goes in three steps and can show the first week before creating it. */
@OptIn(ExperimentalCoroutinesApi::class)
class PlanStepsTest : ViewModelTestBase() {
    @Test fun `the steps go forward and back, and the preview creates what it showed`() = runTest(dispatcher) {
        val api = FakePlansApi()
        val vm = com.trazo.android.ui.onboarding.OnboardingViewModel(plansRepo(api))
        advanceUntilIdle()
        assertEquals(false, vm.back())
        vm.nextStep()
        assertEquals(1, vm.state.value.step)
        vm.state.value.options!!.days.let { week -> if (!vm.state.value.daysOk) week.take(vm.state.value.options!!.minimumTrainingDays).forEach { vm.toggleDay(it) } }
        vm.nextStep()
        vm.nextStep()
        assertEquals(2, vm.state.value.step)

        vm.requestPreview()
        advanceUntilIdle()
        assertEquals(7, vm.state.value.preview?.seed)
        assertEquals(null, api.createdWith)
        vm.submit()
        advanceUntilIdle()
        assertEquals(7, api.createdWith?.seed)

        assertEquals(true, vm.back())
        assertEquals(null, vm.state.value.preview)
        assertEquals(true, vm.back())
        assertEquals(1, vm.state.value.step)
    }
}
