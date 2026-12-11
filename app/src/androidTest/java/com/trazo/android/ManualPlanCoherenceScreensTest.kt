package com.trazo.android

import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.trazo.android.data.local.JsonFileStore
import com.trazo.android.data.local.PendingLogQueue
import com.trazo.android.data.local.PlanCache
import com.trazo.android.data.local.WorkoutDraftStore
import com.trazo.android.data.model.LastPerformanceView
import com.trazo.android.data.model.LastSetView
import com.trazo.android.data.repo.ExerciseRepository
import com.trazo.android.data.repo.PlanRepository
import com.trazo.android.testing.FakeExercisesApi
import com.trazo.android.testing.FakePlansApi
import com.trazo.android.testing.sampleExercise
import com.trazo.android.testing.sampleSession
import com.trazo.android.testing.sampleWeek
import com.trazo.android.ui.common.Labels
import com.trazo.android.ui.manual.ManualPlanScreen
import com.trazo.android.ui.manual.ManualPlanViewModel
import com.trazo.android.ui.theme.TrazoTheme
import com.trazo.android.ui.workout.WorkoutScreen
import com.trazo.android.ui.workout.WorkoutViewModel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import retrofit2.Response
import java.io.File
import java.time.LocalDate
import java.util.UUID

/** A plan the user wrote, on screen: an optional goal nothing chooses, and no proposal in the fields of a workout. */
@RunWith(AndroidJUnit4::class)
class ManualPlanCoherenceScreensTest {
    @get:Rule val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val files = File(context.cacheDir, "manual-coherence-${UUID.randomUUID()}")
    private val api = FakePlansApi()
    private val plans = PlanRepository(
        api,
        PlanCache(JsonFileStore(File(files, "cache")), today = { LocalDate.of(2026, 11, 17) }),
        PendingLogQueue(JsonFileStore(File(files, "queue")))
    )

    @After fun delete() { files.deleteRecursively() }

    private fun text(id: Int, vararg args: Any) = context.getString(id, *args)
    private fun waitFor(text: String) = compose.waitUntil(10_000) { compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

    @Test fun goalAndLevelAreOfferedWithNothingChosen() {
        val vm = ManualPlanViewModel(plans, ExerciseRepository(FakeExercisesApi()))
        compose.setContent { TrazoTheme { ManualPlanScreen(vm, onBack = {}, onCreated = {}) } }
        waitFor(text(R.string.manual_goal_title).uppercase())

        ManualPlanViewModel.GOALS.forEach { compose.onNodeWithText(Labels.goal(it)).performScrollTo().assertIsNotSelected() }
        Labels.experienceLevels.forEach { compose.onNodeWithText(Labels.experience(it)).performScrollTo().assertIsNotSelected() }

        val strength = compose.onNodeWithText(Labels.goal("Strength"))
        strength.performScrollTo().performClick()
        strength.assertIsSelected()
        strength.performClick() // choosing it again takes it away
        strength.assertIsNotSelected()
        assertEquals(null, vm.state.value.goal)
    }

    @Test fun anUnacceptedProposalIsNeitherShownNorFilledInDuringAManualWorkout() {
        val proposed = sampleExercise(load = null).copy(
            lastPerformance = LastPerformanceView("2026-11-10", listOf(LastSetView(1, 60.0, 12, 2.0)), 62.5, "increase")
        )
        api.weekResponse = { Response.success(sampleWeek(sampleSession("s1", proposed).copy(manual = true))) }
        runBlocking { plans.currentWeek() }
        val vm = WorkoutViewModel(plans, WorkoutDraftStore(JsonFileStore(File(files, "drafts"))), "s1")
        compose.setContent { TrazoTheme { WorkoutScreen(vm, onExit = {}, onExercise = {}) } }
        waitFor(proposed.name)

        compose.waitForIdle()
        assertTrue(vm.state.value.entries.single().sets.all { it.weight.isEmpty() })
        val proposal = text(R.string.workout_proposal_increase, WorkoutViewModel.formatKg(62.5))
        assertTrue(compose.onAllNodes(hasText(proposal)).fetchSemanticsNodes().isEmpty())
    }
}
