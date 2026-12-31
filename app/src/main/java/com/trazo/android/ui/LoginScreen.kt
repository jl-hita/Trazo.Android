package com.trazo.android.ui

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.trazo.android.BuildConfig
import com.trazo.android.R
import com.trazo.android.auth.*
import com.trazo.android.diagnostics.Diagnostics
import com.trazo.android.ui.theme.*
import kotlinx.coroutines.launch

/** Text for an authentication failure, in the user's language. */
fun authErrorText(context: Context, code: AuthError): String = context.getString(
    when (code) {
        AuthError.Generic -> R.string.auth_err_generic
        AuthError.IncompleteResponse -> R.string.auth_err_incomplete
        AuthError.NoChallenge -> R.string.auth_err_no_challenge
        AuthError.NoSession -> R.string.auth_err_no_session
        AuthError.TwoFactorSetup -> R.string.auth_err_2fa_setup
        AuthError.TwoFactorCode -> R.string.auth_err_2fa_code
        AuthError.TwoFactorDisable -> R.string.auth_err_2fa_disable
        AuthError.LogoutAll -> R.string.auth_err_logout_all
        AuthError.LinkGoogle -> R.string.auth_err_link_google
        AuthError.GoogleEmailInUse -> R.string.auth_err_google_email_in_use
        AuthError.EmailInUse -> R.string.auth_err_email_in_use
        AuthError.BadCredentials -> R.string.auth_err_credentials
        AuthError.InvalidAccount -> R.string.auth_err_account
        AuthError.WeakPassword -> R.string.login_password_rules
        AuthError.TooManyAttempts -> R.string.auth_err_too_many
        AuthError.Unavailable -> R.string.auth_err_server
    }
)

/** What an account e-mail request or link says: too many attempts and a server in trouble are not "sent" nor "invalid link". */
fun accountRequestText(context: Context, status: Int, success: Int, failure: Int): String = context.getString(
    when {
        status in 200..299 -> success
        status == 429 -> R.string.auth_err_too_many
        status >= 500 -> R.string.auth_err_server
        else -> failure
    }
)

@Composable
private fun PasswordRules(password: String) = Text(
    stringResource(R.string.login_password_rules),
    style = MaterialTheme.typography.bodySmall,
    color = if (password.isEmpty() || isAcceptablePassword(password)) TrazoPalette.TextSecondary else MaterialTheme.colorScheme.error
)

fun googleResultText(context: Context, result: GoogleResult): String? = when (result) {
    is GoogleResult.Token -> null
    is GoogleResult.Cancelled -> context.getString(R.string.google_cancelled, result.detail.orEmpty())
    GoogleResult.NoAccount -> context.getString(R.string.google_no_account)
    GoogleResult.UnexpectedCredential -> context.getString(R.string.google_unexpected)
    is GoogleResult.Unavailable -> context.getString(R.string.google_failed_debug, result.detail.orEmpty())
}

@Composable
fun LoginScreen(
    repo: AuthRepository,
    googleClientId: String,
    actionType: String? = null,
    actionToken: String? = null,
    onSignedIn: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    // An invitation that arrived through a link or the Play install referrer is filled in; it can be changed or cleared.
    var referralCode by remember { mutableStateOf(repo.pendingReferral()?.code.orEmpty()) }
    var code by remember { mutableStateOf("") }
    var challenge by remember { mutableStateOf<String?>(null) }
    var newPassword by remember { mutableStateOf("") }
    var register by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    // Set when the account still has to be verified (or the link failed): offers a prominent resend button under the message.
    var offerResend by remember { mutableStateOf(false) }
    var recoveryCode by remember { mutableStateOf(false) }
    fun str(id: Int) = context.getString(id)

    LaunchedEffect(actionType, actionToken) {
        if (actionType == "verify-email" && !actionToken.isNullOrBlank()) {
            message = try {
                val response = repo.verifyEmail(actionToken)
                if (!response.isSuccessful) offerResend = true
                accountRequestText(context, response.code(), R.string.login_email_verified, R.string.login_link_invalid)
            } catch (e: Exception) { Diagnostics.report(e); offerResend = true; str(R.string.login_verify_failed) }
        }
    }

    fun handle(result: Outcome) {
        when (result) {
            Outcome.Success -> { challenge = null; onSignedIn() }
            is Outcome.Challenge -> { challenge = result.token; message = str(R.string.login_enter_2fa) }
            is Outcome.EmailVerificationRequired -> { offerResend = true; message = result.serverMessage ?: str(R.string.login_verify_email_first) }
            is Outcome.Error -> message = authErrorText(context, result.code)
        }
    }

    Surface(Modifier.fillMaxSize(), color = TrazoPalette.Background, contentColor = TrazoPalette.Text) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                Modifier.widthIn(max = 440.dp).fillMaxWidth().border(1.dp, TrazoPalette.Border, RoundedCornerShape(10.dp))
                    .background(TrazoPalette.Card, RoundedCornerShape(10.dp)).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Image(painterResource(if (TrazoPalette.isDark) R.drawable.trazo_wordmark_dark else R.drawable.trazo_wordmark_light), contentDescription = stringResource(R.string.app_name), modifier = Modifier.height(64.dp))
                // The brand line, the same in every language.
                Text("Strength, engineered.", color = TrazoPalette.Accent, style = MaterialTheme.typography.titleMedium)
                Eyebrow(stringResource(R.string.login_tagline))
                Spacer(Modifier.height(24.dp))
                if (actionType == "reset-password" && !actionToken.isNullOrBlank()) {
                    Text(stringResource(R.string.login_reset_title), style = MaterialTheme.typography.titleLarge)
                    TrazoPasswordField(newPassword, { newPassword = it }, stringResource(R.string.login_new_password), Modifier.fillMaxWidth(), isNewPassword = true)
                    PasswordRules(newPassword)
                    TrazoButton(enabled = !busy && isAcceptablePassword(newPassword), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), onClick = {
                        busy = true
                        scope.launch {
                            message = try {
                                accountRequestText(context, repo.resetPassword(actionToken, newPassword).code(), R.string.login_password_updated, R.string.login_link_invalid)
                            } catch (e: Exception) { Diagnostics.report(e); str(R.string.login_reset_failed) } finally { busy = false }
                        }
                    }) { Text(stringResource(R.string.login_save_password)) }
                } else if (challenge != null) {
                    TrazoField(code, { code = it }, Modifier.fillMaxWidth(), { Text(stringResource(R.string.login_2fa_code)) },
                        if (recoveryCode) RecoveryCodeKeyboard else DigitCodeKeyboard)
                    TrazoButton(enabled = !busy && code.isNotBlank(), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), onClick = {
                        busy = true
                        scope.launch { try { handle(repo.verify(challenge!!, code)) } catch (e: Exception) { Diagnostics.report(e); message = str(R.string.login_2fa_failed) } finally { busy = false } }
                    }) { Text(stringResource(R.string.login_verify)) }
                    TrazoLink(onClick = { recoveryCode = !recoveryCode; code = "" }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(if (recoveryCode) R.string.login_use_app_code else R.string.login_use_recovery_code))
                    }
                } else {
                    if (register) TrazoField(name, { name = it }, Modifier.fillMaxWidth(), { Text(stringResource(R.string.login_name)) })
                    TrazoField(email, { email = it }, Modifier.fillMaxWidth().semantics { contentType = ContentType.EmailAddress }, { Text(stringResource(R.string.login_email)) }, KeyboardOptions(keyboardType = KeyboardType.Email))
                    TrazoPasswordField(password, { password = it }, stringResource(R.string.login_password), Modifier.fillMaxWidth(), isNewPassword = register)
                    if (register) PasswordRules(password)
                    if (register) TrazoField(referralCode, { referralCode = it.take(20) }, Modifier.fillMaxWidth(), { Text(stringResource(R.string.referral_code_field)) })
                    if (!register) TrazoLink(modifier = Modifier.heightIn(min = 48.dp).align(Alignment.End), onClick = {
                        // Never a dead link: without an address it says what to write.
                        if (email.isBlank()) message = str(R.string.login_need_email)
                        else scope.launch {
                            message = try { accountRequestText(context, repo.forgotPassword(email).code(), R.string.login_forgot_sent, R.string.login_forgot_failed) } catch (e: Exception) { Diagnostics.report(e); str(R.string.login_forgot_failed) }
                        }
                    }) { Text(stringResource(R.string.login_forgot)) }
                    // What went wrong is said next to the fields, above the button that was pressed.
                    message?.let { Text(it, color = TrazoPalette.WarningText, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
                    Spacer(Modifier.height(4.dp))
                    TrazoButton(
                        enabled = !busy && email.isNotBlank() && password.isNotBlank() &&
                            (!register || (name.trim().length >= 2 && isAcceptablePassword(password))),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        onClick = {
                            busy = true
                            scope.launch {
                                try { handle(if (register) repo.register(email, password, name, referralCode) else repo.login(email, password)) }
                                catch (e: Exception) { Diagnostics.report(e); message = str(R.string.login_connect_failed) } finally { busy = false }
                            }
                        }
                    ) { Text(stringResource(if (register) R.string.login_create_account else R.string.login_sign_in)) }
                    if (googleClientId.isNotBlank()) {
                        TrazoButton(enabled = !busy, secondary = true, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), onClick = {
                            busy = true
                            scope.launch {
                                try {
                                    when (val g = requestGoogleIdToken(context, googleClientId, BuildConfig.DEBUG, repo.googleNonce())) {
                                        is GoogleResult.Token -> handle(repo.google(g.idToken))
                                        else -> message = googleResultText(context, g)
                                    }
                                } catch (e: Exception) { Diagnostics.report(e); message = str(R.string.login_connect_failed) } finally { busy = false }
                            }
                        }) { Text(stringResource(R.string.login_google)) }
                    } else Text(stringResource(R.string.login_google_missing), style = MaterialTheme.typography.bodySmall)
                    TrazoLink(onClick = { register = !register; message = null }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text(stringResource(if (register) R.string.login_have_account else R.string.login_create_account))
                    }
                }
                // The other steps (new password, second factor) have no fields to sit by.
                if (challenge != null || actionType == "reset-password") message?.let { Spacer(Modifier.height(12.dp)); Text(it) }
                if (offerResend && challenge == null && actionType != "reset-password") {
                    TrazoButton(enabled = !busy && email.isNotBlank(), secondary = true, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), onClick = {
                        busy = true
                        scope.launch {
                            message = try { accountRequestText(context, repo.resendVerification(email).code(), R.string.login_resend_sent, R.string.login_resend_failed) } catch (e: Exception) { Diagnostics.report(e); str(R.string.login_resend_failed) } finally { busy = false }
                        }
                    }) { Text(stringResource(R.string.login_resend_button)) }
                    if (email.isBlank()) Text(stringResource(R.string.login_resend_need_email), style = MaterialTheme.typography.bodySmall)
                }
                // Readable before creating an account.
                com.trazo.android.ui.common.LegalLinks()
            }
        }
    }
}
