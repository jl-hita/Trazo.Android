package com.trazo.android

import com.trazo.android.ui.theme.TrazoLightColors
import com.trazo.android.ui.theme.TrazoDarkColors
import com.trazo.android.data.local.ThemeChoice
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.core.view.WindowCompat
import androidx.compose.ui.graphics.toArgb
import androidx.compose.runtime.SideEffect
import androidx.compose.foundation.isSystemInDarkTheme
import android.graphics.drawable.ColorDrawable
import android.content.res.Configuration
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.trazo.android.push.PushKinds
import com.trazo.android.ui.nav.AppRoot
import com.trazo.android.ui.theme.TrazoTheme

class MainActivity : ComponentActivity() {
    private var actionUri by mutableStateOf<Uri?>(null)
    private var pushKind by mutableStateOf<String?>(null)

    override fun attachBaseContext(newBase: android.content.Context) {
        val choice = com.trazo.android.data.local.SharedPreferencesLanguageStore(newBase).choice()
        super.attachBaseContext(com.trazo.android.data.local.AppLocale.wrap(newBase, choice))
        // Android puts the locale of the device back when it creates the activity: dates, labels and API calls read the default.
        com.trazo.android.data.local.AppLocale.apply(choice)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyLanguage()
        actionUri = trustedLink(intent)
        keepInvitation(intent)
        pushKind = pushKindOf(intent)
        // Only when the link is first opened: a rebuilt activity still carries the same intent.
        if (savedInstanceState == null && keepGroupInvitation(intent)) pushKind = PushKinds.GROUP_INVITE
        val theme = (application as TrazoApp).container.theme
        // Before the first frame, so a light choice does not keep the dark window of the manifest while the screen is built.
        paintWindow(ThemeChoice.isDark(theme.choice.value, systemIsDark()))
        setContent {
            val choice by theme.choice.collectAsStateWithLifecycle()
            val dark = ThemeChoice.isDark(choice, isSystemInDarkTheme())
            SideEffect { paintWindow(dark) }
            TrazoTheme(dark) {
                val uri = actionUri
                val path = uri?.path.orEmpty()
                AppRoot(
                    actionType = when { path.endsWith("verify-email") -> "verify-email"; path.endsWith("reset-password") -> "reset-password"; else -> null },
                    actionToken = uri?.getQueryParameter("token"),
                    pushKind = pushKind,
                    onPushHandled = { pushKind = null }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        applyLanguage()
    }

    private fun applyLanguage() = com.trazo.android.data.local.AppLocale.apply(com.trazo.android.data.local.SharedPreferencesLanguageStore(this).choice())

    private fun systemIsDark() =
        resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    /** What Compose does not draw: the window behind the screens and the icons of the system bars. */
    private fun paintWindow(dark: Boolean) {
        val colors = if (dark) TrazoDarkColors else TrazoLightColors
        window.setBackgroundDrawable(ColorDrawable(colors.Background.toArgb()))
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        actionUri = trustedLink(intent)
        keepInvitation(intent)
        pushKind = if (keepGroupInvitation(intent)) PushKinds.GROUP_INVITE else pushKindOf(intent)
    }

    /** An invitation link (https://host/invite/CODE): the code waits for the registration. Only the first one is kept; the server decides if it counts. */
    private fun keepInvitation(intent: Intent?) {
        val code = com.trazo.android.data.referral.ReferralCodes.fromLink(trustedLink(intent)) ?: return
        (application as TrazoApp).container.pendingReferral.save(code, com.trazo.android.data.referral.ReferralSource.LINK)
    }

    /** A group invitation link (https://host/invite/group/CODE): kept until the person accepts or declines it. */
    private fun keepGroupInvitation(intent: Intent?): Boolean {
        val code = com.trazo.android.data.community.GroupInviteCodes.fromPath(trustedLink(intent)?.pathSegments) ?: return false
        (application as TrazoApp).container.pendingGroupInvite.save(code)
        return true
    }

    /** The kind of a tapped push notification (set by [com.trazo.android.push.PushNotifier]); empty when the app was opened another way. */
    private fun pushKindOf(intent: Intent?): String? =
        intent?.getStringExtra(PushKinds.EXTRA_KIND)?.takeIf { it.isNotBlank() && it.length <= 40 }

    /** Only https links to the site of this build carry an account action; anything else an app sends is ignored. */
    private fun trustedLink(intent: Intent?): Uri? =
        intent?.data?.takeIf { it.scheme == "https" && it.host.equals(BuildConfig.APP_LINK_HOST, ignoreCase = true) }
}
