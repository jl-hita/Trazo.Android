package com.trazo.android.ui.community

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trazo.android.R
import com.trazo.android.data.community.GroupInviteCodes
import com.trazo.android.ui.common.*
import com.trazo.android.ui.theme.TrazoField

@Composable
private fun Form(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize()) {
        TrazoTopBar(title, onBack = onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp), content = content
        )
    }
}

@Composable
fun CreateGroupScreen(viewModel: CreateGroupViewModel, onBack: () -> Unit, onCreated: (String) -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var name by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var alias by rememberSaveable { mutableStateOf("") }
    // Off until the person turns it on.
    var share by rememberSaveable { mutableStateOf(false) }
    Form(stringResource(R.string.community_create_group), onBack) {
        TrazoField(name, { name = it.take(30) }, Modifier.fillMaxWidth(), { Text(stringResource(R.string.community_group_name)) })
        TrazoField(description, { description = it.take(140) }, Modifier.fillMaxWidth(), { Text(stringResource(R.string.community_description)) }, singleLine = false)
        TrazoField(alias, { alias = it.take(24) }, Modifier.fillMaxWidth(), { Text(stringResource(R.string.community_alias)) })
        SwitchRow(stringResource(R.string.community_share), share, help = stringResource(R.string.community_share_help)) { share = it }
        ActionError(state.actionError)
        WideButton(
            stringResource(R.string.community_create), { viewModel.create(name, description, alias, share, onCreated) },
            secondary = false, enabled = !state.busy && name.trim().length >= 3 && alias.trim().length >= 2
        )
    }
}

/** An invitation: only the group's name and size are shown before it is accepted. */
@Composable
fun JoinGroupScreen(viewModel: JoinGroupViewModel, onBack: () -> Unit, onJoined: (String) -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var alias by rememberSaveable { mutableStateOf("") }
    var share by rememberSaveable { mutableStateOf(false) }
    Form(stringResource(R.string.community_join_code), onBack) {
        val preview = state.preview
        if (preview == null) {
            TrazoField(state.code, viewModel::setCode, Modifier.fillMaxWidth(), { Text(stringResource(R.string.community_code)) })
            ActionError(state.error)
            WideButton(stringResource(R.string.community_view_invite), viewModel::check, secondary = false, enabled = !state.busy && GroupInviteCodes.normalize(state.code) != null)
        } else {
            TrazoCard {
                Text(preview.groupName, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.community_preview_members, preview.memberCount, preview.maxMembers))
            }
            TrazoField(alias, { alias = it.take(24) }, Modifier.fillMaxWidth(), { Text(stringResource(R.string.community_alias)) })
            SwitchRow(stringResource(R.string.community_share), share, help = stringResource(R.string.community_share_help)) { share = it }
            ActionError(state.error)
            WideButton(stringResource(R.string.community_accept), { viewModel.join(alias, share, onJoined) }, secondary = false, enabled = !state.busy && alias.trim().length >= 2)
            WideButton(stringResource(R.string.community_decline), { viewModel.decline(onBack) }, enabled = !state.busy)
        }
    }
}
