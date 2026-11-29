package com.trazo.android

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.trazo.android.data.local.JsonFileStore
import com.trazo.android.data.local.PendingLogQueue
import com.trazo.android.data.local.PlanCache
import com.trazo.android.data.local.WorkoutDraftStore
import com.trazo.android.data.repo.PlanRepository
import com.trazo.android.testing.FakePlansApi
import com.trazo.android.ui.theme.TrazoTheme
import com.trazo.android.ui.workout.WorkoutScreen
import com.trazo.android.ui.workout.WorkoutViewModel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate
import java.util.UUID

/** The columns of the sets are named once per exercise, and the explanation of the RIR opens only when asked for. */
@RunWith(AndroidJUnit4::class)
class SetColumnsScreensTest {
    @get:Rule val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val files = File(context.cacheDir, "set-columns-${UUID.randomUUID()}")
    private val plans = PlanRepository(
        FakePlansApi(),
        PlanCache(JsonFileStore(File(files, "cache")), today = { LocalDate.of(2026, 11, 17) }),
        PendingLogQueue(JsonFileStore(File(files, "queue")))
    )

    @After fun delete() { files.deleteRecursively() }

    private fun text(id: Int) = context.getString(id)

    private fun snapshot(name: String, dialog: Boolean) {
        val node = if (dialog) compose.onNode(isDialog()) else compose.onRoot()
        File(context.getExternalFilesDir(null), "$name.png").outputStream().use {
            node.captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test fun theRirExplanationOpensFromItsColumnName() {
        runBlocking { plans.currentWeek() }
        val viewModel = WorkoutViewModel(plans, WorkoutDraftStore(JsonFileStore(File(files, "drafts"))), "s1")
        compose.setContent { TrazoTheme { WorkoutScreen(viewModel, onExit = {}, onExercise = {}) } }
        compose.waitUntil(10_000) { compose.onAllNodesWithText(text(R.string.workout_reps)).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(text(R.string.rir_help_title)).assertDoesNotExist()
        compose.onAllNodesWithContentDescription(text(R.string.rir_help_title))[0].performScrollTo()
        snapshot("sets", dialog = false)
        compose.onAllNodesWithContentDescription(text(R.string.rir_help_title))[0].performClick()
        compose.onNodeWithText(text(R.string.rir_help_title)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.rir_help_0)).assertExists()
        compose.onNodeWithText(text(R.string.rir_help_3)).assertExists()
        snapshot("dialog", dialog = true)
        compose.onNodeWithText(text(R.string.close)).performClick()
        compose.onNodeWithText(text(R.string.rir_help_title)).assertDoesNotExist()
    }
}
