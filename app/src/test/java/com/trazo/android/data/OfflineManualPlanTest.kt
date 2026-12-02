package com.trazo.android.data

import com.trazo.android.data.local.CatalogStore
import com.trazo.android.data.local.JsonFileStore
import com.trazo.android.data.local.PendingLogQueue
import com.trazo.android.data.local.PendingPlanStore
import com.trazo.android.data.local.PlanCache
import com.trazo.android.data.model.*
import com.trazo.android.data.net.ApiResult
import com.trazo.android.data.repo.ExerciseRepository
import com.trazo.android.data.repo.PlanRepository
import com.trazo.android.testing.*
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import retrofit2.Response
import java.io.File
import java.io.IOException

class OfflineManualPlanTest {
    @get:Rule val tmp = TemporaryFolder()

    private val request = ManualPlanRequest(
        "Mi plan", 4, listOf(ManualDayRequest("Monday", "Pecho", listOf(ManualExerciseRequest("db-bench-press", 3, 8, 12))))
    )
    private val api = FakePlansApi()

    private fun notModified(): Response<List<CatalogExercise>> = Response.error(
        "".toResponseBody(),
        okhttp3.Response.Builder().code(304).message("Not Modified").protocol(okhttp3.Protocol.HTTP_1_1)
            .request(okhttp3.Request.Builder().url("http://localhost/").build()).build()
    )

    private fun store() = PendingPlanStore(JsonFileStore(File(tmp.root, "pending-plan")))
    private fun repository() = PlanRepository(
        api, PlanCache(JsonFileStore(File(tmp.root, "plan"))), PendingLogQueue(JsonFileStore(File(tmp.root, "queue"))),
        pendingPlanStore = store()
    )

    @Test fun `a plan written without a connection waits and is sent when there is one`() = runBlocking {
        api.manualResponse = { throw IOException() }
        val repo = repository()
        repo.keepManualPlan(request)
        repo.sendPendingPlan()
        assertEquals("Mi plan", repo.pendingPlan.value?.request?.name)

        api.manualResponse = { Response.success(samplePlan()) }
        val restarted = repository()
        restarted.sendPendingPlan()
        assertNull(restarted.pendingPlan.value)
        assertNull(store().read())
        assertEquals(request, api.manualCreatedWith)
    }

    @Test fun `a plan the server refuses stays with the reason and is not sent again on its own`() = runBlocking {
        var calls = 0
        api.manualResponse = { calls++; httpError(409, problem(409, "active_plan_exists")) }
        api.planResponse = { Response.success(samplePlan()) }
        val repo = repository()
        repo.keepManualPlan(request)
        repo.sendPendingPlan()
        repo.sendPendingPlan()
        assertEquals(1, calls)
        assertTrue(repo.pendingPlan.value!!.rejected)
        assertEquals("detalle", repo.pendingPlan.value!!.error)

        repo.discardPendingPlan()
        assertNull(store().read())
    }

    @Test fun `the catalog is kept, revalidated with its tag and searched without a connection`() = runBlocking {
        val exercises = FakeExercisesApi()
        val item = CatalogExercise(
            "curl", "Curl de bíceps", "Biceps curl", "beginner", "dumbbell", listOf("dumbbell"), "Accessory", listOf("Biceps"),
            emptyList(), "Beginner", false, false, 50, listOf("DropSet"), "External"
        )
        val tags = mutableListOf<String?>()
        exercises.catalogResponse = { tags += it; Response.success(listOf(item), okhttp3.Headers.headersOf("ETag", "\"v1\"")) }
        val repo = ExerciseRepository(exercises, catalog = CatalogStore(JsonFileStore(File(tmp.root, "catalog"))))
        repo.syncCatalog()

        exercises.catalogResponse = { tags += it; notModified() }
        repo.syncCatalog()
        exercises.catalogResponse = { throw IOException() }
        repo.syncCatalog()

        assertEquals(listOf(null, "\"v1\""), tags)
        val found = repo.pickerSearch("biceps") as ApiResult.Success
        assertNotNull(found.value.singleOrNull { it.id == "curl" })
        assertEquals(ApiResult.Success(listOf("DropSet")), repo.allowedTechniques("curl"))
    }
}
