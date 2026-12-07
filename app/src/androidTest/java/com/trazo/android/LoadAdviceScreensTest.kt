package com.trazo.android

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.trazo.android.data.local.JsonFileStore
import com.trazo.android.data.local.PendingLogQueue
import com.trazo.android.data.local.PlanCache
import com.trazo.android.data.model.LoadRecommendationView
import com.trazo.android.data.model.LoadRecommendationsView
import com.trazo.android.data.repo.ExerciseRepository
import com.trazo.android.data.repo.PlanRepository
import com.trazo.android.testing.FakeExercisesApi
import com.trazo.android.testing.FakePlansApi
import com.trazo.android.testing.sampleSession
import com.trazo.android.testing.sampleWeek
import com.trazo.android.ui.plan.LoadAdviceViewModel
import com.trazo.android.ui.plan.SessionScreen
import com.trazo.android.ui.plan.SessionViewModel
import com.trazo.android.ui.theme.TrazoTheme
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

/** The one sheet where a load recommendation is confirmed: what it shows, and what each way out of it sends. */
@RunWith(AndroidJUnit4::class)
class LoadAdviceScreensTest {
    @get:Rule val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val files = File(context.cacheDir, "load-advice-${UUID.randomUUID()}")
    private val api = FakePlansApi().apply {
        weekResponse = { Response.success(sampleWeek(sampleSession().copy(manual = true))) }
        recommendationsResponse = {
            Response.success(
                LoadRecommendationsView(
                    listOf(
                        LoadRecommendationView(
                            "r1", "s1", "Tren superior A", "2026-11-18", "db-bench-press", "Press con mancuernas", "External",
                            8, 12, 2.0, null, 30.0, 32.0, "increase", "Dos sesiones en lo alto del rango.", "2026-11-16"
                        )
                    )
                )
            )
        }
    }
    private val plans = PlanRepository(
        api,
        PlanCache(JsonFileStore(File(files, "cache")), today = { LocalDate.of(2026, 11, 17) }),
        PendingLogQueue(JsonFileStore(File(files, "queue")))
    )

    @After fun delete() { files.deleteRecursively() }

    private fun text(id: Int, vararg args: Any) = context.getString(id, *args)

    private fun waitFor(text: String) = compose.waitUntil(10_000) { compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

    private fun waitUntilGone(text: String) = compose.waitUntil(10_000) { compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isEmpty() }

    private fun openSheet() {
        runBlocking { plans.currentWeek() }
        val session = SessionViewModel(plans, ExerciseRepository(FakeExercisesApi()), "s1")
        val advice = LoadAdviceViewModel(plans)
        compose.setContent {
            TrazoTheme {
                SessionScreen(
                    session, plans.week, "s1", lookup = plans::session, onBack = {}, onPremium = {}, onStart = {}, onExercise = {},
                    loadAdvice = advice
                )
            }
        }
        waitFor(text(R.string.load_advice_review))
        compose.onNodeWithText(text(R.string.load_advice_review)).performScrollTo().performClick()
        waitFor(text(R.string.load_advice_title))
        compose.onNodeWithText(text(R.string.load_advice_current, text(R.string.load_advice_none))).assertIsDisplayed()
        compose.onNodeWithText("Dos sesiones en lo alto del rango.").assertIsDisplayed()
        assertTrue("nothing is sent by looking", api.accepted.isEmpty() && api.dismissed.isEmpty())
    }

    @Test fun savingSendsTheEditedValue() {
        openSheet()
        compose.onNodeWithText("32").performTextReplacement("31")
        compose.onNodeWithText(text(R.string.load_advice_save)).performScrollTo().performClick()
        waitUntilGone(text(R.string.load_advice_title))
        assertEquals(31.0, api.accepted.single().second.loadKg, 0.0)
        assertTrue(api.dismissed.isEmpty())
    }

    @Test fun notNowDismissesWithoutSaving() {
        openSheet()
        compose.onNodeWithText(text(R.string.load_advice_not_now)).performScrollTo().performClick()
        waitUntilGone(text(R.string.load_advice_title))
        assertEquals("r1", api.dismissed.single().first)
        assertTrue(api.accepted.isEmpty())
    }
}
