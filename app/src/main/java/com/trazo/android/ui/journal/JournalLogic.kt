package com.trazo.android.ui.journal

import com.trazo.android.data.model.JournalTotals
import com.trazo.android.data.net.ApiError
import com.trazo.android.data.net.ErrorKind
import com.trazo.android.ui.common.Labels
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** A server that does not have the route yet answers 404: said as such, without an error nor a retry. */
internal fun ApiError.isMissingRoute() = kind == ErrorKind.NotFound

/**
 * The month as rows of seven cells, starting on the first day of the week of the device's region; null cells are days
 * of the neighbouring months.
 */
fun monthGrid(month: YearMonth, firstDay: DayOfWeek): List<List<LocalDate?>> {
    val lead = (month.atDay(1).dayOfWeek.value - firstDay.value + 7) % 7
    val cells = List<LocalDate?>(lead) { null } + (1..month.lengthOfMonth()).map { month.atDay(it) }
    return cells.chunked(7).map { row -> row + List(7 - row.size) { null } }
}

/** A whole number with the separators of the language: volumes run into the hundreds of thousands. */
internal fun whole(value: Double): String =
    NumberFormat.getIntegerInstance(Locale.getDefault()).format(Math.round(value))

internal fun whole(value: Int): String = whole(value.toDouble())

private fun grouped(value: Double): String =
    NumberFormat.getNumberInstance(Locale.getDefault()).apply { maximumFractionDigits = 1 }.format(value)

/** "+3", "−2" or "=": how a figure moved against the earlier period. */
fun delta(now: Double, before: Double): String {
    val difference = now - before
    return when {
        Math.abs(difference) < 0.05 -> "="
        difference > 0 -> "+" + grouped(difference)
        else -> "−" + grouped(-difference)
    }
}

/** "60 kg × 8", or "× 8" for work without load. */
fun topSet(totals: JournalTotals): String =
    if (totals.topWeightKg > 0) "${Labels.decimal(totals.topWeightKg)} kg × ${totals.repsAtTop}" else "× ${totals.repsAtTop}"

internal fun monthName(month: YearMonth, locale: Locale = Locale.getDefault()): String =
    month.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale)).replaceFirstChar { it.uppercase(locale) }

internal fun monthOf(isoDate: String): YearMonth? = runCatching { YearMonth.from(LocalDate.parse(isoDate)) }.getOrNull()
