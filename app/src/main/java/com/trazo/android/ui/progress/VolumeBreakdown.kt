package com.trazo.android.ui.progress

import com.trazo.android.data.model.MuscleVolume

/**
 * The effective sets of one muscle in the latest week, split the way the server counts them. [total] is the equivalent total the server
 * already reports; [direct] is the part from exercises that have the muscle as primary; [secondary] is what the rest credits, so
 * direct + secondary = total always. Sets of exercises where the muscle takes part with no estimable magnitude ([notEstimated]) or with unknown
 * participation ([unknown]) are NOT in the total, are never zero by assumption and are never added: they are only reported, apart.
 * The unit is the model's own "equivalent set"; it is not a share of muscle growth.
 */
data class VolumeBreakdown(val total: Double, val direct: Double?, val secondary: Double?, val notEstimated: Double, val unknown: Double) {
    /** Something the plain figure does not already say. */
    val worthShowing: Boolean get() = direct != null || notEstimated > 0.0 || unknown > 0.0

    companion object {
        private const val EPSILON = 1e-9

        /**
         * Null for a muscle without weeks. A list the server sent with a different number of weeks than the total cannot be matched to a week, so it
         * is ignored (nothing is guessed); a direct part larger than the total is incoherent and is not shown as a split.
         */
        fun of(m: MuscleVolume): VolumeBreakdown? {
            val weeks = m.setsByWeek.size
            if (weeks == 0) return null
            val last = weeks - 1
            val total = m.setsByWeek[last]
            fun aligned(list: List<Double>?) = list?.takeIf { it.size == weeks }?.get(last)
            val direct = aligned(m.directSetsByWeek)?.takeIf { it <= total + EPSILON }
            val secondary = direct?.let { (total - it).coerceAtLeast(0.0) }
            return VolumeBreakdown(total, direct?.coerceAtMost(total), secondary, aligned(m.notEstimatedSetsByWeek) ?: 0.0, aligned(m.unknownSetsByWeek) ?: 0.0)
        }
    }
}
