package com.trazo.android.data

import com.trazo.android.data.local.JsonFileStore
import com.trazo.android.data.net.OfflineCache
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

class OfflineCacheTest {
    @get:Rule val folder = TemporaryFolder()
    private val server = MockWebServer()

    @After fun stop() = server.shutdown()

    private fun cache() = folder.newFolder().let { OfflineCache(it, JsonFileStore(it)) }
    private fun client(cache: OfflineCache) = OkHttpClient.Builder().addInterceptor(cache).retryOnConnectionFailure(false).build()
    private fun OkHttpClient.get(path: String) = newCall(Request.Builder().url(server.url(path)).build()).execute().use { it.code to it.body!!.string() }
    private fun offline() = server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))

    @Test fun `the last answer stands in when the server cannot be reached`() {
        val cache = cache()
        val client = client(cache)
        server.enqueue(MockResponse().setBody("""{"a":1}"""))
        client.get("/api/v1/plans/statistics?period=30d")
        offline()
        assertEquals(200 to """{"a":1}""", client.get("/api/v1/plans/statistics?period=30d"))
        assertTrue(cache.serving.value)
    }

    @Test fun `what was never read, or is not one of these reads, still fails`() {
        val client = client(cache())
        server.enqueue(MockResponse().setBody("{}"))
        client.get("/api/v1/account")
        offline()
        assertThrows(IOException::class.java) { client.get("/api/v1/account") }
        offline()
        assertThrows(IOException::class.java) { client.get("/api/v1/community") }
    }

    @Test fun `a refusal or a change made here removes the copy`() {
        val cache = cache()
        val client = client(cache)
        server.enqueue(MockResponse().setBody("{}"))
        client.get("/api/v1/community/groups/1")
        server.enqueue(MockResponse().setResponseCode(404))
        client.get("/api/v1/community/groups/1")
        offline()
        assertThrows(IOException::class.java) { client.get("/api/v1/community/groups/1") }
        server.enqueue(MockResponse().setBody("{}"))
        client.get("/api/v1/community")
        server.enqueue(MockResponse().setResponseCode(204))
        client.newCall(Request.Builder().url(server.url("/api/v1/community/groups/1/me")).delete().build()).execute().close()
        offline()
        assertThrows(IOException::class.java) { client.get("/api/v1/community") }
        assertFalse(cache.serving.value)
    }
}
