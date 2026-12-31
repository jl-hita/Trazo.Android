package com.trazo.android.ui

import com.trazo.android.data.model.ExerciseView
import com.trazo.android.ui.workout.ExerciseEntry
import com.trazo.android.ui.workout.FinishForm
import com.trazo.android.ui.workout.SetEntry
import com.trazo.android.ui.workout.WorkoutViewModel
import com.trazo.android.data.local.JsonFileStore
import com.trazo.android.data.local.WorkoutDraftStore
import com.trazo.android.testing.FakePlansApi
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** A set is done once, for everything that counts it: marked and with its repetitions. */
@OptIn(ExperimentalCoroutinesApi::class)
class CompletedSetTest : ViewModelTestBase() {
    private fun entry(vararg sets: SetEntry) = ExerciseEntry(
        ExerciseView("bench", "bench", 1, sets.size, 8, 12, 2.0, 90, "DoubleProgression", null, null, null, null, listOf("Chest"), emptyList(), null),
        sets.toList())

    @Test fun `a set marked done without repetitions is not done, not counted and not completed`() {
        val request = WorkoutViewModel.buildLogRequest(
            listOf(entry(SetEntry("20", "10", "2", true), SetEntry("20", "", "2", true))), FinishForm(reason = "Time"))

        assertEquals("Partial", request.outcome)
        assertEquals("Time", request.nonCompletionReason)
        assertEquals(listOf(true, false), request.sets!!.map { it.completed })
        assertEquals("time", request.sets!![1].skippedReason)
    }

    @Test fun `every set counted as done and the result is completed`() {
        val request = WorkoutViewModel.buildLogRequest(listOf(entry(SetEntry("20", "10", "2", true), SetEntry("20", "9", "2", true))), FinishForm())
        assertEquals("Completed", request.outcome)
        assertTrue(request.sets!!.all { it.completed })
    }

    @Test fun `no set counted as done is not completed even if some are marked`() {
        val request = WorkoutViewModel.buildLogRequest(listOf(entry(SetEntry("20", "", "2", true))), FinishForm(reason = "Fatigue"))
        assertEquals("NotCompleted", request.outcome)
        assertFalse(request.sets!!.single().completed)
    }

    @Test fun `the progress counts what the request counts`() = runTest(dispatcher) {
        val repo = plansRepo(FakePlansApi())
        repo.currentWeek()
        val vm = WorkoutViewModel(repo, WorkoutDraftStore(JsonFileStore(File(tmp.root, "drafts"))), "s1", dispatcher)
        val id = vm.state.value.entries.first().exercise.exerciseId
        vm.updateSet(id, 0) { it.copy(reps = "10") }
        vm.toggleDone(id, 0)
        assertEquals(1, vm.state.value.doneSets)

        // Clearing the repetitions of the set that was marked takes the mark away: it is not left done to be dropped later.
        vm.updateSet(id, 0) { it.copy(reps = "") }
        assertFalse(vm.state.value.entries.first().sets[0].done)
        assertEquals(0, vm.state.value.doneSets)

        vm.updateSet(id, 0) { it.copy(reps = "8") }
        assertFalse("typing again does not mark it", vm.state.value.entries.first().sets[0].done)
        vm.toggleDone(id, 0)
        assertEquals(1, vm.state.value.doneSets)
    }

    @Test fun `the weight lifted is offered in the sets that were not touched`() = runTest(dispatcher) {
        val repo = plansRepo(FakePlansApi())
        repo.currentWeek()
        val vm = WorkoutViewModel(repo, WorkoutDraftStore(JsonFileStore(File(tmp.root, "drafts2"))), "s1", dispatcher)
        val id = vm.state.value.entries.first().exercise.exerciseId
        fun weights() = vm.state.value.entries.first().sets.map { it.weight }
        vm.updateSet(id, 0) { it.copy(weight = "77", reps = "10") }
        vm.toggleDone(id, 0)
        assertTrue(weights().toString(), weights().all { it == "77" })

        // A set given its own weight keeps it.
        vm.updateSet(id, 2) { it.copy(weight = "60") }
        vm.updateSet(id, 1) { it.copy(weight = "80", reps = "8") }
        vm.toggleDone(id, 1)
        assertEquals("60", weights()[2])
    }
}
