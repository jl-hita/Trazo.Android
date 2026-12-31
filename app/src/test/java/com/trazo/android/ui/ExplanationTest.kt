package com.trazo.android.ui

import com.google.gson.Gson
import com.trazo.android.R
import com.trazo.android.data.model.ExplanationResult
import com.trazo.android.data.net.ApiResult
import com.trazo.android.data.net.ErrorKind
import com.trazo.android.data.repo.ExerciseRepository
import com.trazo.android.testing.*
import com.trazo.android.ui.plan.*
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import retrofit2.Response

/** The explanation of an exercise as the server sends it (explanation-api/1) and how the app states it: five states, never mixed. */
@OptIn(ExperimentalCoroutinesApi::class)
class ExplanationTest : ViewModelTestBase() {
    private fun read(json: String) = Gson().fromJson(json, ExplanationResult::class.java)
    private fun model(json: String?) = ExplanationModel.of(
        json?.let(::read), name = { "name:$it" }, muscle = { "m:$it" }, pattern = { "p:$it" }, number = { "n:" + (if (it % 1.0 == 0.0) it.toLong().toString() else it.toString()) }
    )

    private fun fact(code: String, vararg v: Pair<String, String>) =
        """{"code":"$code","values":{${v.joinToString(",") { "\"${it.first}\":\"${it.second}\"" }}}}"""
    private fun section(aspect: String, basis: String, vararg facts: String) =
        """{"aspect":"$aspect","basis":"$basis","facts":[${facts.joinToString(",")}]}"""
    private fun result(
        sections: List<String>, record: String? = """{"origin":"initial","recordedAt":"2026-12-27T10:00:00+00:00","engineVersion":"0.42.0","complete":true,"decisionId":null}""",
        engineApplies: Boolean = true, access: String = "full", contract: String = "explanation-api/1"
    ) = """{"contract":"$contract","access":"$access","readOnly":${access == "history"},
        "explanation":{"schema":"decision-explanation/1","exerciseId":"bench","author":"engine","engineReasonApplies":$engineApplies,"basis":"Demonstrated",
        "sections":[${sections.joinToString(",")}],"chain":[]}
        ${if (record == null) "" else ",\"engineRecord\":$record"}}"""

    private val engineSections = listOf(
        section("authorship", "Demonstrated", fact("AUTHOR.IS", "author" to "engine", "exerciseId" to "bench")),
        section("programmaticNeed", "Demonstrated",
            fact("NEED.GAP", "kind" to "Main", "pattern" to "HorizontalPush", "slotKind" to "", "muscle" to "Chest", "origin" to "x", "leadsSession" to "true"),
            fact("NEED.MUSCLE_BELOW_RANGE", "muscle" to "Chest", "target" to "12", "volumeBefore" to "4.5", "shortfall" to "7.5")),
        section("choiceAgainstOthers", "Demonstrated",
            fact("DECISION.CRITERION", "criterion" to "IntrinsicPriority", "ruleId" to "r", "via" to "v"),
            fact("DECISION.CONSIDERED", "count" to "6"),
            fact("ALTERNATIVE.LOST", "exerciseId" to "fly", "ruleId" to "r1", "disposition" to "Lost", "decidedByKey" to "1"),
            fact("ALTERNATIVE.LOST", "exerciseId" to "dip", "ruleId" to "r1", "disposition" to "Lost", "decidedByKey" to "1")),
        section("intrinsicPriority", "Demonstrated", fact("PRIORITY.POOL_POSITION", "position" to "1", "of" to "6", "separatedBy" to "")),
        section("constraints", "NotRecorded"),
        section("continuity", "NotApplicable"),
        section("volumeChange", "NotApplicable"),
        section("participation", "NotApplicable"),
        section("uncertainty", "Demonstrated", fact("UNCERTAINTY.NOT_RECORDED", "aspect" to "constraints"))
    )

    @Test fun `a complete engine record is Recorded with a short summary and the details behind it`() {
        val m = model(result(engineSections))
        assertEquals(ExplanationState.Recorded, m.state)
        assertEquals(listOf("AUTHOR.IS", "NEED.GAP", "DECISION.CRITERION"), m.summary.map { it.code })
        assertEquals(listOf(R.string.expl_aspect_authorship, R.string.expl_aspect_need, R.string.expl_aspect_choice, R.string.expl_aspect_priority), m.blocks.map { it.title })
        assertEquals("2026-12-27T10:00:00+00:00", m.recordedAt)
        assertFalse(m.history)
    }

    @Test fun `values are kept and shown as the language writes them`() {
        val m = model(result(engineSections))
        val below = m.blocks.first { it.aspect == "programmaticNeed" }.lines.first { it.code == "NEED.MUSCLE_BELOW_RANGE" }
        assertEquals(listOf<Any>("m:Chest", "n:4.5", "n:12", "n:7.5"), below.args)
        assertEquals(listOf<Any>("p:HorizontalPush".let { "m:Chest" }), m.blocks.first { it.aspect == "programmaticNeed" }.lines.first { it.code == "NEED.GAP" }.args)
        val pool = m.blocks.first { it.aspect == "intrinsicPriority" }.lines.single()
        assertEquals(listOf<Any>("n:1", "n:6"), pool.args)
    }

    @Test fun `the rivals that lost are one sentence with their names`() {
        val choice = model(result(engineSections)).blocks.first { it.aspect == "choiceAgainstOthers" }.lines
        val lost = choice.filter { it.code == "ALTERNATIVE.LOST" }
        assertEquals(1, lost.size)
        assertEquals(listOf<Any>("name:fly, name:dip"), lost.single().args)
    }

    @Test fun `the deciding criterion is a word of the app when known and a plain one when not`() {
        val known = model(result(engineSections)).summary.first { it.code == "DECISION.CRITERION" }
        assertEquals(listOf<Any>(ResRef(R.string.expl_crit_priority)), known.args)
        val other = model(result(listOf(section("choiceAgainstOthers", "Demonstrated", fact("DECISION.CRITERION", "criterion" to "SomeFutureCriterion"))))).blocks.single().lines.single()
        assertEquals(listOf<Any>(ResRef(R.string.expl_crit_other)), other.args)
        assertTrue(other.known)
        // Every value the server's DecisiveCriterion enum can send has its own wording (Tolerance, TieBreak, UnevaluatedData, Undeclared were missing).
        listOf("IntrinsicPriority", "MuscleCoverage", "LiftSpecificity", "Tolerance", "Continuity", "Rotation", "Equipment", "TieBreak", "UnevaluatedData", "WeeklyVariety", "Undeclared").forEach { c ->
            val line = model(result(listOf(section("choiceAgainstOthers", "Demonstrated", fact("DECISION.CRITERION", "criterion" to c))))).blocks.single().lines.single()
            assertTrue("$c has no wording", line.args.single() is ResRef)
        }
    }

    @Test fun `an aspect that is not recorded is only named and one that does not apply is left out`() {
        val m = model(result(engineSections))
        assertEquals(listOf(R.string.expl_aspect_constraints), m.notRecorded)
        assertTrue(m.blocks.none { it.aspect == "continuity" || it.aspect == "volumeChange" || it.aspect == "participation" || it.aspect == "uncertainty" })
    }

    @Test fun `a record that is not complete is Incomplete and keeps every fact it has`() {
        val record = """{"origin":"block","recordedAt":"2026-12-27T10:00:00+00:00","engineVersion":"0.42.0","complete":false,"decisionId":null}"""
        val m = model(result(engineSections, record))
        assertEquals(ExplanationState.Incomplete, m.state)
        assertEquals(model(result(engineSections)).blocks, m.blocks)
    }

    @Test fun `an engine exercise with nothing recorded is NotRecorded and shows no invented reason`() {
        val m = model(result(listOf(section("authorship", "Demonstrated", fact("AUTHOR.UNRECORDED", "exerciseId" to "bench")),
            section("programmaticNeed", "NotRecorded"), section("choiceAgainstOthers", "NotRecorded")), record = null))
        assertEquals(ExplanationState.NotRecorded, m.state)
        assertEquals(listOf("AUTHOR.UNRECORDED"), m.summary.map { it.code })
        assertEquals(listOf(R.string.expl_aspect_need, R.string.expl_aspect_choice), m.notRecorded)
        assertTrue(m.blocks.none { it.aspect == "programmaticNeed" })
    }

    @Test fun `a decision of the user is stored authorship and not an engine reason`() {
        val m = model(result(
            listOf(section("authorship", "Demonstrated", fact("AUTHOR.IS", "author" to "user", "exerciseId" to "bench"),
                fact("AUTHOR.SWAP", "from" to "x", "to" to "bench", "scope" to "Session", "status" to "Applied", "sessionsApplied" to "1"))),
            record = null, engineApplies = false
        ))
        assertEquals(ExplanationState.Recorded, m.state)
        assertEquals(listOf<Any>(ResRef(R.string.expl_who_user)), m.summary.single().args)
        assertTrue(m.notRecorded.isEmpty())
    }

    @Test fun `facts the app cannot describe are said once, without their codes`() {
        val m = model(result(listOf(section("authorship", "Demonstrated", fact("FUTURE.THING", "b" to "2"), fact("OTHER.THING")))))
        val line = m.blocks.single().lines.single()
        assertFalse(line.known)
        assertEquals(R.string.expl_f_other, line.res)
        assertTrue(line.args.isEmpty())
    }

    @Test fun `what was left out is told by reason, once, and never by the engine's rule names`() {
        fun removed(rule: String, cause: String) = fact("CONSTRAINT.REMOVED", "ruleId" to rule, "cause" to cause, "count" to "9")
        val m = model(result(listOf(section("constraints", "Demonstrated",
            removed("A-F03", "ExperienceTooHigh"), removed("P-03", "Advanced"), removed("P-04", "cable"), removed("A-F03", "MissingEquipment"),
            removed("A-F03", "Excluded"), removed("A-F03", "GoalMismatch"), removed("A-F03", "NotReviewed"), removed("A-F04", ""), removed("A-F13", "")))))
        val lines = m.blocks.single().lines
        assertEquals(listOf(R.string.expl_f_left_out_level, R.string.expl_f_left_out_equipment, R.string.expl_f_left_out_excluded, R.string.expl_f_left_out_goal), lines.map { it.res })
        assertTrue(lines.all { it.args.isEmpty() })
    }

    @Test fun `continuity names what was used before and says nothing when there is nothing to name`() {
        fun rotation(used: String) = model(result(listOf(section("continuity", "Demonstrated", fact("CONTINUITY.ROTATION", "mode" to "Rotate", "previousUsed" to used)))))
        assertEquals(listOf<Any>("name:fly"), rotation("fly").blocks.single().lines.single().args)
        assertTrue(rotation("").blocks.isEmpty())
    }

    @Test fun `an aspect the app has no title for is shown under a generic title`() {
        val m = model(result(listOf(section("newAspect", "Demonstrated", fact("AUTHOR.ADDITION")))))
        assertEquals(R.string.expl_aspect_other, m.blocks.single().title)
    }

    @Test fun `a partial aspect is marked and a lapsed Premium reads history`() {
        val m = model(result(listOf(section("choiceAgainstOthers", "Partial", fact("DECISION.CONSIDERED", "count" to "3"))), access = "history"))
        assertTrue(m.blocks.single().partial)
        assertTrue(m.history)
    }

    @Test fun `volume and participation facts keep the three kinds apart`() {
        val m = model(result(listOf(
            section("volumeChange", "Demonstrated", fact("VOLUME.CHANGE", "muscle" to "Biceps", "before" to "6", "after" to "5", "difference" to "-1", "directSetsDelta" to "-2",
                "directCreditedDelta" to "-2", "secondaryCreditedDelta" to "1", "responsible" to "a", "author" to "user"), fact("VOLUME.CAUSE", "cause" to "SWAP", "muscle" to "Biceps", "exerciseId" to "a", "replaced" to "b", "author" to "user")),
            section("participation", "Demonstrated", fact("PARTICIPATION.NOT_ESTIMATED", "muscle" to "Forearms", "setsBefore" to "0", "setsAfter" to "3"),
                fact("PARTICIPATION.UNKNOWN", "muscle" to "Neck", "setsBefore" to "0", "setsAfter" to "2")))))
        val v = m.blocks.first { it.aspect == "volumeChange" }.lines
        assertEquals(listOf<Any>("m:Biceps", "n:6", "n:5", "n:-2", "n:1"), v.first().args)
        val p = m.blocks.first { it.aspect == "participation" }.lines
        assertEquals(listOf(R.string.expl_f_part_not_estimated, R.string.expl_f_part_unknown), p.map { it.res })
        assertEquals(listOf<Any>("m:Forearms", "n:3"), p[0].args)
    }

    @Test fun `an unreadable answer or an unknown contract is Unavailable`() {
        assertEquals(ExplanationState.Unavailable, model(null).state)
        assertEquals(ExplanationState.Unavailable, model("""{"contract":"explanation-api/2","explanation":{"sections":[]}}""").state)
        assertEquals(ExplanationState.Unavailable, model("""{"access":"full"}""").state)
    }

    @Test fun `the contract is read in full and an older answer without the new fields still reads`() {
        val full = read(result(engineSections))
        assertEquals("explanation-api/1", full.contract)
        assertEquals("full", full.access)
        assertEquals("0.42.0", full.engineRecord?.engineVersion)
        assertTrue(full.engineRecord!!.complete)
        assertEquals("bench", full.explanation?.exerciseId)
        assertEquals(9, full.explanation?.sections?.size)
        // An answer from before engineRecord and contract existed.
        val old = read("""{"access":"full","readOnly":false,"explanation":{"exerciseId":"bench","author":"engine","engineReasonApplies":true,"sections":null,"chain":null}}""")
        assertNull(old.engineRecord)
        assertNull(old.contract)
        assertEquals(ExplanationState.Unavailable, ExplanationModel.of(old, { it }, { it }, { it }, { "$it" }).state)
        // A field added later is ignored.
        assertNotNull(read(result(engineSections).replace("\"readOnly\"", "\"somethingNew\":1,\"readOnly\"")).explanation)
    }

    // ---- the view model: what is asked, and of whom

    private suspend fun session(api: FakePlansApi): SessionViewModel {
        val repo = plansRepo(api); repo.currentWeek()
        return SessionViewModel(repo, ExerciseRepository(FakeExercisesApi()), "s1")
    }

    @Test fun `a manual plan is never asked and says so`() = runTest(dispatcher) {
        val api = FakePlansApi(); val vm = session(api)
        vm.explain("db-bench-press", manual = true); advanceUntilIdle()
        assertTrue(api.explanationCalls.isEmpty())
        assertTrue(vm.state.value.explanation!!.manual)
        assertFalse(vm.state.value.explanation!!.loading)
    }

    @Test fun `a generated exercise is asked once and the answer is shown as it came`() = runTest(dispatcher) {
        val api = FakePlansApi(); val vm = session(api)
        api.explanationResponse = { _, _ -> Response.success(read(result(engineSections))) }
        vm.explain("db-bench-press", manual = false)
        assertTrue(vm.state.value.explanation!!.loading)
        advanceUntilIdle()
        assertEquals(listOf("s1" to "db-bench-press"), api.explanationCalls)
        val e = vm.state.value.explanation!!
        assertFalse(e.loading); assertNull(e.error); assertEquals("explanation-api/1", e.result?.contract)
        vm.dismissExplanation()
        assertNull(vm.state.value.explanation)
    }

    @Test fun `without a connection the sheet shows an error that can be retried`() = runTest(dispatcher) {
        val api = FakePlansApi(); val vm = session(api)
        api.explanationResponse = { _, _ -> throw java.io.IOException("offline") }
        vm.explain("db-bench-press", manual = false); advanceUntilIdle()
        assertEquals(ErrorKind.Network, vm.state.value.explanation!!.error!!.kind)
        api.explanationResponse = { _, _ -> Response.success(read(result(engineSections))) }
        vm.explain("db-bench-press", manual = false); advanceUntilIdle()
        assertNull(vm.state.value.explanation!!.error)
        assertEquals(2, api.explanationCalls.size)
    }

    @Test fun `the refusal for a plan the engine did not write is the manual state and not an error`() = runTest(dispatcher) {
        val api = FakePlansApi(); val vm = session(api)
        api.explanationResponse = { _, _ -> Response.error(400, "{}".toResponseBody(null)) }
        vm.explain("db-bench-press", manual = false); advanceUntilIdle()
        assertTrue(vm.state.value.explanation!!.manual)
        assertNull(vm.state.value.explanation!!.error)
    }

    @Test fun `a session that is not found is an error and not an invented explanation`() = runTest(dispatcher) {
        val api = FakePlansApi(); val vm = session(api)
        api.explanationResponse = { _, _ -> Response.error(404, """{"title":"session_not_found","status":404}""".toResponseBody(null)) }
        vm.explain("db-bench-press", manual = false); advanceUntilIdle()
        assertTrue(vm.state.value.explanationSupported)
        assertEquals(ErrorKind.NotFound, vm.state.value.explanation!!.error!!.kind)
        assertNull(vm.state.value.explanation!!.result)
    }

    @Test fun `a server without the route is an unsupported capability, not an error to retry, and the link is not offered again`() = runTest(dispatcher) {
        val api = FakePlansApi(); val vm = session(api)
        api.explanationResponse = { _, _ -> Response.error(404, "".toResponseBody(null)) }
        vm.explain("bench", manual = false); advanceUntilIdle()
        val shown = vm.state.value
        assertTrue(shown.explanation!!.unsupported); assertNull(shown.explanation!!.error)
        assertFalse(shown.explanationSupported)
    }
}
