package com.trazo.android.ui.catalog

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.trazo.android.data.repo.ExerciseRepository
import com.trazo.android.R
import com.trazo.android.data.model.ExerciseListItem
import com.trazo.android.ui.common.*
import com.trazo.android.ui.theme.TrazoField
import com.trazo.android.ui.theme.TrazoLink
import com.trazo.android.ui.theme.TrazoPalette

@Composable
fun CatalogScreen(viewModel: CatalogViewModel, onOpen: (String) -> Unit, onBack: (() -> Unit)? = null) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var showFilters by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    // Load the next page when the user gets close to the end of the list.
    val nearEnd by remember { derivedStateOf { listState.layoutInfo.let { (it.visibleItemsInfo.lastOrNull()?.index ?: 0) >= it.totalItemsCount - 4 } } }
    LaunchedEffect(nearEnd, state.items.size) { if (nearEnd) viewModel.loadMore() }

    Column(Modifier.fillMaxSize()) {
        TrazoTopBar(stringResource(R.string.catalog_title), onBack = onBack)
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            TrazoField(state.filters.query, viewModel::setQuery, Modifier.weight(1f), { Text(stringResource(R.string.catalog_search)) })
            TextButton(onClick = { showFilters = !showFilters }, modifier = Modifier.heightIn(min = MinTouch)) {
                Text(stringResource(R.string.catalog_filters) + if (state.filters.active) " •" else "")
            }
        }
        if (showFilters) FiltersPanel(state.filters, viewModel)
        when {
            state.loading -> LoadingBox()
            state.error != null && state.items.isEmpty() -> ErrorBox(state.error!!, viewModel::retry)
            state.items.isEmpty() -> EmptyBox(stringResource(R.string.catalog_empty))
            else -> LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item { Text(stringResource(R.string.catalog_count, state.totalCount), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall) }
                items(state.items, key = { it.id }) { ExerciseRow(it) { onOpen(it.id) } }
                if (state.loadingMore) item { LoadingBox(Modifier.height(80.dp)) }
                state.error?.let { err -> item { InlineError(err); TrazoLink(onClick = viewModel::loadMore) { Text(stringResource(R.string.retry)) } } }
            }
        }
    }
}

@Composable
private fun FiltersPanel(filters: com.trazo.android.data.repo.ExerciseFilters, vm: CatalogViewModel) {
    Column(Modifier.fillMaxWidth().heightIn(max = 320.dp).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionTitle(stringResource(R.string.catalog_pattern))
        ChipGroup(Labels.movementPatterns, setOfNotNull(filters.movementPattern), Labels::pattern, onToggle = { v -> vm.setFilters { it.copy(movementPattern = if (it.movementPattern == v) null else v) } })
        SectionTitle(stringResource(R.string.catalog_difficulty))
        ChipGroup(Labels.experienceLevels, setOfNotNull(filters.experience), Labels::experience, onToggle = { v -> vm.setFilters { it.copy(experience = if (it.experience == v) null else v) } })
        SectionTitle(stringResource(R.string.catalog_equipment))
        ChipGroup(Labels.commonEquipment, setOfNotNull(filters.equipment), Labels::equipment, onToggle = { v -> vm.setFilters { it.copy(equipment = if (it.equipment == v) null else v) } })
        SectionTitle(stringResource(R.string.catalog_muscle))
        ChipGroup(Labels.muscleGroups, setOfNotNull(filters.muscle), Labels::muscle, onToggle = { v -> vm.setFilters { it.copy(muscle = if (it.muscle == v) null else v) } })
        if (filters.active) TrazoLink(onClick = vm::clearFilters, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.catalog_clear_filters)) }
    }
}

@Composable
private fun ExerciseRow(item: ExerciseListItem, onClick: () -> Unit) {
    TrazoCard(onClick = onClick) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            ExerciseThumb(exerciseImageUrl(item.id), Labels.itemName(item), 64.dp)
            Column(Modifier.weight(1f)) {
                Text(Labels.itemName(item), style = MaterialTheme.typography.titleMedium)
                Text(Labels.pattern(item.movementPattern) + " · " + Labels.muscles(item.primaryMuscles), color = TrazoPalette.TextSecondary, style = MaterialTheme.typography.bodySmall)
                Text(
                    item.requiredEquipment.takeIf { it.isNotEmpty() }?.joinToString(", ") { Labels.equipment(it) } ?: stringResource(R.string.exercise_no_equipment),
                    color = TrazoPalette.Muted, style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
fun ExerciseDetailScreen(viewModel: ExerciseDetailViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        TrazoTopBar(state.detail?.let { it.localizedName ?: Labels.localName(it.nameEs, it.nameEn) } ?: stringResource(R.string.catalog_title), onBack)
        ExerciseDetailBody(state, viewModel::load, Modifier.weight(1f))
    }
}

/** The explanation of an exercise (photos, steps, tips) over the screen that asked for it: the workout, the session or the swap picker. */
@Composable
fun ExerciseInfoDialog(exerciseId: String, exercises: ExerciseRepository, onDismiss: () -> Unit) {
    val viewModel: ExerciseDetailViewModel = viewModel(key = "info-$exerciseId", factory = viewModelFactory { initializer { ExerciseDetailViewModel(exercises, exerciseId) } })
    val state by viewModel.state.collectAsStateWithLifecycle()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(state.detail?.let { it.localizedName ?: Labels.localName(it.nameEs, it.nameEn) } ?: stringResource(R.string.catalog_title)) },
        text = { ExerciseDetailBody(state, viewModel::load, Modifier.heightIn(max = 460.dp)) },
        confirmButton = { TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = MinTouch)) { Text(stringResource(R.string.close)) } }
    )
}

@Composable
private fun ExerciseDetailBody(state: ExerciseDetailState, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val d = state.detail
    when {
        state.loading -> LoadingBox(modifier)
        d == null -> ErrorBox(state.error ?: com.trazo.android.data.net.ApiError(com.trazo.android.data.net.ErrorKind.Unknown), onRetry)
        else -> Column(modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val displayName = d.localizedName ?: Labels.localName(d.nameEs, d.nameEn)
            Text(displayName, style = MaterialTheme.typography.headlineSmall)
            val alternateName = when (d.localizedNameLanguage) {
                "en" -> d.nameEs
                "es" -> d.nameEn
                else -> Labels.otherName(d.nameEs, d.nameEn)
            }
            alternateName?.takeIf { it.isNotBlank() && it != displayName }?.let { Text(it, color = TrazoPalette.Muted) }
            ExerciseGallery(state.imageUrls, displayName, state.attribution)
            (d.localizedDescription ?: d.descriptionEs)?.takeIf { it.isNotBlank() }?.let { Text(it) }
            SectionTitle(stringResource(R.string.exercise_primary))
            Text(Labels.muscles(d.primaryMuscles))
            if (d.secondaryMuscles.isNotEmpty()) {
                SectionTitle(stringResource(R.string.exercise_secondary))
                Text(Labels.muscles(d.secondaryMuscles))
            }
            SectionTitle(stringResource(R.string.exercise_equipment))
            Text(d.requiredEquipment.takeIf { it.isNotEmpty() }?.joinToString(", ") { Labels.equipment(it) } ?: stringResource(R.string.exercise_no_equipment))
            SectionTitle(stringResource(R.string.exercise_level))
            Text(Labels.difficulty(d.difficulty) + " · " + Labels.pattern(d.movementPattern))
            com.trazo.android.ui.plan.LoadModeTag(com.trazo.android.data.model.LoadMode.of(d.loadMode))
            val instructions = d.localizedInstructions ?: d.instructionsEs
            if (instructions.isNotEmpty()) {
                SectionTitle(stringResource(R.string.exercise_instructions))
                instructions.forEachIndexed { i, step -> Text("${i + 1}. $step") }
            }
            val tips = d.localizedTips ?: d.tipsEs
            if (tips.isNotEmpty()) {
                SectionTitle(stringResource(R.string.exercise_tips))
                tips.forEach { Text("• $it") }
            }
        }
    }
}
