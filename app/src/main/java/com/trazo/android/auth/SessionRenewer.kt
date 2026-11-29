package com.trazo.android.auth

import kotlinx.coroutines.runBlocking
import java.io.IOException

/** The answers that reject a session for good. Any other failure (429, 408, 409, 5xx...) leaves it to be tried again. */
fun rejectsSession(status: Int) = status == 400 || status == 401 || status == 403

enum class Renewal {
    /** There is a usable access token. */
    Renewed,

    /** The server does not accept the session any more: the user has to sign in again. */
    Rejected,

    /** It could not be asked or answered now: the session is kept. */
    Unavailable
}

/**
 * The only place that spends the refresh token. The token rotates on every use, so two renewals at once would present the
 * same one twice: calls wait for each other. [api] must not go through the authenticator that calls this.
 */
class SessionRenewer(private val tokens: TokenStore, private val api: AuthApi) {
    private val lock = Any()

    /**
     * Blocks the calling thread: never call it on the main one. [rejectedAccess] is the access token a request was refused
     * with; when another renewal already replaced it, nothing is asked.
     */
    fun renew(rejectedAccess: String? = null): Renewal = synchronized(lock) {
        if (rejectedAccess != null) {
            val current = tokens.access()
            if (current != null && current != rejectedAccess) return Renewal.Renewed
        }
        val refresh = tokens.refresh()
        if (refresh.isNullOrBlank()) return Renewal.Rejected
        val response = try {
            runBlocking { api.refresh(RefreshRequest(refresh)) }
        } catch (_: IOException) {
            return Renewal.Unavailable
        }
        val access = response.body()?.accessToken
        val next = response.body()?.refreshToken
        when {
            response.isSuccessful && !access.isNullOrBlank() && !next.isNullOrBlank() -> {
                tokens.save(access, next)
                Renewal.Renewed
            }
            rejectsSession(response.code()) -> Renewal.Rejected
            else -> Renewal.Unavailable
        }
    }
}
