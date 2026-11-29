package com.trazo.android.ui

import com.trazo.android.auth.AuthError
import com.trazo.android.auth.AuthRepository
import com.trazo.android.auth.AuthResponse
import com.trazo.android.auth.Outcome
import com.trazo.android.auth.isAcceptablePassword
import com.trazo.android.testing.FakeAuthApi
import com.trazo.android.testing.MemoryTokenStore
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

class SessionAndSignUpTest {
    private fun failure(status: Int, body: String = "{}") =
        Response.error<AuthResponse>(status, body.toResponseBody("application/json".toMediaType()))

    private fun restore(status: Int): Pair<Boolean, MemoryTokenStore> {
        val store = MemoryTokenStore("access", "refresh")
        val restored = runBlocking { AuthRepository(FakeAuthApi { failure(status) }, store).restoreSession() }
        return restored to store
    }

    @Test fun `opening the app keeps the session unless it is rejected`() {
        for (status in listOf(408, 409, 429, 500, 503)) {
            val (restored, store) = restore(status)
            assertFalse(restored)
            assertEquals("refresh", store.refresh)
        }
        for (status in listOf(400, 401, 403)) assertNull(restore(status).second.refresh)
    }

    @Test fun `the password rule is the one of the server`() {
        assertTrue(isAcceptablePassword("CorrectHorse1"))
        for (weak in listOf("Short1aB", "alllowercase123", "ALLUPPERCASE123", "NoDigitsAtAllHere", "Aa1" + "x".repeat(126)))
            assertFalse(isAcceptablePassword(weak))
    }

    @Test fun `a refused sign-up says why`() = runBlocking {
        val cases = listOf(
            failure(400, """{"errors":{"password":["weak"]}}""") to AuthError.WeakPassword,
            failure(400, """{"errors":{"account":["bad"]}}""") to AuthError.InvalidAccount,
            failure(429) to AuthError.TooManyAttempts,
            failure(503) to AuthError.Unavailable
        )
        for ((answer, expected) in cases) {
            val api = object : com.trazo.android.auth.AuthApi by FakeAuthApi() {
                override suspend fun register(request: com.trazo.android.auth.RegisterRequest) = answer
            }
            val outcome = AuthRepository(api, MemoryTokenStore()).register("a@b.c", "CorrectHorse1Battery", "Ana")
            assertEquals(expected, (outcome as Outcome.Error).code)
        }
    }
}
