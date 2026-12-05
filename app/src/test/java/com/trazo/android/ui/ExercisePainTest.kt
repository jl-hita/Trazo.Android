package com.trazo.android.ui

import com.trazo.android.data.local.*
import com.trazo.android.data.model.*
import com.trazo.android.data.repo.PlanRepository
import com.trazo.android.testing.*
import com.trazo.android.ui.workout.ExerciseEntry
import com.trazo.android.ui.workout.FinishForm
import com.trazo.android.ui.workout.SetEntry
import com.trazo.android.ui.workout.WorkoutViewModel
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import retrofit2.Response
import java.io.File
import java.time.LocalDate

/** Pain marked on one exercise reaches the server on that exercise's sets, through drafts, the offline queue and corrections. */
class ExercisePainTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun entry(id: String, done: Int) = ExerciseEntry(
        ExerciseView(id, id, 1, 2, 8, 12, 2.0, 90, "DoubleProgression", null, null, null, null, listOf("Chest"), emptyList(), null),
        List(2) { SetEntry(weight = "20", reps = if (it < done) "10" else "", done = it < done) }
    )

    private val entries = listOf(entry("bench", done = 1), entry("curl", done = 2), entry("fly", done = 0))

    private fun build(marks: Map<String, String>, form: FinishForm = FinishForm(reason = "Other")) =
        WorkoutViewModel.buildLogRequest(entries, form, discomfort = marks)

    @Test fun `pain goes on every set of its exercise and on no other`() {
        val request = build(mapOf("bench" to WorkoutViewModel.PAIN, "fly" to WorkoutViewModel.PAIN, "curl" to "mild"))

        assertEquals(setOf("bench", "fly"), request.sets.filter { it.painReported }.map { it.exerciseId }.toSet())
        // Also the sets not done, including an exercise stopped before its first one.
        assertEquals(4, request.sets.count { it.painReported })
        // The reason a set was left undone stays the one the person chose.
        assertEquals("other", request.sets.first { it.exerciseId == "fly" }.skippedReason)
        // Pain is neither a discomfort answer nor a report about the whole session.
        assertEquals(mapOf("curl" to ExerciseFeedbackRequest(discomfort = "mild")), request.exerciseFeedback)
        assertFalse(request.painReported)
    }

    @Test fun `pain of the session marks no exercise, and nothing marked sends no pain`() {
        val general = build(emptyMap(), FinishForm(pain = true, reason = "Other"))
        assertTrue(general.painReported)
        assertTrue(general.sets.none { it.painReported })

        val none = build(emptyMap())
        assertFalse(none.painReported)
        assertTrue(none.sets.none { it.painReported })
        assertNull(none.exerciseFeedback)
    }

    @Test fun `a workout kept offline is sent with its pain, also on a later attempt`() = runTest {
        val api = FakePlansApi()
        val directory = File(tmp.root, "queue")
        fun repository() = PlanRepository(api, PlanCache(JsonFileStore(File(tmp.root, "cache")), { 1L }, { LocalDate.of(2026, 11, 17) }), PendingLogQueue(JsonFileStore(directory)))
        val sent = mutableListOf<LogSessionRequest>()
        api.logResponse = { _, request -> sent += request; networkFailure() }
        repository().submitLog("s1", build(mapOf("bench" to WorkoutViewModel.PAIN)))

        api.logResponse = { _, request -> sent += request; Response.success(LogResult(sampleSession(), sampleReport())) }
        repository().flushPending() // a new process reads the queue from disk

        assertEquals(2, sent.size)
        sent.forEach { request -> assertEquals(listOf("bench", "bench"), request.sets.filter { it.painReported }.map { it.exerciseId }) }
        assertEquals(sent[0].clientRequestId, sent[1].clientRequestId)
    }

    @Test fun `the mark survives the draft and a rejected log taken back, and goes with the consent`() {
        val drafts = WorkoutDraftStore(JsonFileStore(File(tmp.root, "drafts")))
        drafts.save("s1", emptyList(), discomfort = mapOf("bench" to WorkoutViewModel.PAIN))
        assertEquals(mapOf("bench" to WorkoutViewModel.PAIN), drafts.load("s1")?.discomfort)

        val request = build(mapOf("bench" to WorkoutViewModel.PAIN))
        assertEquals(mapOf("bench" to WorkoutViewModel.PAIN), WorkoutViewModel.discomfortOf(request))
        assertTrue(request.withoutHealthData().sets.none { it.painReported })

        drafts.forgetHealthData()
        assertNull(drafts.load("s1")?.discomfort)
    }

    @Test fun `a workout undone to be corrected keeps the pain the server holds`() {
        val log = LogView(
            "l", "2026-11-17T10:00:00Z", "Completed", "None", "Unknown", null, false, null,
            listOf(
                LoggedSetView("bench", 1, 20.0, 10, null, true, null, true),
                LoggedSetView("curl", 1, 20.0, 10, null, true, null, false)
            )
        )
        assertEquals(mapOf("bench" to WorkoutViewModel.PAIN), WorkoutViewModel.marksOf(log))
    }

    @Test fun `a workout undone keeps mild and strong discomfort and the mark of a swapped exercise`() {
        val log = LogView(
            "l", "2026-11-17T10:00:00Z", "Completed", "None", "Unknown", null, false, null,
            listOf(LoggedSetView("curl", 1, 20.0, 10, null, true, null, false)),
            exerciseFeedback = mapOf(
                "curl" to ExerciseFeedbackRequest(discomfort = "mild"), "bench" to ExerciseFeedbackRequest(discomfort = "strong"),
                "old-press" to ExerciseFeedbackRequest(pain = true)
            )
        )

        assertEquals(mapOf("curl" to "mild", "bench" to "strong", "old-press" to WorkoutViewModel.PAIN), WorkoutViewModel.marksOf(log))
    }

    @Test fun `a mark on an exercise swapped out during the workout is still sent, through the queue and the consent`() {
        // The session no longer has "old-press" nor "old-row": only their marks are left.
        val request = build(mapOf("old-press" to WorkoutViewModel.PAIN, "old-row" to "strong"))

        assertEquals(
            mapOf("old-press" to ExerciseFeedbackRequest(pain = true), "old-row" to ExerciseFeedbackRequest(discomfort = "strong")),
            request.exerciseFeedback
        )
        assertTrue(request.sets.none { it.painReported })
        val queue = PendingLogQueue(JsonFileStore(File(tmp.root, "swapped")))
        queue.add(PendingLog("s1", request.copy(clientRequestId = "id"), createdAtMillis = 1))
        val kept = PendingLogQueue(JsonFileStore(File(tmp.root, "swapped"))).all().single().request
        assertEquals(request.exerciseFeedback, kept.exerciseFeedback)
        // A rejected log taken back to be corrected shows the same marks.
        assertEquals(mapOf("old-press" to WorkoutViewModel.PAIN, "old-row" to "strong"), WorkoutViewModel.discomfortOf(kept))
        assertTrue(kept.withoutHealthData().exerciseFeedback.isNullOrEmpty())
    }
}
