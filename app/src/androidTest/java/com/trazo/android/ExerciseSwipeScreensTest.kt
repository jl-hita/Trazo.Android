package com.trazo.android

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.trazo.android.data.local.JsonFileStore
import com.trazo.android.data.local.PendingLogQueue
import com.trazo.android.data.local.PlanCache
import com.trazo.android.data.local.WorkoutDraftStore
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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import retrofit2.Response
import java.io.File
import java.time.LocalDate
import java.util.UUID

/** One exercise at a time: swiping sideways changes it, in step with the arrows. */
@RunWith(AndroidJUnit4::class)
class ExerciseSwipeScreensTest {
    @get:Rule val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val files = File(context.cacheDir, "swipe-${UUID.randomUUID()}")
    private val plans = PlanRepository(
        FakePlansApi().apply {
            weekResponse = {
                Response.success(sampleWeek(sampleSession("s1", sampleExercise(), sampleExercise("row").copy(name = "Remo", order = 2))))
            }
        },
        PlanCache(JsonFileStore(File(files, "cache")), today = { LocalDate.of(2026, 11, 17) }),
        PendingLogQueue(JsonFileStore(File(files, "queue")))
    )

    @After fun delete() { files.deleteRecursively() }

    private fun position(n: Int) = context.getString(R.string.workout_exercise_of, n, 2)

    @Test fun swipingMovesBetweenExercisesInStepWithTheArrows() {
        runBlocking { plans.currentWeek() }
        val viewModel = WorkoutViewModel(plans, WorkoutDraftStore(JsonFileStore(File(files, "drafts"))), "s1")
        compose.setContent { TrazoTheme { WorkoutScreen(viewModel, onExit = {}, onExercise = {}) } }
        compose.waitUntil(10_000) { compose.onAllNodesWithText(position(1)).fetchSemanticsNodes().isNotEmpty() }

        compose.onRoot().performTouchInput { swipeLeft() }
        compose.onNodeWithText(position(2)).assertIsDisplayed()
        compose.onNodeWithText("Remo").assertIsDisplayed()

        compose.onRoot().performTouchInput { swipeRight() }
        compose.onNodeWithText(position(1)).assertIsDisplayed()

        compose.onNodeWithContentDescription(context.getString(R.string.workout_next_exercise)).performClick()
        compose.onNodeWithText(position(2)).assertIsDisplayed()
        compose.onNodeWithText("Remo").assertIsDisplayed()

        compose.onNodeWithContentDescription(context.getString(R.string.workout_previous_exercise)).performClick()
        compose.onNodeWithText("Press con mancuernas").assertIsDisplayed()
    }
}
