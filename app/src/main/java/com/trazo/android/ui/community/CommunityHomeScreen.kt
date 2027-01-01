package com.trazo.android.ui.community

import androidx.compose.foundation.layout.Column
import com.trazo.android.ui.common.LegalLinks
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trazo.android.R
import com.trazo.android.data.community.CommunityOverview
import com.trazo.android.data.community.GlobalView
import com.trazo.android.ui.common.*
import com.trazo.android.ui.theme.TrazoButton
import com.trazo.android.ui.theme.TrazoLink
import com.trazo.android.ui.theme.TrazoPalette

@Composable
fun CommunityHomeScreen(
    viewModel: CommunityHomeViewModel,
    onGroup: (String) -> Unit,
    onChallenge: (String, String) -> Unit,
    onCreate: () -> Unit,
    onJoin: () -> Unit,
    onSettings: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val pending by viewModel.pendingInvite.collectAsStateWithLifecycle()
    val global by viewModel.global.collectAsStateWithLifecycle()
    // Membership and activity change on other phones: asked again every time the tab is shown.
    LaunchedEffect(Unit) { viewModel.reload() }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        val data = state.data
        when {
            data == null && state.loading -> LoadingBox()
            data == null -> LoadFailure(state.error) { viewModel.reload() }
            !data.enabled -> EmptyBox(stringResource(R.string.community_unavailable))
            data.suspended -> EmptyBox(stringResource(R.string.community_suspended))
            !data.accepted -> Welcome(state, viewModel::acceptRules)
            else -> {
                OfflineCopyNotice()
                Refreshable(viewModel::reload) { Home(data, state, global, pending != null, viewModel, onGroup, onChallenge, onCreate, onJoin, onSettings) }
            }
        }
    }
}

/** What Community is, what is shared and the rules, before anything is shown or shared. */
@Composable
private fun Welcome(state: Loaded<CommunityOverview>, onAccept: () -> Unit) {
    var age by remember { mutableStateOf(false) }
    var rules by remember { mutableStateOf(false) }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text(stringResource(R.string.nav_community), style = MaterialTheme.typography.headlineMedium) }
        item { Text(stringResource(R.string.community_intro)) }
        item {
            TrazoCard {
                Text(stringResource(R.string.community_share_help))
                androidx.compose.material3.HorizontalDivider(Modifier.padding(vertical = 8.dp), color = com.trazo.android.ui.theme.TrazoPalette.Border)
                Text(stringResource(R.string.community_rules))
            }
        }
        // The documents these rules belong to, readable before accepting.
        item { Column { LegalLinks() } }
        item { CheckRow(stringResource(R.string.community_age), age) { age = it } }
        item { CheckRow(stringResource(R.string.community_accept_rules), rules) { rules = it } }
        item { ActionError(state.actionError) }
        item { WideButton(stringResource(R.string.community_enter), onAccept, secondary = false, enabled = age && rules && !state.busy) }
    }
}

@Composable
private fun Home(
    data: CommunityOverview, state: Loaded<CommunityOverview>, global: GlobalView?, hasInvite: Boolean, viewModel: CommunityHomeViewModel,
    onGroup: (String) -> Unit, onChallenge: (String, String) -> Unit, onCreate: () -> Unit, onJoin: () -> Unit, onSettings: () -> Unit
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text(stringResource(R.string.nav_community), style = MaterialTheme.typography.headlineMedium) }
        if (state.error != null) item {
            ActionError(state.error)
            TrazoLink(onClick = viewModel::reload, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.retry)) }
        }
        if (state.actionError != null) item { ActionError(state.actionError) }
        if (hasInvite) item {
            TrazoCard {
                Text(stringResource(R.string.community_pending_invite), fontWeight = FontWeight.SemiBold)
                TrazoButton(onClick = onJoin, modifier = Modifier.padding(top = 8.dp).heightIn(min = MinTouch)) { Text(stringResource(R.string.community_view_invite)) }
            }
        }
        if (data.groups.isEmpty()) item { TrazoCard { Text(stringResource(R.string.community_intro)) } }

        item { SectionTitle(stringResource(R.string.community_my_groups)) }
        if (data.groups.isEmpty()) item { Text(stringResource(R.string.community_no_groups), color = TrazoPalette.TextSecondary) }
        items(data.groups, key = { "g-" + it.id }) { group ->
            TrazoCard(onClick = { onGroup(group.id) }) {
                Text(group.name, fontWeight = FontWeight.SemiBold)
                group.description?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                Text(stringResource(R.string.community_member_count, group.memberCount), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (data.groups.size < data.maxGroups) WideButton(stringResource(R.string.community_create_group), onCreate, secondary = data.groups.isNotEmpty())
                WideButton(stringResource(R.string.community_join_code), onJoin)
            }
        }

        if (global != null && global.challenges.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.community_global_title)) }
            items(global.challenges, key = { "gc-" + it.id }) { c ->
                GlobalChallengeCard(c, state.busy, onJoin = { viewModel.joinGlobal(c.id) }, onLeave = { viewModel.leaveGlobal(c.id) })
            }
        }
        if (global != null && global.badges.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.community_global_badges)) }
            item { BadgeShelf(global.badges) }
        }

        if (data.groups.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.community_contribution_title)) }
            item {
                TrazoCard {
                    Text(stringResource(R.string.community_contribution_days, data.contribution.daysThisMonth))
                    Text(stringResource(R.string.community_contribution_challenges, data.contribution.activeChallenges))
                }
            }
            item { SectionTitle(stringResource(R.string.community_challenges)) }
            if (data.challenges.isEmpty()) item { Text(stringResource(R.string.community_no_challenges), color = TrazoPalette.TextSecondary) }
            items(data.challenges, key = { "c-" + it.id }) { c -> ChallengeCard(c, showGroup = true) { onChallenge(c.groupId, c.id) } }

            item { SectionTitle(stringResource(R.string.community_activity)) }
            if (data.activity.isEmpty()) item { Text(stringResource(R.string.community_no_activity), color = TrazoPalette.TextSecondary) }
            items(data.activity, key = { "a-" + it.groupId + it.id }) { a -> ActivityCard(a, showGroup = true, busy = state.busy) { viewModel.kudos(a) } }
        }
        item { TrazoLink(onClick = onSettings, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.community_privacy)) } }
    }
}
