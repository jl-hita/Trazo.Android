package com.trazo.android.ui.community

import kotlinx.coroutines.Job
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.trazo.android.R
import com.trazo.android.data.net.ApiError
import com.trazo.android.data.net.ErrorKind
import com.trazo.android.ui.common.*
import com.trazo.android.ui.theme.TrazoButton
import com.trazo.android.ui.theme.TrazoPalette

/** Three people: the tab of Community. Drawn here so the app needs no larger icon library. */
val GroupIcon: ImageVector by lazy {
    ImageVector.Builder("Group", 24.dp, 24.dp, 24f, 24f).addPath(
        PathParser().parsePathString(
            "M16,11c1.66,0 2.99,-1.34 2.99,-3S17.66,5 16,5s-3,1.34 -3,3 1.34,3 3,3zM8,11c1.66,0 2.99,-1.34 2.99,-3S9.66,5 8,5 5,6.34 5,8s1.34,3 3,3z" +
                "M8,13c-2.33,0 -7,1.17 -7,3.5V19h14v-2.5c0,-2.33 -4.67,-3.5 -7,-3.5zM16,13c-0.29,0 -0.62,0.02 -0.97,0.05 1.16,0.84 1.97,1.97 1.97,3.45V19h6v-2.5c0,-2.33 -4.67,-3.5 -7,-3.5z"
        ).toNodes(), fill = SolidColor(Color.Black)
    ).build()
}

/** The server's codes in the app's language; anything else is told like everywhere in the app. */
@Composable
fun communityErrorText(error: ApiError): String = when (error.code) {
    "community_invite_invalid" -> stringResource(R.string.community_err_invite)
    "community_group_full" -> stringResource(R.string.community_err_full)
    "community_group_limit" -> stringResource(R.string.community_err_group_limit)
    "community_already_member" -> stringResource(R.string.community_err_member)
    "community_invalid_name", "community_invalid_alias", "community_invalid_description" -> stringResource(R.string.community_err_text)
    "community_challenge_exists", "community_challenge_limit", "community_invalid_challenge" -> stringResource(R.string.community_err_challenge)
    "community_invite_limit" -> stringResource(R.string.community_err_invites)
    "community_not_found", "community_activity_not_found" -> stringResource(R.string.community_err_gone)
    "community_suspended" -> stringResource(R.string.community_suspended)
    "community_disabled" -> stringResource(R.string.community_unavailable)
    else -> apiErrorText(error)
}

/** A server without Community yet answers 404 without a code. */
val ApiError.meansNoCommunity: Boolean get() = code == "community_disabled" || (kind == ErrorKind.NotFound && code == null)

@Composable
fun ActionError(error: ApiError?) {
    if (error != null) Text(communityErrorText(error), color = TrazoPalette.Error, style = MaterialTheme.typography.bodyMedium)
}

/** A screen with a back arrow, scrolling content and the loading and error states. */
@Composable
fun <T> CommunityPage(title: String, onBack: () -> Unit, state: Loaded<T>, onRetry: () -> Unit, onRefresh: (() -> Job)? = null, content: @Composable ColumnScope.(T) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        TrazoTopBar(title, onBack = onBack)
        val data = state.data
        when {
            data != null -> {
                OfflineCopyNotice()
                val body: @Composable () -> Unit = {
                    Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        state.error?.let { ActionError(it) }
                        ActionError(state.actionError)
                        content(data)
                    }
                }
                if (onRefresh != null) Refreshable(onRefresh) { body() } else body()
            }
            state.loading -> LoadingBox()
            else -> LoadFailure(state.error, onRetry)
        }
    }
}

@Composable
fun LoadFailure(error: ApiError?, onRetry: () -> Unit) {
    when {
        error?.meansNoCommunity == true -> EmptyBox(stringResource(R.string.community_unavailable))
        error?.code == "community_not_found" -> EmptyBox(stringResource(R.string.community_err_gone))
        else -> ErrorBox(error ?: ApiError(ErrorKind.Unknown), onRetry)
    }
}

/** A labelled switch whose whole row is the touch target. */
@Composable
fun SwitchRow(label: String, checked: Boolean, enabled: Boolean = true, help: String? = null, onChange: (Boolean) -> Unit) {
    Column {
        Row(
            Modifier.fillMaxWidth().heightIn(min = MinTouch).toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(label, Modifier.weight(1f))
            Switch(checked = checked, onCheckedChange = null, enabled = enabled)
        }
        help?.let { Text(it, color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
fun CheckRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = MinTouch).toggleable(checked, role = Role.Checkbox, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Text(label, Modifier.weight(1f))
    }
}

@Composable
fun WideButton(text: String, onClick: () -> Unit, secondary: Boolean = true, enabled: Boolean = true) {
    TrazoButton(onClick = onClick, secondary = secondary, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = MinTouch)) { Text(text) }
}

/** An action that takes something away: it does not look like the others. */
@Composable
fun DangerButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = MinTouch),
        border = androidx.compose.foundation.BorderStroke(1.dp, TrazoPalette.Error),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = TrazoPalette.Error)
    ) { Text(text) }
}

/** Asked before anything that removes or cannot be undone. */
@Composable
fun ConfirmDialog(title: String, text: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = { onDismiss(); onConfirm() }) { Text(title) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}
