package com.trazo.android.data.model

/** What the person chose to say about their body, only to estimate calories. All optional; without a weight there are no estimates. */
data class BodyData(val weightKg: Double? = null, val heightCm: Int? = null, val sex: String? = null, val birthYear: Int? = null)

/** An approximation: [kcal] with its range, resting energy included. */
data class EnergyEstimate(val kcal: Int, val lowKcal: Int, val highKcal: Int)

/** [energy] is null without body data. [planned]: worked out from the prescription, not from what was done. */
data class SessionEnergy(val energy: EnergyEstimate?, val planned: Boolean)

data class EnergyWeek(val weekStart: String, val kcal: Int, val lowKcal: Int, val highKcal: Int)

data class EnergySummary(val hasBodyData: Boolean, val weeks: List<EnergyWeek>?)

/** Kind: "run", "walk", "bike" or "swim". */
data class ActivityRequest(
    val date: String, val kind: String, val minutes: Int, val distanceMeters: Int?, val averageWatts: Int?,
    val stroke: String?, val hard: Boolean, val clientRequestId: String, val bikeType: String? = null, val averageSpeedKmh: Double? = null
)

data class CardioActivity(
    val id: String, val date: String, val kind: String, val minutes: Int, val distanceMeters: Int?, val averageWatts: Int?,
    val stroke: String?, val hard: Boolean, val energy: EnergyEstimate?, val bikeType: String? = null, val averageSpeedKmh: Double? = null
)
