package com.trazo.android.ui.billing

import androidx.compose.foundation.background
import androidx.compose.ui.platform.LocalDensity
import com.trazo.android.ui.theme.TrazoStroke
import com.trazo.android.ui.journal.HeroCard
import com.trazo.android.ui.journal.HeroColors
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trazo.android.R
import com.trazo.android.ui.account.PaywallViewModel
import com.trazo.android.ui.common.*
import com.trazo.android.ui.theme.TrazoButton
import com.trazo.android.ui.theme.TrazoLink
import com.trazo.android.ui.theme.TrazoPalette

/** How often the price is charged, from the ISO 8601 period Google Play gives; a period with no sentence only says it renews. */
internal fun priceText(billingPeriod: String): Int = when (billingPeriod) {
    "P1W" -> R.string.paywall_price_week
    "P1M" -> R.string.paywall_price_month
    "P3M" -> R.string.paywall_price_quarter
    "P6M" -> R.string.paywall_price_half_year
    "P1Y" -> R.string.paywall_price_year
    else -> R.string.paywall_price
}

/**
 * Premium offer. It is opened on demand (from the account, a locked plan or a Premium-only feature); nothing forces the user
 * to see it, since manual plans are free.
 */
@Composable
fun PaywallScreen(viewModel: PaywallViewModel, onClose: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val activity = LocalActivity.current
    // The price and the button stay in reach; with very large text they would take the screen, so they go with the rest.
    val pinned = LocalDensity.current.fontScale <= 1.3f
    val buy: @Composable () -> Unit = {
        when {
            state.loading -> CircularProgressIndicator(color = TrazoPalette.Link)
            state.offer != null -> {
                val offer = state.offer!!
                Text(offer.title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                Text(stringResource(priceText(offer.billingPeriod), offer.formattedPrice), textAlign = TextAlign.Center)
                if (offer.hasFreeTrial) Text(stringResource(R.string.paywall_trial), color = TrazoPalette.Ok, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                else Text(stringResource(R.string.paywall_cancel), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
            }
            state.unavailable -> Notice(stringResource(R.string.paywall_unavailable))
        }
        if (state.pending) Notice(stringResource(R.string.paywall_pending))
        if (state.failed) Notice(stringResource(R.string.paywall_failed))
        state.error?.let { InlineError(it) }
        TrazoButton(
            onClick = { activity?.let(viewModel::buy) },
            enabled = state.offer != null && !state.purchasing && activity != null,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = MinTouch)
        ) { Text(stringResource(R.string.paywall_subscribe)) }
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(R.string.paywall_title), style = MaterialTheme.typography.headlineLarge, textAlign = TextAlign.Center)
            TrazoStroke(Modifier.padding(top = 4.dp), width = 120.dp)
            Spacer(Modifier.height(16.dp))
            AdjustmentPicture()
            // An example, and said to be one: it is not this person's data.
            Text(stringResource(R.string.paywall_example), Modifier.padding(top = 8.dp, bottom = 16.dp), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
            TrazoCard {
                Text(stringResource(R.string.paywall_premium_title), style = MaterialTheme.typography.titleMedium, color = TrazoPalette.Accent)
                listOf(R.string.paywall_premium_plans, R.string.paywall_premium_adapt, R.string.paywall_premium_loads).forEach { Text("\u2022 " + stringResource(it)) }
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.paywall_free_title), style = MaterialTheme.typography.titleSmall)
                listOf(R.string.paywall_free_manual, R.string.paywall_free_log).forEach { Text("\u2022 " + stringResource(it), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall) }
            }
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.paywall_text), color = TrazoPalette.Muted, style = MaterialTheme.typography.bodySmall)
            if (!pinned) { Spacer(Modifier.height(16.dp)); buy() }
            TrazoLink(onClick = viewModel::restore, enabled = !state.purchasing, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.paywall_restore)) }
            TrazoLink(onClick = onClose, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.paywall_close)) }
            LegalLinks()
        }
        if (pinned) Column(
            Modifier.fillMaxWidth().background(TrazoPalette.Sidebar).padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) { buy() }
    }
}

/** A load moving up, as the example in words below says. Decoration: a screen reader gets the words. */
@Composable
private fun AdjustmentPicture() {
    HeroCard(Modifier.clearAndSetSemantics {}, stroke = false) {
        Text(Labels.decimal(60.0, maxDecimals = 1) + " kg \u00d7 10", style = MaterialTheme.typography.headlineSmall, color = HeroColors.Soft)
        Text("RIR 3", style = MaterialTheme.typography.labelMedium, color = HeroColors.Soft)
        Text("\u2193", style = MaterialTheme.typography.titleLarge, color = TrazoPalette.Accent)
        Text(Labels.decimal(62.5, maxDecimals = 1) + " kg", style = MaterialTheme.typography.displayMedium, color = TrazoPalette.Accent)
    }
}
