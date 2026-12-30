package com.trazo.android.ui.community

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trazo.android.BuildConfig
import com.trazo.android.R
import com.trazo.android.data.community.GroupInviteCodes
import com.trazo.android.data.referral.invitationMessage
import com.trazo.android.ui.common.*
import com.trazo.android.ui.plan.formatDate
import com.trazo.android.ui.theme.TrazoLink
import com.trazo.android.ui.theme.TrazoPalette

@Composable
fun InvitesScreen(viewModel: InvitesViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val created by viewModel.created.collectAsStateWithLifecycle()
    val context = LocalContext.current
    CommunityPage(stringResource(R.string.community_invites), onBack, state, viewModel::load) { invites ->
        Text(stringResource(R.string.community_invite_help), color = TrazoPalette.TextSecondary)
        created?.let { invite ->
            val message = stringResource(R.string.community_share_message)
            val shareTitle = stringResource(R.string.community_share_link)
            TrazoCard {
                Text(invite.code, fontFamily = FontFamily.Monospace, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 3.sp)
                WideButton(shareTitle, {
                    val text = invitationMessage(message, GroupInviteCodes.link(BuildConfig.APP_LINK_HOST, invite.code))
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                    context.startActivity(Intent.createChooser(send, shareTitle))
                }, secondary = false)
            }
        }
        WideButton(stringResource(R.string.community_new_invite), viewModel::create, secondary = created != null, enabled = !state.busy)

        if (invites.isEmpty()) Text(stringResource(R.string.community_no_invites), color = TrazoPalette.TextSecondary)
        invites.forEach { invite ->
            TrazoCard {
                Text(
                    stringResource(
                        when (invite.status) {
                            "active" -> R.string.community_invite_active
                            "used" -> R.string.community_invite_used
                            "revoked" -> R.string.community_invite_revoked
                            "declined" -> R.string.community_invite_declined
                            else -> R.string.community_invite_expired
                        }
                    ),
                    fontWeight = FontWeight.SemiBold
                )
                // A spent invitation has no date to run out: showing one reads as if the link still worked.
                if (invite.status == "active") Text(stringResource(R.string.community_expires, formatDate(invite.expiresAt.take(10))), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
                if (invite.status == "active") TrazoLink(onClick = { viewModel.revoke(invite) }, enabled = !state.busy, modifier = Modifier.heightIn(min = MinTouch)) {
                    Text(stringResource(R.string.community_revoke))
                }
            }
        }
    }
}
