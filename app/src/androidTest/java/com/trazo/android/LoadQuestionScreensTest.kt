package com.trazo.android

import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.trazo.android.data.local.JsonFileStore
import com.trazo.android.data.local.PendingLogQueue
import com.trazo.android.data.local.PlanCache
import com.trazo.android.data.local.WorkoutDraftStore
import com.trazo.android.data.model.LastPerformanceView
import com.trazo.android.data.model.LastSetView
import com.trazo.android.data.model.LoadQuestionView
import com.trazo.android.data.repo.PlanRepository
import com.trazo.android.testing.FakePlansApi
import com.trazo.android.testing.sampleExercise
import com.trazo.android.testing.sampleSession
import com.trazo.android.testing.sampleWeek
import com.trazo.android.ui.theme.TrazoTheme
import com.trazo.android.ui.workout.WorkoutScreen
import com.trazo.android.ui.workout.WorkoutViewModel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import retrofit2.Response
import java.io.File
import java.time.LocalDate
import java.util.UUID

/** The next weight is asked inside the exercise: a wrong one is told apart, a right one is noted and it can be changed. */
@RunWith(AndroidJUnit4::class)
class LoadQuestionScreensTest {
    @get:Rule val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val files = File(context.cacheDir, "load-question-${UUID.randomUUID()}")
    private val api = FakePlansApi()
    private val plans = PlanRepository(
        api,
        PlanCache(JsonFileStore(File(files, "cache")), today = { LocalDate.of(2026, 11, 17) }),
        PendingLogQueue(JsonFileStore(File(files, "queue")))
    )

    @After fun delete() { files.deleteRecursively() }

    private fun text(id: Int, vararg args: Any) = context.getString(id, *args)

    private fun click(id: Int) = compose.onNodeWithText(text(id)).performScrollTo().performClick()

    @Test fun theNextWeightIsAskedForNotedAndCanBeChanged() {
        val exercise = sampleExercise().copy(
            targetLoadKg = null,
            lastPerformance = LastPerformanceView(
                "2026-11-10", listOf(LastSetView(1, 60.0, 12, 2.0)), 60.0, "repeat", loadGuidance = "next_available",
                loadQuestion = LoadQuestionView(60.0, "heavier", 63.0, 90.0)
            )
        )
        api.weekResponse = { Response.success(sampleWeek(sampleSession(exercises = arrayOf(exercise)))) }
        runBlocking { plans.currentWeek() }
        val viewModel = WorkoutViewModel(plans, WorkoutDraftStore(JsonFileStore(File(files, "drafts"))), "s1")
        compose.setContent { TrazoTheme { WorkoutScreen(viewModel, onExit = {}, onExercise = {}) } }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText(text(R.string.load_q_heavier)).fetchSemanticsNodes().isNotEmpty()
        }
        val field = compose.onNode(hasSetTextAction() and hasText(text(R.string.load_q_field)))

        field.performScrollTo().performTextInput("50")
        click(R.string.load_q_save)
        compose.onNodeWithText(text(R.string.load_q_err_heavier, "60")).assertExists()

        field.performTextClearance()
        field.performTextInput("62.5")
        click(R.string.load_q_save)
        val noted = WorkoutViewModel.formatKg(62.5)
        compose.onNodeWithText(text(R.string.load_q_done, noted)).assertExists()
        assertEquals(noted, viewModel.state.value.entries.single().sets.first().weight)

        click(R.string.load_q_change)
        click(R.string.load_q_unknown)
        compose.onNodeWithText(text(R.string.load_q_dunno)).assertExists()
        assertEquals("60", viewModel.state.value.entries.single().sets.first().weight)
    }
}
