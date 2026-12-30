package com.trazo.android.ui.plan

import com.trazo.android.data.model.SplitSupport

/** Which week splits the wizard can offer for the days (or sessions per cycle) chosen, as the server declares them. */
object SplitChoices {
    const val AUTOMATIC = "Automatic"

    /**
     * Whether a split fits. "Automatic" always does, and so does anything when the server declares nothing about it or no days
     * are chosen yet: only a declared mismatch rules a split out.
     */
    fun fits(split: String, support: List<SplitSupport>?, sequence: Boolean, count: Int): Boolean {
        if (split == AUTOMATIC || count == 0) return true
        val declared = support?.firstOrNull { it.split == split } ?: return true
        return count in if (sequence) declared.sequenceSessions else declared.calendarDays
    }

    fun offered(splits: List<String>, support: List<SplitSupport>?, sequence: Boolean, count: Int): List<String> =
        (listOf(AUTOMATIC) + splits).distinct().filter { fits(it, support, sequence, count) }

    /** A split chosen before the days changed and that no longer fits counts as "Automatic". */
    fun effective(chosen: String, support: List<SplitSupport>?, sequence: Boolean, count: Int): String =
        if (fits(chosen, support, sequence, count)) chosen else AUTOMATIC
}
