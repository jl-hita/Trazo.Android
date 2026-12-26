package com.trazo.android.ui.workout

import androidx.annotation.StringRes
import com.trazo.android.R
import com.trazo.android.data.model.AlternativeView

/**
 * What the swap popup says about how an alternative keeps the purpose of the exercise it replaces, from the `suitability` the server derived.
 * Four categories, kept apart: never a number, never an order and never a claim the catalog did not make. A dimension the server marks
 * "notCompared" is only named as not compared, never as kept or lost; and nothing here says two exercises build muscle equally well.
 */
data class SuitabilityPresentation(
    @StringRes val label: Int,
    /** One line of what the category means, or null when the label says enough. */
    @StringRes val hint: Int?,
    /** The primary muscles the alternative still works directly, when the server says they are kept. */
    val keepsMuscles: List<String>,
    val keepsFunctions: Boolean,
    val patternDiffers: Boolean,
    val lessLoadable: Boolean,
    /** The dimensions the catalog could not compare, among the ones the app knows how to name. */
    @StringRes val notCompared: List<Int>
) {
    companion object {
        /** Null when the server sent no usable suitability (an older server, an uncomparable pair or a category this app does not know): the caller keeps the earlier presentation. */
        fun of(alt: AlternativeView): SuitabilityPresentation? {
            val s = alt.suitability ?: return null
            val (label, hint) = when (s.category) {
                "matches" -> R.string.suit_matches to R.string.suit_hint_matches
                "close" -> R.string.suit_close to null
                "partial" -> R.string.suit_partial to R.string.suit_hint_partial
                "different" -> R.string.suit_different to R.string.suit_hint_different
                else -> return null
            }
            val dims = s.dimensions.orEmpty().filter { it.dimension != null }.associateBy { it.dimension }
            fun state(name: String) = dims[name]?.state
            return SuitabilityPresentation(
                label, hint,
                keepsMuscles = if (state("primaryMuscles") == "kept") alt.primaryMuscles else emptyList(),
                keepsFunctions = state("directFunctions") == "kept",
                patternDiffers = state("movementPattern") == "differs",
                lessLoadable = state("loadCapacity") == "lower" || (state("loadCapacity") == null && alt.lessLoadable),
                notCompared = listOf(
                    "hypertrophyEquivalence" to R.string.suit_dim_growth, "progressionBeyondLoad" to R.string.suit_dim_progression,
                    "knownLimitations" to R.string.suit_dim_limitations
                ).filter { state(it.first) == "notCompared" }.map { it.second }
            )
        }
    }
}
