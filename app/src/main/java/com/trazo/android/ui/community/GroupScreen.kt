package com.trazo.android.ui.community

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trazo.android.R
import com.trazo.android.data.community.*
import com.trazo.android.ui.common.*
import com.trazo.android.ui.theme.TrazoField
import com.trazo.android.ui.theme.TrazoLink
import com.trazo.android.ui.theme.TrazoPalette

private class Confirmation(val title: String, val text: String, val run: () -> Unit)

@Composable
fun GroupScreen(viewModel: GroupViewModel, onBack: () -> Unit, onInvites: () -> Unit, onChallenge: (String) -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val reported by viewModel.reported.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.load() }
    var confirmation by remember { mutableStateOf<Confirmation?>(null) }
    var memberMenu by remember { mutableStateOf<Member?>(null) }
    // Null: closed. A member or, with no member, the whole group.
    var reporting by remember { mutableStateOf<Pair<Boolean, Member?>>(false to null) }
    var editing by remember { mutableStateOf(false) }
    var newChallenge by remember { mutableStateOf(false) }

    confirmation?.let { c -> ConfirmDialog(c.title, c.text, c.run) { confirmation = null } }

    var tab by rememberSaveable { mutableStateOf(0) }
    var managing by rememberSaveable { mutableStateOf(false) }
    BackHandler(managing) { managing = false }
    val screen = state.data
    if (screen == null) {
        CommunityPage(stringResource(R.string.nav_community), onBack, state, viewModel::load) {}
        return
    }
    val group = screen.group
    val me = group.me
    val sharingCard: @Composable () -> Unit = {
        TrazoCard {
            SwitchRow(stringResource(R.string.community_share), me.sharing, enabled = !state.busy, help = stringResource(R.string.community_share_help)) { viewModel.setSharing(it) }
            val detail = me.detail
            if (me.sharing && detail != null) SwitchRow(stringResource(R.string.community_detail), detail, enabled = !state.busy, help = stringResource(R.string.community_detail_help)) { viewModel.setDetail(it) }
        }
    }
    Column(Modifier.fillMaxSize()) {
        TrazoTopBar(
            if (managing) stringResource(R.string.community_manage) else group.name,
            onBack = if (managing) ({ managing = false }) else onBack,
            actions = {
                if (!managing) IconButton(onClick = { managing = true }, modifier = Modifier.size(MinTouch)) {
                    Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.community_manage))
                }
            }
        )
        OfflineCopyNotice()
        if (!managing) TabRow(selectedTabIndex = tab, containerColor = TrazoPalette.Background, contentColor = TrazoPalette.Text) {
            listOf(R.string.xp_tab_overview, R.string.community_activity, R.string.community_members).forEachIndexed { index, label ->
                Tab(selected = tab == index, onClick = { tab = index }, text = { Text(stringResource(label), maxLines = 1) })
            }
        }
        Column(Modifier.padding(horizontal = 16.dp)) {
            state.error?.let { ActionError(it) }
            ActionError(state.actionError)
        }
        when {
            managing -> Page {
                sharingCard()
                SwitchRow(stringResource(R.string.community_mute), me.muted, enabled = !state.busy) { viewModel.setMuted(it) }
                WideButton(stringResource(R.string.community_edit), { editing = true })
                TrazoLink(onClick = { reporting = true to null }, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.community_report_group)) }
                val leaveTitle = stringResource(R.string.community_leave)
                val leaveText = stringResource(R.string.community_confirm_leave)
                DangerButton(leaveTitle, enabled = !state.busy) { confirmation = Confirmation(leaveTitle, leaveText) { viewModel.leave(onBack) } }
                if (me.isAdmin) {
                    val deleteTitle = stringResource(R.string.community_delete)
                    val deleteText = stringResource(R.string.community_confirm_delete)
                    DangerButton(deleteTitle, enabled = !state.busy) { confirmation = Confirmation(deleteTitle, deleteText) { viewModel.delete(onBack) } }
                }
                if (reported) TrazoCard {
                    Text(stringResource(R.string.community_reported))
                    TrazoLink(onClick = viewModel::reportShown, modifier = Modifier.heightIn(min = MinTouch)) { Text("OK") }
                }
            }
            tab == 0 -> Refreshable(viewModel::load) {
                Page {
                    group.description?.let { Text(it, color = TrazoPalette.TextSecondary) }
                    if (reported) TrazoCard {
                        Text(stringResource(R.string.community_reported))
                        TrazoLink(onClick = viewModel::reportShown, modifier = Modifier.heightIn(min = MinTouch)) { Text("OK") }
                    }
                    // Once sharing, the switches live in the group's management.
                    if (!me.sharing) sharingCard()
                    SectionTitle(stringResource(R.string.community_challenges))
                    if (group.challenges.isEmpty()) Text(stringResource(R.string.community_no_challenges), color = TrazoPalette.TextSecondary)
                    group.challenges.forEach { c -> ChallengeCard(c, showGroup = false) { onChallenge(c.id) } }
                    if (me.isAdmin && group.templates.isNotEmpty()) WideButton(stringResource(R.string.community_ch_new), { newChallenge = true })
                    if (me.isAdmin && group.templates.isEmpty() && group.members.size >= 2) Text(stringResource(R.string.community_ch_none_offered), color = TrazoPalette.TextSecondary)
                    if (me.isAdmin && group.members.size < 2) Text(stringResource(R.string.community_ch_need_members), color = TrazoPalette.TextSecondary)
                    SectionTitle(stringResource(R.string.community_activity))
                    if (screen.activity.isEmpty()) Text(stringResource(R.string.community_no_activity), color = TrazoPalette.TextSecondary)
                    screen.activity.take(RECENT_ROWS).forEach { a -> ActivityRow(a, showDate = true, busy = state.busy) { viewModel.kudos(a) } }
                    if (screen.activity.isNotEmpty()) WideButton(stringResource(R.string.workout_show_all), { tab = 1 })
                }
            }
            tab == 1 -> {
                val history by viewModel.history.collectAsStateWithLifecycle()
                LaunchedEffect(me.sharing, me.detail) { viewModel.loadHistory() }
                if (!history.unavailable) Refreshable(viewModel::refreshHistory) {
                    GroupHistory(history, group.members, state.busy, onMonth = { viewModel.loadHistory(it) }, onKudos = viewModel::kudos)
                } else Page {
                    screen.activity.forEach { a -> ActivityRow(a, showDate = true, busy = state.busy) { viewModel.kudos(a) } }
                    if (screen.nextCursor != null) TrazoLink(onClick = viewModel::loadMore, enabled = !state.busy, modifier = Modifier.heightIn(min = MinTouch)) {
                        Text(stringResource(R.string.community_more))
                    }
                }
            }
            else -> Page {
                SectionTitle(stringResource(R.string.community_members) + " · ${group.members.size}/${group.maxMembers}")
                if (me.isAdmin) WideButton(stringResource(R.string.community_invite), onInvites, secondary = false)
                group.members.forEach { member ->
                    val marks = listOfNotNull(
                        if (member.isMe) stringResource(R.string.community_you) else null,
                        if (member.role == ROLE_ADMIN) stringResource(R.string.community_admin) else null,
                        if (member.blocked) stringResource(R.string.community_blocked) else null
                    ).joinToString(" · ")
                    TrazoCard(onClick = if (member.isMe) null else ({ memberMenu = member })) {
                        Text(member.alias, fontWeight = FontWeight.SemiBold)
                        if (marks.isNotEmpty()) Text(marks, color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }

        memberMenu?.let { member ->
            val removeTitle = stringResource(R.string.community_remove)
            val removeText = stringResource(R.string.community_confirm_remove, member.alias)
            val adminTitle = stringResource(R.string.community_make_admin)
            val adminText = stringResource(R.string.community_confirm_admin, member.alias)
            val blockTitle = stringResource(R.string.community_block)
            val blockText = stringResource(R.string.community_confirm_block, member.alias)
            fun ask(next: Confirmation) { memberMenu = null; confirmation = next }
            AlertDialog(
                onDismissRequest = { memberMenu = null },
                title = { Text(member.alias) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (me.isAdmin) {
                            WideButton(adminTitle, { ask(Confirmation(adminTitle, adminText) { viewModel.makeAdmin(member) }) })
                            DangerButton(removeTitle) { ask(Confirmation(removeTitle, removeText) { viewModel.remove(member) }) }
                        }
                        WideButton(stringResource(R.string.community_report), { memberMenu = null; reporting = true to member })
                        if (!member.blocked) DangerButton(blockTitle) { ask(Confirmation(blockTitle, blockText) { viewModel.block(member) }) }
                    }
                },
                confirmButton = {},
                dismissButton = { TextButton(onClick = { memberMenu = null }) { Text(stringResource(R.string.cancel)) } }
            )
        }
        if (reporting.first) ReportDialog(reporting.second?.alias ?: group.name, onDismiss = { reporting = false to null }) { reason ->
            viewModel.report(reporting.second, reason)
            reporting = false to null
        }
        if (editing) EditDialog(group, onDismiss = { editing = false }, onSave = { alias, name, description ->
            editing = false
            if (alias != me.alias) viewModel.rename(alias)
            else if (me.isAdmin && (name != group.name || description != group.description.orEmpty())) viewModel.update(name, description)
        })
        if (newChallenge) NewChallengeDialog(group, onDismiss = { newChallenge = false }) { kind, target ->
            newChallenge = false
            viewModel.createChallenge(kind, target)
        }
}

private const val RECENT_ROWS = 5

@Composable
private fun Page(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp), content = content
    )
}

@Composable
private fun reasonText(reason: String): String = stringResource(
    when (reason) {
        "offensive_name" -> R.string.community_reason_name
        "harassment" -> R.string.community_reason_harassment
        "spam" -> R.string.community_reason_spam
        "impersonation" -> R.string.community_reason_impersonation
        else -> R.string.community_reason_other
    }
)

@Composable
private fun ReportDialog(subject: String, onDismiss: () -> Unit, onReason: (String) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.community_report) + ": " + subject) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { REPORT_REASONS.forEach { r -> WideButton(reasonText(r), { onReason(r) }) } } },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

/** The own alias and, for the administrator, the group's name and description. One thing is saved at a time: the alias first. */
@Composable
private fun EditDialog(group: GroupDetail, onDismiss: () -> Unit, onSave: (String, String, String) -> Unit) {
    var alias by remember { mutableStateOf(group.me.alias) }
    var name by remember { mutableStateOf(group.name) }
    var description by remember { mutableStateOf(group.description.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.community_edit)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TrazoField(alias, { alias = it.take(24) }, Modifier.fillMaxWidth(), { Text(stringResource(R.string.community_alias)) })
                if (group.me.isAdmin) {
                    TrazoField(name, { name = it.take(30) }, Modifier.fillMaxWidth(), { Text(stringResource(R.string.community_group_name)) })
                    TrazoField(description, { description = it.take(140) }, Modifier.fillMaxWidth(), { Text(stringResource(R.string.community_description)) }, singleLine = false)
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(alias.trim(), name.trim(), description.trim()) }) { Text(stringResource(R.string.community_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
private fun NewChallengeDialog(group: GroupDetail, onDismiss: () -> Unit, onStart: (String, Int) -> Unit) {
    var kind by remember { mutableStateOf(group.templates.first().kind) }
    val targets = group.templates.firstOrNull { it.kind == kind }?.targets.orEmpty()
    var target by remember(kind) { mutableStateOf(targets.firstOrNull() ?: 0) }
    // What a member can add at most to a team challenge, as the server says in the challenges it already runs.
    val cap = group.challenges.firstOrNull()?.memberCapDays?.takeIf { it > 0 } ?: MEMBER_CAP_DAYS
    val titles = group.templates.associate { it.kind to challengeTitle(it.kind) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.community_ch_new)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DropdownSelect(group.templates.map { it.kind }, kind, { titles[it].orEmpty() }, { kind = it })
                Text(stringResource(R.string.community_ch_target))
                DropdownSelect(targets.map { it.toString() }, target.toString(), { it }, { target = it.toInt() })
                Text(challengeDescription(kind, target, cap), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = { onStart(kind, target) }, enabled = target > 0) { Text(stringResource(R.string.community_ch_start)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

private const val MEMBER_CAP_DAYS = 16
