package com.trazo.android.ui

import com.trazo.android.data.api.JournalApi
import com.trazo.android.data.model.Achievement
import com.trazo.android.data.net.ErrorKind
import com.trazo.android.data.repo.JournalRepository
import com.trazo.android.ui.journal.AnalysisViewModel
import com.trazo.android.ui.journal.JournalViewModel
import com.trazo.android.ui.journal.ProfileViewModel
import com.trazo.android.ui.journal.delta
import com.trazo.android.ui.journal.monthGrid
import com.trazo.android.ui.journal.visibleMilestones
import com.trazo.android.ui.share.ShareFigure
import com.trazo.android.ui.share.ShareOptions
import com.trazo.android.ui.share.ShareSource
import com.trazo.android.ui.share.cardOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

@OptIn(ExperimentalCoroutinesApi::class)
class JournalTest {
    private val server = MockWebServer()

    /** Answers by path and query, so the order of the requests does not matter. */
    private var answer: (String) -> MockResponse = { MockResponse().setResponseCode(404) }

    @Before fun start() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = answer(request.path.orEmpty())
        }
        server.start()
    }

    @After fun stop() {
        server.shutdown()
        Dispatchers.resetMain()
    }

    private fun repository() = JournalRepository(
        Retrofit.Builder().baseUrl(server.url("/")).addConverterFactory(GsonConverterFactory.create()).build().create(JournalApi::class.java)
    )

    private fun card(id: String, date: String) =
        """{"id":"$id","performedAt":"${date}T10:00:00+00:00","date":"$date","title":"Push","outcome":"Completed","exercises":["Bench"],"exerciseCount":1,"sets":3,"volumeKg":900,"records":0}"""

    private fun page(vararg cards: String, next: String? = null) = MockResponse().setBody(
        """{"items":[${cards.joinToString(",")}],"nextCursor":${next?.let { "\"$it\"" }},"firstWorkout":"2026-01-01","memory":null}"""
    )

    private fun <T> await(block: suspend () -> T): T = runBlocking { withTimeout(5_000) { block() } }

    @Test fun `a server without the routes is said, not shown as a failure to retry`() = await {
        val profile = ProfileViewModel(repository())
        profile.load()
        assertTrue(profile.state.first { !it.loading }.unsupported)
        val journal = JournalViewModel(repository(), LocalDate.of(2026, 12, 28))
        journal.load()
        assertTrue(journal.state.first { !it.loading }.unsupported)
    }

    @Test fun `the journal pages without repeating and a chosen day lists only its workouts`() = await {
        answer = { path ->
            when {
                "from=" in path -> page(card("b", "2026-12-20"))
                "cursor=" in path -> page(card("b", "2026-12-20"), card("c", "2026-11-01"))
                else -> page(card("a", "2026-12-27"), card("b", "2026-12-20"), next = "x")
            }
        }
        val journal = JournalViewModel(repository(), LocalDate.of(2026, 12, 28))
        journal.load()
        journal.state.first { it.monthItems != null }
        journal.more()
        assertEquals(listOf("a", "b", "c"), journal.state.first { it.items.size == 3 }.items.map { it.id })
        journal.select(LocalDate.of(2026, 12, 20))
        assertEquals(listOf("b"), journal.state.value.shown.map { it.id })
        journal.select(LocalDate.of(2026, 12, 20))
        assertNull(journal.state.value.selectedDay)
    }

    @Test fun `figures of another period are never left under the new one`() = await {
        answer = { path -> if ("period=30d" in path) MockResponse().setBody(stats) else MockResponse().setResponseCode(500) }
        val analysis = AnalysisViewModel(repository())
        analysis.load()
        assertEquals(2, analysis.state.first { it.stats.value != null }.stats.value!!.current.workouts)
        analysis.show("12m")
        val failed = analysis.state.first { it.period == "12m" && !it.stats.loading }
        assertNull(failed.stats.value)
        assertEquals(ErrorKind.Server, failed.stats.error!!.kind)
    }

    @Test fun `a card says loads and exercise names only when asked`() {
        val source = ShareSource(
            "Push", "1 Dec", listOf(ShareFigure("Sets", "12"), ShareFigure("Volume", "900 kg", load = true)), listOf("Bench")
        )
        val plain = cardOf(source, ShareOptions())
        assertEquals(listOf("Sets"), plain.figures.map { it.label })
        assertTrue(plain.names.isEmpty())
        val full = cardOf(source, ShareOptions(dates = false, names = true, loads = true))
        assertEquals(2, full.figures.size)
        assertEquals(listOf("Bench"), full.names)
        assertNull(full.date)
    }

    @Test fun `the month starts on the first day of the week of the region`() {
        val grid = monthGrid(YearMonth.of(2026, 12), DayOfWeek.MONDAY) // 1 December 2026 is a Tuesday
        assertNull(grid[0][0])
        assertEquals(LocalDate.of(2026, 12, 1), grid[0][1])
        assertTrue(grid.all { it.size == 7 })
        assertEquals(31, grid.flatten().count { it != null })
        assertEquals(LocalDate.of(2026, 12, 1), monthGrid(YearMonth.of(2026, 12), DayOfWeek.SUNDAY)[0][2])
    }

    @Test fun `changes are signed and only the next milestone ahead is shown`() {
        assertEquals("+3", delta(5.0, 2.0))
        assertEquals("−2", delta(1.0, 3.0))
        assertEquals("=", delta(2.0, 2.0))
        fun milestone(target: Double, date: String?) = Achievement("d-$target", "days", target, 12.0, date, null)
        val shown = visibleMilestones(listOf(milestone(50.0, null), milestone(1.0, "2026-01-01"), milestone(25.0, null), milestone(10.0, "2026-02-01")))
        assertEquals(listOf(1.0, 10.0, 25.0), shown.map { it.target })
    }

    private val stats = """{"period":"30d","from":"2026-11-29","to":"2026-12-28","previousFrom":null,"previousTo":null,"inProgress":false,
        "previousPartial":false,"firstWorkout":"2026-12-01","current":{"workouts":2,"trainingDays":2,"sets":10,"volumeKg":1000,"exercises":3,"records":0},
        "previous":null,"bucketDays":1,"buckets":[],"muscles":[],"muscleWorkoutsNotCounted":0,"exercises":[],"records":[],"busiestMonth":null}"""
}
