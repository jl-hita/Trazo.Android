package com.trazo.android.ui.plan

import androidx.annotation.StringRes
import com.trazo.android.R
import com.trazo.android.data.model.ExplanationFactView
import com.trazo.android.data.model.ExplanationResult
import com.trazo.android.data.model.ExplanationSectionView

/**
 * How the explanation of an exercise stands. The five states never mix:
 *  - [Recorded]: the engine's own record exists and is complete, or the exercise is someone else's decision and that decision is stored.
 *  - [Incomplete]: a record exists but is cut, or a later decision touched the session after it was made.
 *  - [NotRecorded]: the exercise is the engine's, but nothing was recorded about why (older plans, or a place the engine did not trace).
 *  - [Manual]: the plan was written by the user; the engine decided nothing in it.
 *  - [Unavailable]: the answer could not be read (an unknown contract, an error, no connection).
 */
enum class ExplanationState { Recorded, Incomplete, NotRecorded, Manual, Unavailable }

/** A word of the vocabulary of the app, put inside a sentence by the screen so it is translated where it is shown. */
data class ResRef(@StringRes val id: Int)

/** One sentence: a string resource with its arguments already formatted. [known] is false for a code the app has no sentence for (shown with a safe fallback). */
data class ExplanationLine(@StringRes val res: Int, val args: List<Any>, val code: String, val known: Boolean = true)

/** One aspect of the decision with the sentences the stored facts support. [partial] is set when the server says the aspect is incomplete. */
data class ExplanationBlock(@StringRes val title: Int, val aspect: String, val partial: Boolean, val lines: List<ExplanationLine>)

data class ExplanationModel(
    val state: ExplanationState,
    /** The one or two sentences shown first. */
    val summary: List<ExplanationLine>,
    /** Everything else, shown on demand. */
    val blocks: List<ExplanationBlock>,
    /** Aspects the engine recorded nothing about (said once, never as an empty section). */
    val notRecorded: List<Int>,
    /** A lapsed Premium reading what was already recorded. */
    val history: Boolean,
    val recordedAt: String?
) {
    val hasDetails: Boolean get() = blocks.isNotEmpty()

    companion object {
        const val CONTRACT_PREFIX = "explanation-api/1"
        val Manual = ExplanationModel(ExplanationState.Manual, emptyList(), emptyList(), emptyList(), false, null)
        val Unavailable = ExplanationModel(ExplanationState.Unavailable, emptyList(), emptyList(), emptyList(), false, null)

        private val ASPECT_TITLES = linkedMapOf(
            "authorship" to R.string.expl_aspect_authorship,
            "programmaticNeed" to R.string.expl_aspect_need,
            "choiceAgainstOthers" to R.string.expl_aspect_choice,
            "intrinsicPriority" to R.string.expl_aspect_priority,
            "constraints" to R.string.expl_aspect_constraints,
            "continuity" to R.string.expl_aspect_continuity,
            "volumeChange" to R.string.expl_aspect_volume,
            "participation" to R.string.expl_aspect_participation
        )

        /**
         * Builds what the screen shows from the answer of the server. Nothing is added: an aspect the server calls NotApplicable is left out,
         * one it calls NotRecorded is only named, and a fact whose code is not known is kept with a fallback sentence.
         * [name] gives the name of an exercise id, [muscle] and [pattern] the labels of the vocabulary, [number] a number as the language writes it.
         */
        fun of(
            result: ExplanationResult?, name: (String) -> String, muscle: (String) -> String, pattern: (String) -> String,
            number: (Double) -> String
        ): ExplanationModel {
            val explanation = result?.explanation
            if (result == null || explanation == null || result.contract?.startsWith(CONTRACT_PREFIX) != true) return Unavailable
            val ctx = Ctx(name, muscle, pattern, number)
            val blocks = mutableListOf<ExplanationBlock>()
            val missing = mutableListOf<Int>()
            val sections = explanation.sections.orEmpty().filter { it.aspect != null && it.aspect != "uncertainty" }
            for ((aspect, title) in ASPECT_TITLES) {
                val s = sections.firstOrNull { it.aspect == aspect } ?: continue
                when (basisOf(s)) {
                    "NotApplicable" -> {}
                    "NotRecorded" -> if (aspect != "authorship") missing += title
                    else -> {
                        val lines = linesOf(s, ctx)
                        if (lines.isNotEmpty()) blocks += ExplanationBlock(title, aspect, basisOf(s) == "Partial", lines)
                    }
                }
            }
            // An aspect the app has no title for is not dropped either.
            sections.filter { it.aspect !in ASPECT_TITLES && basisOf(it) !in setOf("NotApplicable", "NotRecorded") }.forEach { s ->
                val lines = linesOf(s, ctx)
                if (lines.isNotEmpty()) blocks += ExplanationBlock(R.string.expl_aspect_other, s.aspect.orEmpty(), basisOf(s) == "Partial", lines)
            }
            val record = result.engineRecord
            val state = when {
                record != null && !record.complete -> ExplanationState.Incomplete
                record != null -> ExplanationState.Recorded
                explanation.engineReasonApplies -> ExplanationState.NotRecorded
                else -> ExplanationState.Recorded  // someone's decision, stored as such
            }
            val authorship = blocks.firstOrNull { it.aspect == "authorship" }?.lines.orEmpty()
            val summary = buildList {
                authorship.firstOrNull()?.let { add(it) }
                blocks.firstOrNull { it.aspect == "programmaticNeed" }?.lines?.firstOrNull()?.let { add(it) }
                blocks.firstOrNull { it.aspect == "choiceAgainstOthers" }?.lines?.firstOrNull { it.code == "DECISION.CRITERION" }?.let { add(it) }
            }
            return ExplanationModel(state, summary, blocks, missing, result.access == "history" || result.readOnly, record?.recordedAt)
        }

        private fun basisOf(s: ExplanationSectionView) = s.basis ?: "NotRecorded"

        private class Ctx(
            val name: (String) -> String, val muscle: (String) -> String, val pattern: (String) -> String,
            val number: (Double) -> String
        ) {
            fun n(value: String?): String = value?.toDoubleOrNull()?.let(number) ?: value.orEmpty()
            fun names(csv: String?): String = csv.orEmpty().split(',').filter { it.isNotBlank() }.joinToString(", ") { name(it.trim()) }
        }

        private fun linesOf(section: ExplanationSectionView, ctx: Ctx): List<ExplanationLine> {
            val facts = section.facts.orEmpty().filter { !it.code.isNullOrBlank() }
            val out = mutableListOf<ExplanationLine>()
            // The several rivals that lost are one sentence, not a list of codes.
            val losers = facts.filter { it.code == "ALTERNATIVE.LOST" }
            // What the engine left out is told by reason, once each; its own rule names are never shown.
            facts.filter { it.code == "CONSTRAINT.REMOVED" }.mapNotNull(::leftOut).distinct().forEach { out += ExplanationLine(it, emptyList(), "CONSTRAINT.REMOVED") }
            facts.filter { it.code != "ALTERNATIVE.LOST" && it.code != "CONSTRAINT.REMOVED" }.forEach { fact -> lineOf(fact, ctx)?.let { out += it } }
            if (losers.isNotEmpty()) {
                // A few names say what it competed with; the whole list is noise.
                val names = losers.mapNotNull { it.values?.get("exerciseId") }.distinct()
                out += ExplanationLine(
                    if (names.size > SHOWN_RIVALS) R.string.expl_f_lost_more else R.string.expl_f_lost,
                    listOf(names.take(SHOWN_RIVALS).joinToString(", ") { ctx.name(it) }), "ALTERNATIVE.LOST"
                )
            }
            // Several facts this version cannot put into words are said once.
            return out.distinctBy { if (it.known) it else it.res }
        }

        /** Why candidates were left out, or null when the reason says nothing to the person. */
        private fun leftOut(f: ExplanationFactView): Int? {
            val cause = f.values?.get("cause").orEmpty()
            val rule = f.values?.get("ruleId").orEmpty()
            return when {
                cause == "ExperienceTooHigh" || rule == "P-03" -> R.string.expl_f_left_out_level
                cause == "MissingEquipment" || rule == "P-04" -> R.string.expl_f_left_out_equipment
                cause == "Excluded" || rule == "P-05" -> R.string.expl_f_left_out_excluded
                cause == "GoalMismatch" || rule == "P-06" -> R.string.expl_f_left_out_goal
                else -> null
            }
        }

        private const val SHOWN_RIVALS = 3

        private val CRITERIA = mapOf(
            "IntrinsicPriority" to R.string.expl_crit_priority, "MuscleCoverage" to R.string.expl_crit_coverage,
            "LiftSpecificity" to R.string.expl_crit_lifts, "Continuity" to R.string.expl_crit_continuity,
            "Rotation" to R.string.expl_crit_rotation, "Equipment" to R.string.expl_crit_equipment, "WeeklyVariety" to R.string.expl_crit_variety,
            "Tolerance" to R.string.expl_crit_tolerance, "TieBreak" to R.string.expl_crit_tiebreak, "UnevaluatedData" to R.string.expl_crit_unevaluated, "Undeclared" to R.string.expl_crit_undeclared
        )

        private fun lineOf(f: ExplanationFactView, c: Ctx): ExplanationLine? {
            val code = f.code.orEmpty()
            val v = f.values.orEmpty()
            fun unknown() = ExplanationLine(R.string.expl_f_other, emptyList(), code, known = false)
            return when (code) {
                "NEED.GAP" -> {
                    val subject = v["muscle"].takeUnless { it.isNullOrBlank() }?.let(c.muscle) ?: v["pattern"].takeUnless { it.isNullOrBlank() }?.let(c.pattern)
                    if (subject != null) ExplanationLine(R.string.expl_f_need_gap, listOf(subject), code)
                    else ExplanationLine(R.string.expl_f_need_generic, emptyList(), code)
                }
                "NEED.MUSCLE_BELOW_RANGE" -> ExplanationLine(
                    R.string.expl_f_below_range, listOf(c.muscle(v["muscle"].orEmpty()), c.n(v["volumeBefore"]), c.n(v["target"]), c.n(v["shortfall"])), code
                )
                "DECISION.CRITERION" -> {
                    val criterion = v["criterion"].orEmpty()
                    val text = ResRef(CRITERIA[criterion] ?: R.string.expl_crit_other)
                    ExplanationLine(R.string.expl_f_criterion, listOf(text), code)
                }
                "DECISION.CONSIDERED" -> ExplanationLine(R.string.expl_f_considered, listOf(c.n(v["count"])), code)
                // A place in an internal ranking says nothing a person can act on.
                "PRIORITY.POOL_POSITION" -> null
                "CONTINUITY.ROTATION" -> c.names(v["previousUsed"]).takeIf { it.isNotBlank() }
                    ?.let { ExplanationLine(R.string.expl_f_rotation_used, listOf(it), code) }
                "VOLUME.CHANGE" -> ExplanationLine(
                    R.string.expl_f_volume_change,
                    listOf(c.muscle(v["muscle"].orEmpty()), c.n(v["before"]), c.n(v["after"]), c.n(v["directCreditedDelta"]), c.n(v["secondaryCreditedDelta"])), code
                )
                "VOLUME.CAUSE" -> ExplanationLine(R.string.expl_f_volume_cause, listOf(c.name(v["exerciseId"].orEmpty()), c.name(v["replaced"].orEmpty())), code)
                "PARTICIPATION.NOT_ESTIMATED" -> ExplanationLine(R.string.expl_f_part_not_estimated, listOf(c.muscle(v["muscle"].orEmpty()), c.n(v["setsAfter"])), code)
                "PARTICIPATION.UNKNOWN" -> ExplanationLine(R.string.expl_f_part_unknown, listOf(c.muscle(v["muscle"].orEmpty()), c.n(v["setsAfter"])), code)
                "AUTHOR.IS" -> ExplanationLine(R.string.expl_f_author, listOf(ResRef(whoRes(v["author"]))), code)
                "AUTHOR.UNRECORDED" -> ExplanationLine(R.string.expl_f_author_unrecorded, emptyList(), code)
                "AUTHOR.SWAP" -> ExplanationLine(R.string.expl_f_swap, listOf(c.name(v["from"].orEmpty()), c.name(v["to"].orEmpty())), code)
                "AUTHOR.ADDITION" -> ExplanationLine(R.string.expl_f_addition, emptyList(), code)
                "AUTHOR.SUPERSEDED" -> ExplanationLine(R.string.expl_f_superseded, listOf(c.name(v["exerciseId"].orEmpty()), ResRef(whoRes(v["author"]))), code)
                "COMPARISON.FINDER" -> when (v["similarity"]) {
                    "same" -> ExplanationLine(R.string.expl_f_comparison, listOf(ResRef(R.string.swap_same)), code)
                    "similar" -> ExplanationLine(R.string.expl_f_comparison, listOf(ResRef(R.string.swap_similar)), code)
                    "different" -> ExplanationLine(R.string.expl_f_comparison, listOf(ResRef(R.string.swap_different)), code)
                    else -> unknown()
                }
                else -> unknown()
            }
        }

        private fun whoRes(author: String?) = when (author) {
            "engine" -> R.string.expl_who_engine
            "user" -> R.string.expl_who_user
            "admin" -> R.string.expl_who_admin
            else -> R.string.expl_who_unknown
        }
    }
}
