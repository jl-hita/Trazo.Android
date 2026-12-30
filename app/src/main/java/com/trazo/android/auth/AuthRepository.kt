package com.trazo.android.auth

/** Failure of an account operation. The UI turns [code] into text in the user's language. */
class AuthException(val code: AuthError, val http: Int? = null) : Exception(code.name)

enum class AuthError {
    Generic, IncompleteResponse, NoChallenge, NoSession, TwoFactorSetup, TwoFactorCode, TwoFactorDisable, LogoutAll, LinkGoogle, GoogleEmailInUse, EmailInUse,
    BadCredentials, InvalidAccount, WeakPassword, TooManyAttempts, Unavailable
}

/** The rule the server applies to new passwords, so it can be said and checked before sending. */
fun isAcceptablePassword(password: String) =
    password.length in 12..128 && password.any { it.isUpperCase() } && password.any { it.isLowerCase() } && password.any { it.isDigit() }

class AuthRepository(
    private val api: AuthApi,
    private val store: TokenStore,
    private val referral: com.trazo.android.data.referral.PendingReferralStore? = null,
    /** The app passes the one of the network layer, so every renewal waits its turn. */
    private val renewer: SessionRenewer = SessionRenewer(store, api)
) {
    /** The invitation code that arrived through a link or the Play install referrer and is waiting for a registration. */
    fun pendingReferral(): com.trazo.android.data.referral.PendingReferral? = referral?.peek()

    suspend fun login(email: String, password: String) =
        consume(api.login(LoginRequest(email.trim(), password)), unauthorized = AuthError.BadCredentials)
    /** [referralCode] is what the person typed; without it the pending code of a link or install referrer goes along. The server decides whether it counts. */
    suspend fun register(email: String, password: String, name: String, referralCode: String? = null): Outcome {
        val r = com.trazo.android.data.referral.referralFor(referralCode, referral?.peek())
        val campaign = referral?.peekCampaign()
        val outcome = consume(api.register(RegisterRequest(email.trim(), password, name.trim(), referralCode = r?.code, referralSource = r?.source, campaignCode = campaign)), conflict = AuthError.EmailInUse)
        if (outcome !is Outcome.Error) { if (r != null) referral?.clear(); if (campaign != null) referral?.clearCampaign() }
        return outcome
    }
    suspend fun google(idToken: String): Outcome {
        val r = referral?.peek()
        val campaign = referral?.peekCampaign()
        val outcome = consume(api.google(GoogleLoginRequest(idToken, referralCode = r?.code, referralSource = r?.source, campaignCode = campaign)), conflict = AuthError.GoogleEmailInUse)
        if (outcome !is Outcome.Error) { if (r != null) referral?.clear(); if (campaign != null) referral?.clearCampaign() }
        return outcome
    }

    /** Single-use nonce for the next Google ID token. Null when the API has none to give (older server, no connection). */
    suspend fun googleNonce(): String? =
        try { api.googleNonce().takeIf { it.isSuccessful }?.body()?.nonce?.takeIf { it.isNotBlank() } } catch (_: java.io.IOException) { null }
    suspend fun verify(challenge: String, code: String) =
        consume(api.verifyTwoFactor(TwoFactorVerifyRequest(challenge, code.trim())), unauthorized = AuthError.TwoFactorCode)

    fun hasStoredSession(): Boolean = store.refresh() != null

    /** Blocks while it asks the server: call it off the main thread. */
    suspend fun restoreSession(): Boolean = try {
        when (renewer.renew()) {
            Renewal.Renewed -> true
            Renewal.Rejected -> { store.clear(); false }
            Renewal.Unavailable -> false
        }
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) { com.trazo.android.diagnostics.Diagnostics.report(e); false }

    /** A 401 is not decided here: the authenticator already tried to renew, and ends the session only if it was rejected. */
    suspend fun currentUser(): UserSummary? {
        val access = store.access() ?: return null
        val response = api.me("Bearer $access")
        return if (response.isSuccessful) response.body() else null
    }

    suspend fun logout() {
        val access = store.access()
        val refresh = store.refresh()
        try { if (!access.isNullOrBlank() && !refresh.isNullOrBlank()) api.logout("Bearer $access", RefreshRequest(refresh)) } finally { store.clear() }
    }

    /** Revokes every refresh token of the account (all devices), including this one. */
    suspend fun logoutAll() {
        val response = api.logoutAll(bearer())
        if (!response.isSuccessful) throw AuthException(AuthError.LogoutAll, response.code())
        store.clear()
    }

    /** Links the signed-in account to the Google account that produced [idToken]. */
    suspend fun linkGoogle(idToken: String) {
        val response = api.linkGoogle(bearer(), GoogleLinkRequest(idToken))
        if (!response.isSuccessful) throw AuthException(AuthError.LinkGoogle, response.code())
    }

    /** The server asks who it is again: the password, or a fresh Google ID token. */
    suspend fun setupTwoFactor(password: String? = null, idToken: String? = null): TwoFactorSetupResponse {
        val response = api.setupTwoFactor(bearer(), TwoFactorSetupRequest(password, idToken))
        return response.body() ?: throw AuthException(AuthError.TwoFactorSetup, response.code())
    }

    suspend fun enableTwoFactor(code: String): TwoFactorEnableResponse {
        val response = api.enableTwoFactor(bearer(), TwoFactorCodeRequest(code.trim()))
        return response.body() ?: throw AuthException(AuthError.TwoFactorCode, response.code())
    }

    suspend fun disableTwoFactor(code: String) {
        val response = api.disableTwoFactor(bearer(), TwoFactorCodeRequest(code.trim()))
        if (!response.isSuccessful) throw AuthException(AuthError.TwoFactorDisable, response.code())
    }

    suspend fun resendVerification(email: String) = api.resendVerification(EmailRequest(email.trim()))
    suspend fun forgotPassword(email: String) = api.forgotPassword(EmailRequest(email.trim()))
    suspend fun setupPassword() {
        val response = api.setupPassword(bearer())
        if (!response.isSuccessful) throw AuthException(AuthError.Generic, response.code())
    }
    suspend fun verifyEmail(token: String) = api.verifyEmail(EmailTokenRequest(token))
    suspend fun resetPassword(token: String, newPassword: String) = api.resetPassword(ResetPasswordRequest(token, newPassword))

    private fun bearer() = "Bearer ${store.access() ?: throw AuthException(AuthError.NoSession)}"

    /**
     * A 409 means "verify your email first" when logging in. For Google sign-in and registration it means the email already
     * belongs to another account, which [conflict] reports instead (a verified account cannot be told to verify anything).
     */
    private fun consume(
        response: retrofit2.Response<AuthResponse>, conflict: AuthError? = null, unauthorized: AuthError = AuthError.Generic
    ): Outcome {
        val body = response.body()
        if (response.code() == 409) return if (conflict != null) Outcome.Error(conflict, 409) else Outcome.EmailVerificationRequired(null)
        if (!response.isSuccessful) return Outcome.Error(errorOf(response, unauthorized), response.code())
        if (body == null) return Outcome.Error(AuthError.Generic, response.code())
        if (body.emailVerificationRequired) return Outcome.EmailVerificationRequired(body.message)
        if (body.twoFactorRequired) return body.challengeToken?.let { Outcome.Challenge(it) } ?: Outcome.Error(AuthError.NoChallenge)
        if (body.accessToken.isNullOrBlank() || body.refreshToken.isNullOrBlank()) return Outcome.Error(AuthError.IncompleteResponse)
        store.save(body.accessToken, body.refreshToken)
        return Outcome.Success
    }

    private fun errorOf(response: retrofit2.Response<*>, unauthorized: AuthError): AuthError = when (response.code()) {
        401 -> unauthorized
        429 -> AuthError.TooManyAttempts
        400, 422 -> {
            // The names of the rejected fields come in the validation problem.
            val fields = com.trazo.android.data.net.parseError(response.code(), runCatching { response.errorBody()?.string() }.getOrNull()).fields
            when {
                "password" in fields -> AuthError.WeakPassword
                "account" in fields -> AuthError.InvalidAccount
                else -> AuthError.Generic
            }
        }
        in 500..599 -> AuthError.Unavailable
        else -> AuthError.Generic
    }
}

sealed interface Outcome {
    data object Success : Outcome
    data class Challenge(val token: String) : Outcome
    /** [serverMessage] is the server's own text (may be null; the UI then uses its default). */
    data class EmailVerificationRequired(val serverMessage: String?) : Outcome
    data class Error(val code: AuthError, val http: Int? = null) : Outcome
}
