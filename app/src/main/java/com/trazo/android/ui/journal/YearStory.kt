package com.trazo.android.ui.journal

import com.trazo.android.ui.common.isolate
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.trazo.android.R
import com.trazo.android.data.model.PeriodStats
import com.trazo.android.ui.common.MinTouch
import com.trazo.android.ui.plan.formatDate
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.launch

/** The drawing of a page. Every one shows the same numbers the page says in words. */
private sealed interface Art {
    data object Badge : Art
    /** One small hexagon per training day. */
    data class Days(val count: Int) : Art
    data class Bars(val values: List<Double>, val highlight: Int) : Art
    data class Ranking(val rows: List<Pair<String, Int>>) : Art
    data class Versus(val before: Double, val now: Double) : Art
    data class Summary(val rows: List<Pair<String, String>>) : Art
}

private data class StoryPage(
    val eyebrow: String, val number: Double?, val text: String, val art: Art,
    val color: Color, val format: (Double) -> String = { whole(it) }
)

private val Blue = Color(0xFF2B5585)
private val Teal = Color(0xFF1F6B66)
private val Indigo = Color(0xFF48418F)
private val Plum = Color(0xFF713B63)
private val Amber = Color(0xFF7C5522)
private val Slate = Color(0xFF35506B)
private val Night = Color(0xFF0D1119)

/** The year told one figure at a time. Only what was recorded: a page without data is not there. */
@Composable
internal fun YearStory(stats: PeriodStats, onShare: () -> Unit, onClose: () -> Unit) {
    val now = stats.current
    val year = stats.from.take(4)
    val favourite = stats.exercises.firstOrNull()
    val workoutsName = stringResource(R.string.xp_stat_workouts)
    val daysName = stringResource(R.string.xp_stat_days)
    val setsName = stringResource(R.string.xp_stat_sets)
    val volumeName = stringResource(R.string.xp_stat_volume)
    val recordsName = stringResource(R.string.xp_stat_records)
    val perBucket = stats.buckets.map { it.workouts.toDouble() }
    val busiestIndex = stats.buckets.indexOfFirst { it.start == stats.busiestMonth }
    val pages = listOfNotNull(
        StoryPage(stringResource(R.string.xp_story_title, year), now.workouts.toDouble(), workoutsName, Art.Badge, Blue),
        StoryPage(daysName, now.trainingDays.toDouble(), "${whole(now.sets)} · $setsName", Art.Days(now.trainingDays), Teal),
        now.volumeKg.takeIf { it > 0 }?.let {
            StoryPage(
                volumeName, it, stringResource(R.string.xp_volume_note),
                Art.Bars(stats.buckets.runningFold(0.0) { total, b -> total + b.volumeKg }.drop(1), stats.buckets.lastIndex),
                Indigo, { value -> isolate("${whole(value)} kg") }
            )
        },
        favourite?.let { first ->
            StoryPage(
                stringResource(R.string.xp_top_exercises), first.workouts.toDouble(), first.name,
                stats.exercises.take(4).takeIf { it.size > 1 }?.let { top -> Art.Ranking(top.map { it.name to it.workouts }) } ?: Art.Badge, Plum
            )
        },
        stats.busiestMonth?.let { monthOf(it) }?.let { month ->
            StoryPage(
                stringResource(R.string.xp_story_busiest), perBucket.getOrNull(busiestIndex), monthName(month),
                Art.Bars(perBucket, busiestIndex), Slate
            )
        },
        now.records.takeIf { it > 0 }?.let { count ->
            StoryPage(recordsName, count.toDouble(), stats.records.firstOrNull()?.name.orEmpty(), Art.Badge, Amber)
        },
        stats.previous?.let { before ->
            val from = stats.previousFrom ?: return@let null
            val to = stats.previousTo ?: return@let null
            StoryPage(
                stringResource(R.string.xp_compared_with, formatDate(from) + " – " + formatDate(to)),
                (now.workouts - before.workouts).toDouble(), workoutsName,
                Art.Versus(before.workouts.toDouble(), now.workouts.toDouble()), Teal,
                { value -> delta(value, 0.0) }
            )
        },
        StoryPage(
            stringResource(R.string.xp_story_title, year), null, "",
            Art.Summary(
                listOfNotNull(
                    workoutsName to whole(now.workouts), daysName to whole(now.trainingDays), setsName to whole(now.sets),
                    now.volumeKg.takeIf { it > 0 }?.let { volumeName to isolate("${whole(it)} kg") },
                    now.records.takeIf { it > 0 }?.let { recordsName to whole(it) }
                )
            ),
            Blue
        )
    )
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val color = pages[pager.currentPage].color
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(color, Night)))) {
            Canvas(Modifier.fillMaxSize()) { brandStrokes(90.dp.toPx(), 260.dp.toPx(), 0.12f, 110.dp.toPx()) }
            Column(Modifier.safeDrawingPadding().padding(horizontal = 24.dp, vertical = 16.dp)) {
                Segments(pages.size, pager.currentPage)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("${pager.currentPage + 1} / ${pages.size}", color = HeroColors.Soft)
                    TextButton(onClick = onClose, modifier = Modifier.heightIn(min = MinTouch)) {
                        Text(stringResource(R.string.xp_close), color = HeroColors.Text)
                    }
                }
                HorizontalPager(pager, Modifier.weight(1f)) { index -> Page(pages[index], active = index == pager.currentPage) }
                val last = pager.currentPage == pages.lastIndex
                Button(
                    onClick = { if (last) onShare() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } },
                    colors = ButtonDefaults.buttonColors(containerColor = HeroColors.Text, contentColor = Night),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                ) { Text(stringResource(if (last) R.string.xp_share else R.string.xp_story_next), fontWeight = FontWeight.Bold) }
            }
        }
    }
}

/** Where the story is: one segment per page, filled up to the current one. */
@Composable
private fun Segments(count: Int, current: Int) {
    Row(Modifier.fillMaxWidth().clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(count) { i ->
            Canvas(Modifier.weight(1f).height(4.dp)) {
                drawRoundRect(if (i <= current) HeroColors.Text else HeroColors.Text.copy(alpha = 0.25f), cornerRadius = CornerRadius(size.height / 2))
            }
        }
    }
}

@Composable
private fun Page(page: StoryPage, active: Boolean) {
    val progress = entrance(active, 1100)
    val shown = if (active) progress else 1f
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            page.eyebrow, color = HeroColors.Soft, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() }
        )
        page.number?.let { number ->
            val final = page.format(number)
            val size = when {
                final.length <= 3 -> 112.sp
                final.length <= 6 -> 76.sp
                else -> 52.sp
            }
            // The number counts up; a screen reader is only told where it ends.
            Text(
                page.format((number * shown).roundToInt().toDouble()), fontSize = size, lineHeight = size, fontWeight = FontWeight.Black,
                color = HeroColors.Text, textAlign = TextAlign.Center, modifier = Modifier.clearAndSetSemantics { contentDescription = final }
            )
        }
        if (page.text.isNotEmpty()) Text(
            page.text, color = HeroColors.Text, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.graphicsLayer { alpha = shown; translationY = (1f - shown) * 24.dp.toPx() }
        )
        Artwork(page.art, shown)
    }
}

@Composable
private fun Artwork(art: Art, shown: Float) {
    when (art) {
        Art.Badge -> Canvas(Modifier.size(150.dp).graphicsLayer { scaleX = 0.6f + 0.4f * shown; scaleY = 0.6f + 0.4f * shown; rotationZ = (1f - shown) * -60f }) {
            val radius = size.minDimension / 2 - 4.dp.toPx()
            val center = Offset(size.width / 2, size.height / 2)
            listOf(1f to 0.18f, 0.72f to 0.28f, 0.44f to 0.9f).forEach { (scale, alpha) ->
                drawPath(hexagonPath(center, radius * scale), HeroColors.Text.copy(alpha = alpha))
            }
            drawPath(hexagonPath(center, radius), HeroColors.Text.copy(alpha = 0.7f), style = Stroke(2.dp.toPx()))
        }
        is Art.Days -> Canvas(Modifier.fillMaxWidth().height(170.dp)) { days(art.count, shown) }
        is Art.Bars -> Canvas(Modifier.fillMaxWidth().height(160.dp)) {
            if (art.values.isEmpty()) return@Canvas
            val top = art.values.max().coerceAtLeast(1.0)
            val slot = size.width / art.values.size
            art.values.forEachIndexed { i, v ->
                val height = ((v / top) * size.height * shown).toFloat().coerceAtLeast(3.dp.toPx())
                drawRoundRect(
                    if (i == art.highlight) HeroColors.Good else HeroColors.Text.copy(alpha = 0.45f),
                    Offset(slot * i + slot * 0.15f, size.height - height), Size(slot * 0.7f, height), CornerRadius(4.dp.toPx())
                )
            }
        }
        is Art.Ranking -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val top = art.rows.maxOf { it.second }.coerceAtLeast(1)
            art.rows.forEachIndexed { i, (name, count) ->
                Column {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(name, color = HeroColors.Text, modifier = Modifier.weight(1f))
                        Text(whole(count), color = HeroColors.Soft)
                    }
                    Canvas(Modifier.fillMaxWidth().height(8.dp)) {
                        drawRoundRect(HeroColors.Text.copy(alpha = 0.18f), cornerRadius = CornerRadius(size.height / 2))
                        drawRoundRect(
                            if (i == 0) HeroColors.Good else HeroColors.Accent,
                            size = Size(size.width * count / top * shown, size.height), cornerRadius = CornerRadius(size.height / 2)
                        )
                    }
                }
            }
        }
        is Art.Versus -> Row(Modifier.fillMaxWidth().height(170.dp), horizontalArrangement = Arrangement.spacedBy(32.dp, Alignment.CenterHorizontally)) {
            val top = maxOf(art.before, art.now).coerceAtLeast(1.0)
            listOf(art.before to HeroColors.Text.copy(alpha = 0.4f), art.now to HeroColors.Good).forEach { (value, color) ->
                Column(Modifier.width(72.dp).fillMaxHeight(), verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(whole(value), color = HeroColors.Text, style = MaterialTheme.typography.titleLarge)
                    Box(Modifier.fillMaxWidth().height((120 * (value / top) * shown).toFloat().coerceAtLeast(4f).dp).background(color))
                }
            }
        }
        is Art.Summary -> Column(
            Modifier.fillMaxWidth().graphicsLayer { alpha = shown; translationY = (1f - shown) * 32.dp.toPx() },
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            art.rows.forEach { (label, value) ->
                Row(
                    Modifier.fillMaxWidth().background(HeroColors.Text.copy(alpha = 0.12f), androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(label, color = HeroColors.Soft, modifier = Modifier.weight(1f))
                    Text(value, color = HeroColors.Text, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

/** A honeycomb with one cell per training day, filling in as the number counts up. */
private fun DrawScope.days(count: Int, shown: Float) {
    if (count <= 0) return
    val columns = ceil(sqrt(count * size.width / size.height.toDouble())).toInt().coerceIn(1, 24)
    val rows = ceil(count / columns.toDouble()).toInt()
    val cell = minOf(size.width / columns, size.height / rows, 34.dp.toPx())
    val left = (size.width - cell * columns) / 2
    val top = (size.height - cell * rows) / 2
    repeat((count * shown).roundToInt()) { i ->
        val center = Offset(left + cell * (i % columns + 0.5f), top + cell * (i / columns + 0.5f))
        drawPath(hexagonPath(center, cell * 0.46f), HeroColors.Text.copy(alpha = 0.85f))
    }
}
