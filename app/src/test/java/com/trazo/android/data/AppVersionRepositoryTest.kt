package com.trazo.android.data

import com.trazo.android.data.api.AppVersionApi
import com.trazo.android.data.model.AppVersionPolicy
import com.trazo.android.data.repo.AppVersionRepository
import com.trazo.android.data.repo.AppVersionStore
import com.trazo.android.data.repo.UpdateNotice
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test
import retrofit2.Response
import java.io.IOException

class AppVersionRepositoryTest {
    private class Store(var saved: AppVersionPolicy = AppVersionPolicy()) : AppVersionStore {
        var dismissedCode = 0
        override fun policy() = saved
        override fun save(policy: AppVersionPolicy) { saved = policy }
        override fun dismissed() = dismissedCode
        override fun dismiss(versionCode: Int) { dismissedCode = versionCode }
    }

    private class Api(var answer: () -> Response<AppVersionPolicy>) : AppVersionApi {
        var calls = 0
        override suspend fun versionPolicy(): Response<AppVersionPolicy> { calls++; return answer() }
    }

    private fun answering(minimum: Int) = Api { Response.success(AppVersionPolicy(minimum)) }

    private fun repository(api: AppVersionApi, store: AppVersionStore = Store(), offered: Int? = null) =
        AppVersionRepository(api, store, { offered }, 100)

    @Test
    fun `nothing is shown without a minimum or a newer version`() = runBlocking {
        assertEquals(UpdateNotice.None, repository(answering(0)).refresh())
        assertEquals(UpdateNotice.None, repository(answering(0), offered = 100).refresh())
    }

    @Test
    fun `an older version than the minimum has to update, the minimum itself does not`() = runBlocking {
        assertEquals(UpdateNotice.Required, repository(answering(101)).refresh())
        assertEquals(UpdateNotice.None, repository(answering(100)).refresh())
    }

    @Test
    fun `the newer version of the store is suggested until dismissed, and again when there is a newer one`() = runBlocking {
        val store = Store()
        val first = repository(answering(0), store, offered = 110)
        assertEquals(UpdateNotice.Recommended(110), first.refresh())

        first.dismiss(110)
        assertEquals(UpdateNotice.None, first.notice())

        assertEquals(UpdateNotice.Recommended(120), repository(answering(0), store, offered = 120).refresh())
    }

    @Test
    fun `dismissing never hides a required update`() = runBlocking {
        val store = Store().apply { dismissedCode = 200 }

        assertEquals(UpdateNotice.Required, repository(answering(150), store, offered = 200).refresh())
    }

    @Test
    fun `without a connection the last minimum still applies`() = runBlocking {
        val store = Store(AppVersionPolicy(101))
        val offline = Api { throw IOException("offline") }

        assertEquals(UpdateNotice.Required, repository(offline, store).refresh())
        assertEquals(AppVersionPolicy(101), store.saved)
    }

    @Test
    fun `the store is suggested from even when the server does not answer`() = runBlocking {
        val offline = Api { throw IOException("offline") }

        assertEquals(UpdateNotice.Recommended(110), repository(offline, offered = 110).refresh())
    }

    @Test
    fun `an error answer changes nothing`() = runBlocking {
        val failing = Api { Response.error(404, "".toResponseBody(null)) }
        val store = Store()

        assertEquals(UpdateNotice.None, repository(failing, store).refresh())
        assertEquals(AppVersionPolicy(), store.saved)
    }

    @Test
    fun `the server is asked once per process, and again only after a failure`() = runBlocking {
        val api = Api { throw IOException("offline") }
        val repository = repository(api)
        repository.refresh()

        api.answer = { Response.success(AppVersionPolicy()) }
        repository.refresh()
        repository.refresh()

        assertEquals(2, api.calls)
    }

    @Test
    fun `lowering the minimum lifts the block`() = runBlocking {
        val store = Store(AppVersionPolicy(101))

        assertEquals(UpdateNotice.None, repository(answering(0), store).refresh())
    }
}
