package com.trazo.android.data.model

/**
 * Why an exercise stands in a session, as the server stores it (contract `explanation-api/1`). Data only: the server sends codes and values,
 * never text; the app turns known codes into sentences and shows nothing it was not told. Every collection is nullable because Gson leaves a
 * missing one null and a field is only ever added to the contract.
 */
data class ExplanationResult(
    val contract: String? = null,
    /** "full" (Premium) or "history" (a lapsed Premium reads what was already recorded). */
    val access: String? = null,
    val readOnly: Boolean = false,
    val explanation: DecisionExplanationView? = null,
    /** Where the engine's own reasons come from; null when the engine recorded nothing for this exercise. */
    val engineRecord: EngineRecordView? = null
)

/** [basis]: Demonstrated, Partial, NotRecorded or NotApplicable. [author] is "engine", "user" or "admin"; null when it cannot be told. */
data class DecisionExplanationView(
    val schema: String? = null,
    val exerciseId: String? = null,
    val author: String? = null,
    /** True only while the exercise is still the engine's own selection: the engine's reasons describe it. */
    val engineReasonApplies: Boolean = false,
    val basis: String? = null,
    val sections: List<ExplanationSectionView>? = null,
    val chain: List<DecisionLinkView>? = null,
    val endedBy: String? = null
)

data class ExplanationSectionView(val aspect: String? = null, val basis: String? = null, val facts: List<ExplanationFactView>? = null)
data class ExplanationFactView(val code: String? = null, val values: Map<String, String>? = null)
data class DecisionLinkView(
    val adaptationId: String? = null, val author: String? = null, val kind: String? = null,
    val originalExerciseId: String? = null, val replacementExerciseId: String? = null, val decidedAt: String? = null, val basis: String? = null
)

/** [complete] is false when the engine's trace was cut, an observer failed or a later decision touched the session after the record was made. */
data class EngineRecordView(
    val origin: String? = null, val recordedAt: String? = null, val engineVersion: String? = null,
    val complete: Boolean = false, val decisionId: String? = null
)
