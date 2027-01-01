package com.trazo.android.ui.common

import androidx.compose.runtime.*
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.Job
import com.trazo.android.diagnostics.launchGuarded
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.RepeatMode
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.trazo.android.R
import com.trazo.android.data.net.ApiError
import com.trazo.android.data.net.ErrorKind
import com.trazo.android.ui.theme.Eyebrow
import com.trazo.android.ui.theme.TrazoButton
import com.trazo.android.ui.theme.TrazoPalette

/** Minimum touch target recommended by Android accessibility guidelines. */
val MinTouch = 48.dp

@Composable
fun apiErrorText(error: ApiError): String = when {
    error.code == "no_active_plan" -> stringResource(R.string.err_no_active_plan)
    error.code == "active_plan_exists" -> stringResource(R.string.err_active_plan_exists)
    error.code == "plan_generation_failed" -> stringResource(R.string.err_plan_generation_failed)
    error.code == "session_out_of_window" -> stringResource(R.string.err_session_out_of_window)
    // The server says why, in the language of the app.
    error.code == "log_not_undoable" -> error.serverMessage ?: stringResource(R.string.err_conflict)
    error.code == "session_already_logged" -> stringResource(R.string.err_session_already_logged)
    error.code == "purchase_already_linked" -> stringResource(R.string.err_purchase_already_linked)
    error.code == "purchase_account_mismatch" -> stringResource(R.string.err_purchase_account_mismatch)
    else -> when (error.kind) {
        ErrorKind.Network -> stringResource(R.string.err_network)
        // A server-side failure quotes the incident reference, so what the person reports can be matched with the ticket and the logs.
        ErrorKind.Server -> error.reference?.let { stringResource(R.string.err_server_reference, stringResource(R.string.err_server), it) } ?: stringResource(R.string.err_server)
        ErrorKind.Unauthorized -> stringResource(R.string.err_unauthorized)
        ErrorKind.SubscriptionRequired -> stringResource(R.string.err_subscription)
        ErrorKind.NotFound -> stringResource(R.string.err_not_found)
        ErrorKind.Conflict -> stringResource(R.string.err_conflict)
        // Plan validation messages are written in Spanish by the server; show the first one when there is one.
        ErrorKind.Validation -> error.fields.values.firstOrNull()?.firstOrNull() ?: error.serverMessage ?: stringResource(R.string.err_validation)
        ErrorKind.Unknown -> stringResource(R.string.err_unknown)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrazoTopBar(title: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    if (onBack == null) return
    TopAppBar(
        title = { Text(title) },
        navigationIcon = {
            if (onBack != null) IconButton(onClick = onBack, modifier = Modifier.size(MinTouch)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
            }
        },
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = TrazoPalette.Background, titleContentColor = TrazoPalette.Text,
            navigationIconContentColor = TrazoPalette.Text, actionIconContentColor = TrazoPalette.Text
        )
    )
}

/** The shape of what is coming, while it comes: cards and lines instead of a spinner in an empty screen. */
@Composable
fun LoadingBox(modifier: Modifier = Modifier, label: String = stringResource(R.string.loading)) {
    val pulse by rememberInfiniteTransition(label = "loading").animateFloat(
        initialValue = 0.45f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "loading"
    )
    Column(
        modifier.fillMaxSize().padding(16.dp).semantics { contentDescription = label }.graphicsLayer { alpha = pulse },
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        repeat(3) {
            TrazoCard {
                listOf(0.55f, 0.9f, 0.75f).forEach { width ->
                    Box(Modifier.padding(vertical = 5.dp).fillMaxWidth(width).height(12.dp).background(TrazoPalette.Border, RoundedCornerShape(6.dp)))
                }
            }
        }
    }
}

/** True while a screen is showing the last saved copy because the server cannot be reached. */
val LocalOfflineCopy = staticCompositionLocalOf<StateFlow<Boolean>> { MutableStateFlow(false) }

@Composable
fun OfflineCopyNotice(modifier: Modifier = Modifier) {
    val offline by LocalOfflineCopy.current.collectAsStateWithLifecycle()
    if (offline) Box(modifier.padding(horizontal = 16.dp, vertical = 8.dp)) { Notice(stringResource(R.string.offline_copy)) }
}

/** Pull down to ask again. The indicator stays until the answer (or the failure) is in. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Refreshable(onRefresh: () -> Job, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    var refreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    PullToRefreshBox(
        isRefreshing = refreshing, modifier = modifier,
        onRefresh = {
            refreshing = true
            scope.launchGuarded(onFailure = { refreshing = false }) { onRefresh().join(); refreshing = false }
        }
    ) { content() }
}

@Composable
fun ErrorBox(error: ApiError, onRetry: (() -> Unit)?, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(apiErrorText(error), color = TrazoPalette.Error, textAlign = TextAlign.Center)
            if (onRetry != null) TrazoButton(onClick = onRetry, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.retry)) }
        }
    }
}

@Composable
fun EmptyBox(text: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(text, color = TrazoPalette.TextSecondary, textAlign = TextAlign.Center)
    }
}

@Composable
fun InlineError(error: ApiError, modifier: Modifier = Modifier) {
    Text(apiErrorText(error), color = TrazoPalette.Error, modifier = modifier, style = MaterialTheme.typography.bodyMedium)
}

@Composable
fun Notice(text: String, modifier: Modifier = Modifier) {
    Surface(
        modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp), color = TrazoPalette.WarningBackground,
        border = BorderStroke(1.dp, TrazoPalette.WarningBorder)
    ) { Text(text, color = TrazoPalette.WarningText, modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall) }
}

@Composable
fun TrazoCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val colors = CardDefaults.cardColors(containerColor = TrazoPalette.Card, contentColor = TrazoPalette.Text)
    // On the dark ground the tone of the card is enough; on the light one a hairline keeps white apart from off-white.
    val border = if (TrazoPalette.isDark) null else BorderStroke(1.dp, TrazoPalette.Border)
    val shape = RoundedCornerShape(18.dp)
    if (onClick != null) {
        Card(onClick = onClick, modifier = modifier.fillMaxWidth(), shape = shape, colors = colors, border = border) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp), content = content)
        }
    } else {
        Card(modifier = modifier.fillMaxWidth(), shape = shape, colors = colors, border = border) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp), content = content)
        }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.padding(top = 16.dp, bottom = 4.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium)

/** The seven weekdays on a single row (equal widths, short names), starting on the first day of the week of the device locale. */
@Composable
fun DayPicker(days: List<String>, selected: Set<String>, onToggle: (String) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Labels.inWeekOrder(days).forEach { day ->
            val on = day in selected
            Surface(
                selected = on, onClick = { onToggle(day) },
                modifier = Modifier.weight(1f).heightIn(min = MinTouch),
                shape = RoundedCornerShape(8.dp),
                color = if (on) TrazoPalette.PrimaryButton else TrazoPalette.Card,
                contentColor = if (on) TrazoPalette.OnPrimary else TrazoPalette.Text,
                border = BorderStroke(1.dp, if (on) TrazoPalette.PrimaryButton else TrazoPalette.Border)
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(Labels.dayShort(day), maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

/**
 * One choice among a few options with long labels, as a dropdown: it takes one row whatever the labels are, where chips would wrap and leave one alone.
 * Same look as the other dropdowns of the app (language, muscle priority).
 */
@Composable
fun DropdownSelect(
    options: List<String>, selected: String, label: (String) -> String, onSelect: (String) -> Unit, modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier.fillMaxWidth()) {
        OutlinedButton(
            onClick = { expanded = true }, modifier = Modifier.fillMaxWidth().heightIn(min = MinTouch),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = TrazoPalette.Text)
        ) {
            Text(label(selected), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(label(option)) }, onClick = { expanded = false; onSelect(option) })
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChipGroup(
    options: List<String>, selected: Set<String>, label: (String) -> String, onToggle: (String) -> Unit, modifier: Modifier = Modifier
) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            FilterChip(
                selected = option in selected, onClick = { onToggle(option) }, label = { Text(label(option)) },
                modifier = Modifier.heightIn(min = MinTouch), border = null, shape = MaterialTheme.shapes.medium,
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = TrazoPalette.SecondaryButton, selectedContainerColor = TrazoPalette.PrimaryButton, selectedLabelColor = TrazoPalette.OnPrimary
                )
            )
        }
    }
}
