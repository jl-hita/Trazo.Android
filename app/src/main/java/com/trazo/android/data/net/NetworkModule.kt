package com.trazo.android.data.net

import com.google.gson.Gson
import com.trazo.android.auth.AuthApi
import com.trazo.android.auth.Renewal
import com.trazo.android.auth.SessionRenewer
import com.trazo.android.auth.TokenStore
import okhttp3.Authenticator
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

/** Adds the bearer token to API calls. Authentication endpoints manage their own credentials. */
class AuthInterceptor(private val tokens: TokenStore) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (request.header("Authorization") != null || request.url.encodedPath.contains("/api/v1/auth/")) return chain.proceed(request)
        val access = tokens.access() ?: return chain.proceed(request)
        return chain.proceed(request.newBuilder().header("Authorization", "Bearer $access").build())
    }
}

/**
 * The Accept-Language of the app: its language, then English as the fallback for the server texts it has not translated yet
 * ("de, en;q=0.8"). A language of the app the server does not know is answered in English, never in Spanish.
 */
internal fun acceptLanguage(): String {
    val language = com.trazo.android.data.local.AppLocale.appLanguage()
    return if (language == "en" || language == "es") language else "$language, en;q=0.8"
}

/** What this build can show; without it the server answers with plain sets. */
const val CAPABILITIES = "techniques-1,program-muscles-1"

/**
 * Tells the API who is asking: the language of the app (Spanish unless the device is English) and the time zone of the device, so
 * texts come back in the user's language and "today" is the user's day. Sent on every call, authenticated or not.
 */
class ContextInterceptor(
    private val language: () -> String = ::acceptLanguage,
    private val zone: () -> String = { java.time.ZoneId.systemDefault().id },
    private val appVersion: () -> String = { com.trazo.android.BuildConfig.VERSION_NAME }
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        // A request that already says its zone (a log recorded elsewhere and sent later) keeps it.
        val builder = request.newBuilder().header("Accept-Language", language()).header("X-App-Version", appVersion())
            .header("X-Client-Capabilities", CAPABILITIES)
        if (request.header("X-Time-Zone") == null) builder.header("X-Time-Zone", zone())
        return chain.proceed(builder.build())
    }
}

/**
 * Renews the 60-minute access token when the API answers 401 and retries once. A session the server rejects ends; one that
 * could not be renewed now (offline, too many requests, server trouble) is kept.
 */
class TokenAuthenticator(
    private val tokens: TokenStore,
    private val renewer: SessionRenewer,
    private val events: SessionEvents
) : Authenticator {
    override fun authenticate(route: Route?, response: Response): Request? {
        val sent = response.request.header("Authorization") ?: return null // Anonymous call: a 401 is the answer.
        if (responseCount(response) >= 3) return null
        return when (renewer.renew(rejectedAccess = sent.removePrefix("Bearer "))) {
            Renewal.Renewed -> tokens.access()?.let { response.request.newBuilder().header("Authorization", "Bearer $it").build() }
            Renewal.Rejected -> {
                tokens.clear()
                events.emit(SessionEvent.SessionExpired)
                null
            }
            Renewal.Unavailable -> null
        }
    }

    private fun responseCount(response: Response): Int {
        var count = 1
        var prior = response.priorResponse
        while (prior != null) { count++; prior = prior.priorResponse }
        return count
    }
}


class NetworkModule(
    baseUrl: String,
    tokens: TokenStore,
    val events: SessionEvents,
    val gson: Gson = Gson(),
    private val offline: Interceptor? = null
) {
    private fun baseClient() = OkHttpClient.Builder()
        .addInterceptor(ContextInterceptor())
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).writeTimeout(30, TimeUnit.SECONDS)

    private val url = baseUrl

    private fun retrofit(client: OkHttpClient) = Retrofit.Builder().baseUrl(url).client(client)
        .addConverterFactory(GsonConverterFactory.create(gson)).build()

    /** No interceptors: used by the authenticator to refresh without recursion. */
    private val plainAuthApi: AuthApi = retrofit(baseClient().build()).create(AuthApi::class.java)

    val renewer = SessionRenewer(tokens, plainAuthApi)

    val client: OkHttpClient = baseClient()
        // Before the token is added: it sees the call the app made, and the failure when there is no connection.
        .apply { offline?.let { addInterceptor(it) } }
        .addInterceptor(AuthInterceptor(tokens))
        .authenticator(TokenAuthenticator(tokens, renewer, events))
        .build()

    private val retrofit: Retrofit = retrofit(client)
    fun <T> create(service: Class<T>): T = retrofit.create(service)

    /** For public endpoints that must stay anonymous: no bearer token, no refresh. */
    fun <T> createAnonymous(service: Class<T>): T = retrofit(baseClient().build()).create(service)
}
