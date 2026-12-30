package com.trazo.android.ui.plan

import com.trazo.android.R
import com.trazo.android.data.model.PriorityLiftOptions

/**
 * The lifts a person can say they want to get stronger at. The server owns the rules (which families, how many, for which goals) and
 * tells them in its options; this keeps what the screen offers and what the request sends in agreement with that. Nothing here is a
 * default: a person who chooses none gets the plan without specific work, and a server that does not say anything is not asked.
 */
object PriorityLifts {
    const val NOT_APPLIED = "NotApplied"
    const val VARIATION = "Variation"

    /** The lift people mean by a family; a family the app does not know is shown with its movement-pattern name. */
    fun label(family: String): Int? = when (family) {
        "Squat" -> R.string.lift_squat
        "Hinge" -> R.string.lift_deadlift
        "HorizontalPush" -> R.string.lift_bench
        "VerticalPush" -> R.string.lift_ohp
        else -> null
    }

    /** Whether the section is shown: the server offers it, the goal accepts it, and the plan is not a ready-made program. */
    fun offered(goal: String, options: PriorityLiftOptions?, program: Boolean): Boolean =
        !program && options != null && goal in options.goals

    /** Whether the choice is open: always for strength; for the rest, once asked for or when something is already chosen. */
    fun expanded(goal: String, chosen: List<String>, opened: Boolean): Boolean = goal == "Strength" || opened || chosen.isNotEmpty()

    /** The list after tapping [family]: tapping a chosen one removes it, and a family beyond the maximum changes nothing. */
    fun toggle(chosen: List<String>, family: String, options: PriorityLiftOptions?): List<String> = when {
        options == null || family !in options.families -> chosen
        family in chosen -> chosen - family
        chosen.size < options.maximum -> chosen + family
        else -> chosen
    }

    /** What is sent: only what the server offers, only for a goal that accepts it, and null when nothing is chosen. */
    fun forRequest(goal: String, chosen: List<String>, options: PriorityLiftOptions?, program: Boolean): List<String>? =
        chosen.filter { options != null && it in options.families }.distinct().take(options?.maximum ?: 0)
            .takeIf { offered(goal, options, program) && it.isNotEmpty() }
}
