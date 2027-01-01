package com.trazo.android.ui.journal

import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import com.trazo.android.ui.common.isolate
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trazo.android.R
import com.trazo.android.ui.common.MinTouch
import com.trazo.android.ui.common.OfflineCopyNotice
import com.trazo.android.ui.common.TrazoCard
import com.trazo.android.ui.plan.formatDate
import com.trazo.android.ui.theme.TrazoLink
import com.trazo.android.ui.theme.TrazoPalette

/** The Progress destination: the summary it already had, the journal, the analysis of any period and the sporting profile. */
@Composable
fun ProgressHub(overview: @Composable () -> Unit, journal: @Composable () -> Unit, analysis: @Composable () -> Unit, profile: @Composable () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val titles = listOf(R.string.xp_tab_overview, R.string.xp_tab_journal, R.string.xp_tab_analysis, R.string.xp_tab_profile)
    Column(Modifier.fillMaxSize()) {
        TabRow(tab, containerColor = TrazoPalette.Background, contentColor = TrazoPalette.Link) {
            titles.forEachIndexed { index, title ->
                Tab(
                    selected = tab == index, onClick = { tab = index }, selectedContentColor = TrazoPalette.Text,
                    unselectedContentColor = TrazoPalette.TextSecondary, text = { com.trazo.android.ui.nav.TabLabel(stringResource(title)) }
                )
            }
        }
        OfflineCopyNotice()
        Box(Modifier.weight(1f)) {
            when (tab) {
                0 -> overview()
                1 -> journal()
                2 -> analysis()
                else -> profile()
            }
        }
    }
}

/** The week on the home screen, once there is something to look back on. */
@Composable
fun WeekRecap(viewModel: RecapViewModel, version: Any?, onOpen: (String) -> Unit) {
    LaunchedEffect(version) { viewModel.load() }
    val stats = viewModel.state.collectAsStateWithLifecycle().value ?: return
    if (stats.firstWorkout == null) return
    val now = stats.current
    TrazoCard {
        Text(stringResource(R.string.xp_home_week), color = TrazoPalette.Eyebrow, style = MaterialTheme.typography.labelMedium)
        // With large text the figures that do not fit go to a second line instead of touching.
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf(
                R.string.xp_stat_workouts to whole(now.workouts), R.string.xp_stat_sets to whole(now.sets),
                R.string.xp_stat_volume to isolate("${whole(now.volumeKg)} kg"), R.string.xp_stat_records to whole(now.records)
            ).forEach { (label, value) ->
                Column(Modifier.padding(end = 8.dp)) {
                    Text(value, style = MaterialTheme.typography.titleLarge)
                    Text(stringResource(label), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        stats.records.firstOrNull()?.let {
            Text(isolate(it.name) + " · " + isolate(formatDate(it.date)), color = TrazoPalette.Ok, style = MaterialTheme.typography.bodySmall)
        }
        TrazoLink(onClick = { onOpen("progress") }, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.xp_home_open)) }
    }
}
