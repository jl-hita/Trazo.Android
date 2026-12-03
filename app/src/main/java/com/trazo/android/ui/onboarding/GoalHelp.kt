package com.trazo.android.ui.onboarding

import com.trazo.android.R

/** What each goal of the API changes in the plan the engine builds. A goal the app does not know has no explanation. */
object GoalHelp {
    fun textFor(goal: String): Int? = when (goal) {
        "Hypertrophy" -> R.string.onb_goal_help_hypertrophy
        "Strength" -> R.string.onb_goal_help_strength
        "GeneralFitness" -> R.string.onb_goal_help_general
        else -> null
    }
}
