package com.trazo.android.ui.community

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trazo.android.R
import com.trazo.android.ui.common.*
import com.trazo.android.ui.theme.TrazoLink
import com.trazo.android.ui.theme.TrazoPalette

@Composable
fun ChallengeScreen(viewModel: ChallengeViewModel, isAdmin: Boolean, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var confirming by remember { mutableStateOf(false) }
    val title = stringResource(R.string.community_ch_delete)
    if (confirming) ConfirmDialog(title, stringResource(R.string.community_confirm_ch_delete), { viewModel.delete(onBack) }) { confirming = false }
    CommunityPage(challengeTitle(state.data?.kind), onBack, state, viewModel::load) { c ->
        ChallengeCard(c, showGroup = true, onClick = null)
        Text(challengeDescription(c.kind, c.target, c.memberCapDays))
        if (c.participants.isNotEmpty()) Text(stringResource(R.string.community_ch_participants, c.participants.joinToString(", ")))
        if (c.sharing) Text(stringResource(R.string.community_ch_my_days, c.myDays))
        else Notice(stringResource(R.string.community_ch_not_sharing))
        Text(stringResource(R.string.community_ch_rest), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
        if (isAdmin) WideButton(title, { confirming = true }, enabled = !state.busy)
    }
}

/** What is shared and with whom, the notices and the people blocked. */
@Composable
fun CommunitySettingsScreen(viewModel: CommunitySettingsViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    CommunityPage(stringResource(R.string.community_privacy), onBack, state, viewModel::load) { s ->
        Text(stringResource(R.string.community_share_help), color = TrazoPalette.TextSecondary)
        s.groups.forEach { g -> SwitchRow(stringResource(R.string.community_share_with, g.name), g.sharing, enabled = !state.busy) { viewModel.setSharing(g.id, it) } }

        SectionTitle(stringResource(R.string.community_notifications))
        SwitchRow(stringResource(R.string.community_notify_kudos), s.notifyKudos, enabled = !state.busy) { viewModel.notifications(it, s.notifyMembers, s.notifyChallenges) }
        SwitchRow(stringResource(R.string.community_notify_members), s.notifyMembers, enabled = !state.busy) { viewModel.notifications(s.notifyKudos, it, s.notifyChallenges) }
        SwitchRow(stringResource(R.string.community_notify_challenges), s.notifyChallenges, enabled = !state.busy) { viewModel.notifications(s.notifyKudos, s.notifyMembers, it) }

        if (s.blocks.isNotEmpty()) {
            SectionTitle(stringResource(R.string.community_blocks))
            s.blocks.forEach { block ->
                TrazoCard {
                    Text(block.label)
                    TrazoLink(onClick = { viewModel.unblock(block) }, enabled = !state.busy, modifier = Modifier.heightIn(min = MinTouch)) {
                        Text(stringResource(R.string.community_unblock))
                    }
                }
            }
        }
    }
}
