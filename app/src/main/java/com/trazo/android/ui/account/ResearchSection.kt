package com.trazo.android.ui.account

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import com.trazo.android.R
import com.trazo.android.data.net.ApiError
import com.trazo.android.data.net.ApiResult
import com.trazo.android.data.repo.ResearchPrompt
import com.trazo.android.diagnostics.launchGuarded
import com.trazo.android.ui.common.*
import com.trazo.android.ui.theme.TrazoLink
import com.trazo.android.ui.theme.TrazoPalette
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll

/** The research consent: a switch that stays disabled until the server has said how it is. */
@Composable
fun ResearchSection(research: ResearchPrompt) {
    var consent by remember { mutableStateOf<Boolean?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<ApiError?>(null) }
    var asking by remember { mutableStateOf(false) }
    var full by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        scope.launchGuarded(R.string.feature_account) {
            when (val result = research.read()) {
                is ApiResult.Success -> consent = result.value
                is ApiResult.Failure -> error = result.error
            }
        }
    }

    fun change(wanted: Boolean) {
        busy = true
        error = null
        scope.launchGuarded(R.string.feature_account, onFailure = { busy = false }) {
            when (val result = research.change(wanted)) {
                is ApiResult.Success -> consent = wanted
                is ApiResult.Failure -> error = result.error
            }
            busy = false
        }
    }

    Row(
        Modifier.fillMaxWidth().heightIn(min = MinTouch)
            .toggleable(consent == true, enabled = consent != null && !busy, role = Role.Switch, onValueChange = { if (it) asking = true else change(false) }),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.weight(1f)) { SectionTitle(stringResource(R.string.research_title)) }
        Switch(checked = consent == true, onCheckedChange = null, enabled = consent != null && !busy)
    }
    Text(stringResource(if (full) R.string.research_text else R.string.research_summary), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
    if (!full) TrazoLink(onClick = { full = true }, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.research_read_all)) }
    // Turning it on shows the whole text first: nobody consents to a summary.
    if (asking) AlertDialog(
        onDismissRequest = { asking = false },
        title = { Text(stringResource(R.string.research_title)) },
        text = { Text(stringResource(R.string.research_text), Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = { TextButton(onClick = { asking = false; change(true) }) { Text(stringResource(R.string.research_accept)) } },
        dismissButton = { TextButton(onClick = { asking = false }) { Text(stringResource(R.string.cancel)) } }
    )
    error?.let { InlineError(it) }
}

/**
 * The research question, offered once on the plan screen after the plan can be seen. It waits there: nothing is interrupted and
 * nothing is assumed. The whole text is read before agreeing.
 */
@Composable
fun ResearchCard(research: ResearchPrompt) {
    var due by remember { mutableStateOf(false) }
    var reading by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { due = research.shouldAsk() }
    if (!due) return
    TrazoCard {
        Text(stringResource(R.string.research_title), style = MaterialTheme.typography.titleSmall)
        Text(stringResource(R.string.research_summary), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
        Row {
            TrazoLink(onClick = { reading = true }, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.research_read_all)) }
            Spacer(Modifier.weight(1f))
            TrazoLink(onClick = { research.decline(); due = false }, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.health_decline)) }
        }
    }
    if (reading) AlertDialog(
        onDismissRequest = { reading = false },
        title = { Text(stringResource(R.string.research_title)) },
        text = { Text(stringResource(R.string.research_prompt), Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = { TextButton(onClick = { research.accept(); reading = false; due = false }) { Text(stringResource(R.string.research_accept)) } },
        dismissButton = { TextButton(onClick = { research.decline(); reading = false; due = false }) { Text(stringResource(R.string.health_decline)) } }
    )
}
