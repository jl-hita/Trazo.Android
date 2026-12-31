package com.trazo.android.ui.manual

import com.trazo.android.data.local.JsonFileStore

/** What a person has written of a new plan and not yet created. Also what an edit is compared with. */
data class ManualPlanDraft(
    val name: String, val totalWeeks: Int, val schedulingMode: String, val days: Map<String, ManualDay>, val order: List<String>,
    val nextRoutine: Int, val goal: String?, val experience: String?, val keepForLater: Boolean = false
) {
    /** Nothing worth keeping: the number of weeks or the way of scheduling alone do not count. */
    val isBlank: Boolean get() = name.isBlank() && days.isEmpty() && goal == null && experience == null

    fun applyTo(state: ManualPlanState) = state.copy(
        name = name, totalWeeks = totalWeeks, schedulingMode = schedulingMode, days = days, order = order, nextRoutine = nextRoutine,
        goal = goal, experience = experience, strengthPlan = goal == "Strength"
    )

    companion object {
        fun of(s: ManualPlanState) =
            ManualPlanDraft(s.name, s.totalWeeks, s.schedulingMode, s.days, s.order, s.nextRoutine, s.goal, s.experience, s.keepForLater)
    }
}

interface ManualDraftStore {
    fun load(): ManualPlanDraft?
    fun save(draft: ManualPlanDraft)
    fun delete()
}

/** Kept with the workout drafts, so it is removed with them when the account leaves the phone. */
class FileManualDraftStore(private val store: JsonFileStore) : ManualDraftStore {
    override fun load(): ManualPlanDraft? {
        val draft = store.read<ManualPlanDraft>(FILE, ManualPlanDraft::class.java) ?: return null
        // Gson leaves a missing field null whatever its type says: a damaged or older copy is dropped instead of crashing the screen.
        val valid = runCatching {
            (draft.name as String?) != null && (draft.schedulingMode as String?) != null && (draft.order as List<String>?) != null &&
                draft.days.values.all { day ->
                    (day.title as String?) != null && day.exercises.all { (it.id as String?) != null && (it.name as String?) != null }
                }
        }.getOrDefault(false)
        if (!valid) { delete(); return null }
        return draft
    }

    override fun save(draft: ManualPlanDraft) = store.write(FILE, draft)
    override fun delete() = store.delete(FILE)

    private companion object { const val FILE = "manual_plan.json" }
}
